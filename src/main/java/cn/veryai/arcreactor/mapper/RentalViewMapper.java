package cn.veryai.arcreactor.mapper;

import cn.veryai.arcreactor.actor.lease.model.LeaseState;
import cn.veryai.arcreactor.entity.LeaseDueEntry;
import cn.veryai.arcreactor.entity.LeaseViewEntity;
import cn.veryai.arcreactor.entity.OrderViewEntity;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface RentalViewMapper {
    List<LeaseDueEntry> findDueLeases(
            @Param("cutoff") Instant cutoff,
            @Param("after") LeaseDueEntry after,
            @Param("limit") int limit);

    List<LeaseViewEntity> findLeasesByUser(@Param("userId") String userId);

    List<LeaseViewEntity> findLeasesByUserAndUpdateTime(
            @Param("userId") String userId, @Param("startTime") Instant startTime, @Param("endTime") Instant endTime,
            @Param("phases") List<LeaseState.Phase> phases);

    LeaseViewEntity findLeaseByUserAndId(@Param("userId") String userId, @Param("leaseId") String leaseId);

    OrderViewEntity findOrderByUserAndId(@Param("userId") String userId, @Param("orderId") String orderId);

    List<OrderViewEntity> findOrdersByUserAndLeaseId(
            @Param("userId") String userId, @Param("leaseId") String leaseId);
}
