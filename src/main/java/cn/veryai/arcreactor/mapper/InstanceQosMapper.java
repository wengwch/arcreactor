package cn.veryai.arcreactor.mapper;

import cn.veryai.arcreactor.actor.instance.model.InstanceQosUpdate;
import cn.veryai.arcreactor.actor.instance.model.PortBandwidthLimit;
import cn.veryai.arcreactor.actor.instance.model.PreparedNetwork;
import cn.veryai.arcreactor.entity.InstanceCurrentQosEntity;
import cn.veryai.arcreactor.entity.InstanceQosRecordEntity;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface InstanceQosMapper {
    List<InstanceQosRecordEntity> findHistoryByInstanceId(@Param("instanceId") String instanceId);

    InstanceCurrentQosEntity findCurrentByInstanceId(@Param("instanceId") String instanceId);

    InstanceQosRecordEntity findRecordForUpdate(@Param("instanceId") String instanceId,
            @Param("operationId") String operationId);

    List<InstanceQosRecordEntity> findPendingByInstanceId(@Param("instanceId") String instanceId);

    List<String> findTrackedInstanceIds(@Param("afterInstanceId") String afterInstanceId, @Param("limit") int limit);

    int cancelOutstanding(@Param("instanceId") String instanceId,
            @Param("version") long version, @Param("updatedAt") Instant updatedAt);

    int cancelReplaced(@Param("instanceId") String instanceId, @Param("operationId") String operationId,
            @Param("switchedAt") Instant switchedAt, @Param("version") long version,
            @Param("updatedAt") Instant updatedAt);

    int insertRequested(@Param("instanceId") String instanceId, @Param("update") InstanceQosUpdate update,
            @Param("expiresAt") Instant expiresAt, @Param("version") long version,
            @Param("updatedAt") Instant updatedAt);

    int upsertCurrent(@Param("instanceId") String instanceId, @Param("update") InstanceQosUpdate update,
            @Param("expiresAt") Instant expiresAt, @Param("switchedAt") Instant switchedAt,
            @Param("replacedQosId") String replacedQosId, @Param("version") long version,
            @Param("updatedAt") Instant updatedAt);

    int activateRecord(@Param("instanceId") String instanceId, @Param("update") InstanceQosUpdate update,
            @Param("switchedAt") Instant switchedAt, @Param("replacedQosId") String replacedQosId,
            @Param("version") long version, @Param("updatedAt") Instant updatedAt);

    int updateRecord(@Param("instanceId") String instanceId, @Param("update") InstanceQosUpdate update,
            @Param("phase") InstanceQosUpdate.Phase phase, @Param("version") long version,
            @Param("updatedAt") Instant updatedAt);

    int updateCurrent(@Param("instanceId") String instanceId, @Param("update") InstanceQosUpdate update,
            @Param("phase") InstanceQosUpdate.Phase phase, @Param("version") long version,
            @Param("updatedAt") Instant updatedAt);

    int deleteCurrent(@Param("instanceId") String instanceId, @Param("operationId") String operationId,
            @Param("version") long version);

    int markAcknowledged(@Param("instanceId") String instanceId, @Param("operationId") String operationId,
            @Param("version") long version);

    int rejectRequested(@Param("instanceId") String instanceId, @Param("operationId") String operationId,
            @Param("expectedVersion") long expectedVersion, @Param("failure") String failure,
            @Param("updatedAt") Instant updatedAt);

    int rejectCurrent(@Param("instanceId") String instanceId, @Param("operationId") String operationId,
            @Param("expectedVersion") long expectedVersion, @Param("updatedAt") Instant updatedAt);

    int beginReset(@Param("instanceId") String instanceId, @Param("operationId") String operationId,
            @Param("parentPort") PortBandwidthLimit parentPort, @Param("subPort") PortBandwidthLimit subPort,
            @Param("expectedVersion") long expectedVersion, @Param("updatedAt") Instant updatedAt);

    int updateResources(@Param("instanceId") String instanceId, @Param("network") PreparedNetwork network,
            @Param("version") long version);
}
