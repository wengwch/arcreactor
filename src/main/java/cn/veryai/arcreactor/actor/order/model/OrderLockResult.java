package cn.veryai.arcreactor.actor.order.model;

import cn.veryai.arcreactor.actor.lease.model.RentalPlan;
import java.io.Serializable;
import java.util.List;
import java.util.Objects;

public record OrderLockResult(OrderTerms terms, List<CouponReservation> couponReservations) implements Serializable {
    public OrderLockResult {
        Objects.requireNonNull(terms);
        couponReservations = List.copyOf(couponReservations);
        long distinctIds = couponReservations.stream().map(CouponReservation::couponId).distinct().count();
        if (distinctIds != couponReservations.size()) {
            throw new IllegalArgumentException("Duplicate coupon reservation");
        }
        var types = couponReservations.stream().map(CouponReservation::type).toList();
        if (!CouponType.canCombine(types)) {
            throw new IllegalArgumentException("Invalid coupon combination");
        }
        boolean granted = types.stream().anyMatch(CouponType::grantsPlan);
        if (granted != (terms.effectivePlan().unit() == RentalPlan.Unit.MINUTE)) {
            throw new IllegalArgumentException("Only coupon-granted rental periods use minutes");
        }
        if (granted) {
            if (terms.amount().signum() != 0) throw new IllegalArgumentException("A granted rental period must be free");
        } else if (terms.amount().signum() == 0 && CouponReservation.totalDiscount(couponReservations).signum() == 0) {
            throw new IllegalArgumentException("A free order requires coupon coverage");
        }
    }

    public List<String> couponIds() {
        return couponReservations.stream().map(CouponReservation::couponId).toList();
    }
}
