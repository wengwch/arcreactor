package cn.veryai.arcreactor.actor.instance.model;

import com.google.common.net.InetAddresses;
import java.io.Serializable;

/** Last confirmed public endpoints shown in the instance view, including after forwarding deletion. */
public record InstanceConnectionEndpoints(String sshIp, String sshDomain, int sshPort,
        String jupyterIp, String jupyterDomain, int jupyterPort)
        implements Serializable {
    static final InstanceConnectionEndpoints EMPTY = new InstanceConnectionEndpoints(null, null, 0, null, null, 0);

    public InstanceConnectionEndpoints {
        // Older snapshots stored the preferred domain in the IP field, even after a forwarding was deleted.
        if (sshDomain == null && sshIp != null && !InetAddresses.isInetAddress(sshIp)) {
            sshDomain = sshIp;
            sshIp = null;
        }
        if (jupyterDomain == null && jupyterIp != null && !InetAddresses.isInetAddress(jupyterIp)) {
            jupyterDomain = jupyterIp;
            jupyterIp = null;
        }
    }

    boolean needsForwardingDetails() {
        return sshPort > 0 && (sshIp == null || sshDomain == null)
                || jupyterPort > 0 && (jupyterIp == null || jupyterDomain == null);
    }

    InstanceConnectionEndpoints restoreMissingDetails(InstanceForwardingState forwarding) {
        var resources = forwarding.resources();
        if (resources == null) return this;
        boolean matches = switch (forwarding.internalPort()) {
            case 22 -> matchesMissingDetail(sshIp, sshDomain, sshPort, resources);
            case 8888 -> matchesMissingDetail(jupyterIp, jupyterDomain, jupyterPort, resources);
            default -> false;
        };
        return matches ? withConfirmedForwarding(forwarding) : this;
    }

    private static boolean matchesMissingDetail(String ip, String domain, int port, InstanceForwardingResources resources) {
        return port == resources.externalPort()
                && ((ip == null && domain != null && domain.equals(resources.domain()) && resources.floatingIp() != null)
                    || (domain == null && ip != null && ip.equals(resources.floatingIp()) && resources.domain() != null));
    }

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
