package cn.veryai.arcreactor.actor.hypervisor.event;

import cn.veryai.arcreactor.actor.hypervisor.serialization.MaintenanceTimeReader;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;

public record HypervisorDrainStarted(Instant startedAt,
        @JsonDeserialize(converter = MaintenanceTimeReader.class) Instant expectedMaintenanceTime,
        Set<String> instanceIds)
        implements HypervisorEvent {
    public HypervisorDrainStarted {
        Objects.requireNonNull(startedAt);
        instanceIds = instanceIds == null ? Set.of() : Set.copyOf(instanceIds);
    }
}
