package cn.veryai.arcreactor.mapper;

import cn.veryai.arcreactor.entity.GpuDriverEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface GpuDriverMapper {
    int insert(GpuDriverEntity entity);

    GpuDriverEntity findById(@Param("id") String id);

    List<GpuDriverEntity> findAll();

    int update(GpuDriverEntity entity);

    int deleteById(@Param("id") String id);
}
