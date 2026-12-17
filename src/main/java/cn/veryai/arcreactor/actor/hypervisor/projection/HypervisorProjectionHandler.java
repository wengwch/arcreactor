package cn.veryai.arcreactor.actor.hypervisor.projection;

import cn.veryai.arcreactor.actor.hypervisor.HypervisorActor;
import cn.veryai.arcreactor.actor.hypervisor.event.CapacityUpdated;
import cn.veryai.arcreactor.actor.hypervisor.event.HypervisorDrainStarted;
import cn.veryai.arcreactor.actor.hypervisor.event.HypervisorEnabled;
import cn.veryai.arcreactor.actor.hypervisor.event.HypervisorEvent;
import cn.veryai.arcreactor.actor.hypervisor.event.HypervisorMaintenanceEntered;
import cn.veryai.arcreactor.actor.hypervisor.event.ReservationCancelled;
import cn.veryai.arcreactor.actor.hypervisor.event.ReservationConfirmed;
import cn.veryai.arcreactor.actor.hypervisor.event.ReservationOutcomesCleaned;
import cn.veryai.arcreactor.actor.hypervisor.event.ReservationRejected;
import cn.veryai.arcreactor.actor.hypervisor.event.ResourcesReleased;
import cn.veryai.arcreactor.actor.hypervisor.event.ResourcesReserved;
import cn.veryai.arcreactor.actor.hypervisor.projection.mybatis.HypervisorProjectionMapper;
import cn.veryai.arcreactor.actor.projection.JdbcProjectionSession;
import cn.veryai.arcreactor.enums.HypervisorStatus;
import java.time.Instant;
import org.apache.pekko.persistence.query.typed.EventEnvelope;
import org.apache.pekko.projection.jdbc.javadsl.JdbcHandler;

/** Projects host resource counters and their event version in one JDBC transaction. */
public final class HypervisorProjectionHandler
        extends JdbcHandler<EventEnvelope<HypervisorEvent>, JdbcProjectionSession> {

    @Override
    public void process(JdbcProjectionSession session, EventEnvelope<HypervisorEvent> envelope) {
        HypervisorEvent event = envelope.event();
        HypervisorProjectionMapper mapper = session.mapper(HypervisorProjectionMapper.class);
        String hypervisorId = entityId(envelope.persistenceId());
        long projectionVersion = envelope.sequenceNr();
        Instant timestamp = Instant.ofEpochMilli(envelope.timestamp());
        int written;

        if (event instanceof CapacityUpdated updated) {
            written = mapper.updateCapacity(hypervisorId, updated.capacity(), updated.baselineUsage(),
                    projectionVersion, timestamp);
        } else if (event instanceof ResourcesReserved reserved) {
            written = mapper.applyResourceDelta(hypervisorId, reserved.reservation().resources(), 1, 0,
                    projectionVersion, timestamp);
        } else if (event instanceof ReservationConfirmed confirmed) {
            written = mapper.applyResourceDelta(hypervisorId, confirmed.reservation().resources(), -1, 1,
                    projectionVersion, timestamp);
        } else if (event instanceof ReservationCancelled cancelled) {
            written = mapper.applyResourceDelta(hypervisorId, cancelled.reservation().resources(), -1, 0,
                    projectionVersion, timestamp);
        } else if (event instanceof ResourcesReleased released) {
            written = mapper.applyResourceDelta(hypervisorId, released.allocation().resources(), 0, -1,
                    projectionVersion, timestamp);
        } else if (event instanceof HypervisorEnabled enabled) {
            written = mapper.updateStatus(hypervisorId, HypervisorStatus.ACTIVE, null, projectionVersion, timestamp);
            if (written > 0 && !enabled.instanceIds().isEmpty()) {
                mapper.updateInstanceMaintenanceTime(enabled.instanceIds(), null);
            }
        } else if (event instanceof HypervisorDrainStarted started) {
            written = mapper.updateStatus(hypervisorId, HypervisorStatus.DRAINING,
                    started.expectedMaintenanceTime(), projectionVersion, timestamp);
            if (written > 0 && started.expectedMaintenanceTime() != null && !started.instanceIds().isEmpty()) {
                mapper.updateInstanceMaintenanceTime(started.instanceIds(), started.expectedMaintenanceTime());
            }
        } else if (event instanceof HypervisorMaintenanceEntered) {
            written = mapper.updateStatus(hypervisorId, HypervisorStatus.MAINTENANCE, null,
                    projectionVersion, timestamp);
        } else if (event instanceof ReservationRejected || event instanceof ReservationOutcomesCleaned) {
            written = mapper.advanceProjectionVersion(hypervisorId, projectionVersion, timestamp);
        } else {
            throw new IllegalArgumentException("unsupported hypervisor event: " + event.getClass().getName());
        }
        if (written == 0) {
            Long storedProjectionVersion = mapper.findProjectionVersion(hypervisorId);
            if (storedProjectionVersion == null || storedProjectionVersion < projectionVersion) {
                // Host registration must be visible before its actor events can advance the projection offset.
                throw new IllegalStateException("hypervisor host is not available for projection: " + hypervisorId);
            }
        }
    }

    static String entityId(String persistenceId) {
        String prefix = HypervisorActor.ENTITY_TYPE + "|";
        if (persistenceId == null || !persistenceId.startsWith(prefix)
                || persistenceId.substring(prefix.length()).isBlank()) {
            throw new IllegalArgumentException("unexpected hypervisor persistence id: " + persistenceId);
        }
        return persistenceId.substring(prefix.length());
    }
}
