package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.entity.CouponEntity;
import java.time.Instant;
import java.util.Set;

/** Trial allowance, validity and current order binding. */
public record TrialVoucherView(String id, String name, String description, Set<String> gpuType, int hours,
                               Instant createdAt, Instant validFrom, Instant expiresAt, CouponEntity.Status status,
                               String userId, String lockedOrderId, Instant lockedAt, Instant usedAt) {
    public static TrialVoucherView from(CouponEntity coupon, Instant now) {
        return new TrialVoucherView(coupon.getId(), coupon.getName(), coupon.getDescription(),
                coupon.couponConditions().gpuTypeIds(), coupon.trialBenefit().gpuHours(), coupon.getCreatedAt(),
                coupon.getValidFrom(), coupon.getExpiresAt(), coupon.effectiveStatus(now), coupon.getUserId(),
                coupon.getLockedOrderId(), coupon.getLockedAt(), coupon.getUsedAt());
    }
}
