package cn.veryai.arcreactor.actor.fip.event;

import cn.veryai.arcreactor.actor.fip.model.FloatingIpIdentity;
import java.time.Instant;
import java.util.Objects;

/** The actor releases the port held by the claim, if any. */
public record ForwardingDeleted(FloatingIpIdentity identity, String claimId, Instant deletedAt)
    implements FloatingIpEvent {
  public ForwardingDeleted {
    Objects.requireNonNull(identity, "identity");
    if (claimId == null || claimId.isBlank()) throw new IllegalArgumentException("claimId is required");
    Objects.requireNonNull(deletedAt, "deletedAt");
  }
}
