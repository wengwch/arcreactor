package cn.veryai.arcreactor.entity;

import cn.veryai.arcreactor.enums.InstanceQosPhase;
import java.time.Instant;
import lombok.Data;
import lombok.experimental.FieldNameConstants;

/** Current QoS target registered by the service, independent of remote execution results. */
@Data
@FieldNameConstants(innerTypeName = "F")
public class InstanceCurrentQosEntity {
    private String id;
    private String instanceId;
    private String recordId;
    private InstanceQosPhase phase;
    private Instant expiresAt;
    private Instant switchedAt;
    private String replacedRecordId;
    private Instant createdAt;
    private Instant updatedAt;
}
