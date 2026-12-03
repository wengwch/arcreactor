package cn.veryai.arcreactor.actor.user.event;

import cn.veryai.arcreactor.actor.user.model.UserShareState;
import java.util.Objects;

/** Records the complete state of one share after a creation step. */
public record ShareStateChanged(UserShareState share) implements UserEvent {
  public ShareStateChanged {
    Objects.requireNonNull(share, "share");
  }
}
