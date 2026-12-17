package cn.veryai.arcreactor.actor.order;

import cn.veryai.arcreactor.actor.order.command.CreateOrder;
import cn.veryai.arcreactor.actor.order.command.GetOrderState;
import cn.veryai.arcreactor.actor.order.command.OrderCommand;
import cn.veryai.arcreactor.actor.order.command.PaymentOperationCompleted;
import cn.veryai.arcreactor.actor.order.command.RetryOrderOperation;
import cn.veryai.arcreactor.actor.order.command.SettleOrder;
import cn.veryai.arcreactor.actor.order.event.OrderCreated;
import cn.veryai.arcreactor.actor.order.event.OrderEvent;
import cn.veryai.arcreactor.actor.order.event.OrderInsufficientFunds;
import cn.veryai.arcreactor.actor.order.event.OrderLocked;
import cn.veryai.arcreactor.actor.order.event.OrderOperationFailed;
import cn.veryai.arcreactor.actor.order.event.OrderRejected;
import cn.veryai.arcreactor.actor.order.event.OrderSettled;
import cn.veryai.arcreactor.actor.order.event.OrderSettlementRequested;
import cn.veryai.arcreactor.actor.order.model.OrderState;
import cn.veryai.arcreactor.actor.order.model.OrderState.Phase;
import cn.veryai.arcreactor.actor.order.model.PaymentResult;
import cn.veryai.arcreactor.service.OrderPaymentService;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.TimerScheduler;
import org.apache.pekko.cluster.sharding.typed.javadsl.EntityTypeKey;
import org.apache.pekko.persistence.typed.PersistenceId;
import org.apache.pekko.persistence.typed.RecoveryCompleted;
import org.apache.pekko.persistence.typed.javadsl.CommandHandler;
import org.apache.pekko.persistence.typed.javadsl.Effect;
import org.apache.pekko.persistence.typed.javadsl.EventHandler;
import org.apache.pekko.persistence.typed.javadsl.EventSourcedBehavior;
import org.apache.pekko.persistence.typed.javadsl.RetentionCriteria;
import org.apache.pekko.persistence.typed.javadsl.SignalHandler;

/** Reserves one period's wallet funds or trial voucher and settles the saved payment once. */
public final class OrderActor extends EventSourcedBehavior<OrderCommand, OrderEvent, OrderState> {
  public static final String ENTITY_TYPE = "order";
  public static final EntityTypeKey<OrderCommand> TYPE_KEY = EntityTypeKey.create(OrderCommand.class, ENTITY_TYPE);

  private final String orderId;
  private final ActorContext<OrderCommand> context;
  private final TimerScheduler<OrderCommand> timers;
  private final OrderPaymentService payments;
  private final Executor blockingExecutor;
  private final OrderSettings settings;
  // Only the current request may complete an operation, including after recovery.
  private String operationToken;

  public static Behavior<OrderCommand> create(String orderId, OrderPaymentService payments,
      Executor blockingExecutor, OrderSettings settings) {
    return Behaviors.setup(context -> Behaviors.withTimers(
        timers -> new OrderActor(orderId, context, timers, payments, blockingExecutor, settings)));
  }

  private OrderActor(String orderId, ActorContext<OrderCommand> context, TimerScheduler<OrderCommand> timers,
      OrderPaymentService payments, Executor blockingExecutor, OrderSettings settings) {
    super(PersistenceId.of(ENTITY_TYPE, orderId));
    this.orderId = orderId;
    this.context = context;
    this.timers = timers;
    this.payments = payments;
    this.blockingExecutor = blockingExecutor;
    this.settings = settings;
  }

  @Override
  public OrderState emptyState() {
    return OrderState.empty(orderId);
  }

  @Override
  public CommandHandler<OrderCommand, OrderEvent, OrderState> commandHandler() {
    return newCommandHandlerBuilder().forAnyState()
        .onCommand(CreateOrder.class, this::onCreate)
        .onCommand(SettleOrder.class, this::onSettle)
        .onCommand(GetOrderState.class, this::onGetState)
        .onCommand(RetryOrderOperation.class, this::onRetryOrderOperation)
        .onCommand(PaymentOperationCompleted.class, this::onPaymentCompleted)
        .build();
  }

  private Effect<OrderEvent, OrderState> onCreate(OrderState state, CreateOrder command) {
    if (command.leaseId() == null || command.leaseId().isBlank() || command.pricingContext() == null) {
      return reject(state, command.replyTo(), "Lease and pricing context are required");
    }
    if (state.initialized()) {
      boolean same = command.leaseId().equals(state.leaseId()) && command.pricingContext().equals(state.pricingContext());
      return same ? Effect().reply(command.replyTo(), state) : reject(state, command.replyTo(), "Order binding differs");
    }
    OrderCreated created = new OrderCreated(command.leaseId(), command.pricingContext());
    return Effect().persist(created)
        .thenRun(updated -> {
          command.replyTo().tell(updated);
          executePaymentOperation(updated);
        });
  }

