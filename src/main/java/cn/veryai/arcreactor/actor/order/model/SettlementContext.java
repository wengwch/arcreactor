package cn.veryai.arcreactor.actor.order.model;

import java.io.Serializable;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/** Actual usage fixed by the lease before settlement. All three times are absent before delivery. */
public record SettlementContext(Instant startsAt, Instant endsAt, Instant actualEndsAt) implements Serializable {
    public SettlementContext {
        if (startsAt == null) {
            if (endsAt != null || actualEndsAt != null) {
                throw new IllegalArgumentException("An unstarted period cannot have an end time");
            }
        } else if (endsAt == null || actualEndsAt == null || !endsAt.isAfter(startsAt)
                || actualEndsAt.isBefore(startsAt) || actualEndsAt.isAfter(endsAt)) {
            throw new IllegalArgumentException("Invalid settlement period");
        }
    }

    public static SettlementContext started(Instant startsAt, Instant endsAt, Instant actualEndsAt) {
        return new SettlementContext(Objects.requireNonNull(startsAt), endsAt, actualEndsAt);
    }

    public static SettlementContext notStarted() {
        return new SettlementContext(null, null, null);
    }

    public boolean matches(PricingContext pricing, OrderTerms terms) {
        // Even a renewal with a scheduled start may fail before the lease starts the period.
        if (startsAt == null) return true;
        return (pricing.startsAt() == null || pricing.startsAt().equals(startsAt))
                && Duration.between(startsAt, endsAt).equals(terms.effectivePlan().duration());
    }
}
