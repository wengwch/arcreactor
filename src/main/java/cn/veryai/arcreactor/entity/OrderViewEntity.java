package cn.veryai.arcreactor.entity;

import cn.veryai.arcreactor.actor.order.model.OrderState.Phase;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Data;

/** Payment state and rental period projected into order_view. */
@Data
public class OrderViewEntity {
    private String orderId;
    private String userId;
    private String leaseId;
    private BigDecimal amount;
    private Phase phase;
    private BigDecimal deductAmount;
    private String error;
    private String trialVoucherId;
    private String gpuType;
    private Integer trialHours;
    private Instant periodStartsAt;
    private Instant periodEndsAt;
    private Instant periodActualEndsAt;
    private Instant createdAt;
}
