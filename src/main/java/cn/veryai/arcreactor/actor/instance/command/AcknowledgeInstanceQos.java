package cn.veryai.arcreactor.actor.instance.command;

import cn.veryai.arcreactor.actor.instance.reply.InstanceMutationReply;
import java.util.Objects;
import org.apache.pekko.actor.typed.ActorRef;

/** Confirms that the service has committed the identified update result. */
public record AcknowledgeInstanceQos(String operationId, long version,
    ActorRef<InstanceMutationReply> replyTo) implements WorkflowCommand {
  public AcknowledgeInstanceQos {
    if (operationId == null || operationId.isBlank()) throw new IllegalArgumentException("operationId is required");
    if (version <= 0) throw new IllegalArgumentException("version must be positive");
    Objects.requireNonNull(replyTo, "replyTo");
  }
}
