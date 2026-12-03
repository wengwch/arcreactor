package cn.veryai.arcreactor.actor.user.projection;

import cn.veryai.arcreactor.actor.projection.JdbcProjectionSession;
import cn.veryai.arcreactor.actor.user.UserActor;
import cn.veryai.arcreactor.actor.user.event.NetworkStateChanged;
import cn.veryai.arcreactor.actor.user.event.ProjectStateChanged;
import cn.veryai.arcreactor.actor.user.event.ShareStateChanged;
import cn.veryai.arcreactor.actor.user.event.UserCleanupStateChanged;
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

/** Projects user resources and cleanup progress with journal sequence number guards. */
public final class UserProjectionHandler
    extends JdbcHandler<EventEnvelope<UserEvent>, JdbcProjectionSession> {

  @Override
  public void process(JdbcProjectionSession session, EventEnvelope<UserEvent> envelope) {
    UserEvent event = envelope.event();
    UserProjectionMapper mapper = session.mapper(UserProjectionMapper.class);
    String userId = entityId(envelope.persistenceId());
    long version = envelope.sequenceNr();
    Instant timestamp = Instant.ofEpochMilli(envelope.timestamp());

    if (event instanceof UserCleanupStateChanged changed) {
      mapper.upsertCleanup(userId, changed.cleanup(), version);
    } else if (event instanceof ProjectStateChanged(UserProjectState project)) {
      mapper.upsertProject(userId, project, version, timestamp);
    } else if (event instanceof ShareStateChanged(UserShareState share)) {
      upsertShare(mapper, userId, share, version, timestamp);
    } else if (event instanceof NetworkStateChanged(UserNetworkState network)) {
      upsertNetwork(mapper, userId, network, version, timestamp);
    } else if (event instanceof UserNetworkDeleted deleted) {
      mapper.deleteRouter(userId, deleted.regionId(), version);
      mapper.deleteNetwork(userId, deleted.regionId(), version);
    } else if (event instanceof UserShareDeleted deleted) {
      mapper.deleteShare(userId, deleted.shareId(), version);
    } else if (event instanceof UserProjectDeleted deleted) {
      mapper.deleteProject(userId, deleted.clusterId(), version);
    }
  }

  private static void upsertShare(UserProjectionMapper mapper, String userId, UserShareState share,
      long version, Instant timestamp) {
    ShareKind kind = share.spec().kind();
    String shareId = share.shareId();
    mapper.upsertShare(userId, share,
        UserShareNaming.name(userId, kind, shareId),
        UserShareNaming.description(userId, kind, shareId),
        UserShareNaming.accessTo(userId, share.regionId()),
        version, timestamp);
  }

  private static void upsertNetwork(UserProjectionMapper mapper, String userId, UserNetworkState network,
      long version, Instant timestamp) {
    // Both rows and the offset commit together, even when the terminal event arrives first.
    mapper.upsertNetwork(userId, network, version, timestamp);
    mapper.upsertRouter(userId, network, version, timestamp);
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
