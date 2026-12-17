package cn.veryai.arcreactor.actor.order.model;

import java.io.Serializable;
import java.util.List;
import java.util.Objects;

public record CouponPreference(Mode mode, List<String> couponIds) implements Serializable {
    public enum Mode { NONE, SPECIFIED }

    public static final CouponPreference NONE = new CouponPreference(Mode.NONE, List.of());

    public CouponPreference {
        Objects.requireNonNull(mode);
        couponIds = List.copyOf(couponIds);
        if ((mode == Mode.NONE) != couponIds.isEmpty()
                || couponIds.stream().anyMatch(String::isBlank)
                || couponIds.stream().distinct().count() != couponIds.size()) {
            throw new IllegalArgumentException("Invalid coupon selection");
        }
    }

    public static CouponPreference specified(List<String> ids) {
        return new CouponPreference(Mode.SPECIFIED, ids);
    }
}
