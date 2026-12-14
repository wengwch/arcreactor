package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.actor.instance.model.InstancePhase;
import cn.veryai.arcreactor.entity.InstanceCurrentQosEntity;
import cn.veryai.arcreactor.entity.InstanceQosRecordEntity;
import cn.veryai.arcreactor.entity.InstanceViewEntity;
import cn.veryai.arcreactor.entity.PortForwardingEntity;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.repo.InstanceQosRepo;
import cn.veryai.arcreactor.repo.InstanceViewRepo;
import cn.veryai.arcreactor.repo.PortForwardingRepo;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** User-scoped queries of the asynchronously maintained instance read model. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InstanceQueryService {
    private final InstanceViewRepo repo;
    private final PortForwardingRepo portForwardingRepo;
    private final InstanceQosRepo qosRepo;

    public List<InstanceViewEntity> listAll(String regionId, InstancePhase phase) {
        String region = StringUtils.trimToNull(regionId);
        if (region != null) requireId(region);
        return repo.findAll(region, phase);
    }

    public List<InstanceViewEntity> list(String userId, String regionId, InstancePhase phase) {
        requireId(userId);
        String region = StringUtils.trimToNull(regionId);
        if (region != null) requireId(region);
        return repo.findByUser(userId, region, phase);
    }

    public InstanceViewEntity get(String userId, String instanceId) {
        requireId(userId);
        requireId(instanceId);
        InstanceViewEntity instance = repo.findByUserAndId(userId, instanceId);
        if (instance == null) throw new BaseException(ErrorCode.RESOURCE_NOT_FOUND);
        return instance;
    }

    public List<PortForwardingEntity> getForwardings(String userId, String instanceId) {
        requireOwnedInstance(userId, instanceId);
        return portForwardingRepo.findByInstanceId(instanceId);
    }

    public List<InstanceQosRecordEntity> getQosHistory(String userId, String instanceId) {
        requireOwnedInstance(userId, instanceId);
        return qosRepo.findHistoryByInstanceId(instanceId);
    }

    public InstanceCurrentQosEntity getCurrentQos(String userId, String instanceId) {
        requireOwnedInstance(userId, instanceId);
        return qosRepo.findCurrentByInstanceId(instanceId);
    }

    private void requireOwnedInstance(String userId, String instanceId) {
        requireId(userId);
        requireId(instanceId);
        if (!repo.existsByUserAndId(userId, instanceId)) throw new BaseException(ErrorCode.RESOURCE_NOT_FOUND);
    }

    private static void requireId(String value) {
        if (value == null || value.isBlank() || value.length() > 255) {
            throw new BaseException(ErrorCode.BAD_REQUEST);
        }
    }
}
