package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.entity.RentalPriceRuleEntity;
import java.math.BigDecimal;
import java.time.Instant;

public record RentalPriceRuleView(
        String id, String hypervisorTypeId, String name, String description, boolean enabled,
        int startMinute, int endMinute,
        BigDecimal hourlyDiscountRate, BigDecimal dailyDiscountRate, BigDecimal weeklyDiscountRate,
        BigDecimal monthlyDiscountRate, Instant validFrom, Instant validUntil,
        Instant createdAt, Instant updatedAt) {

    public static RentalPriceRuleView from(RentalPriceRuleEntity rule) {
        return new RentalPriceRuleView(rule.getId(), rule.getHypervisorTypeId(), rule.getName(),
                rule.getDescription(), rule.isEnabled(), rule.getStartMinute(), rule.getEndMinute(),
                rule.getHourlyDiscountRate(), rule.getDailyDiscountRate(),
                rule.getWeeklyDiscountRate(), rule.getMonthlyDiscountRate(),
                rule.getValidFrom(), rule.getValidUntil(), rule.getCreatedAt(), rule.getUpdatedAt());
    }
}
