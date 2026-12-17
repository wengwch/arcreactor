package cn.veryai.arcreactor.actor.lease;

import cn.veryai.arcreactor.actor.PekkoRuntime;
import cn.veryai.arcreactor.actor.instance.command.CreateInstance;
import cn.veryai.arcreactor.actor.instance.command.DeleteInstance;
import cn.veryai.arcreactor.actor.instance.command.GetInstanceState;
import cn.veryai.arcreactor.actor.instance.command.WorkflowCommand;
import cn.veryai.arcreactor.actor.instance.model.InstancePhase;
import cn.veryai.arcreactor.actor.instance.model.InstanceWorkflowState;
import cn.veryai.arcreactor.actor.instance.reply.InstanceReply;
import cn.veryai.arcreactor.actor.lease.command.ChangeRenewalPlan;
import cn.veryai.arcreactor.actor.lease.command.ConfigureAutoRenew;
import cn.veryai.arcreactor.actor.lease.command.CreateLease;
import cn.veryai.arcreactor.actor.lease.command.GetLeaseState;
import cn.veryai.arcreactor.actor.lease.command.InstanceOperationCompleted;
import cn.veryai.arcreactor.actor.lease.command.InstanceQueryCompleted;
import cn.veryai.arcreactor.actor.lease.command.LeaseCommand;
import cn.veryai.arcreactor.actor.lease.command.OrderOperationCompleted;
import cn.veryai.arcreactor.actor.lease.command.PollLeaseProgress;
import cn.veryai.arcreactor.actor.lease.command.ReconcileLease;
import cn.veryai.arcreactor.actor.lease.command.RenewLease;
import cn.veryai.arcreactor.actor.lease.command.ResumeInstanceChecked;
import cn.veryai.arcreactor.actor.lease.command.ResumeLease;
import cn.veryai.arcreactor.actor.lease.command.TerminateLease;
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
import cn.veryai.arcreactor.actor.lease.model.LeasePeriod;
import cn.veryai.arcreactor.actor.lease.model.LeasePurchase;
import cn.veryai.arcreactor.actor.lease.model.LeaseSettlement;
import cn.veryai.arcreactor.actor.lease.model.LeaseState;
import cn.veryai.arcreactor.actor.lease.model.LeaseState.Phase;
import cn.veryai.arcreactor.actor.lease.reply.LeaseReply;
import cn.veryai.arcreactor.actor.order.command.CreateOrder;
import cn.veryai.arcreactor.actor.order.command.GetOrderState;
import cn.veryai.arcreactor.actor.order.command.OrderCommand;
import cn.veryai.arcreactor.actor.order.command.SettleOrder;
import cn.veryai.arcreactor.actor.order.model.CouponPreference;
import cn.veryai.arcreactor.actor.order.model.OrderState;
import cn.veryai.arcreactor.actor.order.model.PricingContext;
import cn.veryai.arcreactor.actor.order.model.PurchaseScene;
import cn.veryai.arcreactor.actor.order.model.SettlementContext;
import cn.veryai.arcreactor.i18n.ErrorCode;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.AskPattern;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.TimerScheduler;
import org.apache.pekko.cluster.sharding.typed.javadsl.EntityTypeKey;
import org.apache.pekko.persistence.typed.PersistenceId;
import org.apache.pekko.persistence.typed.RecoveryCompleted;
import org.apache.pekko.persistence.typed.javadsl.CommandHandler;
import org.apache.pekko.persistence.typed.javadsl.Effect;
import org.apache.pekko.persistence.typed.javadsl.EffectBuilder;
import org.apache.pekko.persistence.typed.javadsl.EventHandler;
import org.apache.pekko.persistence.typed.javadsl.EventSourcedBehavior;
import org.apache.pekko.persistence.typed.javadsl.RetentionCriteria;
import org.apache.pekko.persistence.typed.javadsl.SignalHandler;

