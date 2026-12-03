package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.actor.order.model.OrderState;
import cn.veryai.arcreactor.actor.order.model.TrialVoucherPayment;
import cn.veryai.arcreactor.entity.OrderViewEntity;
import java.math.BigDecimal;
import java.time.Instant;

/** Projected order state and its rental period. */
public record OrderView(String orderId, String userId, String leaseId, BigDecimal amount,
        OrderState.Phase phase, BigDecimal deductAmount, String error, TrialVoucherPayment trialVoucher,
        Instant periodStartsAt, Instant periodEndsAt, Instant periodActualEndsAt) {

    public static OrderView from(OrderViewEntity order) {
        TrialVoucherPayment voucher = order.getTrialVoucherId() == null ? null
                : new TrialVoucherPayment(order.getTrialVoucherId(), order.getGpuType(), order.getTrialHours());
        return new OrderView(order.getOrderId(), order.getUserId(), order.getLeaseId(), order.getAmount(),
                order.getPhase(), order.getDeductAmount(), order.getError(), voucher, order.getPeriodStartsAt(),
                order.getPeriodEndsAt(), order.getPeriodActualEndsAt());
    }
}
