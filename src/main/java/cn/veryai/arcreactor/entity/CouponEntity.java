package cn.veryai.arcreactor.entity;

import cn.veryai.arcreactor.actor.order.model.CouponType;
import cn.veryai.arcreactor.actor.order.model.PurchaseScene;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import lombok.Data;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

@Data
public class CouponEntity {
    /** NOT_STARTED and EXPIRED are derived at read time for AVAILABLE rows. */
    public enum Status { NOT_STARTED, AVAILABLE, LOCKED, USED, DISABLED, EXPIRED }

    // Reject unknown conditions instead of silently widening eligibility.
    private static final JsonMapper RULE_MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .build();

    public sealed interface CouponBenefit permits TrialBenefit, DiscountBenefit {}

    /** Amount rules can use the original quote for thresholds and the remaining balance for stacking. */
    public non-sealed interface DiscountBenefit extends CouponBenefit {
        BigDecimal discountAmount(BigDecimal baseAmount, BigDecimal remaining);
    }

    public record TrialBenefit(int gpuHours) implements CouponBenefit {
        public TrialBenefit {
            if (gpuHours <= 0) throw new IllegalArgumentException("Invalid GPU hours");
        }
    }

    public record CouponConditions(Set<String> gpuTypeIds, Set<PurchaseScene> scenes) {
        public CouponConditions {
            gpuTypeIds = Set.copyOf(gpuTypeIds);
            scenes = Set.copyOf(scenes);
            if (gpuTypeIds.stream().anyMatch(String::isBlank) || scenes.isEmpty()) {
                throw new IllegalArgumentException("Invalid coupon conditions");
            }
        }
    }

    private String id;
    private String userId;
    private CouponType type;
    private String name;
    private String description;
    private int ruleVersion;
    private String benefit;
    private String conditions;
    private Status status;
    private Instant validFrom;
    private Instant expiresAt;
    private Instant createdAt;
    private String lockedOrderId;
    private Instant lockedAt;
    private Instant usedAt;

    /** The validity interval includes validFrom and excludes expiresAt. Keep getStatus() for storage. */
    public Status effectiveStatus(Instant now) {
        if (status != Status.AVAILABLE) return status;
        if (now.isBefore(validFrom)) return Status.NOT_STARTED;
        if (!now.isBefore(expiresAt)) return Status.EXPIRED;
        return Status.AVAILABLE;
    }

    public boolean isAvailable(Instant now) {
        return effectiveStatus(now) == Status.AVAILABLE;
    }

    public void setTrialRules(TrialBenefit trial, CouponConditions couponConditions) {
        type = CouponType.TRIAL;
        ruleVersion = 1;
        benefit = RULE_MAPPER.writeValueAsString(trial);
        conditions = RULE_MAPPER.writeValueAsString(couponConditions);
    }

    public TrialBenefit trialBenefit() {
        return RULE_MAPPER.readValue(benefit, TrialBenefit.class);
    }

    public CouponConditions couponConditions() {
        return RULE_MAPPER.readValue(conditions, CouponConditions.class);
    }
}
