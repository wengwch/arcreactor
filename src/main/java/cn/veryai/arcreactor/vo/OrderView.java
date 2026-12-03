package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.actor.order.model.OrderState;
import cn.veryai.arcreactor.actor.order.model.TrialVoucherPayment;
import cn.veryai.arcreactor.entity.OrderPeriodEntry;
import java.math.BigDecimal;
import java.time.Instant;

/** Current order state and its asynchronously projected rental period. */
public record OrderView(String orderId, String userId, String leaseId, BigDecimal amount,
        OrderState.Phase phase, BigDecimal deductAmount, String error, TrialVoucherPayment trialVoucher,
        Instant periodStartsAt, Instant periodEndsAt, Instant periodActualEndsAt) {

    public static OrderView from(OrderState state, OrderPeriodEntry period) {
        return new OrderView(state.orderId(), state.userId(), state.leaseId(), state.amount(), state.phase(),
                state.deductAmount(), state.error(), state.trialVoucher(),
                period == null ? null : period.periodStartsAt(), period == null ? null : period.periodEndsAt(),
                period == null ? null : period.periodActualEndsAt());
    }
}
