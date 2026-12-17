package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.actor.order.model.CouponReservation;
import cn.veryai.arcreactor.actor.order.model.OrderLockResult;
import cn.veryai.arcreactor.actor.order.model.OrderPaymentSnapshot;
import cn.veryai.arcreactor.actor.order.model.OrderTerms;
import cn.veryai.arcreactor.actor.order.model.PaymentResult;
import cn.veryai.arcreactor.actor.order.model.PriceQuote;
import cn.veryai.arcreactor.actor.order.model.PricingContext;
import cn.veryai.arcreactor.actor.order.model.SettlementContext;
import cn.veryai.arcreactor.entity.OrderReservationEntity;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.mapper.OrderReservationMapper;
import cn.veryai.arcreactor.util.JsonUtil;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Durable payment decisions. No database transaction spans a wallet HTTP call. */
@Slf4j
@Service
public class OrderPaymentService {
    private static final Duration SETTLEMENT_GRACE_PERIOD = Duration.ofMinutes(5);

    private final OrderReservationMapper reservations;
    private final CouponService coupons;
    private final RentalPriceService prices;
    private final FundWalletService wallet;
    private final TransactionTemplate tx;

    public OrderPaymentService(OrderReservationMapper reservations, CouponService coupons,
                               RentalPriceService prices, FundWalletService wallet,
                               PlatformTransactionManager transactionManager) {
        this.reservations = reservations;
        this.coupons = coupons;
        this.prices = prices;
        this.wallet = wallet;
        this.tx = new TransactionTemplate(transactionManager);
    }

    // A local transaction produces either a final decision or an immutable wallet request.
    private record PreparedPayment(PaymentResult result, String userId, BigDecimal amount) {
        static PreparedPayment done(PaymentResult result) {
            return new PreparedPayment(result, null, null);
        }

        static PreparedPayment wallet(String userId, BigDecimal amount) {
            return new PreparedPayment(null, userId, amount);
        }
    }

    public PaymentResult lock(String orderId, String leaseId, PricingContext context) {
        PreparedPayment work = Objects.requireNonNull(tx.execute(status -> prepareLock(orderId, leaseId, context)));
        if (work.result() != null) return work.result();

        String error = resolveWalletError(wallet.lock(work.userId(), work.amount(), orderId, "GPU_RENTAL", null));
        return tx.execute(status -> {
            var row = requireReservationForUpdate(orderId);
            // A concurrent retry may already have committed the final outcome.
            if (row.getLockError() != null) return failureResult(row.getLockError());
            var result = row.paymentSnapshot().result();
            if (row.getLockedAt() == null) {
                if (error != null && !result.couponReservations().isEmpty()) {
                    coupons.release(orderId, row.getUserId(), result.couponReservations());
                }
                requireOneRowUpdated(reservations.finishLock(orderId, error));
                if (error != null) return failureResult(error);
            }
            return new PaymentResult.Locked(result);
        });
    }

