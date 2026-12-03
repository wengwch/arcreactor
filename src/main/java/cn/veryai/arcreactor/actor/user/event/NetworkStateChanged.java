package cn.veryai.arcreactor.actor.user.event;

import cn.veryai.arcreactor.actor.user.model.UserNetworkState;
import java.util.Objects;

/** Records the complete state of one regional network after a creation step. */
public record NetworkStateChanged(UserNetworkState network) implements UserEvent {
  public NetworkStateChanged {
    Objects.requireNonNull(network, "network");
  }
}
