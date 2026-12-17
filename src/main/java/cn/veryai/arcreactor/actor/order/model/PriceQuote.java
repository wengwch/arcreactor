package cn.veryai.arcreactor.actor.order.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/** Product prices and base amount for the requested plan. Unit prices retain their original precision. */
public record PriceQuote(String pricingVersion, Instant quotedAt, BigDecimal originalUnitPrice,
                         BigDecimal appliedUnitPrice, int billingUnits, BigDecimal baseAmount,
                         PriceSource source, String ruleId) {
    public PriceQuote {
        Objects.requireNonNull(source);
        if (source == PriceSource.TIME_SLOT ? ruleId == null || ruleId.isBlank() : ruleId != null) {
            throw new IllegalArgumentException("Rule ID must identify the winning time slot");
        }
    }
}
