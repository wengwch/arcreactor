package cn.veryai.arcreactor.mapper;

import cn.veryai.arcreactor.entity.TrialVoucherEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TrialVoucherMapper {
    int insert(TrialVoucherEntity entity);

    TrialVoucherEntity findById(@Param("id") String id);

    TrialVoucherEntity findByIdForUpdate(@Param("id") String id);

    List<TrialVoucherEntity> findByUser(@Param("userId") String userId);

    List<TrialVoucherEntity> findAll(@Param("userId") String userId,
                                     @Param("status") TrialVoucherEntity.Status status);

    int lock(@Param("id") String id, @Param("userId") String userId,
            @Param("orderId") String orderId, @Param("gpuType") String gpuType, @Param("hours") int hours);

    int markUsed(@Param("id") String id, @Param("orderId") String orderId);

    int disable(@Param("id") String id);
}
