package cn.veryai.arcreactor.web.params;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Set;
import lombok.Data;

@Data
public class CreateTrialVoucherParam {
    @NotBlank
    @Size(max = 255)
    private String name;

    @Size(max = 65535)
    private String description;

    private Set<String> gpuType;

    @Positive
    @Schema(description = "券面额度，单位为 GPU 小时。首期分钟数按额度乘以 60 再除以 GPU 数量，向上取整。")
    private int hours;

    @Schema(description = "生效时间，使用 ISO 8601 UTC 格式。省略时从发券时刻生效。", type = "string", format = "date-time",
        example = "2027-01-01T00:00:00Z")
    private Instant validFrom;

    @NotNull
    @Future
    @Schema(description = "过期时间，须晚于当前时间和生效时间，使用 ISO 8601 UTC 格式。", type = "string", format = "date-time",
        example = "2027-12-31T15:59:59.000Z")
    private Instant expiresAt;

    @NotBlank
    @Size(max = 255)
    private String userId;
}
