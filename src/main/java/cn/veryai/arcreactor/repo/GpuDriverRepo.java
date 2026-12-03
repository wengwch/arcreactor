package cn.veryai.arcreactor.repo;

import cn.veryai.arcreactor.entity.GpuDriverEntity;
import cn.veryai.arcreactor.mapper.GpuDriverMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
@RequiredArgsConstructor
public class GpuDriverRepo {
    private final GpuDriverMapper mapper;

    public int insert(GpuDriverEntity entity) {
        return mapper.insert(entity);
    }

    public GpuDriverEntity findById(String id) {
        return mapper.findById(id);
    }

    public List<GpuDriverEntity> findAll() {
        return mapper.findAll();
    }

    public int update(GpuDriverEntity entity) {
        return mapper.update(entity);
    }

    public int deleteById(String id) {
        return mapper.deleteById(id);
    }
}
