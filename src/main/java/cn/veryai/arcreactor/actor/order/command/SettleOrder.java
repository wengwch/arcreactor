package cn.veryai.arcreactor.actor.order.command;

import cn.veryai.arcreactor.actor.order.model.OrderState;
import cn.veryai.arcreactor.actor.order.model.SettlementContext;
import org.apache.pekko.actor.typed.ActorRef;

public record SettleOrder(String userId, String leaseId, SettlementContext settlementContext,
    ActorRef<OrderState> replyTo) implements OrderCommand {}
