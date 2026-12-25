package cn.veryai.arcreactor.entity;

import cn.veryai.arcreactor.actor.instance.model.InstancePhase;
import java.time.Instant;
import lombok.Data;
import lombok.ToString;
import lombok.experimental.FieldNameConstants;

/** Instance projection with a user-editable remark and SSH and Jupyter connection details. */
@Data
@FieldNameConstants(innerTypeName = "F")
public class InstanceViewEntity {
    private String instanceId;
    private String requestId;
    private String name;
    private String remark;
    private String userId;
    private String clusterId;
    private String regionId;
    private String regionName;
    private String osProjectId;
    private String imageCategoryId;
    private String imageId;
    private String imageName;
    private String osImageId;
    private String osFlavorId;
    private String flavorId;
    private String flavorName;
    private String cpuName;
    private String gpuName;
    private String hypervisorTypeId;
    private String hypervisorTypeName;
    private Integer vcpus;
    private Long memoryGb;
    private String ramTypeName;
    private Long diskGb;
    private String diskTypeName;
    private Integer gpuCount;
    /** 显存总容量，单位 GB。 */
    private int vram;
    private String shareId;
    private String osParentNetworkId;
    private String osParentSubnetId;
    private String osSubNetworkId;
    private String osSubSubnetId;
    private String osSubFloatingNetworkId;
    private Integer segmentationId;
    private InstancePhase phase;
    private String hypervisorId;
    private Instant expectedMaintenanceTime;
    private String hostname;
    private String reservationId;
    private String osNovaServerId;
    private String novaStatus;
    private int sshPort;
    private String sshUsername;
    @ToString.Exclude
    private String sshPasswd;
    private String sshIP;
    private String sshDomain;
    private String jupyterIP;
    private String jupyterDomain;
    @ToString.Exclude
    private String jupyterToken;
    private int jupyterPort;
    private String osSecurityGroupId;
    private String osParentPortId;
    private String parentMacAddress;
    private String parentFixedIp;
    private String osParentQosPolicyId;
    private String osParentQosIngressRuleId;
    private String osParentQosEgressRuleId;
    private Integer initialParentMaxMbps;
    private Integer initialParentMaxBurstMbits;
    private Integer parentMaxMbps;
    private Integer parentMaxBurstMbits;
    private String osSubPortId;
    private String subFixedIp;
    private String osSubQosPolicyId;
    private String osSubQosIngressRuleId;
    private String osSubQosEgressRuleId;
    private Integer initialSubMaxMbps;
    private Integer initialSubMaxBurstMbits;
    private Integer subMaxMbps;
    private Integer subMaxBurstMbits;
    private String osSubFloatingIpId;
    private String subFloatingIpAddress;
    private String osTrunkId;
    private String failureCode;
    private String failureMessage;
    private Instant failedAt;
    private Instant deletedAt;
    private long projectionVersion;
    private Instant createdAt;
    private Instant updatedAt;
}
