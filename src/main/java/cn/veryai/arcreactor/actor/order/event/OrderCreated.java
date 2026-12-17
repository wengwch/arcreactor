package cn.veryai.arcreactor.actor.order.event;

import cn.veryai.arcreactor.actor.order.model.PricingContext;

public record OrderCreated(String leaseId, PricingContext pricingContext) implements OrderEvent {}
