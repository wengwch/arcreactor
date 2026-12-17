package cn.veryai.arcreactor.actor.lease.projection.mybatis;

import cn.veryai.arcreactor.actor.lease.model.LeasePeriod;
import cn.veryai.arcreactor.actor.lease.model.LeasePurchase;
import cn.veryai.arcreactor.actor.lease.model.RentalPlan;
import cn.veryai.arcreactor.actor.order.model.OrderTerms;
import java.math.BigDecimal;
import java.time.Instant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface LeaseProjectionMapper {
    Long findProjectionVersionForUpdate(
            @Param("leaseId") String leaseId);

    int insertCreated(
            @Param("leaseId") String leaseId,
            @Param("userId") String userId,
            @Param("plan") RentalPlan plan,
            @Param("autoRenew") boolean autoRenew,
            @Param("projectionVersion") long projectionVersion,
            @Param("createdAt") Instant createdAt,
            @Param("updatedAt") Instant updatedAt);

    int updateRenewalPlan(
            @Param("leaseId") String leaseId,
            @Param("plan") RentalPlan plan,
            @Param("planRevision") long planRevision,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateAutoRenew(
            @Param("leaseId") String leaseId,
            @Param("enabled") boolean enabled,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateRenewalStarted(
            @Param("leaseId") String leaseId,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updatePurchaseRequested(
            @Param("leaseId") String leaseId,
            @Param("purchase") LeasePurchase purchase,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updatePurchaseLocked(
            @Param("leaseId") String leaseId,
            @Param("totalAmount") BigDecimal totalAmount,
            @Param("terms") OrderTerms terms,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateSettlementRequested(
            @Param("leaseId") String leaseId,
            @Param("orderId") String orderId,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateSettlementCompleted(
            @Param("leaseId") String leaseId,
            @Param("totalAmount") BigDecimal totalAmount,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updatePeriodEnded(
            @Param("leaseId") String leaseId,
            @Param("endsAt") Instant endsAt,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updatePeriodStarted(
            @Param("leaseId") String leaseId,
            @Param("period") LeasePeriod period,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    String findPeriodOrderForUpdate(
            @Param("leaseId") String leaseId,
            @Param("orderId") String orderId);

    int updateOrderPeriod(
            @Param("leaseId") String leaseId,
            @Param("period") LeasePeriod period);

    int updateOrderActualEnd(
            @Param("leaseId") String leaseId,
            @Param("orderId") String orderId,
            @Param("actualEndsAt") Instant actualEndsAt);

    int updateSuspended(
            @Param("leaseId") String leaseId,
            @Param("error") String error,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateTerminationStarted(
            @Param("leaseId") String leaseId,
            @Param("terminatedAt") Instant terminatedAt,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateTerminationPrepared(
            @Param("leaseId") String leaseId,
            @Param("terminatedAt") Instant terminatedAt,
            @Param("error") String error,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateTerminated(
            @Param("leaseId") String leaseId,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateProjectionVersion(
            @Param("leaseId") String leaseId,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);
}
