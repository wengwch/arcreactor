package cn.veryai.arcreactor.web.params;

import cn.veryai.arcreactor.actor.lease.model.RentalPlan;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

@Data
public class ChangeRenewalPlanParam {
    @Positive
    private long targetPeriodSeq;

    @Positive
    private long expectedPlanRevision;

    @NotNull
    private RentalPlan plan;
}
