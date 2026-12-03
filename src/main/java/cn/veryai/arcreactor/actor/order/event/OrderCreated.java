package cn.veryai.arcreactor.actor.order.event;

import cn.veryai.arcreactor.actor.order.model.TrialVoucherPayment;
import java.math.BigDecimal;

public record OrderCreated(String userId, String leaseId, BigDecimal amount,
    TrialVoucherPayment trialVoucher) implements OrderEvent {}
