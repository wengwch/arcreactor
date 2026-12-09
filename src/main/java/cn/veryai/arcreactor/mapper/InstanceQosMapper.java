package cn.veryai.arcreactor.mapper;

import cn.veryai.arcreactor.actor.instance.model.PortBandwidthLimit;
import cn.veryai.arcreactor.entity.InstanceCurrentQosEntity;
import cn.veryai.arcreactor.entity.InstanceQosRecordEntity;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface InstanceQosMapper {
    List<InstanceQosRecordEntity> findHistoryByInstanceId(@Param("instanceId") String instanceId);

    InstanceQosRecordEntity findRecordForUpdate(@Param("instanceId") String instanceId,
            @Param("recordId") String recordId);

    InstanceCurrentQosEntity findCurrentByInstanceId(@Param("instanceId") String instanceId);

    InstanceCurrentQosEntity findCurrentForUpdate(@Param("instanceId") String instanceId);

    List<String> findTrackedInstanceIds(@Param("afterInstanceId") String afterInstanceId, @Param("limit") int limit);

    int insertRecord(@Param("id") String id, @Param("instanceId") String instanceId,
            @Param("parentPort") PortBandwidthLimit parentPort, @Param("subPort") PortBandwidthLimit subPort,
            @Param("expiresAt") Instant expiresAt, @Param("switchedAt") Instant switchedAt,
            @Param("replacedRecordId") String replacedRecordId);

    int upsertCurrent(@Param("id") String id, @Param("instanceId") String instanceId,
            @Param("recordId") String recordId,
            @Param("expiresAt") Instant expiresAt, @Param("switchedAt") Instant switchedAt,
            @Param("replacedRecordId") String replacedRecordId);

    int cancelRecord(@Param("instanceId") String instanceId, @Param("recordId") String recordId,
            @Param("updatedAt") Instant updatedAt);

    int expireRecord(@Param("instanceId") String instanceId, @Param("recordId") String recordId,
            @Param("updatedAt") Instant updatedAt);

    int deleteCurrent(@Param("instanceId") String instanceId, @Param("recordId") String recordId);
}
