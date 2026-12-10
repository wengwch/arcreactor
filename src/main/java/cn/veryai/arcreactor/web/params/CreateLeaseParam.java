package cn.veryai.arcreactor.web.params;

import cn.veryai.arcreactor.actor.lease.model.RentalPlan;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateLeaseParam {
    @NotBlank
    @Size(max = 128)
    private String requestId;

    private String userId;

    @NotNull
    @Valid
    private CreateInstanceParam instance;

    @NotNull
    private RentalPlan.Unit unit;

    private boolean autoRenew;

    @Size(max = 255)
    private String trialVoucherId;

    @AssertTrue(message = "Provide a unit; trialVoucherId must be non-blank when supplied")
    public boolean isPaymentValid() {
        return unit != null && (trialVoucherId == null || !trialVoucherId.isBlank());
    }
}
