package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.actor.instance.model.CloudInitSpec;
import cn.veryai.arcreactor.actor.instance.model.InstanceConnectionEndpoints;
import cn.veryai.arcreactor.actor.instance.model.InstanceFlavor;
import cn.veryai.arcreactor.actor.instance.model.InstanceImage;
import cn.veryai.arcreactor.actor.instance.model.InstanceWorkflowState;
import cn.veryai.arcreactor.actor.instance.model.PreparedNetwork;
import java.io.Serializable;
import java.time.Instant;
import java.util.List;

/** Public instance status and connection details. */
public record InstanceView(
        String instanceId,
        String requestId,
        String phase,
        String hypervisorId,
        String hostname,
        String reservationId,
        String osNovaServerId,
        String novaStatus,
        int sshPort,
        String sshUsername,
        String sshPasswd,
        String sshIP,
        String sshDomain,
        String jupyterIP,
        String jupyterDomain,
        String jupyterToken,
        int jupyterPort,
        String failureCode,
        String failureMessage,
        long version,
        String userId,
        String shareId,
        String osShareId,
        List<InstanceForwardingView> forwardings,
        PreparedNetwork network,
        String osSecurityGroupId,
        String osProjectId,
        String imageCategoryId,
        String imageId,
        String imageName,
        String osImageId,
        String flavorId,
        String cpuName,
        String gpuName,
        Instant failedAt,
        Instant deletedAt) implements Serializable {

    public static InstanceView from(InstanceWorkflowState state) {
        return from(state, state.image());
    }

    public static InstanceView from(InstanceWorkflowState state, InstanceImage image) {
        return from(state, image, state.spec() == null ? null : state.spec().flavor());
    }

    public static InstanceView from(InstanceWorkflowState state, InstanceImage image, InstanceFlavor flavor) {
        CloudInitSpec credentials = state.spec() == null ? null : state.spec().cloudInit();
        InstanceConnectionEndpoints endpoints = state.connectionEndpoints();
        return new InstanceView(state.instanceId(), state.requestId(), state.phase().name(), state.hypervisorId(),
                state.hostname(), state.reservationId(), state.osNovaServerId(),
                state.novaStatus() == null ? null : state.novaStatus().name(),
                endpoints.sshPort(),
                credentials == null ? null : credentials.username(),
                credentials == null ? null : credentials.password(),
                endpoints.sshIp(), endpoints.sshDomain(), endpoints.jupyterIp(), endpoints.jupyterDomain(),
                credentials == null ? null : credentials.jupyterToken(),
                endpoints.jupyterPort(), state.failureCode(),
                state.failureMessage(), state.version(),
                state.userId(),
                state.shareId(),
                state.preparedShare() == null ? null : state.preparedShare().osShareId(),
                state.visibleForwardings().stream().map(InstanceForwardingView::from).toList(),
                state.networkPreparation() == null ? null : state.networkPreparation().resources(),
                state.osSecurityGroupId(), state.osProjectId(),
                image == null ? null : image.imageCategoryId(), image == null ? null : image.imageId(),
                image == null ? null : image.imageName(),
                state.osImageId(), flavor == null ? null : flavor.flavorId(),
                flavor == null ? null : flavor.cpuName(), flavor == null ? null : flavor.gpuName(),
                state.failedAt(), state.deletedAt());
    }

    @Override
    public String toString() {
        return "InstanceView[instanceId=" + instanceId + ", requestId=" + requestId + ", phase=" + phase
                + ", hypervisorId=" + hypervisorId + ", hostname=" + hostname + ", reservationId=" + reservationId
                + ", osNovaServerId=" + osNovaServerId + ", novaStatus=" + novaStatus
                + ", sshPort=" + sshPort + ", sshUsername=" + sshUsername + ", sshPasswd=<redacted>, sshIP=" + sshIP
                + ", sshDomain=" + sshDomain + ", jupyterIP=" + jupyterIP + ", jupyterDomain=" + jupyterDomain
                + ", jupyterToken=<redacted>, jupyterPort=" + jupyterPort
                + ", failureCode=" + failureCode + ", failureMessage=" + failureMessage + ", version=" + version
                + ", userId=" + userId + ", shareId=" + shareId + ", osShareId=" + osShareId
                + ", forwardings=" + forwardings + ", network=" + network + ", osSecurityGroupId=" + osSecurityGroupId
                + ", osProjectId=" + osProjectId + ", imageCategoryId=" + imageCategoryId + ", imageId=" + imageId
                + ", imageName=" + imageName + ", osImageId=" + osImageId
                + ", flavorId=" + flavorId + ", cpuName=" + cpuName + ", gpuName=" + gpuName
                + ", failedAt=" + failedAt + ", deletedAt=" + deletedAt + "]";
    }
}
