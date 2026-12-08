package cn.veryai.arcreactor.actor.lease.projection;

import cn.veryai.arcreactor.actor.lease.LeaseActor;
import cn.veryai.arcreactor.actor.lease.event.AutoRenewConfigured;
import cn.veryai.arcreactor.actor.lease.event.InstanceCreationRequested;
import cn.veryai.arcreactor.actor.lease.event.LeaseCreated;
import cn.veryai.arcreactor.actor.lease.event.LeaseEvent;
import cn.veryai.arcreactor.actor.lease.event.LeaseReconciliationScheduled;
import cn.veryai.arcreactor.actor.lease.event.LeaseRetryScheduled;
import cn.veryai.arcreactor.actor.lease.event.LeaseSuspended;
import cn.veryai.arcreactor.actor.lease.event.LeaseTerminated;
import cn.veryai.arcreactor.actor.lease.event.LeaseTerminationPrepared;
import cn.veryai.arcreactor.actor.lease.event.LeaseTerminationStarted;
import cn.veryai.arcreactor.actor.lease.event.PeriodEnded;
import cn.veryai.arcreactor.actor.lease.event.PeriodStarted;
import cn.veryai.arcreactor.actor.lease.event.PurchaseLocked;
import cn.veryai.arcreactor.actor.lease.event.PurchasePriced;
import cn.veryai.arcreactor.actor.lease.event.PurchaseRequested;
import cn.veryai.arcreactor.actor.lease.event.RenewalPlanChanged;
import cn.veryai.arcreactor.actor.lease.event.RenewalStarted;
import cn.veryai.arcreactor.actor.lease.event.SettlementCompleted;
import cn.veryai.arcreactor.actor.lease.event.SettlementRequested;
import cn.veryai.arcreactor.actor.lease.projection.mybatis.LeaseProjectionMapper;
import cn.veryai.arcreactor.actor.projection.JdbcProjectionSession;
import java.time.Instant;
import org.apache.pekko.persistence.query.typed.EventEnvelope;
import org.apache.pekko.projection.jdbc.javadsl.JdbcHandler;

public final class LeaseProjectionHandler extends JdbcHandler<EventEnvelope<LeaseEvent>, JdbcProjectionSession> {
    @Override
    public void process(JdbcProjectionSession session, EventEnvelope<LeaseEvent> envelope) {
        String leaseId = entityId(envelope.persistenceId());
        LeaseProjectionMapper mapper = session.mapper(LeaseProjectionMapper.class);
        Long projectedVersion = mapper.findVersionForUpdate(leaseId);
        long version = envelope.sequenceNr();
        long previousVersion = projectedVersion == null ? 0 : projectedVersion;
        Instant updatedAt = Instant.ofEpochMilli(envelope.timestamp());
        if (version <= previousVersion) {
            if (envelope.event() instanceof LeaseCreated created) {
                mapper.backfillCreatedAt(leaseId, creationTime(created, updatedAt));
            }
            return;
        }
        if (version != previousVersion + 1) {
            throw new IllegalStateException("Missing lease projection events for " + leaseId
                    + ": projected " + previousVersion + ", received " + version);
        }
        int written = switch (envelope.event()) {
            case LeaseCreated created -> mapper.insertCreated(leaseId, created.userId(), created.plan(),
                    created.autoRenew(), created.trialVoucher() == null ? null : created.trialVoucher().voucherId(),
                    created.trialVoucher() == null ? null : created.trialVoucher().gpuType(),
                    created.trialVoucher() == null ? null : created.trialVoucher().hours(), version,
                    creationTime(created, updatedAt), updatedAt);
            case RenewalPlanChanged changed -> mapper.updateRenewalPlan(leaseId, changed.plan(),
                    changed.planRevision(), version, updatedAt);
            case AutoRenewConfigured configured ->
                    mapper.updateAutoRenew(leaseId, configured.enabled(), version, updatedAt);
            case RenewalStarted ignored -> mapper.updateRenewalStarted(leaseId, version, updatedAt);
            case PurchaseRequested requested -> mapper.updatePurchaseRequested(leaseId,
                    requested.purchase(), version, updatedAt);
            case PurchasePriced priced -> mapper.updatePurchasePriced(leaseId, priced.amount(), version, updatedAt);
            case PurchaseLocked ignored -> mapper.updatePurchaseLocked(leaseId, version, updatedAt);
            case SettlementRequested requested -> {
                var settlement = requested.settlement();
                if (requested.actualEndsAt() != null) {
                    lockPeriodOrder(mapper, leaseId, settlement.orderId());
                    mapper.updateOrderActualEnd(leaseId, settlement.orderId(), requested.actualEndsAt());
                }
                yield mapper.updateSettlementRequested(leaseId, settlement, version, updatedAt);
            }
            case SettlementCompleted ignored -> mapper.updateSettlementCompleted(leaseId, version, updatedAt);
            case PeriodEnded ended -> mapper.updatePeriodEnded(leaseId, ended.endsAt(), version, updatedAt);
            case PeriodStarted started -> {
                var period = started.period();
                lockPeriodOrder(mapper, leaseId, period.orderId());
                mapper.updateOrderPeriod(leaseId, period);
                yield mapper.updatePeriodStarted(leaseId, period, version, updatedAt);
            }
            case LeaseSuspended ignored -> mapper.updateSuspended(leaseId, version, updatedAt);
            case LeaseTerminationStarted started ->
                    mapper.updateTerminationStarted(leaseId, started.terminatedAt(), version, updatedAt);
            case LeaseTerminationPrepared prepared -> mapper.updateTerminationPrepared(leaseId,
                    prepared.terminatedAt(), prepared.reason(), version, updatedAt);
            case LeaseTerminated ignored -> mapper.updateTerminated(leaseId, version, updatedAt);
            case InstanceCreationRequested ignored -> mapper.updateVersion(leaseId, version, updatedAt);
            case LeaseRetryScheduled retry -> mapper.updateError(leaseId, retry.error(), version, updatedAt);
            case LeaseReconciliationScheduled scheduled ->
                    mapper.updateNextAction(leaseId, scheduled.nextActionAt(), version, updatedAt);
        };
        if (written != 1) {
            throw new IllegalStateException("Lease projection changed while applying " + leaseId + " event " + version);
        }
    }

    private static Instant creationTime(LeaseCreated created, Instant journalTime) {
        return created.createdAt() == null ? journalTime : created.createdAt();
    }

    private static void lockPeriodOrder(LeaseProjectionMapper mapper, String leaseId, String orderId) {
        // The order projection runs independently; retry until its creation row is available.
        if (mapper.findPeriodOrderForUpdate(leaseId, orderId) == null) {
            throw new IllegalStateException("Order projection has not caught up for lease " + leaseId + " order " + orderId);
        }
    }

    static String entityId(String persistenceId) {
        String prefix = LeaseActor.ENTITY_TYPE + "|";
        if (persistenceId == null || !persistenceId.startsWith(prefix)
                || persistenceId.substring(prefix.length()).isBlank()) {
            throw new IllegalArgumentException("Unexpected lease persistence id: " + persistenceId);
        }
        return persistenceId.substring(prefix.length());
    }
}
