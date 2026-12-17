package cn.veryai.arcreactor.actor.order.event;

import java.math.BigDecimal;

public record OrderSettled(BigDecimal deductAmount) implements OrderEvent {}
