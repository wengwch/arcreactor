package cn.veryai.arcreactor.actor.user.command;

import cn.veryai.arcreactor.actor.user.model.ShareSpec;
import cn.veryai.arcreactor.actor.user.reply.ShareReply;
import java.util.Objects;
import org.apache.pekko.actor.typed.ActorRef;

/** Creates or reuses the user's regional share of the requested kind. */
public record CreateShare(ShareSpec spec, ActorRef<ShareReply> replyTo) implements UserCommand {
  public CreateShare {
    Objects.requireNonNull(spec, "spec");
    if (spec.osProjectId() == null || spec.osProjectId().isBlank()) {
      throw new IllegalArgumentException("osProjectId must be resolved before creating a share");
    }
    Objects.requireNonNull(replyTo, "replyTo");
  }
}
