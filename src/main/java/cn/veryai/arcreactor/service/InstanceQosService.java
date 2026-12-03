package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.actor.PekkoRuntime;
import cn.veryai.arcreactor.actor.instance.command.AcknowledgeInstanceQos;
import cn.veryai.arcreactor.actor.instance.command.GetInstanceState;
import cn.veryai.arcreactor.actor.instance.command.UpdateInstanceQos;
import cn.veryai.arcreactor.actor.instance.command.WorkflowCommand;
import cn.veryai.arcreactor.actor.instance.model.InstancePhase;
import cn.veryai.arcreactor.actor.instance.model.InstanceQosUpdate;
import cn.veryai.arcreactor.actor.instance.model.InstanceQosUpdate.Phase;
import cn.veryai.arcreactor.actor.instance.model.InstanceWorkflowState;
import cn.veryai.arcreactor.actor.instance.model.PortBandwidthLimit;
import cn.veryai.arcreactor.actor.instance.reply.InstanceMutationReply;
import cn.veryai.arcreactor.config.InstanceCreationProperties;
import cn.veryai.arcreactor.entity.InstanceCurrentQosEntity;
import cn.veryai.arcreactor.entity.InstanceQosRecordEntity;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.mapper.InstanceQosMapper;
import cn.veryai.arcreactor.vo.InstanceMutationResult;
import cn.veryai.arcreactor.web.params.UpdateInstanceQosParam;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pekko.actor.typed.javadsl.AskPattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Submits durable QoS requests and commits confirmed results before acknowledging the actor. */
@Slf4j
@Service
@RequiredArgsConstructor
public class InstanceQosService {
    private final PekkoRuntime runtime;
    private final InstanceQosMapper mapper;
    private final InstanceCreationProperties creationProperties;
    private final PlatformTransactionManager transactionManager;

    public CompletionStage<InstanceMutationResult> update(String instanceId, UpdateInstanceQosParam param) {
        if (param.getParentPort() == null && param.getSubPort() == null) {
            return CompletableFuture.completedFuture(new InstanceMutationResult(null));
        }
        return readyState(instanceId).thenCompose(state -> {
            if (state.phase() != InstancePhase.ACTIVE || state.hasPendingOperation()) {
                throw new BaseException(ErrorCode.INSTANCE_MUTATION_REJECTED);
            }
            InstanceQosUpdate intent = new InstanceQosUpdate(UUID.randomUUID().toString(), Phase.UPDATING,
                    param.getParentPort() == null ? null : param.getParentPort().toLimit(),
                    param.getSubPort() == null ? null : param.getSubPort().toLimit(), null,
                    param.getExpiresAt().toInstant(), state.version(), null, null);
            return database(() -> {
                mapper.insertRequested(instanceId, intent, intent.expiresAt(), intent.version(), Instant.now());
                return intent;
            }).thenCompose(saved -> submit(instanceId, saved));
        });
    }

    /** Also discovers completed work after a lost reply, process restart, or database failure. */
    public CompletionStage<Void> reconcile(String instanceId) {
        return getState(instanceId).thenCompose(state -> {
            InstanceQosUpdate pending = state.pendingQos();
            if (pending != null) {
                return pending.phase() == Phase.UPDATING
                        ? CompletableFuture.completedFuture(null) : saveAndAcknowledge(instanceId, state);
            }
            return database(() -> {
                InstanceCurrentQosEntity current = mapper.findCurrentByInstanceId(instanceId);
                // Network deletion retains resource IDs in the actor but clears its active QoS record.
                if (state.phase() == InstancePhase.DELETED || state.networkPreparation() == null
                        || (state.activeQos() == null && (current != null || state.phase().isDeleting()
                                || state.phase() == InstancePhase.DELETE_FAILED))) {
                    mapper.cancelOutstanding(instanceId, state.version(), Instant.now());
                    mapper.deleteCurrent(instanceId, null, state.version());
                    return new Reconciliation(null, null);
                }
                // Initial limits and subsequent changes have a separate version from the instance projection.
                mapper.updateResources(instanceId, state.networkPreparation().resources(), state.version());
                InstanceQosRecordEntity request = null;
                for (InstanceQosRecordEntity record : mapper.findPendingByInstanceId(instanceId)) {
                    if (record.getPhase() == Phase.UPDATING || record.getPhase() == Phase.EXPIRING) {
                        if (request == null) request = record;
                    } else if (record.getResourceVersion() < state.version()) {
                        // The actor has already consumed the acknowledgement; only its reply was lost.
                        mapper.markAcknowledged(instanceId, record.getOperationId(), record.getResourceVersion());
                    }
                }
                return new Reconciliation(request, current);
            }).thenCompose(plan -> {
                if (plan.request() != null) return submit(instanceId, intent(plan.request())).thenApply(ignored -> null);
                InstanceCurrentQosEntity current = plan.current();
                if (current == null || current.getExpiresAt().toInstant().isAfter(Instant.now())
                        || state.phase() != InstancePhase.ACTIVE || state.hasPendingOperation()) {
                    return CompletableFuture.completedFuture(null);
                }
                return reset(instanceId, state, current);
            });
        });
    }

