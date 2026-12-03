package cn.veryai.arcreactor.actor.instance.command;

import cn.veryai.arcreactor.actor.instance.reply.InstanceMutationReply;
import java.util.Objects;
import org.apache.pekko.actor.typed.ActorRef;

/** Requests a rebuild using the instance's currently recorded image. */
public record RebuildInstance(ActorRef<InstanceMutationReply> replyTo) implements WorkflowCommand {
  public RebuildInstance {
    Objects.requireNonNull(replyTo, "replyTo");
  }
}
