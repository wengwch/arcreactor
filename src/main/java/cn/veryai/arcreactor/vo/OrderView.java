package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.actor.order.model.OrderState;
import cn.veryai.arcreactor.entity.OrderViewEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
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
    @Schema(description = "结算成功后确认的实际消费金额，零消费为 0.00，未成功结算时为空。")
    private BigDecimal deductAmount;
    private String error;
    @Schema(description = "订单成功锁定过的优惠券 ID 集合，返券后仍保留，顺序不固定，未锁券时返回空数组。")
    private Set<String> couponIds;
    private Instant periodStartsAt;
    private Instant periodEndsAt;
    private Instant periodActualEndsAt;
    private Instant createdAt;

    public static OrderView from(OrderViewEntity order) {
        return new OrderView(order.getOrderId(), order.getUserId(), order.getLeaseId(), order.getAmount(),
                order.getPhase(), order.getDeductAmount(), order.getError(), order.getCouponIds(),
                order.getPeriodStartsAt(), order.getPeriodEndsAt(), order.getPeriodActualEndsAt(),
                order.getCreatedAt());
    }
}
