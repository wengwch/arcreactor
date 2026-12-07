package cn.veryai.arcreactor.repo;

import cn.veryai.arcreactor.entity.GpuTypeEntity;
import cn.veryai.arcreactor.mapper.GpuTypeMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class GpuTypeRepo {
    private final GpuTypeMapper mapper;
    private final HardwareTypeCache<GpuTypeEntity> displayCache = new HardwareTypeCache<>();

    public int insert(GpuTypeEntity entity) {
        return displayCache.invalidateAfterWrite(mapper.insert(entity));
    }

    public GpuTypeEntity findById(String id) {
        return mapper.findById(id);
    }

    public GpuTypeEntity findCachedById(String id) {
        return displayCache.get(id, mapper::findById);
    }

    public List<GpuTypeEntity> findAll() {
        return mapper.findAll();
    }

    public int update(GpuTypeEntity entity) {
        return displayCache.invalidateAfterWrite(mapper.update(entity));
    }

    public int deleteById(String id) {
        return displayCache.invalidateAfterWrite(mapper.deleteById(id));
    }
}
