package cn.veryai.arcreactor.actor.lease.model;

import java.io.Serializable;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

/** Fixed-duration rental periods. A month always contains thirty 24-hour days. */
public record RentalPlan(Unit unit, int quantity) implements Serializable {
    public enum Unit {
        MINUTE(Duration.ofMinutes(1)), HOUR(Duration.ofHours(1)), DAY(Duration.ofDays(1)),
        WEEK(Duration.ofDays(7)), MONTH(Duration.ofDays(30));

        /** Minute plans are granted by coupons and cannot be purchased or renewed. */
        public static final List<Unit> PURCHASABLE = List.of(HOUR, DAY, WEEK, MONTH);

        private final Duration duration;
        Unit(Duration duration) { this.duration = duration; }
        public Duration duration() { return duration; }
        public boolean isPurchasable() { return PURCHASABLE.contains(this); }
    }

    public RentalPlan {
        Objects.requireNonNull(unit, "unit");
        if (quantity <= 0) throw new IllegalArgumentException("quantity must be positive");
    }

    public Duration duration() { return unit.duration().multipliedBy(quantity); }
}