    private PreparedPayment prepareLock(String orderId, String leaseId, PricingContext context) {
        reservations.claim(orderId, context.userId(), leaseId, JsonUtil.toJson(context));
        var row = requireReservationForUpdate(orderId);
        if (!leaseId.equals(row.getLeaseId()) || !context.userId().equals(row.getUserId())
                || !context.equals(row.pricingContext())) {
            throw new IllegalStateException("Payment request differs for " + orderId);
        }
        if (row.getLockError() != null) return PreparedPayment.done(failureResult(row.getLockError()));
        if (row.getLockedAt() != null) {
            return PreparedPayment.done(new PaymentResult.Locked(row.paymentSnapshot().result()));
        }
        if (row.getPaymentSnapshot() != null) {
            // Coupon locks and the snapshot committed together. Retry only the original wallet request.
            var original = row.paymentSnapshot().result();
            if (original.terms().amount().signum() <= 0) {
                throw new IllegalStateException("Missing lock confirmation for " + orderId);
            }
            if (!original.couponReservations().isEmpty()) {
                coupons.verifyLocked(orderId, row.getUserId(), original.couponReservations());
            }
            return PreparedPayment.wallet(row.getUserId(), original.terms().amount());
        }

        CouponService.PreparedCoupons prepared;
        OrderPaymentSnapshot snapshot;
        try {
            prepared = switch (context.couponPreference().mode()) {
                case NONE -> CouponService.PreparedCoupons.NONE;
                case SPECIFIED -> coupons.prepare(context);
            };
            snapshot = determinePayment(context, prepared);
        } catch (CouponService.Rejected | RentalPriceService.Unavailable rejected) {
            requireOneRowUpdated(reservations.finishLock(orderId, rejected.getMessage()));
            return PreparedPayment.done(failureResult(rejected.getMessage()));
        }
        // No business rejection may commit partial coupon writes.
        snapshot.validateFor(context);
        if (!snapshot.result().couponReservations().isEmpty()) {
            coupons.lock(orderId, context.userId(), prepared);
        }
        BigDecimal amount = snapshot.result().terms().amount();
        boolean covered = amount.signum() == 0;
        requireOneRowUpdated(reservations.savePaymentSnapshot(orderId, JsonUtil.toJson(snapshot), amount, covered));
        return covered ? PreparedPayment.done(new PaymentResult.Locked(snapshot.result()))
                : PreparedPayment.wallet(context.userId(), amount);
    }

    private OrderPaymentSnapshot determinePayment(PricingContext context, CouponService.PreparedCoupons prepared) {
        var grantedPlan = prepared.grantedPlan();
        PriceQuote quote = grantedPlan == null ? prices.quote(context) : null;
        var reserved = prepared.evaluate(quote);
        BigDecimal discount = CouponReservation.totalDiscount(reserved);
        var terms = grantedPlan != null
                ? new OrderTerms(grantedPlan, BigDecimal.ZERO)
                : new OrderTerms(context.requestedPlan(), quote.baseAmount().subtract(discount));
        return new OrderPaymentSnapshot(quote, new OrderLockResult(terms, reserved));
    }

    public PaymentResult settle(String orderId, SettlementContext context) {
        PreparedPayment work = Objects.requireNonNull(tx.execute(status -> prepareSettlement(orderId, context)));
        if (work.result() != null) return work.result();

        // Zero is an explicit full refund on a positive wallet lock.
        String error = resolveWalletError(wallet.deduct(work.userId(), orderId, work.amount(), null));
        return tx.execute(status -> {
            var row = requireReservationForUpdate(orderId);
            if (row.getSettleError() != null) return failureResult(row.getSettleError());
            if (row.getSettledAt() != null) return new PaymentResult.Settled(row.getDeductAmount());
            return finishSettlement(row, row.paymentSnapshot(), context, error);
        });
    }

    private PreparedPayment prepareSettlement(String orderId, SettlementContext context) {
        var row = requireReservationForUpdate(orderId);
        if (row.getLockedAt() == null) throw new IllegalStateException("Order is not locked: " + orderId);
        if (row.getDeductAmount() != null && (row.getDeductAmount().signum() < 0
                || row.getDeductAmount().compareTo(row.getAmount()) > 0)) {
            throw new IllegalStateException("Invalid saved deduction for " + orderId);
        }
        if (row.getSettledAt() != null) {
            return PreparedPayment.done(new PaymentResult.Settled(row.getDeductAmount()));
        }
        if (row.getSettleError() != null) return PreparedPayment.done(failureResult(row.getSettleError()));

        var snapshot = row.paymentSnapshot();
        if (row.getDeductAmount() == null) {
            if (!context.matches(row.pricingContext(), snapshot.result().terms())) {
                throw new IllegalStateException("Settlement period differs from the locked terms for " + orderId);
            }
            BigDecimal amount = calculateDeductAmount(snapshot, context);
            requireOneRowUpdated(reservations.requestDeduction(orderId, amount));
            row.setDeductAmount(amount);
        }

        if (row.getAmount().signum() == 0) {
            return PreparedPayment.done(finishSettlement(row, snapshot, context, null));
        }
        var reserved = snapshot.result().couponReservations();
        if (!reserved.isEmpty()) {
            // A previous wallet call may already have succeeded. Binding conflicts must remain retryable.
            coupons.verifyLocked(orderId, row.getUserId(), reserved);
        }
        return PreparedPayment.wallet(row.getUserId(), row.getDeductAmount());
    }