/** Settles each period before freezing the next one; instance operations use the existing workflow. */
public final class LeaseActor extends EventSourcedBehavior<LeaseCommand, LeaseEvent, LeaseState> {
  public static final String ENTITY_TYPE = "lease";
  public static final EntityTypeKey<LeaseCommand> TYPE_KEY = EntityTypeKey.create(LeaseCommand.class, ENTITY_TYPE);

  private final String leaseId;
  private final ActorContext<LeaseCommand> context;
  private final TimerScheduler<LeaseCommand> timers;
  private final PekkoRuntime runtime;
  private final LeaseSettings settings;
  // Each round makes sequential requests. A fresh ID also excludes callbacks from before recovery or termination.
  private String pollId;

  public static Behavior<LeaseCommand> create(String leaseId, PekkoRuntime runtime, LeaseSettings settings) {
    return Behaviors.setup(context -> Behaviors.withTimers(
        timers -> new LeaseActor(leaseId, context, timers, runtime, settings)));
  }

  private LeaseActor(String leaseId, ActorContext<LeaseCommand> context,
      TimerScheduler<LeaseCommand> timers, PekkoRuntime runtime, LeaseSettings settings) {
    super(PersistenceId.of(ENTITY_TYPE, leaseId));
    this.leaseId = leaseId;
    this.context = context;
    this.timers = timers;
    this.runtime = runtime;
    this.settings = settings;
  }

  @Override
  public LeaseState emptyState() {
    return LeaseState.empty(leaseId);
  }

  @Override
  public CommandHandler<LeaseCommand, LeaseEvent, LeaseState> commandHandler() {
    return newCommandHandlerBuilder().forAnyState()
        .onCommand(CreateLease.class, this::onCreate)
        .onCommand(GetLeaseState.class, this::onGetState)
        .onCommand(ChangeRenewalPlan.class, this::onChangePlan)
        .onCommand(ConfigureAutoRenew.class, this::onConfigureAutoRenew)
        .onCommand(RenewLease.class, this::onRenew)
        .onCommand(ResumeLease.class, this::onResume)
        .onCommand(ResumeInstanceChecked.class, this::onResumeInstanceChecked)
        .onCommand(TerminateLease.class, this::onTerminate)
        .onCommand(PollLeaseProgress.class, this::onPollProgress)
        .onCommand(ReconcileLease.class, this::onReconcile)
        .onCommand(OrderOperationCompleted.class, this::onOrderCompleted)
        .onCommand(InstanceQueryCompleted.class, this::onInstanceQueryCompleted)
        .onCommand(InstanceOperationCompleted.class, this::onInstanceOperationCompleted)
        .build();
  }

  private Effect<LeaseEvent, LeaseState> onCreate(LeaseState state, CreateLease command) {
    String userId = command.spec().userId();
    if (state.phase() != Phase.NEW) {
      boolean sameRequest = Objects.equals(state.userId(), userId)
          && Objects.equals(state.requestId(), command.requestId());
      return reply(state, command.replyTo(), sameRequest ? null : ErrorCode.REQUEST_CONFLICT.name());
    }
    Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    LeaseCreated created = new LeaseCreated(userId, command.requestId(), command.spec(), command.plan(),
        command.autoRenew(), createdAt);
    var request = PricingContext.from(command.spec(), command.plan(), PurchaseScene.INITIAL,
        createdAt, null, command.couponPreference());
    return Effect().persist(List.of(created, purchaseRequested(request, 1, 1)))
        .thenRun(updated -> {
          command.replyTo().tell(LeaseReply.accepted(updated));
          pollLeaseProgress(updated);
        });
  }

  private Effect<LeaseEvent, LeaseState> onGetState(LeaseState state, GetLeaseState command) {
    return Effect().reply(command.replyTo(), state);
  }

  private Effect<LeaseEvent, LeaseState> onChangePlan(LeaseState state, ChangeRenewalPlan command) {
    if (state.phase() == Phase.NEW || state.terminating()) {
      return reply(state, command.replyTo(), ErrorCode.LEASE_NOT_RENEWABLE.name());
    }
    if (command.plan().equals(state.renewalPlan())) {
      return reply(state, command.replyTo(), null);
    }
    return Effect().persist(new RenewalPlanChanged(command.plan(), state.planRevision() + 1))
        .thenRun(updated -> command.replyTo().tell(LeaseReply.accepted(updated)));
  }

