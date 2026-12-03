package cn.veryai.arcreactor.actor.user.event;

import cn.veryai.arcreactor.actor.user.model.UserCleanupState;
import java.util.Objects;

/** Records the cleanup phase and generation, including failure details when applicable. */
public record UserCleanupStateChanged(UserCleanupState cleanup) implements UserEvent {
  public UserCleanupStateChanged {
    Objects.requireNonNull(cleanup, "cleanup");
  }
}
