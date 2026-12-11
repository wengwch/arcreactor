package cn.veryai.arcreactor.web.params;

import cn.veryai.arcreactor.actor.instance.model.PortBandwidthLimit;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import lombok.Data;

@Data
public class UpdateInstanceQosParam {
  @Valid
  private BandwidthLimitParam parentPort;
  @Valid
  private BandwidthLimitParam subPort;
  @Schema(description = "过期时间，使用 ISO 8601 UTC 格式。", type = "string", format = "date-time",
      example = "2026-12-11T08:00:00.000Z")
  private Instant expiresAt;

  @AssertTrue(message = "expiresAt is required for a QoS update")
  public boolean isExpiryValid() {
    return (parentPort == null && subPort == null) || expiresAt != null;
  }

  @Data
  public static class BandwidthLimitParam {
    @NotNull
    @Min(0)
    @Max(PortBandwidthLimit.MAX_MEGABITS)
    private Integer maxMbps;

    public PortBandwidthLimit toLimit() {
      return PortBandwidthLimit.fromMaxMbps(maxMbps);
    }
  }
}