  private Effect<LeaseEvent, LeaseState> onConfigureAutoRenew(LeaseState state, ConfigureAutoRenew command) {
    if (state.phase() == Phase.NEW || state.terminating()) {
      return reply(state, command.replyTo(), ErrorCode.LEASE_NOT_RENEWABLE.name());
    }
    if (state.autoRenew() == command.enabled()) {
      return reply(state, command.replyTo(), null);
    }
    return Effect().persist(new AutoRenewConfigured(command.enabled()))
        .thenRun(updated -> command.replyTo().tell(LeaseReply.accepted(updated)));
  }

  private Effect<LeaseEvent, LeaseState> onRenew(LeaseState state, RenewLease command) {
    if (state.terminating() || state.phase() == Phase.NEW) {
      return reply(state, command.replyTo(), ErrorCode.LEASE_NOT_RENEWABLE.name());
    }
    if (state.phase() == Phase.SUSPENDED) {
      return reply(state, command.replyTo(), ErrorCode.LEASE_SUSPENDED.name());
    }
    if (state.hasPendingRenewal()) {
      return reply(state, command.replyTo(), null);
    }
    if (state.currentPeriod() != null && Instant.now().isBefore(state.currentPeriod().endsAt())) {
      return reply(state, command.replyTo(), ErrorCode.CURRENT_PERIOD_NOT_ENDED.name());
    }
    return Effect().persist(new RenewalStarted(PurchaseScene.MANUAL_RENEWAL))
        .thenRun(updated -> {
          command.replyTo().tell(LeaseReply.accepted(updated));
          pollLeaseProgress(updated);
        });
  }

  private Effect<LeaseEvent, LeaseState> onResume(LeaseState state, ResumeLease command) {
    if (state.phase() != Phase.SUSPENDED) {
      return reply(state, command.replyTo(), ErrorCode.LEASE_NOT_SUSPENDED.name());
    }
    if (state.pendingSettlement() != null) {
      return reply(state, command.replyTo(), ErrorCode.ORDER_PENDING.name());
    }
    if (pollId != null) {
      return reply(state, command.replyTo(), ErrorCode.LEASE_BUSY.name());
    }
    return Effect().none().thenRun(updated -> {
      timers.cancel(PollLeaseProgress.class);
      pollId = UUID.randomUUID().toString();
      String currentPollId = pollId;
      CompletionStage<InstanceWorkflowState> call = AskPattern.ask(runtime.instanceActor(leaseId), GetInstanceState::new,
          runtime.getConfig().getAskTimeout(), context.getSystem().scheduler());
      context.pipeToSelf(call, (instance, error) ->
          new ResumeInstanceChecked(currentPollId, instance, describe(error), command.replyTo()));
    });
  }

  private Effect<LeaseEvent, LeaseState> onResumeInstanceChecked(LeaseState state, ResumeInstanceChecked command) {
    if (pollId == null || !pollId.equals(command.pollId())) {
      return reply(state, command.replyTo(), ErrorCode.RESUME_SUPERSEDED.name());
    }
    pollId = null;
    if (state.phase() != Phase.SUSPENDED) {
      return reply(state, command.replyTo(), ErrorCode.LEASE_NOT_SUSPENDED.name());
    }
    if (command.error() != null) {
      return reply(state, command.replyTo(), command.error());
    }
    if (command.instance().phase() != InstancePhase.ACTIVE) {
      return reply(state, command.replyTo(), ErrorCode.INSTANCE_NOT_ACTIVE.name());
    }
    return Effect().persist(nextPurchase(state, PurchaseScene.RESUME, null))
        .thenRun(updated -> {
          command.replyTo().tell(LeaseReply.accepted(updated));
          pollLeaseProgress(updated);
        });
  }

