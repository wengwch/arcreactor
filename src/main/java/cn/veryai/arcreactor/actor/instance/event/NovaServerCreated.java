package cn.veryai.arcreactor.actor.instance.event;

import cn.veryai.arcreactor.openstack.OpenStackClient;
import java.time.Instant;
import java.util.Objects;

public record NovaServerCreated(String instanceId, String osServerId,
        OpenStackClient.NovaServer.Status status, Instant createdAt) implements InstanceWorkflowEvent {
    public NovaServerCreated {
        Objects.requireNonNull(status, "status");
    }
}
