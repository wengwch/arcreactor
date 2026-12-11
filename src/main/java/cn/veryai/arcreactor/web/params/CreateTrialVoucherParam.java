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
    private int hours;

    @NotNull
    @Future
    @Schema(description = "过期时间，使用 ISO 8601 UTC 格式。", type = "string", format = "date-time",
        example = "2027-12-31T15:59:59.000Z")
    private Instant expiresAt;

    @NotBlank
    @Size(max = 255)
    private String userId;
}
