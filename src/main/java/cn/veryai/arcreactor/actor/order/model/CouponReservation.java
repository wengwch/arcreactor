package cn.veryai.arcreactor.actor.order.model;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/** Coupon identity and monetary discount confirmed when the order is locked. */
public record CouponReservation(String couponId, CouponType type, BigDecimal discountAmount) implements Serializable {
    public CouponReservation {
        Objects.requireNonNull(type);
        discountAmount = discountAmount.setScale(2);
        if (couponId == null || couponId.isBlank() || discountAmount.signum() < 0) {
            throw new IllegalArgumentException("Invalid reserved coupon");
        }
        if (type.grantsPlan() != (discountAmount.signum() == 0)) {
            throw new IllegalArgumentException("Invalid discount for coupon type");
        }
    }

    public static BigDecimal totalDiscount(List<CouponReservation> reservations) {
        return reservations.stream().map(CouponReservation::discountAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
