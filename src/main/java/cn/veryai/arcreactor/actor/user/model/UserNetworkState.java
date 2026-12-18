package cn.veryai.arcreactor.actor.user.model;

import java.io.Serializable;

/** Persisted resources and progress of one user's regional network workflow. */
public record UserNetworkState(String clusterId, NetworkSpec spec, String osProjectId, String osLocalNetworkId,
    String osNetworkId, String osSubnetId, String osRouterId, String osRouterPortId, Phase phase,
    String failureMessage) implements Serializable {
  public enum Phase { CREATING, READY, FAILED }

  public static UserNetworkState requested(String clusterId, NetworkSpec spec, String osProjectId) {
    return new UserNetworkState(clusterId, spec, osProjectId, null, null, null, null, null,
        Phase.CREATING, null);
  }

  public String regionId() { return spec.regionId(); }
  public boolean terminal() { return phase == Phase.READY || phase == Phase.FAILED; }

  public UserNetworkState retry() {
    return requested(clusterId, spec, osProjectId);
  }

  public UserNetworkState ready(NetworkResources resources) {
    return new UserNetworkState(clusterId, spec, osProjectId, resources.osLocalNetworkId(), resources.osNetworkId(),
        resources.osSubnetId(), resources.osRouterId(), resources.osRouterPortId(),
        Phase.READY, null);
  }

  public UserNetworkState failed(String detail) {
    return new UserNetworkState(clusterId, spec, osProjectId, osLocalNetworkId, osNetworkId, osSubnetId, osRouterId,
        osRouterPortId, Phase.FAILED, detail);
  }
}
