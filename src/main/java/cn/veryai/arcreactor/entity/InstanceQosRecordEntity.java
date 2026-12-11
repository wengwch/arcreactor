package cn.veryai.arcreactor.entity;

import cn.veryai.arcreactor.enums.InstanceQosPhase;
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
    private Instant expiresAt;
    private Instant switchedAt;
    private String replacedRecordId;
    private Integer parentMaxMbps;
    private Integer parentMaxBurstMbits;
    private Integer subMaxMbps;
    private Integer subMaxBurstMbits;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant cancelledAt;
    private Instant expiredAt;
}
