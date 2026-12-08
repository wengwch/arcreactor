package cn.veryai.arcreactor.entity;

import cn.veryai.arcreactor.actor.instance.model.InstanceQosUpdate;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.Instant;
import lombok.Data;
import lombok.experimental.FieldNameConstants;

/** Read-only last successfully activated QoS and its expiry phase. */
@Data
@FieldNameConstants(innerTypeName = "F")
public class InstanceCurrentQosEntity {
    private String instanceId;
    private String operationId;
    private InstanceQosUpdate.Phase phase;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant expiresAt;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant switchedAt;
    private String replacedQosId;
    private long resourceVersion;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant createdAt;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant updatedAt;
}
