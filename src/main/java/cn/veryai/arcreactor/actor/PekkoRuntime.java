package cn.veryai.arcreactor.actor;

import cn.veryai.arcreactor.actor.fip.FloatingIpActor;
import cn.veryai.arcreactor.actor.fip.FloatingIpForwardings;
import cn.veryai.arcreactor.actor.fip.FloatingIpSettings;
import cn.veryai.arcreactor.actor.fip.command.FloatingIpCommand;
import cn.veryai.arcreactor.actor.fip.projection.FloatingIpProjection;
import cn.veryai.arcreactor.actor.hypervisor.HypervisorActor;
import cn.veryai.arcreactor.actor.hypervisor.HypervisorPlacement;
import cn.veryai.arcreactor.actor.hypervisor.HypervisorSettings;
import cn.veryai.arcreactor.actor.hypervisor.command.HypervisorCommand;
import cn.veryai.arcreactor.actor.hypervisor.projection.HypervisorProjection;
import cn.veryai.arcreactor.actor.instance.CloudInitRenderer;
import cn.veryai.arcreactor.actor.instance.InstanceWorkflowActor;
import cn.veryai.arcreactor.actor.instance.InstanceWorkflowSettings;
import cn.veryai.arcreactor.actor.instance.command.WorkflowCommand;
import cn.veryai.arcreactor.actor.instance.projection.InstanceProjection;
import cn.veryai.arcreactor.actor.user.UserActor;
import cn.veryai.arcreactor.actor.user.UserShareSettings;
import cn.veryai.arcreactor.actor.user.command.UserCommand;
import cn.veryai.arcreactor.actor.user.projection.UserProjection;
import cn.veryai.arcreactor.openstack.OpenStackClient;
import cn.veryai.arcreactor.actor.instance.InstanceDependencyPreparer;
import cn.veryai.arcreactor.actor.lease.LeaseActor;
import cn.veryai.arcreactor.actor.lease.LeaseSettings;
import cn.veryai.arcreactor.actor.lease.command.LeaseCommand;
import cn.veryai.arcreactor.actor.lease.projection.LeaseProjection;
import cn.veryai.arcreactor.actor.order.OrderActor;
import cn.veryai.arcreactor.actor.order.OrderSettings;
import cn.veryai.arcreactor.actor.order.command.OrderCommand;
import cn.veryai.arcreactor.actor.order.projection.OrderProjection;
import cn.veryai.arcreactor.service.FundWalletService;
import cn.veryai.arcreactor.service.RentalPriceService;
import cn.veryai.arcreactor.service.TrialVoucherService;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import lombok.Getter;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.pekko.actor.typed.ActorSystem;
import org.apache.pekko.actor.typed.DispatcherSelector;
import org.apache.pekko.cluster.sharding.typed.ClusterShardingSettings;
import org.apache.pekko.cluster.sharding.typed.javadsl.ClusterSharding;
import org.apache.pekko.cluster.sharding.typed.javadsl.Entity;
import org.apache.pekko.cluster.sharding.typed.javadsl.EntityRef;
import org.springframework.stereotype.Component;

@Component
public final class PekkoRuntime {
  @Getter private final ActorSystem<Void> actorSystem;
  @Getter private final Config config;
  private final ClusterSharding sharding;
  private final DataSource dataSource;
  private final SqlSessionFactory sqlSessionFactory;

  public PekkoRuntime(
      ActorSystem<Void> actorSystem,
      DataSource dataSource,
      SqlSessionFactory sqlSessionFactory) {
    this.actorSystem = actorSystem;
    this.dataSource = dataSource;
    this.sqlSessionFactory = sqlSessionFactory;
    this.config = new Config(actorSystem.settings().config());
    try {
      this.sharding = ClusterSharding.get(actorSystem);
    } catch (RuntimeException error) {
      closeAfterInitializationFailure(error);
      throw error;
    }
  }