    private static boolean isWithinStartGracePeriod(SettlementContext context) {
        if (context.startsAt() == null) return true;
        // A completed trial consumes its coupon even when the entire period is under five minutes.
        return context.actualEndsAt().isBefore(context.endsAt())
                && context.actualEndsAt().isBefore(context.startsAt().plus(SETTLEMENT_GRACE_PERIOD));
    }

    private static BigDecimal calculateDeductAmount(OrderPaymentSnapshot snapshot, SettlementContext context) {
        BigDecimal amount = snapshot.result().terms().amount();
        if (amount.signum() == 0 || isWithinStartGracePeriod(context)) return BigDecimal.ZERO.setScale(2);
        if (context.actualEndsAt().isAfter(context.endsAt().minus(SETTLEMENT_GRACE_PERIOD))) return amount;

        long totalMinutes = Duration.between(context.startsAt(), context.endsAt()).toMinutes();
        long usedMinutes = Duration.between(context.startsAt(), context.actualEndsAt()).toMinutes();
        return amount.multiply(BigDecimal.valueOf(usedMinutes))
                .divide(BigDecimal.valueOf(totalMinutes), 2, RoundingMode.HALF_UP);
    }

    private PaymentResult finishSettlement(OrderReservationEntity row, OrderPaymentSnapshot snapshot,
                                           SettlementContext context, String error) {
        String orderId = row.getOrderId();
        var reserved = snapshot.result().couponReservations();
        if (!reserved.isEmpty() && error == null) {
            try {
                // A fully used trial also costs zero. Only the usage interval determines coupon return.
                if (isWithinStartGracePeriod(context)) {
                    coupons.release(orderId, row.getUserId(), reserved);
                } else {
                    coupons.consume(orderId, row.getUserId(), reserved);
                }
            } catch (CouponService.Rejected rejected) {
                if (row.getAmount().signum() > 0) {
                    // Never commit a terminal rejection after the wallet confirmed deduction.
                    log.error("Coupon conflict after wallet settlement, orderId={}", orderId, rejected);
                    throw new IllegalStateException("Unconfirmed coupon settlement for " + orderId, rejected);
                }
                error = rejected.getMessage();
            }
        } else if (!reserved.isEmpty()) {
            log.error("Wallet settlement rejected, coupons remain locked for reconciliation, orderId={}", orderId);
        }
        requireOneRowUpdated(reservations.finishSettlement(orderId, error));
        return error == null ? new PaymentResult.Settled(row.getDeductAmount()) : failureResult(error);
    }

    private OrderReservationEntity requireReservationForUpdate(String orderId) {
        var row = reservations.findByOrderIdForUpdate(orderId);
        if (row == null || !orderId.equals(row.getOrderId())) {
            throw new IllegalStateException("Missing payment record for " + orderId);
        }
        return row;
    }

    private static void requireOneRowUpdated(int updated) {
        if (updated != 1) throw new IllegalStateException("Payment record changed during operation");
    }

    private static String resolveWalletError(FundWalletService.FundSystemResponse<?> response) {
        if (response == null || response.getCode() == null) throw new IllegalStateException("Incomplete wallet response");
        // Preserve the existing wallet contract for explicit failure responses.
        return response.isSuccess() ? null : ErrorCode.INSUFFICIENT_FUNDS.name();
    }

    private static PaymentResult failureResult(String code) {
        return ErrorCode.INSUFFICIENT_FUNDS.name().equals(code)
                ? new PaymentResult.InsufficientFunds() : new PaymentResult.Rejected(code);
    }
}
