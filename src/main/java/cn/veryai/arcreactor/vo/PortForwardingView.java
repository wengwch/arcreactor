package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.actor.fip.model.ForwardingClaim;
import cn.veryai.arcreactor.actor.fip.model.ForwardingKind;
import cn.veryai.arcreactor.entity.PortForwardingEntity;
import java.time.Instant;
import lombok.Data;
import org.springframework.beans.BeanUtils;

@Data
public class PortForwardingView {
    private String claimId;
    private String regionId;
    private String instanceId;
    private String userId;
    private ForwardingKind kind;
    private String floatingIp;
    private String domain;
    private String fixedIp;
    private Integer internalPort;
    private Integer externalPort;
    private ForwardingClaim.Phase phase;
    private String failureMessage;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant deletedAt;

    public static PortForwardingView from(PortForwardingEntity entity) {
        PortForwardingView view = new PortForwardingView();
        BeanUtils.copyProperties(entity, view);
        return view;
    }
}
