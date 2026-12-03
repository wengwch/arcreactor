package cn.veryai.arcreactor.actor.order.command;

import cn.veryai.arcreactor.actor.order.model.OrderState;
import cn.veryai.arcreactor.actor.order.model.TrialVoucherPayment;
import java.math.BigDecimal;
import org.apache.pekko.actor.typed.ActorRef;

/** Settles a locked order; voucher orders consume the whole voucher with both amounts fixed at zero. */
public record SettleOrder(String userId, String leaseId, BigDecimal amount,
    BigDecimal deductAmount, TrialVoucherPayment trialVoucher, ActorRef<OrderState> replyTo) implements OrderCommand {}
