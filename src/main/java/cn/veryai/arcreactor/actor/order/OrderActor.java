package cn.veryai.arcreactor.actor.order;

import cn.veryai.arcreactor.actor.order.command.CreateOrder;
import cn.veryai.arcreactor.actor.order.command.GetOrderState;
import cn.veryai.arcreactor.actor.order.command.OrderCommand;
import cn.veryai.arcreactor.actor.order.command.RetryWalletOperation;
import cn.veryai.arcreactor.actor.order.command.SettleOrder;
import cn.veryai.arcreactor.actor.order.command.WalletOperationCompleted;
import cn.veryai.arcreactor.actor.order.event.OrderCreated;
import cn.veryai.arcreactor.actor.order.event.OrderDeducted;
import cn.veryai.arcreactor.actor.order.event.OrderDeductionRequested;
import cn.veryai.arcreactor.actor.order.event.OrderEvent;
import cn.veryai.arcreactor.actor.order.event.OrderInsufficientFunds;
import cn.veryai.arcreactor.actor.order.event.OrderLocked;
import cn.veryai.arcreactor.actor.order.event.OrderOperationFailed;
import cn.veryai.arcreactor.actor.order.event.OrderRejected;
import cn.veryai.arcreactor.actor.order.model.OrderState;
import cn.veryai.arcreactor.actor.order.model.OrderState.Phase;
import cn.veryai.arcreactor.actor.order.model.TrialVoucherPayment;
import cn.veryai.arcreactor.service.FundWalletService;
import cn.veryai.arcreactor.service.FundWalletService.FundSystemResponse;
import cn.veryai.arcreactor.service.FundWalletService.FundWalletLockData;
import cn.veryai.arcreactor.service.TrialVoucherService;
import cn.veryai.arcreactor.service.TrialVoucherService.OperationResult;
import java.math.BigDecimal;
import java.math.RoundingMode;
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
  private final FundWalletService walletService;
  private final TrialVoucherService trialVoucherService;
  private final Executor blockingExecutor;
  private final OrderSettings settings;
  // Only the current request may complete an operation, including after recovery.
  private String operationToken;

  public static Behavior<OrderCommand> create(String orderId, FundWalletService walletService,
      TrialVoucherService trialVoucherService, Executor blockingExecutor, OrderSettings settings) {
    return Behaviors.setup(context -> Behaviors.withTimers(
        timers -> new OrderActor(orderId, context, timers, walletService, trialVoucherService, blockingExecutor, settings)));
  }

  private OrderActor(String orderId, ActorContext<OrderCommand> context, TimerScheduler<OrderCommand> timers,
      FundWalletService walletService, TrialVoucherService trialVoucherService,
      Executor blockingExecutor, OrderSettings settings) {
    super(PersistenceId.of(ENTITY_TYPE, orderId));
    this.orderId = orderId;
    this.context = context;
    this.timers = timers;
    this.walletService = walletService;
    this.trialVoucherService = trialVoucherService;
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
        .onCommand(RetryWalletOperation.class, this::onRetryWalletOperation)
        .onCommand(WalletOperationCompleted.class, this::onWalletCompleted)
        .build();
  }

  private Effect<OrderEvent, OrderState> onCreate(OrderState state, CreateOrder command) {
    if (!hasText(command.userId()) || !hasText(command.leaseId())
        || command.amount() == null) {
      return reject(state, command.replyTo(), "User, lease and amount are required");
    }
    if (command.trialVoucher() != null ? command.amount().signum() != 0 : command.amount().signum() <= 0) {
      return reject(state, command.replyTo(), "Wallet orders require a positive amount; voucher orders require zero");
    }
    BigDecimal orderAmount = command.amount().setScale(2, RoundingMode.HALF_UP);
    if (command.trialVoucher() == null && orderAmount.signum() <= 0) {
      return reject(state, command.replyTo(), "Order amount must be at least one cent");
    }
    if (state.initialized()) {
      // Repeated creation preserves the original price and cannot change the payment source or voucher binding.
      return matches(state, command.userId(), command.leaseId(), command.trialVoucher())
          ? Effect().reply(command.replyTo(), state) : reject(state, command.replyTo(), "Order binding differs");
    }
    return Effect().persist(new OrderCreated(command.userId(), command.leaseId(), orderAmount, command.trialVoucher()))
        .thenRun(updated -> {
          command.replyTo().tell(updated);
          executePaymentOperation(updated);
        });
  }

  private Effect<OrderEvent, OrderState> onSettle(OrderState state, SettleOrder command) {
    if (!hasText(command.userId()) || !hasText(command.leaseId())
        || command.amount() == null || command.deductAmount() == null
        || command.deductAmount().signum() < 0) {
      return reject(state, command.replyTo(), "Invalid order settlement");
    }
    if (command.trialVoucher() != null
        ? command.amount().signum() != 0 || command.deductAmount().signum() != 0
        : command.amount().signum() <= 0) {
      return reject(state, command.replyTo(), "Invalid order settlement");
    }
    BigDecimal orderAmount = command.amount().setScale(2, RoundingMode.HALF_UP);
    BigDecimal deductAmount = command.deductAmount().setScale(2, RoundingMode.HALF_UP);
    if ((command.trialVoucher() == null && orderAmount.signum() == 0) || deductAmount.compareTo(orderAmount) > 0) {
      return reject(state, command.replyTo(), "Invalid order settlement");
    }
    if (!state.initialized()) {
      return reject(state, command.replyTo(), "Order has not been created");
    }
    if (!matches(state, command.userId(), command.leaseId(), command.trialVoucher())
        || state.amount().compareTo(orderAmount) != 0) {
      return reject(state, command.replyTo(), "Order binding differs");
    }
    if (state.phase() == Phase.LOCKING) {
      return reject(state, command.replyTo(), "Order is not locked");
    }
    if (state.deductAmount() != null && state.deductAmount().compareTo(deductAmount) != 0) {
      return reject(state, command.replyTo(), "Settlement amount differs from the original request");
    }
    if (state.deductAmount() != null || state.phase() == Phase.INSUFFICIENT_FUNDS || state.phase() == Phase.REJECTED) {
      return Effect().reply(command.replyTo(), state);
    }
    return Effect().persist(new OrderDeductionRequested(deductAmount))
        .thenRun(updated -> {
          command.replyTo().tell(updated);
          executePaymentOperation(updated);
        });
  }

  private static boolean matches(OrderState state, String userId, String leaseId, TrialVoucherPayment trialVoucher) {
    return Objects.equals(state.userId(), userId) && Objects.equals(state.leaseId(), leaseId)
        && TrialVoucherPayment.sameBinding(state.trialVoucher(), trialVoucher);
  }

  private static boolean hasText(String value) {
    return value != null && !value.isBlank();
  }

  private Effect<OrderEvent, OrderState> onGetState(OrderState state, GetOrderState command) {
    return Effect().reply(command.replyTo(), state);
  }

  private Effect<OrderEvent, OrderState> onRetryWalletOperation(OrderState state, RetryWalletOperation command) {
    return Effect().none().thenRun(this::executePaymentOperation);
  }

  private void executePaymentOperation(OrderState state) {
    if (operationToken != null) {
      return;
    }
    timers.cancel(RetryWalletOperation.class);
    if (!state.hasPendingWork()) {
      return;
    }
    String token = UUID.randomUUID().toString();
    operationToken = token;
    CompletionStage<OperationResult> operation;
    try {
      operation = CompletableFuture.supplyAsync(() -> {
        if (state.trialVoucher() != null) {
          return state.phase() == Phase.LOCKING
              ? trialVoucherService.lock(state.userId(), orderId, state.trialVoucher())
              : trialVoucherService.settle(state.userId(), orderId, state.trialVoucher());
        }
        // HTTP timeouts end the synchronous call before a retry can start.
        FundSystemResponse<FundWalletLockData> response = state.phase() == Phase.LOCKING
            ? walletService.lock(state.userId(), state.amount(), orderId, "GPU_RENTAL", null)
            : walletService.deduct(state.userId(), orderId, state.deductAmount(), null);
        return response == null ? null : new OperationResult(response.isSuccess(), null);
      }, blockingExecutor);
    } catch (RuntimeException error) {
      operation = CompletableFuture.failedFuture(error);
    }
    context.pipeToSelf(operation, (response, error) -> {
      if (error != null) {
        return new WalletOperationCompleted(token, null, error.toString());
      }
      if (response == null) {
        return new WalletOperationCompleted(token, null, "Payment operation returned no result");
      }
      return new WalletOperationCompleted(token, response.success(), response.error());
    });
  }

  private Effect<OrderEvent, OrderState> onWalletCompleted(OrderState state, WalletOperationCompleted command) {
    if (operationToken == null || !operationToken.equals(command.token())) {
      return Effect().none();
    }
    operationToken = null;
    if (command.success() == null) {
      return (Objects.equals(state.error(), command.error()) ? Effect().none()
          : Effect().persist(new OrderOperationFailed(command.error())))
          .thenRun(() -> timers.startSingleTimer(
              RetryWalletOperation.class, new RetryWalletOperation(), settings.retryInterval()));
    }
    if (!command.success()) {
      return state.trialVoucher() == null ? Effect().persist(new OrderInsufficientFunds())
          : Effect().persist(new OrderRejected(Objects.requireNonNullElse(command.error(), "TRIAL_VOUCHER_REJECTED")));
    }
    return Effect().persist(state.phase() == Phase.LOCKING ? new OrderLocked() : new OrderDeducted());
  }

  private Effect<OrderEvent, OrderState> reject(OrderState state, ActorRef<OrderState> replyTo, String reason) {
    return Effect().reply(replyTo, state.withError(reason));
  }

  @Override
  public EventHandler<OrderState, OrderEvent> eventHandler() {
    return newEventHandlerBuilder().forAnyState()
        .onEvent(OrderCreated.class,
            (state, event) -> state.created(event.userId(), event.leaseId(), event.amount(), event.trialVoucher()))
        .onEvent(OrderLocked.class, (state, event) -> state.locked())
        .onEvent(OrderDeductionRequested.class, (state, event) -> state.deductionRequested(event.amount()))
        .onEvent(OrderDeducted.class, (state, event) -> state.deducted())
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
