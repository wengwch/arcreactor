package cn.veryai.arcreactor.actor.lease.model;

import java.io.Serializable;
import java.time.Instant;

public record LeasePeriod(
    long periodSeq,
    String orderId,
    RentalPlan plan,
    Instant startsAt,
    Instant endsAt)
    implements Serializable {}
