package cn.veryai.arcreactor.actor.order.model;

import java.math.BigDecimal;
import java.util.Objects;

/** Immutable payment decision. A fully covered trial has no product quote. */
public record OrderPaymentSnapshot(PriceQuote quote, OrderLockResult result) {
    public OrderPaymentSnapshot {
        Objects.requireNonNull(result);
        var reservations = result.couponReservations();
        BigDecimal discount = CouponReservation.totalDiscount(reservations);
        if (reservations.stream().anyMatch(c -> c.type().grantsPlan())) {
            if (quote != null || discount.signum() != 0) {
                throw new IllegalArgumentException("A granted rental period requires no monetary discount or quote");
            }
        } else if (quote == null || quote.baseAmount().signum() <= 0
                || quote.baseAmount().subtract(discount).compareTo(result.terms().amount()) != 0) {
            throw new IllegalArgumentException("Payment amount differs from the discounted quote");
        }
    }

    public void validateFor(PricingContext context) {
        if (!context.couponPreference().couponIds().equals(result.couponIds())
                || quote != null && !result.terms().effectivePlan().equals(context.requestedPlan())) {
            throw new IllegalStateException("Payment terms differ from the original request");
        }
    }
}
