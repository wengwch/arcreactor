package cn.veryai.arcreactor.actor.instance.model;

import java.io.Serializable;

/** Known network resources, retained after confirmed deletion for diagnostics and reconciliation. */
public record NetworkPreparation(PreparedNetwork resources, boolean deleted) implements Serializable {
  public NetworkPreparation(PreparedNetwork resources) {
    this(resources, false);
  }
}
