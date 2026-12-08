package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.actor.lease.model.LeaseState;
import cn.veryai.arcreactor.actor.lease.model.RentalPlan;
import cn.veryai.arcreactor.actor.order.model.TrialVoucherPayment;
import cn.veryai.arcreactor.entity.LeaseViewEntity;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

/** Public rental status excludes the persisted instance credentials. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LeaseView {
    private String leaseId;
    private String userId;
    private LeaseState.Phase phase;
    private long periodSeq;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant lastPeriodEndsAt;
    private RentalPlan renewalPlan;
    private long planRevision;
    private boolean autoRenew;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant terminatedAt;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant nextActionAt;
    private boolean settled;
    private String error;
    private TrialVoucherPayment trialVoucher;
    private String trialOrderId;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant createdAt;

    public static LeaseView from(LeaseState state) {
        return from(state, state.createdAt());
    }

    public static LeaseView from(LeaseState state, Instant createdAt) {
        return new LeaseView(state.leaseId(), state.userId(), state.phase(), state.periodSeq(),
                state.lastPeriodEndsAt(), state.renewalPlan(), state.planRevision(), state.autoRenew(),
                state.terminatedAt(), state.nextActionAt(), state.settled(), state.error(),
                state.trialVoucher(), state.trialOrderId(), createdAt);
    }

    public static LeaseView from(LeaseViewEntity view) {
        RentalPlan renewalPlan = new RentalPlan(view.getRenewalPlanUnit(), view.getRenewalPlanQuantity());
        boolean settled = (view.getPhase() == LeaseState.Phase.TERMINATING || view.getPhase() == LeaseState.Phase.TERMINATED)
                && view.getCurrentOrderId() == null
                && view.getPendingOrderId() == null
                && view.getSettlementOrderId() == null;
        return new LeaseView(view.getLeaseId(), view.getUserId(), view.getPhase(), view.getPeriodSeq(),
                view.getLastPeriodEndsAt(), renewalPlan, view.getPlanRevision(), view.isAutoRenew(), view.getTerminatedAt(),
                view.getNextActionAt(), settled, view.getError(), view.getTrialVoucherId() == null ? null
                        : new TrialVoucherPayment(view.getTrialVoucherId(), view.getGpuType(), view.getTrialHours()),
                view.getTrialOrderId(), view.getCreatedAt());
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class WithInstance {
        @JsonUnwrapped
        private LeaseView lease;
        private InstanceView instance;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Created {
        private LeaseView lease;
        private String username;
        @ToString.Exclude
        private String password;
        @ToString.Exclude
        private String jupyterToken;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Mutation {
        private boolean accepted;
        private String error;
        private LeaseView lease;
    }
}
