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
import cn.veryai.arcreactor.actor.order.model.TrialVoucherPayment;
import cn.veryai.arcreactor.actor.instance.model.InstanceSpec;
import cn.veryai.arcreactor.entity.InstanceViewEntity;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.repo.RentalViewRepo;
import cn.veryai.arcreactor.repo.HypervisorTypeRepo;
import cn.veryai.arcreactor.repo.FlavorRepo;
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
    private final TrialVoucherService trialVoucherService;
    private final HypervisorTypeRepo hypervisorTypeRepo;
    private final FlavorRepo flavorRepo;

    public CompletionStage<LeaseView.Created> create(CreateLeaseParam param) {
        if (!param.isPaymentValid()) throw new BaseException(ErrorCode.BAD_REQUEST);
        String userId = param.getUserId();
        if (userId == null || userId.isBlank() || userId.length() > 255) {
            throw new BaseException(ErrorCode.BAD_REQUEST);
        }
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
            TrialVoucherPayment trialVoucher;
            try {
                trialVoucher = trialVoucherPayment(param, spec);
            } catch (BaseException error) {
                // A concurrent retry may have created the same lease and locked its voucher after our NEW read.
                return getState(leaseId).thenApply(concurrent -> {
                    if (concurrent.phase() != LeaseState.Phase.NEW
                            && userId.equals(concurrent.userId()) && param.getRequestId().equals(concurrent.requestId())) {
                        return concurrent;
                    }
                    throw error;
                });
            }
            return AskPattern.<LeaseCommand, LeaseReply>ask(pekkoRuntime.leaseActor(leaseId), replyTo ->
                            new CreateLease(param.getRequestId(), spec, new RentalPlan(param.getUnit(), 1),
                                    param.isAutoRenew(), trialVoucher, replyTo),
                            pekkoRuntime.getConfig().getAskTimeout(), pekkoRuntime.getActorSystem().scheduler())
                    .thenApply(result -> {
                        if (!result.accepted()) throw new BaseException(ErrorCode.CONFLICT);
                        return result.state();
                    });
        }).thenApplyAsync(created -> {
            var credentials = created.instanceSpec().cloudInit();
            return new LeaseView.Created(viewFromState(created), credentials.username(), credentials.password(),
                    credentials.jupyterToken());
        }, pekkoRuntime.getBlockingExecutor());
    }

    private TrialVoucherPayment trialVoucherPayment(CreateLeaseParam param, InstanceSpec spec) {
        if (param.getTrialVoucherId() == null) return null;
        var type = hypervisorTypeRepo.findById(spec.hypervisorType());
        var flavor = flavorRepo.findById(param.getInstance().getFlavorId());
        if (spec.gpuCount() <= 0 || type == null || type.getGpuTypeId() == null || type.getGpuTypeId().isBlank()
                || flavor == null || !Objects.equals(type.getGpuTypeId(), flavor.getGpuTypeId())) {
            throw new BaseException(ErrorCode.TRIAL_VOUCHER_GPU_TYPE_MISMATCH);
        }
        int hours = trialVoucherService.validateForLease(spec.userId(), param.getTrialVoucherId(), type.getGpuTypeId());
        return new TrialVoucherPayment(param.getTrialVoucherId(), type.getGpuTypeId(), hours);
    }

    public LeaseView get(String userId, String leaseId) {
        var lease = rentalViewRepo.findLeaseByUserAndId(userId, leaseId);
        if (lease == null) throw new BaseException(ErrorCode.RESOURCE_NOT_FOUND);
        return LeaseView.from(lease);
    }

    public List<LeaseView> list(String userId) {
        return rentalViewRepo.findLeasesByUser(userId).stream().map(LeaseView::from).toList();
    }

    @Transactional(readOnly = true)
    public LeaseView.WithInstance getWithInstance(String userId, String leaseId) {
        LeaseView lease = get(userId, leaseId);
        pekkoRuntime.leaseActor(leaseId).tell(
                new GetLeaseState(pekkoRuntime.getActorSystem().ignoreRef()));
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
        return submitMutation(userId, leaseId, replyTo ->
                new ChangeRenewalPlan(new RentalPlan(param.getUnit(), 1), replyTo));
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

    private LeaseView viewFromState(LeaseState state) {
        if (state.createdAt() != null) return LeaseView.from(state);
        // Older events and snapshots rely on the creation time backfilled from the journal.
        var projection = rentalViewRepo.findLeaseByUserAndId(state.userId(), state.leaseId());
        return LeaseView.from(state, projection == null ? null : projection.getCreatedAt());
    }

    private CompletionStage<LeaseView.Mutation> submitMutation(String userId, String leaseId,
            Function<ActorRef<LeaseReply>, LeaseCommand> command) {
        return getOwnedState(userId, leaseId).thenCompose(ignored ->
                AskPattern.<LeaseCommand, LeaseReply>ask(pekkoRuntime.leaseActor(leaseId), command,
                        pekkoRuntime.getConfig().getAskTimeout(), pekkoRuntime.getActorSystem().scheduler())
                        .thenApplyAsync(reply -> new LeaseView.Mutation(
                                reply.accepted(), reply.error(), viewFromState(reply.state())),
                                pekkoRuntime.getBlockingExecutor()));
    }
}
