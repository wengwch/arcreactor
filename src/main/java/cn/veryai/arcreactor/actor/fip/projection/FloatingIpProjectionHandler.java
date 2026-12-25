package cn.veryai.arcreactor.actor.fip.projection;

import cn.veryai.arcreactor.actor.fip.FloatingIpActor;
import cn.veryai.arcreactor.actor.fip.event.FloatingIpDestroyed;
import cn.veryai.arcreactor.actor.fip.event.FloatingIpDestructionFailed;
import cn.veryai.arcreactor.actor.fip.event.FloatingIpDestructionStarted;
import cn.veryai.arcreactor.actor.fip.event.FloatingIpDisabled;
import cn.veryai.arcreactor.actor.fip.event.FloatingIpEnabled;
import cn.veryai.arcreactor.actor.fip.event.FloatingIpEvent;
import cn.veryai.arcreactor.actor.fip.event.ForwardingBecameReady;
import cn.veryai.arcreactor.actor.fip.event.ForwardingCreationFailed;
import cn.veryai.arcreactor.actor.fip.event.ForwardingCreationRequested;
import cn.veryai.arcreactor.actor.fip.event.ForwardingDeleted;
import cn.veryai.arcreactor.actor.fip.event.ForwardingDeletionFailed;
import cn.veryai.arcreactor.actor.fip.event.ForwardingDeletionStarted;
import cn.veryai.arcreactor.actor.fip.event.ForwardingPortAllocated;
import cn.veryai.arcreactor.actor.fip.model.FloatingIpIdentity;
import cn.veryai.arcreactor.actor.fip.model.FloatingIpState.Status;
import cn.veryai.arcreactor.actor.fip.projection.mybatis.FloatingIpProjectionMapper;
import cn.veryai.arcreactor.actor.projection.JdbcProjectionSession;
import java.time.Instant;
import org.apache.pekko.persistence.query.typed.EventEnvelope;
import org.apache.pekko.projection.jdbc.javadsl.JdbcHandler;

/** Projects floating IP lifecycle changes and individual forwarding records. */
public final class FloatingIpProjectionHandler
    extends JdbcHandler<EventEnvelope<FloatingIpEvent>, JdbcProjectionSession> {

  @Override
  public void process(JdbcProjectionSession session, EventEnvelope<FloatingIpEvent> envelope) {
    FloatingIpEvent event = envelope.event();
    FloatingIpIdentity identity = event.identity();
    if (!(FloatingIpActor.ENTITY_TYPE + "|" + identity.entityId()).equals(envelope.persistenceId())) {
      throw new IllegalArgumentException("floating IP identity does not match persistence id: "
          + envelope.persistenceId());
    }
    FloatingIpProjectionMapper mapper = session.mapper(FloatingIpProjectionMapper.class);
    long projectionVersion = envelope.sequenceNr();
    switch (event) {
      case FloatingIpEnabled ignored -> mapper.updateStatus(identity, Status.ENABLED, projectionVersion);
      case FloatingIpDisabled ignored -> mapper.updateStatus(identity, Status.DISABLED, projectionVersion);
      case FloatingIpDestructionStarted ignored -> mapper.updateStatus(identity, Status.DESTROYING, projectionVersion);
      case FloatingIpDestructionFailed ignored -> mapper.updateStatus(identity, Status.DISABLED, projectionVersion);
      case FloatingIpDestroyed ignored -> mapper.updateStatus(identity, Status.DESTROYED, projectionVersion);
      default -> projectForwarding(mapper, event, projectionVersion, Instant.ofEpochMilli(envelope.timestamp()));
    }
  }

  private static void projectForwarding(FloatingIpProjectionMapper mapper, FloatingIpEvent event,
      long projectionVersion, Instant timestamp) {
    String claimId;
    int written;
    if (event instanceof ForwardingCreationRequested created) {
      claimId = created.claimId();
      written = mapper.upsertForwardingCreated(created, projectionVersion, timestamp);
    } else if (event instanceof ForwardingPortAllocated allocated) {
      claimId = allocated.claimId();
      written = mapper.updateForwardingAllocated(allocated, projectionVersion, timestamp);
    } else if (event instanceof ForwardingBecameReady ready) {
      claimId = ready.claimId();
      written = mapper.updateForwardingReady(ready, projectionVersion, timestamp);
    } else if (event instanceof ForwardingCreationFailed failed) {
      claimId = failed.claimId();
      written = mapper.updateForwardingCreationFailed(failed, projectionVersion, timestamp);
    } else if (event instanceof ForwardingDeletionStarted started) {
      claimId = started.claimId();
      written = mapper.updateForwardingDeletionStarted(started, projectionVersion, timestamp);
    } else if (event instanceof ForwardingDeletionFailed failed) {
      claimId = failed.claimId();
      written = mapper.updateForwardingDeletionFailed(failed, projectionVersion, timestamp);
    } else if (event instanceof ForwardingDeleted deleted) {
      claimId = deleted.claimId();
      written = mapper.upsertForwardingDeleted(deleted, projectionVersion, timestamp, deleted.deletedAt());
    } else {
      // Actor outcome retention does not remove forwarding history from the read model.
      return;
    }
    if (written == 0) {
      Long storedProjectionVersion = mapper.findForwardingProjectionVersion(event.identity(), claimId);
      if (storedProjectionVersion == null || storedProjectionVersion < projectionVersion) {
        throw new IllegalStateException("port forwarding creation record is missing; replay the projection from creation: "
            + event.identity().entityId() + "/" + claimId);
      }
    }
  }
}
