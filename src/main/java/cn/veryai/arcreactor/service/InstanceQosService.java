package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.actor.PekkoRuntime;
import cn.veryai.arcreactor.actor.instance.command.GetInstanceState;
import cn.veryai.arcreactor.actor.instance.command.UpdateInstanceQos;
import cn.veryai.arcreactor.actor.instance.command.WorkflowCommand;
import cn.veryai.arcreactor.actor.instance.model.InstancePhase;
import cn.veryai.arcreactor.actor.instance.model.InstanceWorkflowState;
import cn.veryai.arcreactor.actor.instance.model.PortBandwidthLimit;
import cn.veryai.arcreactor.config.InstanceCreationProperties;
import cn.veryai.arcreactor.config.InstanceQosProperties;
import cn.veryai.arcreactor.entity.InstanceCurrentQosEntity;
import cn.veryai.arcreactor.entity.InstanceQosRecordEntity;
import cn.veryai.arcreactor.entity.InstanceViewEntity;
import cn.veryai.arcreactor.entity.LeaseViewEntity;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.mapper.InstanceQosMapper;
import cn.veryai.arcreactor.repo.RentalViewRepo;
import cn.veryai.arcreactor.vo.InstanceMutationResult;
import cn.veryai.arcreactor.web.params.UpdateInstanceQosParam;
import java.time.Instant;
import java.util.Objects;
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
    private final InstanceQueryService instanceQueryService;
    private final RentalViewRepo rentalViewRepo;
    private final InstanceCreationProperties creationProperties;
    private final InstanceQosProperties qosProperties;
    private final PlatformTransactionManager transactionManager;

    public CompletionStage<InstanceMutationResult> update(String userId, String instanceId, UpdateInstanceQosParam param) {
        InstanceViewEntity instance = instanceQueryService.get(userId, instanceId);
        if (instance.getPhase() != InstancePhase.ACTIVE) {
            throw new BaseException(ErrorCode.INSTANCE_QOS_REQUIRES_ACTIVE);
        }
        return getState(instanceId).thenCompose(state -> {
            if (!Objects.equals(userId, state.userId())) {
                throw new BaseException(ErrorCode.RESOURCE_NOT_FOUND);
            }
            if (param.getParentPort() == null && param.getSubPort() == null) {
                return CompletableFuture.completedFuture(new InstanceMutationResult(null));
            }
            if (state.phase() != InstancePhase.ACTIVE || state.hasPendingOperation()) {
                throw new BaseException(ErrorCode.INSTANCE_MUTATION_REJECTED);
            }
            Instant expiresAt = param.getExpiresAt();
            if (expiresAt == null) {
                throw new BaseException(ErrorCode.INSTANCE_QOS_EXPIRY_REQUIRED);
            }
            PortBandwidthLimit parentPort = normalizeLimit(param.getParentPort(), qosProperties.getParentPort());
            PortBandwidthLimit subPort = normalizeLimit(param.getSubPort(), qosProperties.getSubPort());
            String recordId = UUID.randomUUID().toString();
            return database(() -> {
                validateExpiry(userId, instanceId, expiresAt);
                InstanceCurrentQosEntity current = mapper.findCurrentForUpdate(instanceId);
                InstanceQosRecordEntity currentRecord = current == null ? null
                        : mapper.findRecordForUpdate(instanceId, current.getRecordId());
                if (current != null && currentRecord == null) {
                    throw new BaseException(ErrorCode.INSTANCE_QOS_CURRENT_INVALID);
                }
                validateBandwidth(parentPort,
                        currentRecord == null || currentRecord.getParentMaxMbps() == null
                                ? instance.getParentMaxMbps() : currentRecord.getParentMaxMbps());
                validateBandwidth(subPort,
                        currentRecord == null || currentRecord.getSubMaxMbps() == null
                                ? instance.getSubMaxMbps() : currentRecord.getSubMaxMbps());
                String currentId = current == null ? UUID.randomUUID().toString() : current.getId();
                String replacedRecordId = current == null ? null : current.getRecordId();
                Instant switchedAt = Instant.now();
                mapper.insertRecord(recordId, instanceId, parentPort, subPort, expiresAt,
                        switchedAt, replacedRecordId);
                if (replacedRecordId != null) {
                    mapper.cancelRecord(instanceId, replacedRecordId, switchedAt);
                }
                mapper.upsertCurrent(currentId, instanceId, recordId, expiresAt, switchedAt, replacedRecordId);
                return recordId;
            }).thenApply(savedRecordId -> {
                dispatch(instanceId, savedRecordId, parentPort, subPort, state.stateVersion());
                return new InstanceMutationResult(savedRecordId);
            });
        });
    }

    private static PortBandwidthLimit normalizeLimit(UpdateInstanceQosParam.BandwidthLimitParam port,
            InstanceQosProperties.BandwidthRange range) {
        if (port == null) return null;
        PortBandwidthLimit limit = port.toLimit();
        int maxMbps = limit.maxMbps() / 20 * 20;
        if (maxMbps < range.getMinMbps() || maxMbps > range.getMaxMbps()) {
            throw new BaseException(ErrorCode.INSTANCE_QOS_BANDWIDTH_OUT_OF_RANGE,
                    range.getMinMbps(), range.getMaxMbps());
        }
        return PortBandwidthLimit.fromMaxMbps(maxMbps);
    }

    private void validateExpiry(String userId, String instanceId, Instant expiresAt) {
        // Lease-backed instances use the lease ID as their instance ID.
        LeaseViewEntity lease = rentalViewRepo.findLeaseByUserAndId(userId, instanceId);
        if (lease == null) return;
        Instant instanceExpiresAt = lease.getCurrentEndsAt() != null
                ? lease.getCurrentEndsAt() : lease.getLastPeriodEndsAt();
        if (instanceExpiresAt != null && expiresAt.isAfter(instanceExpiresAt)) {
            throw new BaseException(ErrorCode.INSTANCE_QOS_EXPIRY_EXCEEDS_INSTANCE);
        }
    }

    private static void validateBandwidth(PortBandwidthLimit target, Integer currentMaxMbps) {
        if (target == null) return;
        if (currentMaxMbps == null || currentMaxMbps < 0 || currentMaxMbps > PortBandwidthLimit.MAX_MEGABITS) {
            throw new BaseException(ErrorCode.INSTANCE_QOS_CURRENT_INVALID);
        }
        if (target.maxMbps() < currentMaxMbps) {
            throw new BaseException(ErrorCode.INSTANCE_QOS_BANDWIDTH_DECREASE_NOT_ALLOWED);
        }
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
                if (reset) dispatch(instanceId, UUID.randomUUID().toString(), parentPort, subPort, state.stateVersion());
            });
        });
    }

    private void dispatch(String instanceId, String operationId, PortBandwidthLimit parentPort,
            PortBandwidthLimit subPort, long stateVersion) {
        // The database transaction has committed. Sending the command completes the service operation.
        runtime.instanceActor(instanceId).tell(new UpdateInstanceQos(operationId, parentPort, subPort,
                stateVersion, runtime.getActorSystem().ignoreRef()));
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
