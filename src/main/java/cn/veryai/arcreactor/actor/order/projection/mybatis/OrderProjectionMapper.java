package cn.veryai.arcreactor.actor.order.projection.mybatis;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OrderProjectionMapper {
    Long findProjectionVersionForUpdate(@Param("orderId") String orderId);

    int insertCreated(
            @Param("orderId") String orderId,
            @Param("userId") String userId,
            @Param("leaseId") String leaseId,
            @Param("projectionVersion") long projectionVersion,
            @Param("createdAt") Instant createdAt);

    int updateLocked(
            @Param("orderId") String orderId,
            @Param("amount") BigDecimal amount,
            @Param("couponIds") Set<String> couponIds,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateSettlementRequested(
            @Param("orderId") String orderId,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateSettled(
            @Param("orderId") String orderId,
            @Param("deductAmount") BigDecimal deductAmount,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateInsufficientFunds(
            @Param("orderId") String orderId,
            @Param("error") String error,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateError(
            @Param("orderId") String orderId,
            @Param("error") String error,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateRejected(
            @Param("orderId") String orderId,
            @Param("error") String error,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);
}
