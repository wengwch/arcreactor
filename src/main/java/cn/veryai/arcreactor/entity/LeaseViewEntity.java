package cn.veryai.arcreactor.entity;

import cn.veryai.arcreactor.actor.lease.model.LeaseState.Phase;
import cn.veryai.arcreactor.actor.lease.model.RentalPlan.Unit;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Data;

/** Query data maintained by concrete lease events; instance credentials stay in the journal. */
@Data
public class LeaseViewEntity {
    private String leaseId;
    private String userId;
    private Instant createdAt;
    private String trialVoucherId;
    private String gpuType;
    private Integer trialHours;
    private String trialOrderId;
    private Phase phase;
    private long periodSeq;
    private BigDecimal totalAmount;
    private String currentOrderId;
    private Unit currentPlanUnit;
    private Integer currentPlanQuantity;
    private BigDecimal currentAmount;
    private Instant currentStartsAt;
    private Instant currentEndsAt;
    private Instant lastPeriodEndsAt;
    private Unit renewalPlanUnit;
    private Integer renewalPlanQuantity;
    private long planRevision;
    private boolean autoRenew;
    private String pendingOrderId;
    private Unit pendingPlanUnit;
    private Integer pendingPlanQuantity;
    private Long pendingPlanRevision;
    private BigDecimal pendingAmount;
    private Instant pendingStartsAt;
    private String settlementOrderId;
    private BigDecimal settlementAmount;
    private BigDecimal settlementDeductAmount;
    private Instant terminatedAt;
    private Instant nextActionAt;
    private String error;
}
