package cn.veryai.arcreactor.actor.order.command;

import cn.veryai.arcreactor.actor.order.model.OrderState;
import cn.veryai.arcreactor.actor.order.model.TrialVoucherPayment;
import java.math.BigDecimal;
import org.apache.pekko.actor.typed.ActorRef;

public record CreateOrder(String userId, String leaseId, BigDecimal amount,
    TrialVoucherPayment trialVoucher, ActorRef<OrderState> replyTo) implements OrderCommand {}
