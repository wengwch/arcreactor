package cn.veryai.arcreactor.repo;

import cn.veryai.arcreactor.entity.TrialVoucherEntity;
import cn.veryai.arcreactor.mapper.TrialVoucherMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class TrialVoucherRepo {
    private final TrialVoucherMapper mapper;

    public int insert(TrialVoucherEntity entity) { return mapper.insert(entity); }

    public TrialVoucherEntity findById(String id) { return mapper.findById(id); }

    public TrialVoucherEntity findByIdForUpdate(String id) { return mapper.findByIdForUpdate(id); }

    public List<TrialVoucherEntity> findByUser(String userId) { return mapper.findByUser(userId); }

    public List<TrialVoucherEntity> findAll(String userId, TrialVoucherEntity.Status status) {
        return mapper.findAll(userId, status);
    }

    public int lock(String id, String userId, String orderId, String gpuType, int hours) {
        return mapper.lock(id, userId, orderId, gpuType, hours);
    }

    public int markUsed(String id, String orderId) { return mapper.markUsed(id, orderId); }

    public int disable(String id) { return mapper.disable(id); }
}
