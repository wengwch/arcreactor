package cn.veryai.arcreactor.actor.lease.event;

import java.math.BigDecimal;

/** Carries the lease total after settlement completion; failed settlements preserve the total. */
public record SettlementCompleted(String orderId, BigDecimal totalAmount) implements LeaseEvent {}
