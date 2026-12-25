package cn.veryai.arcreactor.actor.instance.model;

import com.fasterxml.jackson.annotation.JsonAlias;
import java.io.Serializable;
import java.util.Objects;
import org.apache.commons.lang3.StringUtils;

/** Immutable creation requirements, before dependencies are prepared. Memory and disk are measured in GB. */
public record InstanceSpec(
        String userId,
        String clusterId,
        String region,
        String name,
        String osImageId,
        InstanceImage image,
        String osFlavorId,
        InstanceFlavor flavor,
        int vcpus,
        long memoryGb,
        long diskGb,
        int gpuCount,
        ShareRequirement share,
        ForwardingRequirement forwarding,
        NetworkRequirement network,
        CloudInitSpec cloudInit,
        @JsonAlias("hypervisorType") String hypervisorTypeId,
        String hostname,
        String regionName,
        String hypervisorTypeName) implements Serializable {
    public InstanceSpec {
        requireText(userId, "userId");
        requireText(clusterId, "clusterId");
        requireText(region, "region");
        requireText(name, "name");
        requireText(osImageId, "osImageId");
        requireText(osFlavorId, "osFlavorId");
        requireText(hypervisorTypeId, "hypervisorTypeId");
        hostname = StringUtils.trimToNull(hostname);
        if (vcpus <= 0 || memoryGb <= 0 || diskGb < 0 || gpuCount < 0) {
            throw new IllegalArgumentException("invalid instance resources");
        }
        Objects.requireNonNull(share, "share");
        Objects.requireNonNull(network, "network");
        Objects.requireNonNull(cloudInit, "cloudInit");
        if (!userId.equals(share.userId())) {
            throw new IllegalArgumentException("share must belong to the instance user");
        }
        if (!region.equals(share.spec().regionId())) {
            throw new IllegalArgumentException("share must belong to the instance region");
        }
        if (network.userNetwork() == null || !region.equals(network.userNetwork().regionId())) {
            throw new IllegalArgumentException("regional user network requirements are required");
        }
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(name + " is required");
    }
}
