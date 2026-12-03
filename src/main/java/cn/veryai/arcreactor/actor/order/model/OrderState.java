package cn.veryai.arcreactor.actor.order.model;

import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;

public record OrderState(String orderId, String userId, String leaseId,
    BigDecimal amount, Phase phase, BigDecimal deductAmount, String error,
    TrialVoucherPayment trialVoucher) implements Serializable {

  public enum Phase { NEW, LOCKING, LOCKED, DEDUCTING, SETTLED, INSUFFICIENT_FUNDS, REJECTED }

  public static OrderState empty(String orderId) {
    return new OrderState(orderId, null, null,
        BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP), Phase.NEW, null, null, null);
  }

  public OrderState created(String nextUserId, String nextLeaseId, BigDecimal nextAmount,
      TrialVoucherPayment nextTrialVoucher) {
    return new OrderState(orderId, nextUserId, nextLeaseId, nextAmount, Phase.LOCKING, null, null, nextTrialVoucher);
  }

  public OrderState locked() {
    return new OrderState(orderId, userId, leaseId, amount, Phase.LOCKED, deductAmount, null, trialVoucher);
  }

  public OrderState deductionRequested(BigDecimal requestedAmount) {
    return new OrderState(orderId, userId, leaseId, amount, Phase.DEDUCTING, requestedAmount, null, trialVoucher);
  }

  public OrderState deducted() {
    return new OrderState(orderId, userId, leaseId, amount, Phase.SETTLED, deductAmount, null, trialVoucher);
  }

  public OrderState insufficientFunds() {
    return new OrderState(orderId, userId, leaseId, amount,
        Phase.INSUFFICIENT_FUNDS, deductAmount, "INSUFFICIENT_FUNDS", trialVoucher);
  }

  public OrderState rejected(String reason) {
    return new OrderState(orderId, userId, leaseId, amount, Phase.REJECTED, deductAmount, reason, trialVoucher);
  }

  public OrderState withError(String nextError) {
    return new OrderState(orderId, userId, leaseId, amount, phase, deductAmount, nextError, trialVoucher);
  }

  public boolean initialized() {
    return phase != Phase.NEW;
  }

  public boolean hasPendingWork() {
    return phase == Phase.LOCKING || phase == Phase.DEDUCTING;
  }
}