  private Effect<LeaseEvent, LeaseState> onTerminate(LeaseState state, TerminateLease command) {
    if (state.phase() == Phase.NEW) {
      return reply(state, command.replyTo(), ErrorCode.LEASE_NOT_FOUND.name());
    }
    if (state.terminating()) {
      return reply(state, command.replyTo(), null);
    }
    if (state.hasPendingWork()) {
      return reply(state, command.replyTo(), ErrorCode.ORDER_PENDING.name());
    }
    return Effect().persist(new LeaseTerminationStarted(Instant.now())).thenRun(updated -> {
      command.replyTo().tell(LeaseReply.accepted(updated));
      pollId = null;
      pollLeaseProgress(updated);
    });
  }

  private PurchaseRequested nextPurchase(LeaseState state, PurchaseScene scene, Instant startsAt) {
    var request = PricingContext.from(state.instanceSpec(), state.renewalPlan(), scene,
        Instant.now().truncatedTo(ChronoUnit.MICROS), startsAt, CouponPreference.NONE);
    return purchaseRequested(request, state.periodSeq() + 1, state.planRevision());
  }

  private PurchaseRequested purchaseRequested(PricingContext request, long periodSeq, long planRevision) {
    String orderId = UUID.randomUUID().toString().replace("-", "");
    return new PurchaseRequested(new LeasePurchase(orderId, periodSeq, planRevision, request));
  }

  private List<LeaseEvent> terminationEvents(LeaseState state, Instant terminatedAt, Instant failedAt, String reason) {
    List<LeaseEvent> events = new ArrayList<>();
    // Persist preparation and settlement together: clear the period once and keep the pending operations exclusive.
    events.add(new LeaseTerminationPrepared(terminatedAt, reason));
    SettlementRequested settlement = settlementAt(state, terminatedAt, failedAt);
    if (settlement != null) {
      events.add(settlement);
    }
    if (!state.instanceCreationRequested()) {
      events.add(new LeaseTerminated());
    }
    return events;
  }

  private List<LeaseEvent> suspensionEvents(LeaseState state, Instant suspendedAt, Instant failedAt) {
    List<LeaseEvent> events = new ArrayList<>();
    events.add(new LeaseSuspended());
    SettlementRequested settlement = settlementAt(state, suspendedAt, failedAt);
    if (settlement != null) {
      events.add(settlement);
    }
    return events;
  }

  private SettlementRequested settlementAt(LeaseState state, Instant stoppedAt, Instant failedAt) {
    LeasePeriod currentPeriod = state.currentPeriod();
    if (currentPeriod != null) {
      Instant cutoff = failedAt != null && failedAt.isBefore(stoppedAt) ? failedAt : stoppedAt;
      Instant actualEndsAt = cutoff;
      if (cutoff.isBefore(currentPeriod.startsAt())) {
        actualEndsAt = currentPeriod.startsAt();
      } else if (cutoff.isAfter(currentPeriod.endsAt())) {
        actualEndsAt = currentPeriod.endsAt();
      }
      var usage = SettlementContext.started(currentPeriod.startsAt(), currentPeriod.endsAt(), actualEndsAt);
      return new SettlementRequested(new LeaseSettlement(currentPeriod.orderId(), usage));
    }
    if (state.phase() == Phase.PROVISIONING) {
      return new SettlementRequested(
          new LeaseSettlement(state.pendingRenewal().orderId(), SettlementContext.notStarted()));
    }
    return null;
  }

  private Effect<LeaseEvent, LeaseState> onReconcile(LeaseState state, ReconcileLease command) {
    Instant now = Instant.now();
    if (state.hasPendingWork() || state.phase() == Phase.NEW
        || state.nextActionAt() == null || now.isBefore(state.nextActionAt())
        || pollId != null || timers.isTimerActive(PollLeaseProgress.class)) {
      return Effect().none();
    }
    if (shouldTerminateAtExpiry(state, now)) {
      return startExpiryTermination(state);
    }
    if (state.autoRenew() && state.periodDue(now)) {
      return Effect().persist(new RenewalStarted(PurchaseScene.AUTO_RENEWAL)).thenRun(this::pollLeaseProgress);
    }
    return Effect().none();
  }

