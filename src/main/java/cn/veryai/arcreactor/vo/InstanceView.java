package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.actor.instance.model.InstancePhase;
import cn.veryai.arcreactor.entity.InstanceViewEntity;
import java.time.Instant;

import cn.veryai.arcreactor.enums.VMStatus;
import lombok.Data;
import lombok.ToString;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;

@Data
public class InstanceView {
    private String instanceId;
    private String requestId;
    private String name;
    private String remark;
    private String userId;
    private String regionId;
    private String regionName;
    private String imageCategoryId;
    private String imageId;
    private String imageName;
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
    private InstancePhase phase;
    private String hypervisorId;
    private Instant expectedMaintenanceTime;
    private String hostname;
    private String reservationId;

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
    private String parentMacAddress;
    private String parentFixedIp;
    private Integer initialParentMaxMbps;
    private Integer initialParentMaxBurstMbits;
    private Integer parentMaxMbps;
    private Integer parentMaxBurstMbits;
    private String subFixedIp;
    private Integer initialSubMaxMbps;
    private Integer initialSubMaxBurstMbits;
    private Integer subMaxMbps;
    private Integer subMaxBurstMbits;
    private String subFloatingIpAddress;

    private String failureCode;
    private String failureMessage;
    private Instant failedAt;
    private Instant deletedAt;
    private long projectionVersion;
    private Instant createdAt;
    private Instant updatedAt;

    public static InstanceView from(InstanceViewEntity entity) {
        if (entity == null) return null;
        InstanceView view = new InstanceView();
        BeanUtils.copyProperties(entity, view);
        return view;
    }

    public VMStatus getVmStatus() {
        return phase.getVmStatus();
    }

    public String getSSHCommand() {
        return String.format("ssh -p %d %s@%s", sshPort, sshUsername, StringUtils.defaultIfBlank(sshDomain, StringUtils.defaultIfBlank(sshIP, StringUtils.EMPTY)));
    }

    public String getJupyterURL() {
        return String.format("http://%s:%d/lab?token=%s", StringUtils.defaultIfBlank(jupyterDomain, StringUtils.defaultIfBlank(jupyterIP, StringUtils.EMPTY)), jupyterPort, jupyterToken);
    }
}