    private CompletionStage<InstanceWorkflowState> readyState(String instanceId) {
        return getState(instanceId).thenCompose(state -> {
            if (state.pendingQos() != null && state.pendingQos().phase() != Phase.UPDATING) {
                return saveAndAcknowledge(instanceId, state).thenCompose(ignored -> getState(instanceId));
            }
            return CompletableFuture.completedFuture(state);
        });
    }

    private CompletionStage<Void> reset(String instanceId, InstanceWorkflowState state,
            InstanceCurrentQosEntity current) {
        if (state.activeQos() == null || !current.getOperationId().equals(state.activeQos().operationId())) {
            return CompletableFuture.completedFuture(null);
        }
        InstanceQosUpdate intent = new InstanceQosUpdate(current.getOperationId(), Phase.UPDATING,
                creationProperties.getParentPortBandwidthLimit(), creationProperties.getSubPortBandwidthLimit(),
                null, null, state.version(), null, null);
        return database(() -> {
            Instant now = Instant.now();
            int changed = mapper.beginReset(instanceId, intent.operationId(), intent.parentPort(), intent.subPort(),
                    intent.version(), now);
            if (changed != 0) mapper.updateCurrent(instanceId, intent, Phase.EXPIRING, intent.version(), now);
            return changed != 0;
        }).thenCompose(changed -> changed ? submit(instanceId, intent).thenApply(ignored -> null)
                : CompletableFuture.completedFuture(null));
    }

    private CompletionStage<InstanceMutationResult> submit(String instanceId, InstanceQosUpdate intent) {
        return AskPattern.<WorkflowCommand, InstanceMutationReply>ask(runtime.instanceActor(instanceId),
                replyTo -> new UpdateInstanceQos(intent.operationId(), intent.parentPort(), intent.subPort(),
                        intent.expiresAt(), intent.expiresAt() == null ? intent.operationId() : null,
                        intent.version(), replyTo), runtime.getConfig().getAskTimeout(),
                runtime.getActorSystem().scheduler()).handle((reply, error) -> {
                    if (error != null) throw mutationError(error);
                    if (reply == null) throw new BaseException(ErrorCode.INSTANCE_MUTATION_UNCONFIRMED);
                    return reply;
                }).thenCompose(reply -> {
                    if (!reply.accepted()) {
                        return database(() -> {
                            Instant now = Instant.now();
                            mapper.rejectRequested(instanceId, intent.operationId(), intent.version(), reply.detail(), now);
                            if (intent.expiresAt() == null) {
                                mapper.rejectCurrent(instanceId, intent.operationId(), intent.version(), now);
                            }
                            return new InstanceMutationResult(intent.operationId());
                        }).thenApply(ignored -> {
                            throw new BaseException(ErrorCode.INSTANCE_MUTATION_REJECTED);
                        });
                    }
                    // Completion may still be in flight. The scheduled reconciliation is the durable fallback.
                    getState(instanceId).thenCompose(state -> state.pendingQos() != null
                                    && state.pendingQos().phase() != Phase.UPDATING
                            ? saveAndAcknowledge(instanceId, state) : CompletableFuture.completedFuture(null))
                            .whenComplete((ignored, error) -> {
                                if (error != null) log.warn("QoS result persistence will be retried: instanceId={}", instanceId, error);
                            });
                    return CompletableFuture.completedFuture(new InstanceMutationResult(intent.operationId()));
                });
    }

