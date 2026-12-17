package cn.veryai.arcreactor.actor.user.projection;

import cn.veryai.arcreactor.actor.projection.JdbcProjectionSession;
import cn.veryai.arcreactor.actor.user.UserActor;
import cn.veryai.arcreactor.actor.user.event.NetworkStateChanged;
import cn.veryai.arcreactor.actor.user.event.ProjectStateChanged;
import cn.veryai.arcreactor.actor.user.event.ShareStateChanged;
import cn.veryai.arcreactor.actor.user.event.UserEvent;
import cn.veryai.arcreactor.actor.user.event.UserNetworkDeleted;
import cn.veryai.arcreactor.actor.user.event.UserProjectDeleted;
import cn.veryai.arcreactor.actor.user.event.UserShareDeleted;
import cn.veryai.arcreactor.actor.user.model.ShareKind;
import cn.veryai.arcreactor.actor.user.model.UserNetworkState;
import cn.veryai.arcreactor.actor.user.model.UserProjectState;
import cn.veryai.arcreactor.actor.user.model.UserShareNaming;
import cn.veryai.arcreactor.actor.user.model.UserShareState;
import cn.veryai.arcreactor.actor.user.projection.mybatis.UserProjectionMapper;
import java.time.Instant;
import org.apache.pekko.persistence.query.typed.EventEnvelope;
import org.apache.pekko.projection.jdbc.javadsl.JdbcHandler;

/** Projects user resources with journal sequence number guards. */
public final class UserProjectionHandler
    extends JdbcHandler<EventEnvelope<UserEvent>, JdbcProjectionSession> {

  @Override
  public void process(JdbcProjectionSession session, EventEnvelope<UserEvent> envelope) {
    UserEvent event = envelope.event();
    UserProjectionMapper mapper = session.mapper(UserProjectionMapper.class);
    String userId = entityId(envelope.persistenceId());
    long projectionVersion = envelope.sequenceNr();
    Instant timestamp = Instant.ofEpochMilli(envelope.timestamp());

    if (event instanceof ProjectStateChanged(UserProjectState project)) {
      mapper.upsertProject(userId, project, projectionVersion, timestamp);
    } else if (event instanceof ShareStateChanged(UserShareState share)) {
      upsertShare(mapper, userId, share, projectionVersion, timestamp);
    } else if (event instanceof NetworkStateChanged(UserNetworkState network)) {
      upsertNetwork(mapper, userId, network, projectionVersion, timestamp);
    } else if (event instanceof UserNetworkDeleted deleted) {
      mapper.deleteRouter(userId, deleted.regionId(), projectionVersion);
      mapper.deleteNetwork(userId, deleted.regionId(), projectionVersion);
    } else if (event instanceof UserShareDeleted deleted) {
      mapper.deleteShare(userId, deleted.shareId(), projectionVersion);
    } else if (event instanceof UserProjectDeleted deleted) {
      mapper.deleteProject(userId, deleted.clusterId(), projectionVersion);
    }
  }

  private static void upsertShare(UserProjectionMapper mapper, String userId, UserShareState share,
      long projectionVersion, Instant timestamp) {
    ShareKind kind = share.spec().kind();
    String shareId = share.shareId();
    mapper.upsertShare(userId, share,
        UserShareNaming.name(userId, kind, shareId),
        UserShareNaming.description(userId, kind, shareId),
        UserShareNaming.accessTo(userId, share.regionId()),
        projectionVersion, timestamp);
  }

  private static void upsertNetwork(UserProjectionMapper mapper, String userId, UserNetworkState network,
      long projectionVersion, Instant timestamp) {
    // Network and router rows commit together; the projection offset is saved separately afterward.
    mapper.upsertNetwork(userId, network, projectionVersion, timestamp);
    mapper.upsertRouter(userId, network, projectionVersion, timestamp);
  }

  static String entityId(String persistenceId) {
    String prefix = UserActor.ENTITY_TYPE + "|";
    if (persistenceId == null || !persistenceId.startsWith(prefix)
        || persistenceId.substring(prefix.length()).isBlank()) {
      throw new IllegalArgumentException("unexpected user persistence id: " + persistenceId);
    }
    return persistenceId.substring(prefix.length());
  }
}
