package cn.veryai.arcreactor.actor.user.projection;

import cn.veryai.arcreactor.actor.projection.AsyncJdbcProjectionHandler;
import cn.veryai.arcreactor.actor.user.UserActor;
import cn.veryai.arcreactor.actor.user.event.UserEvent;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.pekko.actor.typed.ActorSystem;
import org.apache.pekko.actor.typed.DispatcherSelector;
import org.apache.pekko.cluster.sharding.typed.javadsl.ShardedDaemonProcess;
import org.apache.pekko.japi.Pair;
import org.apache.pekko.persistence.query.Offset;
import org.apache.pekko.persistence.query.typed.EventEnvelope;
import org.apache.pekko.projection.Projection;
import org.apache.pekko.projection.ProjectionBehavior;
import org.apache.pekko.projection.ProjectionId;
import org.apache.pekko.projection.eventsourced.javadsl.EventSourcedProvider;
import org.apache.pekko.projection.javadsl.SourceProvider;
import org.apache.pekko.projection.r2dbc.javadsl.R2dbcProjection;

public final class UserProjection {
  public static final String PROJECTION_NAME = "user-resources-r2dbc-v1";
  private static final String READ_JOURNAL = "projection-query";

  private UserProjection() {}

  public static Projection<EventEnvelope<UserEvent>> create(ActorSystem<?> system,
      DataSource dataSource, SqlSessionFactory sqlSessionFactory, int minSlice, int maxSlice) {
    SourceProvider<Offset, EventEnvelope<UserEvent>> source = EventSourcedProvider.eventsBySlices(
        system, READ_JOURNAL, UserActor.ENTITY_TYPE, minSlice, maxSlice);
    var executor = system.dispatchers().lookup(DispatcherSelector.fromConfig("virtual-thread-dispatcher"));
    return R2dbcProjection.atLeastOnceAsync(
        ProjectionId.of(PROJECTION_NAME, minSlice + "-" + maxSlice),
        Optional.empty(),
        source,
        () -> new AsyncJdbcProjectionHandler<>(dataSource, sqlSessionFactory,
            new UserProjectionHandler(), executor),
        system);
  }

  public static void init(ActorSystem<?> system, DataSource dataSource,
      SqlSessionFactory sqlSessionFactory, int numberOfSliceRanges) {
    List<Pair<Integer, Integer>> ranges = EventSourcedProvider.sliceRanges(
        system, READ_JOURNAL, numberOfSliceRanges);
    ShardedDaemonProcess.get(system).init(
        ProjectionBehavior.Command.class,
        PROJECTION_NAME + "-projection",
        ranges.size(),
        index -> {
          Pair<Integer, Integer> range = ranges.get(index);
          return ProjectionBehavior.create(UserProjection.create(
              system, dataSource, sqlSessionFactory, range.first(), range.second()));
        });
  }
}
