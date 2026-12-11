package cn.veryai.arcreactor.web.params;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import lombok.Data;

@Data
public class SetHypervisorMaintenancePlanParam {
    @NotNull
    @Schema(description = "预计维护时间，使用 ISO 8601 UTC 格式。", type = "string", format = "date-time",
        example = "2026-12-11T08:00:00.000Z")
    private Instant expectedMaintenanceTime;
}
