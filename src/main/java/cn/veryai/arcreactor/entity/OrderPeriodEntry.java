package cn.veryai.arcreactor.entity;

import java.time.Instant;

/** The confirmed rental period associated with a single order. */
public record OrderPeriodEntry(Instant periodStartsAt, Instant periodEndsAt, Instant periodActualEndsAt) {}