  private Effect<LeaseEvent, LeaseState> onPollProgress(LeaseState state, PollLeaseProgress command) {
    if (shouldTerminateAtExpiry(state, Instant.now())) {
      return startExpiryTermination(state);
    }
    return Effect().none().thenRun(this::pollLeaseProgress);
  }

  private boolean shouldTerminateAtExpiry(LeaseState state, Instant now) {
    return !state.autoRenew() && !state.hasPendingRenewal()
        && state.periodDue(now);
  }

  private Effect<LeaseEvent, LeaseState> startExpiryTermination(LeaseState state) {
    // Retain any existing settlement; TERMINATING advances resource cleanup even if it fails.
    return Effect().persist(new LeaseTerminationStarted(state.currentPeriod().endsAt()))
        .thenRun(this::pollLeaseProgress);
  }

  private void pollLeaseProgress(LeaseState state) {
    if (pollId != null) {
      return;
    }
    timers.cancel(PollLeaseProgress.class);
    if (!state.hasPendingWork()) {
      return;
    }
    pollId = UUID.randomUUID().toString();
    LeaseSettlement pendingSettlement = state.pendingSettlement();
    LeasePurchase pendingRenewal = state.pendingRenewal();
    if (pendingSettlement != null) {
      askOrder(pendingSettlement.orderId(), replyTo -> new SettleOrder(state.userId(), leaseId,
          pendingSettlement.context(), replyTo));
    } else if (pendingRenewal != null && state.phase() == Phase.WAITING_LOCK) {
      askOrder(pendingRenewal.orderId(), GetOrderState::new);
    } else {
      pollInstanceProgress(state);
    }
  }

  private void pollInstanceProgress(LeaseState state) {
    if (state.phase() == Phase.TERMINATING || state.phase() == Phase.PROVISIONING
        || state.phase() == Phase.RENEWING && state.pendingSettlement() == null) {
      queryInstance();
    } else {
      scheduleNextPoll(state);
    }
  }

  private void scheduleNextPoll(LeaseState state) {
    pollId = null;
    if (state.hasPendingWork()) {
      timers.startSingleTimer(PollLeaseProgress.class, new PollLeaseProgress(), settings.retryInterval());
    }
  }

  private Effect<LeaseEvent, LeaseState> onOrderCompleted(LeaseState state, OrderOperationCompleted command) {
    if (pollId == null || !pollId.equals(command.pollId())) {
      return Effect().none();
    }
    if (command.error() != null) {
      logWorkflowFailure(state, "order", command.error());
      return Effect().none().thenRun(this::pollInstanceProgress);
    }
    OrderState order = command.order();
    LeaseSettlement pendingSettlement = state.pendingSettlement();
    if (pendingSettlement != null && pendingSettlement.orderId().equals(order.orderId())) {
      return observeSettlementOrder(state, pendingSettlement, order).thenRun(this::pollInstanceProgress);
    }
    LeasePurchase pendingRenewal = state.pendingRenewal();
    if (pendingRenewal != null && pendingRenewal.orderId().equals(order.orderId())) {
      // Provisioning retains the purchase snapshot, but its lock has already been counted.
      if (state.phase() != Phase.WAITING_LOCK) {
        return Effect().none();
      }
      if (!order.initialized()) {
        if (order.error() != null) {
          logWorkflowFailure(state, "purchase", order.error());
          return Effect().none().thenRun(this::pollInstanceProgress);
        }
        return Effect().none().thenRun(updated -> createOrder(updated.pendingRenewal()));
      }
      return observeRenewalOrder(state, pendingRenewal, order).thenRun(this::pollInstanceProgress);
    }
    return Effect().none().thenRun(this::pollInstanceProgress);
  }

