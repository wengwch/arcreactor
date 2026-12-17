package cn.veryai.arcreactor.actor.lease.event;

import cn.veryai.arcreactor.actor.order.model.OrderTerms;
import java.math.BigDecimal;

/** Records the agreed terms and lease total. Payment details stay with the order. */
public record PurchaseLocked(String orderId, OrderTerms terms, BigDecimal totalAmount) implements LeaseEvent {}
