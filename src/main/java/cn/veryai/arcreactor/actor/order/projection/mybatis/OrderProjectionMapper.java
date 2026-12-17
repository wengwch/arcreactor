package cn.veryai.arcreactor.actor.order.projection.mybatis;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OrderProjectionMapper {
    Long findVersionForUpdate(@Param("orderId") String orderId);

    int insertCreated(
            @Param("orderId") String orderId,
            @Param("userId") String userId,
            @Param("leaseId") String leaseId,
            @Param("version") long version,
            @Param("createdAt") Instant createdAt);

    int updateLocked(
            @Param("orderId") String orderId,
            @Param("amount") BigDecimal amount,
            @Param("couponIds") Set<String> couponIds,
            @Param("version") long version,
            @Param("updatedAt") Instant updatedAt);

    int updateSettlementRequested(
            @Param("orderId") String orderId,
            @Param("version") long version,
            @Param("updatedAt") Instant updatedAt);

    int updateSettled(
            @Param("orderId") String orderId,
            @Param("deductAmount") BigDecimal deductAmount,
            @Param("version") long version,
            @Param("updatedAt") Instant updatedAt);

    int updateInsufficientFunds(
            @Param("orderId") String orderId,
            @Param("error") String error,
            @Param("version") long version,
            @Param("updatedAt") Instant updatedAt);

    int updateError(
            @Param("orderId") String orderId,
            @Param("error") String error,
            @Param("version") long version,
            @Param("updatedAt") Instant updatedAt);

    int updateRejected(
            @Param("orderId") String orderId,
            @Param("error") String error,
            @Param("version") long version,
            @Param("updatedAt") Instant updatedAt);
}
