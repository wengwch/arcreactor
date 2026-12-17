package cn.veryai.arcreactor.config;

import java.time.ZoneId;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "rental.pricing")
public class RentalPricingProperties {
    private ZoneId zoneId = ZoneId.of("Asia/Shanghai");
}