    private CompletionStage<Void> saveAndAcknowledge(String instanceId, InstanceWorkflowState state) {
        InstanceQosUpdate result = state.pendingQos();
        return database(() -> {
            InstanceQosRecordEntity record = mapper.findRecordForUpdate(instanceId, result.operationId());
            if (record == null) throw new IllegalStateException("QoS request is missing: " + result.operationId());
            if (record.getResourceVersion() < result.version()) {
                if (result.expiresAt() == null) {
                    Phase phase = result.phase() == Phase.READY ? Phase.EXPIRED : Phase.EXPIRY_FAILED;
                    mapper.updateRecord(instanceId, result, phase, result.version(), result.completedAt());
                    if (phase == Phase.EXPIRED) {
                        mapper.deleteCurrent(instanceId, result.operationId(), result.version());
                    } else {
                        mapper.updateCurrent(instanceId, result, phase, result.version(), result.completedAt());
                    }
                } else if (result.phase() == Phase.READY) {
                    if (result.replacedQosId() != null) {
                        mapper.cancelReplaced(instanceId, result.replacedQosId(), result.completedAt(),
                                result.version(), result.completedAt());
                    }
                    mapper.activateRecord(instanceId, result, result.completedAt(), result.replacedQosId(),
                            result.version(), result.completedAt());
                    mapper.upsertCurrent(instanceId, result, result.expiresAt(), result.completedAt(),
                            result.replacedQosId(), result.version(), result.completedAt());
                } else {
                    mapper.updateRecord(instanceId, result, Phase.FAILED, result.version(), result.completedAt());
                }
                if (result.phase() == Phase.READY) {
                    mapper.updateResources(instanceId, state.networkPreparation().resources(), result.version());
                }
            }
            return null;
        }).thenCompose(ignored -> AskPattern.<WorkflowCommand, InstanceMutationReply>ask(
                runtime.instanceActor(instanceId),
                replyTo -> new AcknowledgeInstanceQos(result.operationId(), result.version(), replyTo),
                runtime.getConfig().getAskTimeout(), runtime.getActorSystem().scheduler()))
                .thenCompose(reply -> {
                    if (!reply.accepted()) throw new BaseException(ErrorCode.INSTANCE_MUTATION_UNCONFIRMED);
                    return database(() -> {
                        mapper.markAcknowledged(instanceId, result.operationId(), result.version());
                        return null;
                    });
                });
    }

    private CompletionStage<InstanceWorkflowState> getState(String instanceId) {
        return AskPattern.<WorkflowCommand, InstanceWorkflowState>ask(runtime.instanceActor(instanceId),
                GetInstanceState::new, runtime.getConfig().getAskTimeout(), runtime.getActorSystem().scheduler())
                .thenApply(state -> {
                    if (state.requestId() == null) throw new BaseException(ErrorCode.RESOURCE_NOT_FOUND);
                    return state;
                });
    }

    private <T> CompletionStage<T> database(Supplier<T> action) {
        return CompletableFuture.supplyAsync(
                () -> new TransactionTemplate(transactionManager).execute(status -> action.get()),
                runtime.getBlockingExecutor());
    }

    private static InstanceQosUpdate intent(InstanceQosRecordEntity record) {
        boolean reset = record.getPhase() == Phase.EXPIRING;
        return new InstanceQosUpdate(record.getOperationId(), Phase.UPDATING,
                limit(reset ? record.getExpiryParentMaxKbps() : record.getParentMaxKbps(),
                        reset ? record.getExpiryParentMaxBurstKbits() : record.getParentMaxBurstKbits()),
                limit(reset ? record.getExpirySubMaxKbps() : record.getSubMaxKbps(),
                        reset ? record.getExpirySubMaxBurstKbits() : record.getSubMaxBurstKbits()),
                null, reset ? null : record.getExpiresAt().toInstant(), record.getResourceVersion(), null, null);
    }

    private static PortBandwidthLimit limit(Integer maxKbps, Integer maxBurstKbits) {
        return maxKbps == null ? null : new PortBandwidthLimit(maxKbps, maxBurstKbits);
    }

    private static BaseException mutationError(Throwable error) {
        Throwable cause = error;
        while ((cause instanceof CompletionException || cause instanceof ExecutionException) && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return new BaseException(cause instanceof TimeoutException
                ? ErrorCode.INSTANCE_MUTATION_TIMEOUT : ErrorCode.INSTANCE_MUTATION_UNCONFIRMED, cause);
    }

    private record Reconciliation(InstanceQosRecordEntity request, InstanceCurrentQosEntity current) {}
}
