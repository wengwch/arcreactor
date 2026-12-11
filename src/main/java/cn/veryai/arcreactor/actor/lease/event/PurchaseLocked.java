package cn.veryai.arcreactor.actor.lease.event;

import java.math.BigDecimal;

/** Carries the lease total after the confirmed lock. */
public record PurchaseLocked(String orderId, BigDecimal totalAmount) implements LeaseEvent {}