  private EffectBuilder<LeaseEvent, LeaseState> observeSettlementOrder(LeaseState state, LeaseSettlement pendingSettlement,
      OrderState order) {
    if (!order.initialized()) {
      logWorkflowFailure(state, "settlement", "ORDER_NOT_FOUND");
      return Effect().none();
    }
    if (!matchesOwner(state, order) || order.amount() == null) {
      logWorkflowFailure(state, "settlement", "ORDER_BINDING_CONFLICT");
      return Effect().none();
    }
    if (!pendingSettlement.context().equals(order.settlementContext())) {
      logWorkflowFailure(state, "settlement", "ORDER_SETTLEMENT_CONFLICT");
      return Effect().none();
    }
    if (order.phase() == OrderState.Phase.INSUFFICIENT_FUNDS || order.phase() == OrderState.Phase.REJECTED) {
      String reason = order.phase() == OrderState.Phase.REJECTED ? order.error() : ErrorCode.INSUFFICIENT_FUNDS.name();
      List<LeaseEvent> events = new ArrayList<>();
      events.add(new SettlementCompleted(order.orderId(), state.totalAmount()));
      if (!state.terminating()) {
        events.addAll(terminationEvents(state, Instant.now(), null, reason));
      } else {
        logWorkflowFailure(state, "settlement", reason);
      }
      return Effect().persist(events);
    }
    if (order.phase() == OrderState.Phase.SETTLED) {
      BigDecimal totalAmount = state.totalAmount().subtract(order.amount()).add(order.deductAmount());
      return Effect().persist(new SettlementCompleted(order.orderId(), totalAmount));
    }
    return Effect().none();
  }

  private EffectBuilder<LeaseEvent, LeaseState> observeRenewalOrder(LeaseState state, LeasePurchase pendingRenewal,
      OrderState order) {
    if (!matchesPurchase(state, order, pendingRenewal)) {
      logWorkflowFailure(state, "purchase", "ORDER_BINDING_CONFLICT");
      return Effect().none();
    }
    if (order.phase() == OrderState.Phase.INSUFFICIENT_FUNDS || order.phase() == OrderState.Phase.REJECTED) {
      String reason = order.phase() == OrderState.Phase.REJECTED ? order.error() : ErrorCode.INSUFFICIENT_FUNDS.name();
      return Effect().persist(terminationEvents(state, Instant.now(), null, reason));
    }
    if (order.settlementContext() != null) {
      logWorkflowFailure(state, "purchase", "ORDER_ALREADY_SETTLING");
      return Effect().none();
    }
    if (order.phase() == OrderState.Phase.LOCKED) {
      var terms = order.lockResult().terms();
      BigDecimal totalAmount = state.totalAmount().add(terms.amount());
      return Effect().persist(new PurchaseLocked(order.orderId(), terms, totalAmount));
    }
    return Effect().none();
  }

  private boolean matchesOwner(LeaseState state, OrderState order) {
    return leaseId.equals(order.leaseId()) && Objects.equals(state.userId(), order.userId());
  }

  private boolean matchesPurchase(LeaseState state, OrderState order, LeasePurchase purchase) {
    return matchesOwner(state, order) && purchase.orderId().equals(order.orderId())
        && purchase.pricingContext().equals(order.pricingContext());
  }

  private void logWorkflowFailure(LeaseState state, String operation, String error) {
    context.getLog().warn("Lease workflow operation failed: leaseId={} phase={} operation={} reason={}",
        leaseId, state.phase(), operation, error);
  }

  private void createOrder(LeasePurchase purchase) {
    askOrder(purchase.orderId(), replyTo -> new CreateOrder(leaseId, purchase.pricingContext(), replyTo));
  }

  private void askOrder(String orderId, Function<ActorRef<OrderState>, OrderCommand> commandFactory) {
    String currentPollId = pollId;
    CompletionStage<OrderState> call = AskPattern.ask(runtime.orderActor(orderId), commandFactory::apply,
        runtime.getConfig().getAskTimeout(), context.getSystem().scheduler());
    context.pipeToSelf(call, (order, error) ->
        new OrderOperationCompleted(currentPollId, order, describe(error)));
  }

