package cn.veryai.arcreactor.actor.instance.command;

import cn.veryai.arcreactor.actor.instance.model.PortBandwidthLimit;
import cn.veryai.arcreactor.actor.instance.reply.InstanceMutationReply;
import java.time.Instant;
import java.util.Objects;
import org.apache.pekko.actor.typed.ActorRef;

/** Applies limits, optionally only while the expected QoS record is still current. */
public record UpdateInstanceQos(String operationId, PortBandwidthLimit parentPort, PortBandwidthLimit subPort,
    Instant expiresAt, String expectedOperationId, long expectedVersion,
    ActorRef<InstanceMutationReply> replyTo) implements WorkflowCommand {
  public UpdateInstanceQos {
    if (operationId == null || operationId.isBlank()) throw new IllegalArgumentException("operationId is required");
    if (expectedVersion < 0) throw new IllegalArgumentException("expectedVersion must not be negative");
    if (parentPort == null && subPort == null) throw new IllegalArgumentException("at least one port limit is required");
    // A reset reuses the current record's ID; it must never overwrite a later update.
    if (expiresAt == null && !operationId.equals(expectedOperationId)) {
      throw new IllegalArgumentException("a QoS reset must identify the expected current record");
    }
    Objects.requireNonNull(replyTo, "replyTo");
  }
}
