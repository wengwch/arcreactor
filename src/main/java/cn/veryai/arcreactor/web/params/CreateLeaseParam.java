package cn.veryai.arcreactor.web.params;

import cn.veryai.arcreactor.actor.lease.model.RentalPlan;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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
    @Pattern(regexp = ".*\\S.*")
    @Schema(description = "首期优惠券 ID，当前仅支持一张体验券。券面 GPU 小时数须不低于规格的 GPU 数量。省略或传 null 时使用钱包支付。")
    private String couponId;
}
