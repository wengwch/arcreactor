package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.actor.order.model.OrderState;
import cn.veryai.arcreactor.entity.OrderViewEntity;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Projected order state and its rental period. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrderView {
    private String orderId;
    private String userId;
    private String leaseId;
    private BigDecimal amount;
    private OrderState.Phase phase;
    private BigDecimal deductAmount;
    private String error;
    private String trialVoucherId;
    private Instant periodStartsAt;
    private Instant periodEndsAt;
    private Instant periodActualEndsAt;
    private Instant createdAt;

    public static OrderView from(OrderViewEntity order) {
        return new OrderView(order.getOrderId(), order.getUserId(), order.getLeaseId(), order.getAmount(),
                order.getPhase(), order.getDeductAmount(), order.getError(), order.getTrialVoucherId(),
                order.getPeriodStartsAt(), order.getPeriodEndsAt(), order.getPeriodActualEndsAt(),
                order.getCreatedAt());
    }
}
