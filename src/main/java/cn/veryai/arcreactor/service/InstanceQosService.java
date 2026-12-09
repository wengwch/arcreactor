package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.actor.PekkoRuntime;
import cn.veryai.arcreactor.actor.instance.command.GetInstanceState;
import cn.veryai.arcreactor.actor.instance.command.UpdateInstanceQos;
import cn.veryai.arcreactor.actor.instance.command.WorkflowCommand;
import cn.veryai.arcreactor.actor.instance.model.InstancePhase;
import cn.veryai.arcreactor.actor.instance.model.InstanceWorkflowState;
import cn.veryai.arcreactor.actor.instance.model.PortBandwidthLimit;
import cn.veryai.arcreactor.config.InstanceCreationProperties;
import cn.veryai.arcreactor.entity.InstanceCurrentQosEntity;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.mapper.InstanceQosMapper;
import cn.veryai.arcreactor.vo.InstanceMutationResult;
import cn.veryai.arcreactor.web.params.UpdateInstanceQosParam;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.apache.pekko.actor.typed.javadsl.AskPattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Registers QoS targets before dispatch; execution outcomes do not change the business records. */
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
        PortBandwidthLimit parentPort = param.getParentPort() == null ? null : param.getParentPort().toLimit();
        PortBandwidthLimit subPort = param.getSubPort() == null ? null : param.getSubPort().toLimit();
        return getState(instanceId).thenCompose(state -> {
            if (state.phase() != InstancePhase.ACTIVE || state.hasPendingOperation()) {
                throw new BaseException(ErrorCode.INSTANCE_MUTATION_REJECTED);
            }
            String recordId = UUID.randomUUID().toString();
            return database(() -> {
                InstanceCurrentQosEntity current = mapper.findCurrentForUpdate(instanceId);
                String currentId = current == null ? UUID.randomUUID().toString() : current.getId();
                String replacedRecordId = current == null ? null : current.getRecordId();
                Instant switchedAt = Instant.now();
                mapper.insertRecord(recordId, instanceId, parentPort, subPort, param.getExpiresAt(),
                        switchedAt, replacedRecordId);
                if (replacedRecordId != null) {
                    mapper.cancelRecord(instanceId, replacedRecordId, switchedAt);
                }
                mapper.upsertCurrent(currentId, instanceId, recordId, param.getExpiresAt(), switchedAt, replacedRecordId);
                return recordId;
            }).thenApply(savedRecordId -> {
                dispatch(instanceId, savedRecordId, parentPort, subPort, state.version());
                return new InstanceMutationResult(savedRecordId);
            });
        });
    }

    /** Expires registered targets or removes them after confirmed network deletion. */
    public CompletionStage<Void> expire(String instanceId) {
        return getState(instanceId).thenCompose(state -> {
            boolean deleted = qosResourcesDeleted(state);
            if (!deleted && (state.phase() != InstancePhase.ACTIVE || state.hasPendingOperation())) {
                return CompletableFuture.completedFuture(null);
            }
            PortBandwidthLimit parentPort = creationProperties.getParentPortBandwidthLimit();
            PortBandwidthLimit subPort = creationProperties.getSubPortBandwidthLimit();
            return database(() -> {
                InstanceCurrentQosEntity current = mapper.findCurrentForUpdate(instanceId);
                if (current == null) return false;
                Instant now = Instant.now();
                if (deleted) {
                    mapper.cancelRecord(instanceId, current.getRecordId(), now);
                    mapper.deleteCurrent(instanceId, current.getRecordId());
                    return false;
                }
                if (current.getExpiresAt().isAfter(now)) return false;
                mapper.expireRecord(instanceId, current.getRecordId(), now);
                mapper.deleteCurrent(instanceId, current.getRecordId());
                return true;
            }).thenAccept(reset -> {
                // Reset is a separate execution and does not create a new business history record.
                if (reset) dispatch(instanceId, UUID.randomUUID().toString(), parentPort, subPort, state.version());
            });
        });
    }

    private void dispatch(String instanceId, String operationId, PortBandwidthLimit parentPort,
            PortBandwidthLimit subPort, long expectedVersion) {
        // The database transaction has committed. Sending the command completes the service operation.
        runtime.instanceActor(instanceId).tell(new UpdateInstanceQos(operationId, parentPort, subPort,
                expectedVersion, runtime.getActorSystem().ignoreRef()));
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

    private static boolean qosResourcesDeleted(InstanceWorkflowState state) {
        return state.networkPreparation() == null || state.phase() == InstancePhase.DELETED
                || state.networkPreparation().deleted();
    }
}