  /** Registers entities after all Spring collaborators are available. */
  void initialize(
      OpenStackClient openStackClient,
      CloudInitRenderer cloudInitRenderer,
      FloatingIpForwardings floatingIpForwardings,
      InstanceDependencyPreparer dependencyPreparer,
      HypervisorPlacement hypervisorPlacement,
      FundWalletService fundWalletService,
      RentalPriceService rentalPriceService,
      TrialVoucherService trialVoucherService) {
    try {
      HypervisorSettings hypervisorSettings = new HypervisorSettings(
          config.getReservationOutcomeRetention(), config.getReservationOutcomeCleanupInterval());
      InstanceWorkflowSettings instanceSettings =
          new InstanceWorkflowSettings(
              Duration.ofMillis(config.getInstancePollInitialDelay().toMillis()),
              Duration.ofMillis(config.getInstancePollMaxDelay().toMillis()),
              config.getInstanceReservationMaxRetries(), config.getInstanceConfirmMaxRetries(),
              config.getInstanceProvisioningMaxPollAttempts(), config.getInstanceDeletionMaxPollAttempts());
      UserShareSettings userSettings =
          new UserShareSettings(config.getUserSharePollInterval());
      FloatingIpSettings floatingIpSettings = new FloatingIpSettings(
          config.getFloatingIpOutcomeRetention(), config.getFloatingIpOutcomeCleanupInterval());
      sharding.init(
          Entity.of(
              HypervisorActor.TYPE_KEY,
              context -> HypervisorActor.create(context.getEntityId(), hypervisorSettings)));
      sharding.init(
          Entity.of(
              UserActor.TYPE_KEY,
              context -> UserActor.create(context.getEntityId(), openStackClient, userSettings)));
      sharding.init(
          Entity.of(
              FloatingIpActor.TYPE_KEY,
              context -> FloatingIpActor.create(context.getEntityId(), openStackClient, floatingIpSettings)));
      var shardingSettings = ClusterShardingSettings.create(actorSystem);
      var instancePassivation = shardingSettings.passivationStrategySettings()
          .withIdleEntityPassivation(config.getInstanceActorIdleTimeout());
      sharding.init(
          Entity.of(
              InstanceWorkflowActor.TYPE_KEY,
              context ->
                  InstanceWorkflowActor.create(
                      context.getEntityId(), hypervisorPlacement, openStackClient, cloudInitRenderer,
                      floatingIpForwardings, dependencyPreparer, instanceSettings))
              .withSettings(shardingSettings.withPassivationStrategy(instancePassivation)));
      LeaseSettings leaseSettings = new LeaseSettings(config.getRentalRetryInterval());
      sharding.init(Entity.of(LeaseActor.TYPE_KEY,
          context -> LeaseActor.create(context.getEntityId(), this, leaseSettings, rentalPriceService)));
      OrderSettings orderSettings = new OrderSettings(config.getRentalRetryInterval());
      sharding.init(Entity.of(OrderActor.TYPE_KEY,
          context -> OrderActor.create(context.getEntityId(), fundWalletService,
              trialVoucherService, getBlockingExecutor(), orderSettings)));
      if (config.isProjectionEnabled()) {
        int sliceRanges = config.getProjectionSliceRanges();
        HypervisorProjection.init(actorSystem, dataSource, sqlSessionFactory, sliceRanges);
        InstanceProjection.init(actorSystem, dataSource, sqlSessionFactory, sliceRanges);
        UserProjection.init(actorSystem, dataSource, sqlSessionFactory, sliceRanges);
        FloatingIpProjection.init(actorSystem, dataSource, sqlSessionFactory, sliceRanges);
        LeaseProjection.init(actorSystem, dataSource, sqlSessionFactory, sliceRanges);
        OrderProjection.init(actorSystem, dataSource, sqlSessionFactory, sliceRanges);
      }
    } catch (RuntimeException error) {
      closeAfterInitializationFailure(error);
      throw error;
    }
  }

  /** Shared dispatcher for blocking work; its lifecycle belongs to the ActorSystem. */
  public Executor getBlockingExecutor() {
    return actorSystem.dispatchers().lookup(DispatcherSelector.fromConfig("virtual-thread-dispatcher"));
  }

  public EntityRef<HypervisorCommand> hypervisorActor(String id) {
    return sharding.entityRefFor(HypervisorActor.TYPE_KEY, id);
  }

