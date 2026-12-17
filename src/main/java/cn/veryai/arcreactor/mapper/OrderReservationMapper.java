package cn.veryai.arcreactor.mapper;

import cn.veryai.arcreactor.entity.OrderReservationEntity;
import java.math.BigDecimal;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OrderReservationMapper {
    void claim(@Param("orderId") String orderId, @Param("userId") String userId,
               @Param("leaseId") String leaseId, @Param("request") String request);
    OrderReservationEntity findByOrderIdForUpdate(@Param("orderId") String orderId);
    int savePaymentSnapshot(@Param("orderId") String orderId, @Param("snapshot") String snapshot,
                            @Param("amount") BigDecimal amount, @Param("covered") boolean covered);
    int finishLock(@Param("orderId") String orderId, @Param("error") String error);
    int requestDeduction(@Param("orderId") String orderId, @Param("amount") BigDecimal amount);
    int finishSettlement(@Param("orderId") String orderId, @Param("error") String error);
}
