package cn.veryai.arcreactor.actor.hypervisor.command;

import cn.veryai.arcreactor.actor.hypervisor.reply.ActionReply;
import cn.veryai.arcreactor.actor.hypervisor.serialization.MaintenanceTimeReader;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import org.apache.pekko.actor.typed.ActorRef;

import java.time.Instant;
import java.util.Objects;

public record DrainHypervisor(
        @JsonDeserialize(converter = MaintenanceTimeReader.class) Instant expectedMaintenanceTime,
        ActorRef<ActionReply> replyTo)
        implements HypervisorCommand {
    public DrainHypervisor { Objects.requireNonNull(replyTo); }

    public DrainHypervisor(ActorRef<ActionReply> replyTo) {
        this(null, replyTo);
    }
}
