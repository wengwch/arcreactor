package cn.veryai.arcreactor.actor.lease.projection;

import cn.veryai.arcreactor.actor.lease.LeaseActor;
import cn.veryai.arcreactor.actor.lease.event.AutoRenewConfigured;
import cn.veryai.arcreactor.actor.lease.event.InstanceCreationRequested;
import cn.veryai.arcreactor.actor.lease.event.LeaseCreated;
import cn.veryai.arcreactor.actor.lease.event.LeaseEvent;
import cn.veryai.arcreactor.actor.lease.event.LeaseSuspended;
import cn.veryai.arcreactor.actor.lease.event.LeaseTerminated;
import cn.veryai.arcreactor.actor.lease.event.LeaseTerminationPrepared;
import cn.veryai.arcreactor.actor.lease.event.LeaseTerminationStarted;
import cn.veryai.arcreactor.actor.lease.event.PeriodEnded;
import cn.veryai.arcreactor.actor.lease.event.PeriodStarted;
import cn.veryai.arcreactor.actor.lease.event.PurchaseLocked;
import cn.veryai.arcreactor.actor.lease.event.PurchaseRequested;
import cn.veryai.arcreactor.actor.lease.event.RenewalPlanChanged;
import cn.veryai.arcreactor.actor.lease.event.RenewalStarted;
import cn.veryai.arcreactor.actor.lease.event.SettlementCompleted;
import cn.veryai.arcreactor.actor.lease.event.SettlementRequested;
import cn.veryai.arcreactor.actor.lease.projection.mybatis.LeaseProjectionMapper;
import cn.veryai.arcreactor.actor.projection.JdbcProjectionSession;
import cn.veryai.arcreactor.i18n.ErrorCode;
import java.time.Instant;
import org.apache.pekko.persistence.query.typed.EventEnvelope;
import org.apache.pekko.projection.jdbc.javadsl.JdbcHandler;

public final class LeaseProjectionHandler extends JdbcHandler<EventEnvelope<LeaseEvent>, JdbcProjectionSession> {
    @Override
    public void process(JdbcProjectionSession session, EventEnvelope<LeaseEvent> envelope) {
        String leaseId = entityId(envelope.persistenceId());
        LeaseProjectionMapper mapper = session.mapper(LeaseProjectionMapper.class);
        Long storedProjectionVersion = mapper.findProjectionVersionForUpdate(leaseId);
        long projectionVersion = envelope.sequenceNr();
        long previousProjectionVersion = storedProjectionVersion == null ? 0 : storedProjectionVersion;
        Instant updatedAt = Instant.ofEpochMilli(envelope.timestamp());
        if (projectionVersion <= previousProjectionVersion) {
            return;
        }
        if (projectionVersion != previousProjectionVersion + 1) {
            throw new IllegalStateException("Missing lease projection events for " + leaseId
                    + ": projected " + previousProjectionVersion + ", received " + projectionVersion);
        }
        int written = switch (envelope.event()) {
            case LeaseCreated created -> mapper.insertCreated(leaseId, created.userId(), created.plan(),
                    created.autoRenew(), projectionVersion, created.createdAt(), updatedAt);
            case RenewalPlanChanged changed -> mapper.updateRenewalPlan(leaseId, changed.plan(),
                    changed.planRevision(), projectionVersion, updatedAt);
            case AutoRenewConfigured configured ->
                    mapper.updateAutoRenew(leaseId, configured.enabled(), projectionVersion, updatedAt);
            case RenewalStarted ignored -> mapper.updateRenewalStarted(leaseId, projectionVersion, updatedAt);
            case PurchaseRequested requested -> mapper.updatePurchaseRequested(leaseId,
                    requested.purchase(), projectionVersion, updatedAt);
            case PurchaseLocked locked -> mapper.updatePurchaseLocked(leaseId, locked.totalAmount(),
                    locked.terms(), projectionVersion, updatedAt);
            case SettlementRequested requested -> {
                String orderId = requested.settlement().orderId();
                Instant actualEndsAt = requested.settlement().context().actualEndsAt();
                if (actualEndsAt != null) {
                    lockPeriodOrder(mapper, leaseId, orderId);
                    mapper.updateOrderActualEnd(leaseId, orderId, actualEndsAt);
                }
                yield mapper.updateSettlementRequested(leaseId, orderId, projectionVersion, updatedAt);
            }
            case SettlementCompleted completed ->
                    mapper.updateSettlementCompleted(leaseId, completed.totalAmount(), projectionVersion, updatedAt);
            case PeriodEnded ended -> mapper.updatePeriodEnded(leaseId, ended.endsAt(), projectionVersion, updatedAt);
            case PeriodStarted started -> {
                var period = started.period();
                lockPeriodOrder(mapper, leaseId, period.orderId());
                mapper.updateOrderPeriod(leaseId, period);
                yield mapper.updatePeriodStarted(leaseId, period, projectionVersion, updatedAt);
            }
            case LeaseSuspended ignored ->
                    mapper.updateSuspended(leaseId, ErrorCode.INSTANCE_FAILED.name(), projectionVersion, updatedAt);
            case LeaseTerminationStarted started ->
                    mapper.updateTerminationStarted(leaseId, started.terminatedAt(), projectionVersion, updatedAt);
            case LeaseTerminationPrepared prepared -> mapper.updateTerminationPrepared(leaseId,
                    prepared.terminatedAt(), prepared.reason(), projectionVersion, updatedAt);
            case LeaseTerminated ignored -> mapper.updateTerminated(leaseId, projectionVersion, updatedAt);
            case InstanceCreationRequested ignored ->
                    mapper.updateProjectionVersion(leaseId, projectionVersion, updatedAt);
        };
        if (written != 1) {
            throw new IllegalStateException("Lease projection changed while applying " + leaseId
                    + " event " + projectionVersion);
        }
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
