package cn.veryai.arcreactor.mapper;

import cn.veryai.arcreactor.actor.order.model.CouponType;
import cn.veryai.arcreactor.entity.CouponEntity;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CouponMapper {
    int insert(CouponEntity coupon);
    CouponEntity findById(@Param("id") String id);
    CouponEntity findByIdForUpdate(@Param("id") String id);
    List<CouponEntity> findByIds(@Param("ids") List<String> ids);
    List<CouponEntity> findByIdsForUpdate(@Param("ids") List<String> ids);
    List<CouponEntity> list(@Param("userId") String userId, @Param("type") CouponType type,
                            @Param("status") CouponEntity.Status status, @Param("now") Instant now);
    Instant currentDatabaseTime();
    int lockAll(@Param("ids") List<String> ids, @Param("userId") String userId,
                @Param("orderId") String orderId, @Param("lockedAt") Instant lockedAt);
    int releaseAll(@Param("ids") List<String> ids, @Param("userId") String userId, @Param("orderId") String orderId);
    int consumeAll(@Param("ids") List<String> ids, @Param("userId") String userId, @Param("orderId") String orderId);
    int disable(@Param("id") String id);
}
