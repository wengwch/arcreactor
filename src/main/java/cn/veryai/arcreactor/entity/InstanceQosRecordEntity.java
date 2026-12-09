package cn.veryai.arcreactor.entity;

import cn.veryai.arcreactor.enums.InstanceQosPhase;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.Instant;
import lombok.Data;
import lombok.experimental.FieldNameConstants;

/** Service-registered QoS target history, including cancelled and expired records. */
@Data
@FieldNameConstants(innerTypeName = "F")
public class InstanceQosRecordEntity {
    private String id;
    private String instanceId;
    private InstanceQosPhase phase;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant expiresAt;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant switchedAt;
    private String replacedRecordId;
    private Integer parentMaxKbps;
    private Integer parentMaxBurstKbits;
    private Integer subMaxKbps;
    private Integer subMaxBurstKbits;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant createdAt;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant updatedAt;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant cancelledAt;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant expiredAt;
}
