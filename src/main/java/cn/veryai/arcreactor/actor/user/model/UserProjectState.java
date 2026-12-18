package cn.veryai.arcreactor.actor.user.model;

import java.io.Serializable;

public record UserProjectState(String clusterId, String name, String osProjectId, Phase phase,
    String failureMessage) implements Serializable {
  public enum Phase { CREATING, READY, FAILED }

  public static UserProjectState requested(String clusterId, String name) {
    return new UserProjectState(clusterId, name, null, Phase.CREATING, null);
  }

  public boolean terminal() { return phase == Phase.READY || phase == Phase.FAILED; }

  public UserProjectState retry() {
    return requested(clusterId, name);
  }

  public UserProjectState ready(String osProjectId) {
    return new UserProjectState(clusterId, name, osProjectId, Phase.READY, null);
  }

  public UserProjectState failed(String detail) {
    return new UserProjectState(clusterId, name, osProjectId, Phase.FAILED, detail);
  }
}
