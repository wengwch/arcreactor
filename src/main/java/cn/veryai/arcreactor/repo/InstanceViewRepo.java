package cn.veryai.arcreactor.repo;

import cn.veryai.arcreactor.actor.instance.model.InstancePhase;
import cn.veryai.arcreactor.entity.InstanceViewEntity;
import cn.veryai.arcreactor.mapper.InstanceViewMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** Accesses the instance view directly in the database. */
@Repository
@RequiredArgsConstructor
public class InstanceViewRepo {
    private final InstanceViewMapper mapper;

    public List<InstanceViewEntity> findAll(String regionId, InstancePhase phase) {
        return mapper.findAll(regionId, phase);
    }

    public List<InstanceViewEntity> findByUser(String userId, String regionId, InstancePhase phase) {
        return mapper.findByUser(userId, regionId, phase);
    }

    public InstanceViewEntity findByUserAndId(String userId, String instanceId) {
        return mapper.findByUserAndId(userId, instanceId);
    }

    public List<InstanceViewEntity> findByUserAndIds(String userId, List<String> instanceIds) {
        return mapper.findByUserAndIds(userId, instanceIds);
    }

    public boolean existsByUserAndId(String userId, String instanceId) {
        return mapper.existsByUserAndId(userId, instanceId);
    }

    public int updateRemark(String userId, String instanceId, String remark) {
        return mapper.updateRemark(userId, instanceId, remark);
    }
}