  private void queryInstance() {
    String currentPollId = pollId;
    CompletionStage<InstanceWorkflowState> call = AskPattern.ask(runtime.instanceActor(leaseId), GetInstanceState::new,
        runtime.getConfig().getAskTimeout(), context.getSystem().scheduler());
    context.pipeToSelf(call, (instance, error) ->
        new InstanceQueryCompleted(currentPollId, instance, describe(error)));
  }

  private void askInstance(Function<ActorRef<InstanceReply>, WorkflowCommand> commandFactory) {
    String currentPollId = pollId;
    CompletionStage<InstanceReply> call = AskPattern.ask(runtime.instanceActor(leaseId), commandFactory::apply,
        runtime.getConfig().getAskTimeout(), context.getSystem().scheduler());
    context.pipeToSelf(call, (reply, error) -> {
      if (error != null) {
        return new InstanceOperationCompleted(currentPollId, describe(error));
      }
      return new InstanceOperationCompleted(currentPollId, reply.accepted() ? null : reply.detail());
    });
  }

  private Effect<LeaseEvent, LeaseState> onInstanceOperationCompleted(LeaseState state, InstanceOperationCompleted command) {
    if (pollId == null || !pollId.equals(command.pollId())) {
      return Effect().none();
    }
    if (command.error() != null) {
      logWorkflowFailure(state, "instance-operation", command.error());
      return Effect().none().thenRun(this::scheduleNextPoll);
    }
    return Effect().none().thenRun(this::scheduleNextPoll);
  }

  private Effect<LeaseEvent, LeaseState> onInstanceQueryCompleted(LeaseState state, InstanceQueryCompleted command) {
    if (pollId == null || !pollId.equals(command.pollId())) {
      return Effect().none();
    }
    if (command.error() != null) {
      logWorkflowFailure(state, "instance-query", command.error());
      return Effect().none().thenRun(this::scheduleNextPoll);
    }
    InstanceWorkflowState instance = command.instance();
    if (state.phase() == Phase.TERMINATING) {
      if (state.currentPeriod() != null) {
        return Effect().persist(terminationEvents(state, state.terminatedAt(), instance.failedAt(), null))
            .thenRun(this::scheduleNextPoll);
      }
      if (instance.phase() == InstancePhase.DELETED) {
        return Effect().persist(new LeaseTerminated())
            .thenRun(this::scheduleNextPoll);
      }
      if ((instance.phase() == InstancePhase.ACTIVE || instance.phase() == InstancePhase.FAILED
          || instance.phase() == InstancePhase.DELETE_FAILED)
          && !instance.hasPendingOperation()) {
        return Effect().none().thenRun(updated -> askInstance(DeleteInstance::new));
      }
      return Effect().none().thenRun(this::scheduleNextPoll);
    }
    Instant now = Instant.now();
    // A check started before expiry can finish after it; accepted renewals still take precedence.
    if (shouldTerminateAtExpiry(state, now)) {
      return Effect().persist(terminationEvents(state, state.currentPeriod().endsAt(), instance.failedAt(), null))
          .thenRun(this::scheduleNextPoll);
    }
    if (instance.phase() == InstancePhase.FAILED) {
      return Effect().persist(suspensionEvents(state, now, instance.failedAt()))
          .thenRun(this::scheduleNextPoll);
    }
    if (instance.phase() == InstancePhase.DELETED || instance.phase().isDeleting()
        || instance.phase() == InstancePhase.DELETE_FAILED) {
      return Effect().persist(terminationEvents(state, now, instance.failedAt(), ErrorCode.INSTANCE_UNAVAILABLE.name()))
          .thenRun(this::scheduleNextPoll);
    }
    if (instance.phase() == InstancePhase.NEW && state.periodSeq() == 0) {
      if (!state.instanceCreationRequested()) {
        return Effect().persist(new InstanceCreationRequested()).thenRun(this::createInstance);
      }
      return Effect().none().thenRun(this::createInstance);
    }
    if (instance.phase() != InstancePhase.ACTIVE) {
      return Effect().none().thenRun(this::scheduleNextPoll);
    }
    LeasePeriod currentPeriod = state.currentPeriod();
    if (currentPeriod != null) {
      if (!state.periodDue(now)) {
        return Effect().none().thenRun(this::scheduleNextPoll);
      }
      return Effect().persist(List.of(
          settlementAt(state, currentPeriod.endsAt(), null),
          new PeriodEnded(currentPeriod.endsAt())))
          .thenRun(this::scheduleNextPoll);
    }
    if (state.phase() == Phase.RENEWING) {
      return Effect().persist(nextPurchase(state, state.renewalScene(), Objects.requireNonNull(state.lastPeriodEndsAt())))
          .thenRun(this::scheduleNextPoll);
    }
    LeasePurchase purchase = state.pendingRenewal();
    Instant start = Objects.requireNonNullElse(purchase.pricingContext().startsAt(), now);
    var plan = purchase.confirmedTerms().effectivePlan();
    LeasePeriod period = new LeasePeriod(purchase.periodSeq(), purchase.orderId(), plan, start,
        start.plus(plan.duration()));
    return Effect().persist(new PeriodStarted(period))
        .thenRun(this::scheduleNextPoll);
  }

