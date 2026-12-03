package cn.veryai.arcreactor.actor.instance.model;

import java.io.Serializable;
import java.time.Instant;

/** Persisted update intent. A null expiry marks an internal reset of the identified record. */
public record InstanceQosUpdate(String operationId, Phase phase, PortBandwidthLimit parentPort,
    PortBandwidthLimit subPort, String failure, Instant expiresAt, long version,
    Instant completedAt, String replacedQosId) implements Serializable {
  public enum Phase { UPDATING, READY, FAILED, EXPIRING, EXPIRY_FAILED, EXPIRED, CANCELLED }

  public InstanceQosUpdate completed(Instant at, String replacedId, long resultVersion) {
    return new InstanceQosUpdate(operationId, Phase.READY, parentPort, subPort, null, expiresAt,
        resultVersion, at, replacedId);
  }

  public InstanceQosUpdate failed(String detail, Instant at, long resultVersion) {
    return new InstanceQosUpdate(operationId, Phase.FAILED, parentPort, subPort, detail, expiresAt,
        resultVersion, at, replacedQosId);
  }
}
