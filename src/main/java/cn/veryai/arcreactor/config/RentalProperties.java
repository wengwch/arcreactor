package cn.veryai.arcreactor.config;

import java.time.Duration;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "rental")
public class RentalProperties {
    private Duration scanInterval = Duration.ofSeconds(30);
}