  private void createInstance(LeaseState state) {
    askInstance(replyTo -> new CreateInstance(state.requestId(), leaseId, state.instanceSpec(), replyTo));
  }

  private Effect<LeaseEvent, LeaseState> reply(LeaseState state, ActorRef<LeaseReply> replyTo, String error) {
    return Effect().reply(replyTo, error == null ? LeaseReply.accepted(state) : LeaseReply.rejected(error, state));
  }

  private static String describe(Throwable error) {
    return error == null ? null : error.getClass().getSimpleName();
  }

  @Override
  public EventHandler<LeaseState, LeaseEvent> eventHandler() {
    return newEventHandlerBuilder().forAnyState()
        .onEvent(LeaseCreated.class, (state, event) -> state.created(event.userId(), event.requestId(),
            event.instanceSpec(), event.plan(), event.autoRenew(), event.createdAt()))
        .onEvent(RenewalPlanChanged.class, (state, event) -> state.renewalPlanChanged(event.plan(), event.planRevision()))
        .onEvent(AutoRenewConfigured.class, (state, event) -> state.autoRenewConfigured(event.enabled()))
        .onEvent(RenewalStarted.class, (state, event) -> state.renewalStarted(event.scene()))
        .onEvent(PurchaseRequested.class, (state, event) -> state.purchaseRequested(event.purchase()))
        .onEvent(PurchaseLocked.class, (state, event) -> state.purchaseLocked(event.terms(), event.totalAmount()))
        .onEvent(SettlementRequested.class, (state, event) -> state.settlementRequested(event.settlement()))
        .onEvent(SettlementCompleted.class, (state, event) -> state.settlementCompleted(event.totalAmount()))
        .onEvent(PeriodEnded.class, (state, event) -> state.periodEnded(event.endsAt()))
        .onEvent(PeriodStarted.class, (state, event) -> state.periodStarted(event.period()))
        .onEvent(LeaseSuspended.class, (state, event) -> state.suspended())
        .onEvent(LeaseTerminationStarted.class, (state, event) -> state.terminationStarted(event.terminatedAt()))
        .onEvent(LeaseTerminationPrepared.class,
            (state, event) -> state.terminationPrepared(event.terminatedAt(), event.reason()))
        .onEvent(LeaseTerminated.class, (state, event) -> state.terminated())
        .onEvent(InstanceCreationRequested.class, (state, event) -> state.withInstanceCreationRequested())
        .build();
  }

  @Override
  public SignalHandler<LeaseState> signalHandler() {
    return newSignalHandlerBuilder()
        .onSignal(RecoveryCompleted.class, (state, signal) -> {
          pollId = null;
          context.getSelf().tell(new PollLeaseProgress());
        })
        .build();
  }

  @Override
  public RetentionCriteria retentionCriteria() {
    return RetentionCriteria.snapshotEvery(100, 2);
  }
}
