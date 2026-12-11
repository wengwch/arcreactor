package cn.veryai.arcreactor.actor.hypervisor.command;

import cn.veryai.arcreactor.actor.hypervisor.reply.ActionReply;
import org.apache.pekko.actor.typed.ActorRef;

import java.time.Instant;
import java.util.Objects;

public record DrainHypervisor(
        Instant expectedMaintenanceTime,
        ActorRef<ActionReply> replyTo)
        implements HypervisorCommand {
    public DrainHypervisor { Objects.requireNonNull(replyTo); }

    public DrainHypervisor(ActorRef<ActionReply> replyTo) {
        this(null, replyTo);
    }
}
