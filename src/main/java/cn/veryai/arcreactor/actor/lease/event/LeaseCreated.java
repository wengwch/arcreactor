package cn.veryai.arcreactor.actor.lease.event;

import cn.veryai.arcreactor.actor.instance.model.InstanceSpec;
import cn.veryai.arcreactor.actor.lease.model.RentalPlan;
import cn.veryai.arcreactor.actor.order.model.TrialVoucherPayment;
import java.time.Instant;

public record LeaseCreated(String userId, String requestId,
        InstanceSpec instanceSpec, RentalPlan plan, boolean autoRenew,
        TrialVoucherPayment trialVoucher, Instant createdAt) implements LeaseEvent {}

