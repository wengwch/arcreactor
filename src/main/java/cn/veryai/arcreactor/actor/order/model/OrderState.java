package cn.veryai.arcreactor.actor.order.model;

import cn.veryai.arcreactor.actor.order.event.OrderCreated;
import cn.veryai.arcreactor.i18n.ErrorCode;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Objects;

public record OrderState(String orderId, String leaseId, PricingContext pricingContext,
    OrderLockResult lockResult, Phase phase, SettlementContext settlementContext,
    BigDecimal deductAmount, String error) implements Serializable {

  public enum Phase { NEW, LOCKING, LOCKED, SETTLING, SETTLED, INSUFFICIENT_FUNDS, REJECTED }

  public OrderState {
    if (phase != Phase.NEW) Objects.requireNonNull(pricingContext);
    if (phase == Phase.LOCKED || phase == Phase.SETTLING || phase == Phase.SETTLED) {
      Objects.requireNonNull(lockResult);
    }
    if (phase == Phase.SETTLING || phase == Phase.SETTLED) Objects.requireNonNull(settlementContext);
    if (phase == Phase.SETTLED) {
      if (deductAmount == null || deductAmount.signum() < 0 || deductAmount.compareTo(lockResult.terms().amount()) > 0) {
        throw new IllegalArgumentException("Invalid settled amount");
      }
    } else if (deductAmount != null) {
      throw new IllegalArgumentException("Only a settled order has a confirmed deduction");
    }
  }

  public static OrderState empty(String orderId) {
    return new OrderState(orderId, null, null, null, Phase.NEW, null, null, null);
  }

  public String userId() {
    return initialized() ? pricingContext.userId() : null;
  }

  public BigDecimal amount() {
    return lockResult == null ? null : lockResult.terms().amount();
  }

  public OrderState created(OrderCreated event) {
    return new OrderState(orderId, event.leaseId(), event.pricingContext(), null, Phase.LOCKING, null, null, null);
  }

  public OrderState locked(OrderLockResult result) {
    return new OrderState(orderId, leaseId, pricingContext, result, Phase.LOCKED, null, null, null);
  }

  private OrderState transition(Phase next, BigDecimal deduction, String reason) {
    return new OrderState(orderId, leaseId, pricingContext, lockResult, next, settlementContext, deduction, reason);
  }

  public OrderState settlementRequested(SettlementContext context) {
    return new OrderState(orderId, leaseId, pricingContext, lockResult, Phase.SETTLING, context, null, null);
  }

  public OrderState settled(BigDecimal amount) {
    return transition(Phase.SETTLED, amount, null);
  }

  public OrderState insufficientFunds() {
    return transition(Phase.INSUFFICIENT_FUNDS, deductAmount, ErrorCode.INSUFFICIENT_FUNDS.name());
  }

  public OrderState rejected(String reason) {
    return transition(Phase.REJECTED, deductAmount, reason);
  }

  public OrderState withError(String nextError) {
    return transition(phase, deductAmount, nextError);
  }

  public boolean initialized() {
    return phase != Phase.NEW;
  }

  public boolean hasPendingWork() {
    return phase == Phase.LOCKING || phase == Phase.SETTLING;
  }
}
