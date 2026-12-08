package cn.veryai.arcreactor.web.params;

import cn.veryai.arcreactor.actor.lease.model.RentalPlan;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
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
    private RentalPlan plan;

    private boolean autoRenew;

    @Size(max = 255)
    private String trialVoucherId;

    @Positive
    private Integer hours;

    @AssertTrue(message = "Provide a plan, and both trialVoucherId and hours when using a first-period voucher")
    public boolean isPaymentValid() {
        if (plan == null) return false;
        if (trialVoucherId == null) return hours == null;
        return !trialVoucherId.isBlank() && hours != null && hours > 0;
    }
}
