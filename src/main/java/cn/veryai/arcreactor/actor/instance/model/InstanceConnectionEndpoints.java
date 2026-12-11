package cn.veryai.arcreactor.actor.instance.model;

import java.io.Serializable;

/** Last confirmed public endpoints shown in the instance view, including after forwarding deletion. */
public record InstanceConnectionEndpoints(String sshIp, String sshDomain, int sshPort,
        String jupyterIp, String jupyterDomain, int jupyterPort)
        implements Serializable {
    static final InstanceConnectionEndpoints EMPTY = new InstanceConnectionEndpoints(null, null, 0, null, null, 0);

    InstanceConnectionEndpoints withConfirmedForwarding(InstanceForwardingState forwarding) {
        InstanceForwardingResources resources = forwarding.resources();
        return switch (forwarding.internalPort()) {
            case 22 -> new InstanceConnectionEndpoints(resources.floatingIp(), resources.domain(), resources.externalPort(),
                    jupyterIp, jupyterDomain, jupyterPort);
            case 8888 -> new InstanceConnectionEndpoints(sshIp, sshDomain, sshPort,
                    resources.floatingIp(), resources.domain(), resources.externalPort());
            default -> this;
        };
    }
}
