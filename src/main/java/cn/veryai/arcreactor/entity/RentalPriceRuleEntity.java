package cn.veryai.arcreactor.entity;

import cn.veryai.arcreactor.actor.lease.model.RentalPlan;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Data;

/** One daily window. A null hypervisorTypeId covers all host types. */
@Data
public class RentalPriceRuleEntity {
    private String id;
    private String hypervisorTypeId;
    private String name;
    private String description;
    private boolean enabled = true;
    private int startMinute;
    private int endMinute;
    private BigDecimal hourlyDiscountRate = BigDecimal.ONE;
    private BigDecimal dailyDiscountRate = BigDecimal.ONE;
    private BigDecimal weeklyDiscountRate = BigDecimal.ONE;
    private BigDecimal monthlyDiscountRate = BigDecimal.ONE;
    private Instant validFrom;
    private Instant validUntil;
    private Instant createdAt;
    private Instant updatedAt;

    public boolean matchesMinute(int minute) {
        if (minute < 0 || minute >= 1440) return false;
        if (startMinute > endMinute) {
            return minute >= startMinute || minute < endMinute;
        }
        return startMinute <= minute && minute < endMinute;
    }

    public BigDecimal discountRate(RentalPlan.Unit unit) {
        return switch (unit) {
            case MINUTE -> throw new IllegalArgumentException("Minute plans cannot be priced");
            case HOUR -> hourlyDiscountRate;
            case DAY -> dailyDiscountRate;
            case WEEK -> weeklyDiscountRate;
            case MONTH -> monthlyDiscountRate;
        };
    }
}
