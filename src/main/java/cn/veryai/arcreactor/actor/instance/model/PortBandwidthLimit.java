package cn.veryai.arcreactor.actor.instance.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.io.Serializable;

/** Stores a symmetric ingress/egress rate in Mbit/s; burst size is derived. 1 M = 1024 K. */
public record PortBandwidthLimit(int maxMbps) implements Serializable {
  public static final int MAX_MEGABITS = Integer.MAX_VALUE / 1024;
  public static final PortBandwidthLimit UNLIMITED = new PortBandwidthLimit(0);

  /** Creates a limit from its configured rate. */
  public static PortBandwidthLimit fromMaxMbps(int maxMbps) {
    return new PortBandwidthLimit(maxMbps);
  }

  public PortBandwidthLimit {
    if (maxMbps < 0) {
      throw new IllegalArgumentException("port bandwidth rate must not be negative");
    }
    if (maxMbps > MAX_MEGABITS) {
      throw new IllegalArgumentException("port bandwidth rate must not exceed " + MAX_MEGABITS + " M");
    }
  }

  /** Derives a 20% burst size, rounded down to a whole Mbit, without persisting it. */
  @JsonIgnore
  public int maxBurstMbits() {
    return maxMbps / 5;
  }

  /** A zero rate keeps the dedicated QoS policy without bandwidth limit rules. */
  public boolean limited() {
    return maxMbps > 0;
  }
}
