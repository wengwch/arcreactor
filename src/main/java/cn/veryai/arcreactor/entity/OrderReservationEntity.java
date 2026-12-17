package cn.veryai.arcreactor.entity;

import cn.veryai.arcreactor.actor.order.model.OrderPaymentSnapshot;
import cn.veryai.arcreactor.actor.order.model.PricingContext;
import cn.veryai.arcreactor.util.JsonUtil;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Data;

@Data
public class OrderReservationEntity {
    private String orderId;
    private String userId;
    private String leaseId;
    private String pricingContext;
    private String paymentSnapshot;
    private BigDecimal amount;
    private Instant lockedAt;
    private BigDecimal deductAmount;
    private Instant settledAt;
    private String lockError;
    private String settleError;

    public PricingContext pricingContext() {
        return JsonUtil.toObj(pricingContext, PricingContext.class);
    }

    public OrderPaymentSnapshot paymentSnapshot() {
        var saved = JsonUtil.toObj(paymentSnapshot, OrderPaymentSnapshot.class);
        if (saved == null || amount == null || saved.result().terms().amount().compareTo(amount) != 0) {
            throw new IllegalStateException("Invalid payment snapshot for " + orderId);
        }
        var context = pricingContext();
        if (context == null || !userId.equals(context.userId())) {
            throw new IllegalStateException("Invalid payment binding for " + orderId);
        }
        saved.validateFor(context);
        return saved;
    }
}
