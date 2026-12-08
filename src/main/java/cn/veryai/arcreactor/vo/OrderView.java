package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.actor.order.model.OrderState;
import cn.veryai.arcreactor.actor.order.model.TrialVoucherPayment;
import cn.veryai.arcreactor.entity.OrderViewEntity;
import com.fasterxml.jackson.annotation.JsonFormat;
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
    private TrialVoucherPayment trialVoucher;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant periodStartsAt;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant periodEndsAt;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant periodActualEndsAt;

    public static OrderView from(OrderViewEntity order) {
        TrialVoucherPayment voucher = order.getTrialVoucherId() == null ? null
                : new TrialVoucherPayment(order.getTrialVoucherId(), order.getGpuType(), order.getTrialHours());
        return new OrderView(order.getOrderId(), order.getUserId(), order.getLeaseId(), order.getAmount(),
                order.getPhase(), order.getDeductAmount(), order.getError(), voucher, order.getPeriodStartsAt(),
                order.getPeriodEndsAt(), order.getPeriodActualEndsAt());
    }
}
