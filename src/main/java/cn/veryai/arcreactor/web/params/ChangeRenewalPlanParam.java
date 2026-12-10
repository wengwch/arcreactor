package cn.veryai.arcreactor.web.params;

import cn.veryai.arcreactor.actor.lease.model.RentalPlan;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ChangeRenewalPlanParam {
    @NotNull
    private RentalPlan.Unit unit;
}
