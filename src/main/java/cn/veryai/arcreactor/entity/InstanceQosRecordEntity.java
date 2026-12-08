package cn.veryai.arcreactor.entity;

import cn.veryai.arcreactor.actor.instance.model.InstanceQosUpdate;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.Instant;
import lombok.Data;
import lombok.experimental.FieldNameConstants;

/** Read-only QoS request history, including cancelled and expired records. */
@Data
@FieldNameConstants(innerTypeName = "F")
public class InstanceQosRecordEntity {
    private String instanceId;
    private String operationId;
    private InstanceQosUpdate.Phase phase;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant expiresAt;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant switchedAt;
    private String replacedQosId;
    private Integer parentMaxKbps;
    private Integer parentMaxBurstKbits;
    private Integer subMaxKbps;
    private Integer subMaxBurstKbits;
    private Integer expiryParentMaxKbps;
    private Integer expiryParentMaxBurstKbits;
    private Integer expirySubMaxKbps;
    private Integer expirySubMaxBurstKbits;
    private String failureMessage;
    private long resourceVersion;
    private boolean pending;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant createdAt;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant updatedAt;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant cancelledAt;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant expiredAt;
}
