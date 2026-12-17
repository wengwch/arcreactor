package cn.veryai.arcreactor.actor.instance.command;

import cn.veryai.arcreactor.actor.instance.model.PortBandwidthLimit;
import cn.veryai.arcreactor.actor.instance.reply.InstanceMutationReply;
import java.util.Objects;
import org.apache.pekko.actor.typed.ActorRef;

/** Applies the requested limits only at the caller's expected instance version. */
public record UpdateInstanceQos(String operationId, PortBandwidthLimit parentPort, PortBandwidthLimit subPort,
    long stateVersion, ActorRef<InstanceMutationReply> replyTo) implements WorkflowCommand {
  public UpdateInstanceQos {
    if (operationId == null || operationId.isBlank()) throw new IllegalArgumentException("operationId is required");
    if (stateVersion < 0) throw new IllegalArgumentException("stateVersion must not be negative");
    if (parentPort == null && subPort == null) throw new IllegalArgumentException("at least one port limit is required");
    Objects.requireNonNull(replyTo, "replyTo");
  }
}
