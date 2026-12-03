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
import cn.veryai.arcreactor.actor.lease.reply.LeaseReply;
import cn.veryai.arcreactor.actor.order.command.GetOrderState;
import cn.veryai.arcreactor.actor.order.command.OrderCommand;
import cn.veryai.arcreactor.actor.order.model.OrderState;
import cn.veryai.arcreactor.actor.order.model.TrialVoucherPayment;
import cn.veryai.arcreactor.actor.instance.model.InstanceSpec;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.repo.RentalViewRepo;
import cn.veryai.arcreactor.repo.HypervisorTypeRepo;
import cn.veryai.arcreactor.repo.FlavorRepo;
import cn.veryai.arcreactor.vo.LeaseView;
import cn.veryai.arcreactor.vo.OrderView;
import cn.veryai.arcreactor.web.params.ChangeRenewalPlanParam;
import cn.veryai.arcreactor.web.params.ConfigureAutoRenewParam;
import cn.veryai.arcreactor.web.params.CreateLeaseParam;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import lombok.RequiredArgsConstructor;
import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.javadsl.AskPattern;
import org.apache.pekko.japi.function.Function;
import org.springframework.stereotype.Service;

/** Adapts rental requests and replies; lifecycle checks belong to LeaseActor. */
@Service
@RequiredArgsConstructor
public class LeaseService {
    private final PekkoRuntime pekkoRuntime;
    private final InstanceService instanceService;
    private final RentalViewRepo rentalViewRepo;
    private final TrialVoucherService trialVoucherService;
    private final HypervisorTypeRepo hypervisorTypeRepo;
    private final FlavorRepo flavorRepo;

    public CompletionStage<LeaseView.Created> create(CreateLeaseParam param) {
        if (!param.isPaymentValid()) throw new BaseException(ErrorCode.BAD_REQUEST);
        String userId = param.instance().getUserId();
        if (userId == null || userId.isBlank() || userId.length() > 255) {
            throw new BaseException(ErrorCode.BAD_REQUEST);
        }
        String leaseId = UUID.nameUUIDFromBytes((userId.length() + ":" + userId + param.requestId())
                .getBytes(StandardCharsets.UTF_8)).toString();
        return getState(leaseId).thenCompose(existing -> {
            if (existing.phase() != LeaseState.Phase.NEW) {
                if (!userId.equals(existing.userId()) || !param.requestId().equals(existing.requestId())) {
                    throw new BaseException(ErrorCode.CONFLICT);
                }
                // Duplicate creation reuses the persisted specification and credentials.
                return CompletableFuture.completedFuture(existing);
            }
            var spec = instanceService.prepareSpec(param.instance());
            TrialVoucherPayment trialVoucher;
            try {
                trialVoucher = trialVoucherPayment(param, spec);
            } catch (BaseException error) {
                // A concurrent retry may have created the same lease and locked its voucher after our NEW read.
                return getState(leaseId).thenApply(concurrent -> {
                    if (concurrent.phase() != LeaseState.Phase.NEW
                            && userId.equals(concurrent.userId()) && param.requestId().equals(concurrent.requestId())) {
                        return concurrent;
                    }
                    throw error;
                });
            }
            return AskPattern.<LeaseCommand, LeaseReply>ask(pekkoRuntime.leaseActor(leaseId), replyTo ->
                            new CreateLease(param.requestId(), spec, param.plan(), param.autoRenew(),
                                    trialVoucher, replyTo),
                            pekkoRuntime.getConfig().getAskTimeout(), pekkoRuntime.getActorSystem().scheduler())
                    .thenApply(result -> {
                        if (!result.accepted()) throw new BaseException(ErrorCode.CONFLICT);
                        return result.state();
                    });
        }).thenApply(created -> {
            var credentials = created.instanceSpec().cloudInit();
            return new LeaseView.Created(LeaseView.from(created), credentials.username(), credentials.password(),
                    credentials.jupyterToken());
        });
    }

    private TrialVoucherPayment trialVoucherPayment(CreateLeaseParam param, InstanceSpec spec) {
        if (param.trialVoucherId() == null) return null;
        var type = hypervisorTypeRepo.findById(spec.hypervisorType());
        var flavor = flavorRepo.findById(param.instance().getFlavorId());
        if (spec.gpuCount() <= 0 || type == null || type.getGpuType() == null || type.getGpuType().isBlank()
                || flavor == null || !Objects.equals(type.getGpuType(), flavor.getGpuType())) {
            throw new BaseException(ErrorCode.TRIAL_VOUCHER_GPU_TYPE_MISMATCH);
        }
        trialVoucherService.validateForLease(spec.share().userId(), param.trialVoucherId(),
                type.getGpuType(), param.hours());
        return new TrialVoucherPayment(param.trialVoucherId(), type.getGpuType(), param.hours());
    }

    public CompletionStage<LeaseView> get(String userId, String leaseId) {
        return getOwnedState(userId, leaseId).thenApply(LeaseView::from);
    }

    public List<LeaseView> list(String userId) {
        return rentalViewRepo.findLeasesByUser(userId).stream().map(LeaseView::from).toList();
    }

    public CompletionStage<LeaseView.Mutation> changeRenewalPlan(String userId, String leaseId, ChangeRenewalPlanParam param) {
        return submitMutation(userId, leaseId, replyTo -> new ChangeRenewalPlan(
                param.targetPeriodSeq(), param.expectedPlanRevision(), param.plan(), replyTo));
    }

    public CompletionStage<LeaseView.Mutation> configureAutoRenew(String userId, String leaseId, ConfigureAutoRenewParam param) {
        return submitMutation(userId, leaseId, replyTo -> new ConfigureAutoRenew(param.enabled(), replyTo));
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

    public CompletionStage<OrderView> getOrder(String userId, String orderId) {
        return AskPattern.<OrderCommand, OrderState>ask(pekkoRuntime.orderActor(orderId), GetOrderState::new,
                pekkoRuntime.getConfig().getAskTimeout(), pekkoRuntime.getActorSystem().scheduler())
                .thenApplyAsync(state -> {
                    if (!state.initialized() || !Objects.equals(userId, state.userId())) {
                        throw new BaseException(ErrorCode.RESOURCE_NOT_FOUND);
                    }
                    return OrderView.from(state, rentalViewRepo.findOrderPeriod(userId, orderId));
                }, pekkoRuntime.getBlockingExecutor());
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
                        .thenApply(reply -> new LeaseView.Mutation(
                                reply.accepted(), reply.error(), LeaseView.from(reply.state()))));
    }
}
