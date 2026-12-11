package cn.veryai.arcreactor.actor.hypervisor.event;

import java.time.Instant;
import java.util.Objects;
import java.util.Set;

public record HypervisorEnabled(Instant enabledAt, Set<String> instanceIds) implements HypervisorEvent {
    public HypervisorEnabled {
        Objects.requireNonNull(enabledAt);
        instanceIds = Set.copyOf(instanceIds);
    }
}
