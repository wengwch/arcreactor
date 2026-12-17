package cn.veryai.arcreactor.actor.lease.model;

import cn.veryai.arcreactor.actor.instance.model.InstanceSpec;
import cn.veryai.arcreactor.actor.order.model.OrderTerms;
import cn.veryai.arcreactor.actor.order.model.PurchaseScene;
import cn.veryai.arcreactor.i18n.ErrorCode;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;

public record LeaseState(
    String leaseId,
    String userId,
    String requestId,
    InstanceSpec instanceSpec,
    Phase phase,
    long periodSeq,
    /** Locked order amounts less confirmed settlement refunds. */
    BigDecimal totalAmount,
    LeasePeriod currentPeriod,
    Instant lastPeriodEndsAt,
    RentalPlan renewalPlan,
    long planRevision,
    boolean autoRenew,
    LeasePurchase pendingRenewal,
    LeaseSettlement pendingSettlement,
    boolean instanceCreationRequested,
    Instant terminatedAt,
    Instant nextActionAt,
    String error,
    Instant createdAt,
    PurchaseScene renewalScene) implements Serializable {

  public enum Phase { NEW, WAITING_LOCK, PROVISIONING, ACTIVE, RENEWING, SUSPENDED, TERMINATING, TERMINATED }

  public LeaseState {
    if (phase != Phase.RENEWING) {
      renewalScene = null;
    } else if (renewalScene != PurchaseScene.AUTO_RENEWAL && renewalScene != PurchaseScene.MANUAL_RENEWAL) {
      throw new IllegalArgumentException("Renewal requires a trigger");
    }
    if (pendingRenewal != null && pendingSettlement != null) {
      throw new IllegalArgumentException("Purchase and settlement cannot be pending together");
    }
    // Derive the scan deadline from business state on every transition.
    if (pendingRenewal != null || pendingSettlement != null) {
      nextActionAt = null;
    } else if (phase == Phase.ACTIVE && currentPeriod != null) {
      nextActionAt = currentPeriod.endsAt();
    } else {
      nextActionAt = null;
    }
  }

  public static LeaseState empty(String leaseId) {
    return new LeaseState(leaseId, null, null, null, Phase.NEW, 0, BigDecimal.ZERO.setScale(2), null, null, null, 0, false, null,
        null, false, null, null, null, null, null);
  }

  public LeaseState created(String nextUserId, String nextRequestId,
      InstanceSpec nextInstanceSpec, RentalPlan plan, boolean nextAutoRenew, Instant createdAt) {
    return new LeaseState(leaseId, nextUserId, nextRequestId, nextInstanceSpec,
        Phase.WAITING_LOCK, periodSeq, totalAmount, currentPeriod, lastPeriodEndsAt, plan, 1, nextAutoRenew, pendingRenewal,
        pendingSettlement, instanceCreationRequested, terminatedAt, nextActionAt, error, createdAt, null);
  }

  public LeaseState renewalPlanChanged(RentalPlan plan, long revision) {
    return new LeaseState(leaseId, userId, requestId, instanceSpec, phase, periodSeq, totalAmount,
        currentPeriod, lastPeriodEndsAt, plan, revision, autoRenew, pendingRenewal, pendingSettlement,
        instanceCreationRequested, terminatedAt, nextActionAt, error, createdAt, renewalScene);
  }

  public LeaseState autoRenewConfigured(boolean enabled) {
    return new LeaseState(leaseId, userId, requestId, instanceSpec, phase, periodSeq, totalAmount,
        currentPeriod, lastPeriodEndsAt, renewalPlan, planRevision, enabled, pendingRenewal, pendingSettlement,
        instanceCreationRequested, terminatedAt, nextActionAt, error, createdAt, renewalScene);
  }

  public LeaseState renewalStarted(PurchaseScene scene) {
    return new LeaseState(leaseId, userId, requestId, instanceSpec, Phase.RENEWING, periodSeq, totalAmount,
        currentPeriod, lastPeriodEndsAt, renewalPlan, planRevision, autoRenew, pendingRenewal, pendingSettlement,
        instanceCreationRequested, terminatedAt, nextActionAt, null, createdAt, scene);
  }

  public LeaseState purchaseRequested(LeasePurchase purchase) {
    return new LeaseState(leaseId, userId, requestId, instanceSpec, Phase.WAITING_LOCK, periodSeq, totalAmount,
        currentPeriod, lastPeriodEndsAt, renewalPlan, planRevision, autoRenew, purchase, pendingSettlement,
        instanceCreationRequested, terminatedAt, nextActionAt, null, createdAt, null);
  }

  public LeaseState purchaseLocked(OrderTerms terms, BigDecimal nextTotalAmount) {
    return new LeaseState(leaseId, userId, requestId, instanceSpec, Phase.PROVISIONING, periodSeq, nextTotalAmount,
        currentPeriod, lastPeriodEndsAt, renewalPlan, planRevision, autoRenew, pendingRenewal.locked(terms), pendingSettlement,
        instanceCreationRequested, terminatedAt, nextActionAt, null, createdAt, null);
  }

  public LeaseState settlementRequested(LeaseSettlement settlement) {
    return new LeaseState(leaseId, userId, requestId, instanceSpec, phase, periodSeq, totalAmount,
        currentPeriod, lastPeriodEndsAt, renewalPlan, planRevision, autoRenew, pendingRenewal, settlement,
        instanceCreationRequested, terminatedAt, nextActionAt, error, createdAt, renewalScene);
  }

  public LeaseState settlementCompleted(BigDecimal nextTotalAmount) {
    return new LeaseState(leaseId, userId, requestId, instanceSpec, phase, periodSeq, nextTotalAmount,
        currentPeriod, lastPeriodEndsAt, renewalPlan, planRevision, autoRenew, pendingRenewal, null,
        instanceCreationRequested, terminatedAt, nextActionAt, error, createdAt, renewalScene);
  }

  public LeaseState periodEnded(Instant endsAt) {
    return new LeaseState(leaseId, userId, requestId, instanceSpec, Phase.RENEWING, periodSeq, totalAmount,
        null, endsAt, renewalPlan, planRevision, autoRenew, pendingRenewal, pendingSettlement,
        instanceCreationRequested, terminatedAt, nextActionAt, null, createdAt, renewalScene);
  }

  public LeaseState periodStarted(LeasePeriod period) {
    return new LeaseState(leaseId, userId, requestId, instanceSpec, Phase.ACTIVE,
        period.periodSeq(), totalAmount, period, period.endsAt(), renewalPlan, planRevision, autoRenew, null,
        pendingSettlement, instanceCreationRequested, terminatedAt, nextActionAt, null, createdAt, renewalScene);
  }

  public LeaseState suspended() {
    return new LeaseState(leaseId, userId, requestId, instanceSpec, Phase.SUSPENDED, periodSeq, totalAmount,
        null, lastPeriodEndsAt, renewalPlan, planRevision, autoRenew, null, pendingSettlement,
        instanceCreationRequested, terminatedAt, nextActionAt, ErrorCode.INSTANCE_FAILED.name(), createdAt, renewalScene);
  }

  public LeaseState terminationStarted(Instant terminationTime) {
    return new LeaseState(leaseId, userId, requestId, instanceSpec, Phase.TERMINATING, periodSeq, totalAmount,
        currentPeriod, lastPeriodEndsAt, renewalPlan, planRevision, false, pendingRenewal, pendingSettlement,
        instanceCreationRequested, terminationTime, nextActionAt, null, createdAt, renewalScene);
  }

  /** Clearing the current period prevents settlement from being generated again after recovery. */
  public LeaseState terminationPrepared(Instant terminationTime, String reason) {
    return new LeaseState(leaseId, userId, requestId, instanceSpec, Phase.TERMINATING, periodSeq, totalAmount,
        null, lastPeriodEndsAt, renewalPlan, planRevision, false, null, pendingSettlement,
        instanceCreationRequested, terminationTime, nextActionAt, reason, createdAt, renewalScene);
  }

  public LeaseState terminated() {
    return new LeaseState(leaseId, userId, requestId, instanceSpec, Phase.TERMINATED, periodSeq, totalAmount,
        currentPeriod, lastPeriodEndsAt, renewalPlan, planRevision, autoRenew, pendingRenewal,
        pendingSettlement, instanceCreationRequested, terminatedAt, nextActionAt, error, createdAt, renewalScene);
  }

  public LeaseState withInstanceCreationRequested() {
    return new LeaseState(leaseId, userId, requestId, instanceSpec, phase, periodSeq, totalAmount,
        currentPeriod, lastPeriodEndsAt, renewalPlan, planRevision, autoRenew, pendingRenewal,
        pendingSettlement, true, terminatedAt, nextActionAt, error, createdAt, renewalScene);
  }

  public boolean terminating() {
    return phase == Phase.TERMINATING || phase == Phase.TERMINATED;
  }

  public boolean periodDue(Instant now) {
    return !terminating() && currentPeriod != null && !now.isBefore(currentPeriod.endsAt());
  }

  /** Includes accepted renewal before the next purchase exists. */
  public boolean hasPendingRenewal() {
    return phase == Phase.RENEWING || pendingRenewal != null;
  }

  public boolean hasPendingWork() {
    return hasPendingRenewal() || pendingSettlement != null || phase == Phase.TERMINATING;
  }

  public boolean settled() {
    return terminating() && currentPeriod == null && pendingRenewal == null && pendingSettlement == null;
  }
}