  private Effect<OrderEvent, OrderState> onSettle(OrderState state, SettleOrder command) {
    if (!state.initialized()) return reject(state, command.replyTo(), "Order has not been created");
    if (!Objects.equals(state.userId(), command.userId()) || !Objects.equals(state.leaseId(), command.leaseId())) {
      return reject(state, command.replyTo(), "Order binding differs");
    }
    if (state.phase() == Phase.LOCKING || state.amount() == null) {
      return reject(state, command.replyTo(), "Order is not locked");
    }
    var settlement = command.settlementContext();
    if (state.settlementContext() != null) {
      return state.settlementContext().equals(settlement) ? Effect().reply(command.replyTo(), state)
          : reject(state, command.replyTo(), "Settlement context differs from the original request");
    }
    if (state.phase() != Phase.LOCKED || settlement == null
        || !settlement.matches(state.pricingContext(), state.lockResult().terms())) {
      return reject(state, command.replyTo(), "Invalid order settlement");
    }
    return Effect().persist(new OrderSettlementRequested(settlement))
        .thenRun(updated -> {
          command.replyTo().tell(updated);
          executePaymentOperation(updated);
        });
  }

  private Effect<OrderEvent, OrderState> onGetState(OrderState state, GetOrderState command) {
    return Effect().reply(command.replyTo(), state);
  }

  private Effect<OrderEvent, OrderState> onRetryOrderOperation(OrderState state, RetryOrderOperation command) {
    return Effect().none().thenRun(this::executePaymentOperation);
  }

  private void executePaymentOperation(OrderState state) {
    if (operationToken != null) {
      return;
    }
    timers.cancel(RetryOrderOperation.class);
    if (!state.hasPendingWork()) {
      return;
    }
    String token = UUID.randomUUID().toString();
    operationToken = token;
    CompletionStage<PaymentResult> operation;
    try {
      operation = CompletableFuture.supplyAsync(() -> state.phase() == Phase.LOCKING
          ? payments.lock(orderId, state.leaseId(), state.pricingContext())
          : payments.settle(orderId, state.settlementContext()), blockingExecutor);
    } catch (RuntimeException error) {
      operation = CompletableFuture.failedFuture(error);
    }
    context.pipeToSelf(operation, (response, error) -> {
      if (error != null) {
        return new PaymentOperationCompleted(token, null, error.toString());
      }
      if (response == null) {
        return new PaymentOperationCompleted(token, null, "Payment operation returned no result");
      }
      return new PaymentOperationCompleted(token, response, null);
    });
  }

  private Effect<OrderEvent, OrderState> onPaymentCompleted(OrderState state, PaymentOperationCompleted command) {
    if (operationToken == null || !operationToken.equals(command.token())) {
      return Effect().none();
    }
    operationToken = null;
    if (command.result() == null) {
      return (Objects.equals(state.error(), command.error()) ? Effect().none()
          : Effect().persist(new OrderOperationFailed(command.error())))
          .thenRun(() -> timers.startSingleTimer(
              RetryOrderOperation.class, new RetryOrderOperation(), settings.retryInterval()));
    }
    OrderEvent event = switch (command.result()) {
      case PaymentResult.Locked locked -> new OrderLocked(locked.result());
      case PaymentResult.Settled settled -> new OrderSettled(settled.deductAmount());
      case PaymentResult.InsufficientFunds ignored -> new OrderInsufficientFunds();
      case PaymentResult.Rejected rejected -> new OrderRejected(rejected.code());
    };
    return Effect().persist(event);
  }

  private Effect<OrderEvent, OrderState> reject(OrderState state, ActorRef<OrderState> replyTo, String reason) {
    return Effect().reply(replyTo, state.withError(reason));
  }

  @Override
  public EventHandler<OrderState, OrderEvent> eventHandler() {
    return newEventHandlerBuilder().forAnyState()
        .onEvent(OrderCreated.class, (state, event) -> state.created(event))
        .onEvent(OrderLocked.class, (state, event) -> state.locked(event.result()))
        .onEvent(OrderSettlementRequested.class, (state, event) -> state.settlementRequested(event.settlementContext()))
        .onEvent(OrderSettled.class, (state, event) -> state.settled(event.deductAmount()))
        .onEvent(OrderInsufficientFunds.class, (state, event) -> state.insufficientFunds())
        .onEvent(OrderRejected.class, (state, event) -> state.rejected(event.error()))
        .onEvent(OrderOperationFailed.class, (state, event) -> state.withError(event.error()))
        .build();
  }

  @Override
  public SignalHandler<OrderState> signalHandler() {
    return newSignalHandlerBuilder()
        .onSignal(RecoveryCompleted.class, (state, signal) -> {
          operationToken = null;
          executePaymentOperation(state);
        })
        .build();
  }

  @Override
  public RetentionCriteria retentionCriteria() {
    return RetentionCriteria.snapshotEvery(100, 2);
  }
}
