package cn.veryai.arcreactor.web.params;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record CreateTrialVoucherParam(
        @NotBlank @Size(max = 255) String name,
        @Size(max = 65535) String description,
        @NotBlank @Size(max = 255) String gpuType,
        @Positive int hours,
        @NotNull @Future Instant expiresAt,
        @NotBlank @Size(max = 255) String userId) {}
