package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.actor.PekkoRuntime;
import cn.veryai.arcreactor.actor.lease.command.ChangeRenewalPlan;
import cn.veryai.arcreactor.actor.lease.command.ConfigureAutoRenew;
import cn.veryai.arcreactor.actor.lease.command.CreateLease;
import cn.veryai.arcreactor.actor.lease.command.GetLeaseState;
import cn.veryai.arcreactor.actor.lease.command.LeaseCommand;
import cn.veryai.arcreactor.actor.lease.command.RenewLease;
import cn.veryai.arcreactor.actor.lease.command.ResumeLease;
import cn.veryai.arcreactor.actor.lease.command.TerminateLease;
import cn.veryai.arcreactor.actor.lease.model.LeaseState;
import cn.veryai.arcreactor.actor.lease.model.RentalPlan;
import cn.veryai.arcreactor.actor.lease.reply.LeaseReply;
import cn.veryai.arcreactor.actor.order.model.CouponPreference;
import cn.veryai.arcreactor.entity.InstanceViewEntity;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.repo.RentalViewRepo;
import cn.veryai.arcreactor.repo.InstanceViewRepo;
import cn.veryai.arcreactor.vo.InstanceView;
import cn.veryai.arcreactor.vo.LeaseView;
import cn.veryai.arcreactor.vo.OrderView;
import cn.veryai.arcreactor.web.params.ChangeRenewalPlanParam;
import cn.veryai.arcreactor.web.params.ConfigureAutoRenewParam;
import cn.veryai.arcreactor.web.params.CreateLeaseParam;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.javadsl.AskPattern;
import org.apache.pekko.japi.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Adapts rental requests and replies; lifecycle checks belong to LeaseActor. */
@Service
@RequiredArgsConstructor
public class LeaseService {
    private final PekkoRuntime pekkoRuntime;
    private final InstanceService instanceService;
    private final RentalViewRepo rentalViewRepo;
    private final InstanceViewRepo instanceViewRepo;
    private final CouponService couponService;

    private static RentalPlan createPurchasePlan(RentalPlan.Unit unit) {
        if (!unit.isPurchasable()) {
            throw new BaseException(ErrorCode.BAD_REQUEST);
        }
        return new RentalPlan(unit, 1);
    }

    public CompletionStage<LeaseView.Created> create(CreateLeaseParam param) {
        String userId = param.getUserId();
        if (userId == null || userId.isBlank() || userId.length() > 255) {
            throw new BaseException(ErrorCode.BAD_REQUEST);
        }
        var plan = createPurchasePlan(param.getUnit());
        String leaseId = UUID.nameUUIDFromBytes((userId.length() + ":" + userId + param.getRequestId())
                .getBytes(StandardCharsets.UTF_8)).toString();
        return getState(leaseId).thenCompose(existing -> {
            if (existing.phase() != LeaseState.Phase.NEW) {
                if (!userId.equals(existing.userId()) || !param.getRequestId().equals(existing.requestId())) {
                    throw new BaseException(ErrorCode.CONFLICT);
                }
                // Duplicate creation reuses the persisted specification and credentials.
                return CompletableFuture.completedFuture(existing);
            }
            var spec = instanceService.prepareSpec(userId, param.getInstance());
            CouponPreference preference;
            try {
                String couponId = param.getCouponId();
                preference = couponId == null ? CouponPreference.NONE
                        : CouponPreference.specified(couponService.validateForLease(spec, List.of(couponId)));
            } catch (BaseException error) {
                // A concurrent retry may have created the same lease and locked its coupons after our NEW read.
                return getState(leaseId).thenApply(concurrent -> {
                    if (concurrent.phase() != LeaseState.Phase.NEW
                            && userId.equals(concurrent.userId()) && param.getRequestId().equals(concurrent.requestId())) {
                        return concurrent;
                    }
                    throw error;
                });
            }
            return AskPattern.<LeaseCommand, LeaseReply>ask(pekkoRuntime.leaseActor(leaseId), replyTo ->
                            new CreateLease(param.getRequestId(), spec, plan, param.isAutoRenew(), preference, replyTo),
                            pekkoRuntime.getConfig().getAskTimeout(), pekkoRuntime.getActorSystem().scheduler())
                    .thenApply(result -> {
                        if (!result.accepted()) throw new BaseException(ErrorCode.CONFLICT);
                        return result.state();
                    });
        }).thenApplyAsync(created -> {
            var credentials = created.instanceSpec().cloudInit();
            return new LeaseView.Created(LeaseView.from(created), credentials.username(), credentials.password(),
                    credentials.jupyterToken());
        }, pekkoRuntime.getBlockingExecutor());
    }

    public LeaseView get(String userId, String leaseId) {
        var lease = rentalViewRepo.findLeaseByUserAndId(userId, leaseId);
        if (lease == null) throw new BaseException(ErrorCode.RESOURCE_NOT_FOUND);
        // Imported historical leases have a terminal projection but no actor journal.
        if (lease.getPhase() != LeaseState.Phase.TERMINATED) {
            pekkoRuntime.leaseActor(leaseId).tell(
                    new GetLeaseState(pekkoRuntime.getActorSystem().ignoreRef()));
        }
        return LeaseView.from(lease);
    }

