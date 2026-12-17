package cn.veryai.arcreactor.actor.lease.event;

import cn.veryai.arcreactor.actor.instance.model.InstanceSpec;
import cn.veryai.arcreactor.actor.lease.model.RentalPlan;
import java.time.Instant;

public record LeaseCreated(String userId, String requestId, InstanceSpec instanceSpec,
    RentalPlan plan, boolean autoRenew, Instant createdAt)
    implements LeaseEvent {}
