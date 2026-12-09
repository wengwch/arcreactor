package cn.veryai.arcreactor.config;

import cn.veryai.arcreactor.actor.instance.model.PortBandwidthLimit;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/** Inclusive bounds for normalized public API QoS update targets, in Mbit/s. */
@Data
@Component
@Validated
@ConfigurationProperties(prefix = "instance.qos")
public class InstanceQosProperties {
    @Valid
    @NotNull
    private BandwidthRange parentPort = new BandwidthRange(20, 100);

    @Valid
    @NotNull
    private BandwidthRange subPort = new BandwidthRange(1000, 10000);

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BandwidthRange {
        @Min(0)
        @Max(PortBandwidthLimit.MAX_MEGABITS)
        private int minMbps;

        @Min(0)
        @Max(PortBandwidthLimit.MAX_MEGABITS)
        private int maxMbps;

        @AssertTrue(message = "min-mbps must not exceed max-mbps")
        public boolean isBandwidthRangeValid() {
            return minMbps <= maxMbps;
        }
    }
}
