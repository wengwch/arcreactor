package cn.veryai.arcreactor.actor.lease.command;

import cn.veryai.arcreactor.actor.instance.model.InstanceSpec;
import cn.veryai.arcreactor.actor.lease.model.RentalPlan;
import cn.veryai.arcreactor.actor.lease.reply.LeaseReply;
import cn.veryai.arcreactor.actor.order.model.TrialVoucherPayment;
import org.apache.pekko.actor.typed.ActorRef;

public record CreateLease(String requestId, InstanceSpec spec,
        RentalPlan plan, boolean autoRenew, TrialVoucherPayment trialVoucher,
        ActorRef<LeaseReply> replyTo) implements LeaseCommand {}
