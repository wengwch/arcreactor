package cn.veryai.arcreactor.actor.hypervisor.event;

import java.time.Instant;
import java.util.Objects;
import java.util.Set;

public record HypervisorDrainStarted(Instant startedAt,
        Instant expectedMaintenanceTime,
        Set<String> instanceIds)
        implements HypervisorEvent {
    public HypervisorDrainStarted {
        Objects.requireNonNull(startedAt);
        instanceIds = Set.copyOf(instanceIds);
    }
}
