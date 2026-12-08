package cn.veryai.arcreactor.actor.hypervisor.event;

import cn.veryai.arcreactor.actor.hypervisor.serialization.MaintenanceTimeReader;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import java.time.Instant;
import java.util.Objects;

public record HypervisorDrainStarted(Instant startedAt,
        @JsonDeserialize(converter = MaintenanceTimeReader.class) Instant expectedMaintenanceTime)
        implements HypervisorEvent {
    public HypervisorDrainStarted { Objects.requireNonNull(startedAt); }

    public HypervisorDrainStarted(Instant startedAt) {
        this(startedAt, null);
    }
}