  public EntityRef<WorkflowCommand> instanceActor(String id) {
    return sharding.entityRefFor(InstanceWorkflowActor.TYPE_KEY, id);
  }

  public EntityRef<LeaseCommand> leaseActor(String id) {
    return sharding.entityRefFor(LeaseActor.TYPE_KEY, id);
  }

  public EntityRef<OrderCommand> orderActor(String id) {
    return sharding.entityRefFor(OrderActor.TYPE_KEY, id);
  }

  public EntityRef<UserCommand> userActor(String userId) {
    if (userId == null || userId.isBlank()) {
      throw new IllegalArgumentException("userId is required");
    }
    return sharding.entityRefFor(UserActor.TYPE_KEY, userId);
  }

  public EntityRef<FloatingIpCommand> floatingIpActor(String floatingIpId) {
    if (floatingIpId == null || floatingIpId.isBlank()) {
      throw new IllegalArgumentException("floatingIpId is required");
    }
    return sharding.entityRefFor(FloatingIpActor.TYPE_KEY, floatingIpId);
  }

  @PreDestroy
  public void close() throws Exception {
    // Injected dependencies outlive this bean; stop projections before Spring closes the pool.
    actorSystem.terminate();
    actorSystem.getWhenTerminated().toCompletableFuture().get(45, TimeUnit.SECONDS);
  }

  private void closeAfterInitializationFailure(RuntimeException error) {
    try {
      close();
    } catch (Exception shutdownError) {
      error.addSuppressed(shutdownError);
    }
  }

  /** Named access to the ActorSystem configuration without caching individual values. */
  public static final class Config {
    private final com.typesafe.config.Config source;

    private Config(com.typesafe.config.Config source) {
      this.source = source;
    }

    public Duration getAskTimeout() {
      return source.getDuration("cloud.ask-timeout");
    }

    public Duration getRentalRetryInterval() {
      return source.getDuration("cloud.rental.retry-interval");
    }

    public int getSchedulerCandidateQueryLimit() {
      return source.getInt("cloud.scheduler.candidate-query-limit");
    }

    public int getSchedulerMaxClaimAttempts() {
      return source.getInt("cloud.scheduler.max-claim-attempts");
    }

    public Duration getReservationOutcomeRetention() {
      return source.getDuration("cloud.reservation.outcome-retention");
    }

    public Duration getReservationOutcomeCleanupInterval() {
      return source.getDuration("cloud.reservation.outcome-cleanup-interval");
    }

    public Duration getInstanceActorIdleTimeout() {
      Duration timeout = source.getDuration("cloud.instance.actor-idle-timeout");
      if (timeout.isZero() || timeout.isNegative()) {
        throw new IllegalArgumentException("cloud.instance.actor-idle-timeout must be positive");
      }
      return timeout;
    }

    public Duration getInstancePollInitialDelay() {
      return source.getDuration("cloud.instance.poll.initial-delay");
    }

    public Duration getInstancePollMaxDelay() {
      return source.getDuration("cloud.instance.poll.max-delay");
    }

    public int getInstanceReservationMaxRetries() {
      return source.getInt("cloud.instance.reservation.max-retries");
    }

    public int getInstanceConfirmMaxRetries() {
      return source.getInt("cloud.instance.confirm.max-retries");
    }

    public int getInstanceProvisioningMaxPollAttempts() {
      return source.getInt("cloud.instance.provisioning.max-poll-attempts");
    }

    public int getInstanceDeletionMaxPollAttempts() {
      return source.getInt("cloud.instance.deletion.max-poll-attempts");
    }

    public Duration getUserSharePollInterval() {
      return source.getDuration("cloud.user.share.poll-interval");
    }

    public Duration getFloatingIpOutcomeRetention() {
      return source.getDuration("cloud.fip.outcome-retention");
    }

    public Duration getFloatingIpOutcomeCleanupInterval() {
      return source.getDuration("cloud.fip.outcome-cleanup-interval");
    }

    public boolean isProjectionEnabled() {
      return source.getBoolean("cloud.projection.enabled");
    }

    public int getProjectionSliceRanges() {
      return source.getInt("cloud.projection.slice-ranges");
    }
  }
}
