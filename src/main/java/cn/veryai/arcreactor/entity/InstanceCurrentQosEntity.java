package cn.veryai.arcreactor.entity;

import cn.veryai.arcreactor.enums.InstanceQosPhase;
import com.fasterxml.jackson.annotation.JsonFormat;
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
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant expiresAt;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant switchedAt;
    private String replacedRecordId;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant createdAt;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant updatedAt;
}
