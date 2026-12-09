package cn.veryai.arcreactor.config;

import cn.veryai.arcreactor.actor.instance.model.PortBandwidthLimit;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/** Server-side defaults for the dependencies of a newly submitted instance workflow. */
@Data
@Component
@Validated
@ConfigurationProperties(prefix = "instance.creation")
public class InstanceCreationProperties {
    private Duration dependencyPollInterval = Duration.ofSeconds(1);
    /** Each internal service receives its own external TCP/UDP port. */
    private List<Integer> forwardingPorts = List.of(22, 8888);
    /** Maximum number of user-created port forwardings across a user's instances. */
    @PositiveOrZero
    private int maxUserForwardings = 10;
    private String shareType;
    /** Shared storage capacity, in GB. */
    private int shareSize = 1;
    private String networkCidr = "100.127.0.0/16";
    private String networkDns = "";
    private String networkGateway;
    private int segmentationId = 100;
    @NotNull
    private PortBandwidthLimit parentPortBandwidthLimit = new PortBandwidthLimit(100);
    @NotNull
    private PortBandwidthLimit subPortBandwidthLimit = new PortBandwidthLimit(1000);
    private Map<String, String> hostRoutes = new HashMap<>();
}
