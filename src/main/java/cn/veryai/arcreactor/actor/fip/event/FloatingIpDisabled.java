package cn.veryai.arcreactor.actor.fip.event;

import cn.veryai.arcreactor.actor.fip.model.FloatingIpIdentity;
import java.util.Objects;

/** Stops accepting new claims while retaining all current port reservations. */
public record FloatingIpDisabled(FloatingIpIdentity identity) implements FloatingIpEvent {
  public FloatingIpDisabled {
    Objects.requireNonNull(identity, "identity");
  }
}