    public List<LeaseView> list(String userId) {
        return rentalViewRepo.findLeasesByUser(userId).stream().map(LeaseView::from).toList();
    }

    @Transactional(readOnly = true)
    public List<LeaseView> listInternal(String userId, LeaseState.Phase phase) {
        if (userId != null && (userId.isBlank() || userId.length() > 255)) {
            throw new BaseException(ErrorCode.BAD_REQUEST);
        }
        return rentalViewRepo.findLeases(userId, phase).stream().map(LeaseView::from).toList();
    }

    @Transactional(readOnly = true)
    public LeaseView.WithInstance getWithInstance(String userId, String leaseId) {
        LeaseView lease = get(userId, leaseId);
        var instance = instanceViewRepo.findByUserAndId(userId, lease.getLeaseId());
        return new LeaseView.WithInstance(lease, InstanceView.from(instance));
    }

    @Transactional(readOnly = true)
    public List<LeaseView.WithInstance> listWithInstances(
            String userId, Instant startTime, Instant endTime, List<LeaseState.Phase> phases) {
        List<LeaseView> leases = rentalViewRepo.findLeasesByUserAndUpdateTime(userId, startTime, endTime, phases)
                .stream().map(LeaseView::from).toList();
        if (leases.isEmpty()) return List.of();
        List<String> instanceIds = leases.stream().map(LeaseView::getLeaseId).toList();
        Map<String, InstanceView> instances = instanceViewRepo.findByUserAndIds(userId, instanceIds).stream()
                .collect(Collectors.toMap(InstanceViewEntity::getInstanceId, InstanceView::from));
        return leases.stream()
                .map(lease -> new LeaseView.WithInstance(lease, instances.get(lease.getLeaseId())))
                .toList();
    }

    public CompletionStage<LeaseView.Mutation> changeRenewalPlan(String userId, String leaseId, ChangeRenewalPlanParam param) {
        var plan = createPurchasePlan(param.getUnit());
        return submitMutation(userId, leaseId, replyTo -> new ChangeRenewalPlan(plan, replyTo));
    }

    public CompletionStage<LeaseView.Mutation> configureAutoRenew(String userId, String leaseId, ConfigureAutoRenewParam param) {
        return submitMutation(userId, leaseId, replyTo -> new ConfigureAutoRenew(param.isEnabled(), replyTo));
    }

    public CompletionStage<LeaseView.Mutation> renew(String userId, String leaseId) {
        return submitMutation(userId, leaseId, RenewLease::new);
    }

    public CompletionStage<LeaseView.Mutation> resume(String userId, String leaseId) {
        return submitMutation(userId, leaseId, ResumeLease::new);
    }

    public CompletionStage<LeaseView.Mutation> terminate(String userId, String leaseId) {
        return submitMutation(userId, leaseId, TerminateLease::new);
    }

    public OrderView getOrder(String userId, String orderId) {
        var order = rentalViewRepo.findOrderByUserAndId(userId, orderId);
        if (order == null) throw new BaseException(ErrorCode.RESOURCE_NOT_FOUND);
        return OrderView.from(order);
    }

    @Transactional(readOnly = true)
    public List<OrderView> listOrders(String userId, String leaseId) {
        get(userId, leaseId);
        return rentalViewRepo.findOrdersByUserAndLeaseId(userId, leaseId).stream()
                .map(OrderView::from).toList();
    }

    private CompletionStage<LeaseState> getState(String leaseId) {
        return AskPattern.ask(pekkoRuntime.leaseActor(leaseId), GetLeaseState::new,
                pekkoRuntime.getConfig().getAskTimeout(), pekkoRuntime.getActorSystem().scheduler());
    }

    private CompletionStage<LeaseState> getOwnedState(String userId, String leaseId) {
        return getState(leaseId).thenApply(state -> {
            if (state.phase() == LeaseState.Phase.NEW || !Objects.equals(userId, state.userId())) {
                throw new BaseException(ErrorCode.RESOURCE_NOT_FOUND);
            }
            return state;
        });
    }

    private CompletionStage<LeaseView.Mutation> submitMutation(String userId, String leaseId,
            Function<ActorRef<LeaseReply>, LeaseCommand> command) {
        return getOwnedState(userId, leaseId).thenCompose(ignored ->
                AskPattern.<LeaseCommand, LeaseReply>ask(pekkoRuntime.leaseActor(leaseId), command,
                        pekkoRuntime.getConfig().getAskTimeout(), pekkoRuntime.getActorSystem().scheduler())
                        .thenApplyAsync(reply -> new LeaseView.Mutation(
                                reply.accepted(), reply.error(), LeaseView.from(reply.state())),
                                pekkoRuntime.getBlockingExecutor()));
    }
}
