package cn.veryai.arcreactor.actor.order.event;

import cn.veryai.arcreactor.actor.order.model.OrderLockResult;

public record OrderLocked(OrderLockResult result) implements OrderEvent {}
