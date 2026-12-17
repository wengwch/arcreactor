package cn.veryai.arcreactor.actor.order.command;

import cn.veryai.arcreactor.actor.order.model.OrderState;
import cn.veryai.arcreactor.actor.order.model.PricingContext;
import org.apache.pekko.actor.typed.ActorRef;

public record CreateOrder(String leaseId, PricingContext pricingContext, ActorRef<OrderState> replyTo)
    implements OrderCommand {}
