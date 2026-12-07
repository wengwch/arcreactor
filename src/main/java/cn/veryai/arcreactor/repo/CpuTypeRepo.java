package cn.veryai.arcreactor.repo;

import cn.veryai.arcreactor.entity.CpuTypeEntity;
import cn.veryai.arcreactor.mapper.CpuTypeMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class CpuTypeRepo {
    private final CpuTypeMapper mapper;
    private final HardwareTypeCache<CpuTypeEntity> displayCache = new HardwareTypeCache<>();

    public int insert(CpuTypeEntity entity) {
        return displayCache.invalidateAfterWrite(mapper.insert(entity));
    }

    public CpuTypeEntity findById(String id) {
        return mapper.findById(id);
    }

    public CpuTypeEntity findCachedById(String id) {
        return displayCache.get(id, mapper::findById);
    }

    public List<CpuTypeEntity> findAll() {
        return mapper.findAll();
    }

    public int update(CpuTypeEntity entity) {
        return displayCache.invalidateAfterWrite(mapper.update(entity));
    }

    public int deleteById(String id) {
        return displayCache.invalidateAfterWrite(mapper.deleteById(id));
    }
}
