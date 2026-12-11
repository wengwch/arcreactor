package cn.veryai.arcreactor.actor.lease.event;

import cn.veryai.arcreactor.actor.lease.model.LeaseSettlement;
import java.time.Instant;

/** actualEndsAt is the unrounded end of usage, absent for undelivered purchases. */
public record SettlementRequested(LeaseSettlement settlement, Instant actualEndsAt) implements LeaseEvent {}
