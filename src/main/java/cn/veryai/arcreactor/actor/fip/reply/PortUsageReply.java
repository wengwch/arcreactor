package cn.veryai.arcreactor.actor.fip.reply;

import java.io.Serializable;

/** A null mask means the IP is uninitialized or destroyed. An empty mask means all ports are free. */
public record PortUsageReply(byte[] portMask) implements Serializable {
  public PortUsageReply {
    portMask = portMask == null ? null : portMask.clone();
  }

  @Override public byte[] portMask() { return portMask == null ? null : portMask.clone(); }
}
