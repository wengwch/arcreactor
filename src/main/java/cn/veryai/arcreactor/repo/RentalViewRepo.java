package cn.veryai.arcreactor.repo;

import cn.veryai.arcreactor.actor.lease.model.LeaseState;
import cn.veryai.arcreactor.entity.LeaseViewEntity;
import cn.veryai.arcreactor.entity.OrderViewEntity;
import cn.veryai.arcreactor.mapper.RentalViewMapper;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** Queries rental projections without contacting actors or deciding business transitions. */
@Repository
@RequiredArgsConstructor
public class RentalViewRepo {
    private final RentalViewMapper mapper;

    public List<String> findDueLeases(Instant startTime, Instant endTime) {
        return mapper.findDueLeases(startTime, endTime);
    }

    public List<LeaseViewEntity> findLeasesByUser(String userId) {
        return mapper.findLeasesByUser(userId);
    }

    public List<LeaseViewEntity> findLeases(String userId, LeaseState.Phase phase) {
        return mapper.findLeases(userId, phase);
    }

    public List<LeaseViewEntity> findLeasesByUserAndUpdateTime(
            String userId, Instant startTime, Instant endTime, List<LeaseState.Phase> phases) {
        return mapper.findLeasesByUserAndUpdateTime(userId, startTime, endTime, phases);
    }

    public LeaseViewEntity findLeaseByUserAndId(String userId, String leaseId) {
        return mapper.findLeaseByUserAndId(userId, leaseId);
    }

    public OrderViewEntity findOrderByUserAndId(String userId, String orderId) {
        return mapper.findOrderByUserAndId(userId, orderId);
    }

    public List<OrderViewEntity> findOrdersByUserAndLeaseId(String userId, String leaseId) {
        return mapper.findOrdersByUserAndLeaseId(userId, leaseId);
    }
}
