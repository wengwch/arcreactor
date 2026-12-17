package cn.veryai.arcreactor.actor.instance.model;

import java.io.Serializable;
import java.time.Instant;

/** Latest persisted QoS execution intent or result. */
public record InstanceQosUpdate(String operationId, Phase phase, PortBandwidthLimit parentPort,
    PortBandwidthLimit subPort, String failure, long stateVersion, Instant completedAt) implements Serializable {
  public enum Phase { UPDATING, READY, FAILED }

  public InstanceQosUpdate completed(Instant at, long stateVersion) {
    return new InstanceQosUpdate(operationId, Phase.READY, parentPort, subPort, null, stateVersion, at);
  }

  public InstanceQosUpdate failed(String detail, Instant at, long stateVersion) {
    return new InstanceQosUpdate(operationId, Phase.FAILED, parentPort, subPort, detail, stateVersion, at);
  }
}
