package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.actor.lease.model.RentalPlan.Unit;
import cn.veryai.arcreactor.actor.order.model.PriceQuote;
import cn.veryai.arcreactor.actor.order.model.PriceSource;
import cn.veryai.arcreactor.actor.order.model.PricingContext;
import cn.veryai.arcreactor.config.RentalPricingProperties;
import cn.veryai.arcreactor.entity.HypervisorTypeEntity;
import cn.veryai.arcreactor.entity.RentalPriceRuleEntity;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.mapper.RentalPriceRuleMapper;
import cn.veryai.arcreactor.repo.HypervisorTypeRepo;
import cn.veryai.arcreactor.vo.FlavorPriceView;
import cn.veryai.arcreactor.vo.FlavorPriceView.PeriodPrice;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Preview and checkout share the same product price selection and final rounding. */
@Service
@RequiredArgsConstructor
public class RentalPriceService {
    private final HypervisorTypeRepo hypervisorTypes;
    private final RentalPriceRuleMapper priceRules;
    private final RentalPricingProperties properties;
    private final Clock clock;

    /** A definitive rejection. Infrastructure failures still propagate for retry. */
    public static final class Unavailable extends RuntimeException {
        private Unavailable() {
            super(ErrorCode.RENTAL_PRICE_UNAVAILABLE.name());
        }
    }

    private record ResolvedPrice(BigDecimal original, BigDecimal discount, BigDecimal applied,
                                 PriceSource source, String ruleId) {}

    /** Called inside the payment snapshot transaction with the persisted purchase time. */
    public PriceQuote quote(PricingContext context) {
        var plan = context.requestedPlan();
        if (!plan.unit().isPurchasable()) throw new Unavailable();
        var type = hypervisorTypes.findById(context.hypervisorTypeId());
        if (type == null) throw new Unavailable();

        var rules = matchingRules(type.getId(), context.pricingAt());
        var price = resolvePrice(type, plan.unit(), rules);
        int units = billingUnits(context.gpuCount());
        BigDecimal amount = calculateAmount(price.applied(), units, plan.quantity());
        if (!isPurchasable(amount)) throw new Unavailable();

        return new PriceQuote("V2", now(), price.original(), price.applied(), units, amount,
                price.source(), price.ruleId());
    }

    @Transactional(readOnly = true)
    public FlavorPriceView getPrices(String hypervisorTypeId, int gpuCount) {
        Instant pricingAt = now();
        var type = hypervisorTypes.findById(hypervisorTypeId);
        if (type == null) throw new BaseException(ErrorCode.HYPERVISOR_TYPE_NOT_FOUND);

        int units = billingUnits(gpuCount);
        var rules = matchingRules(type.getId(), pricingAt);
        var prices = new EnumMap<Unit, PeriodPrice>(Unit.class);
        for (Unit unit : Unit.PURCHASABLE) {
            var price = resolvePrice(type, unit, rules);
            BigDecimal applied = calculateAmount(price.applied(), units, 1);
            boolean available = isPurchasable(applied);
            prices.put(unit, new PeriodPrice(
                    calculateAmount(price.original(), units, 1), calculateAmount(price.discount(), units, 1),
                    available ? applied : null, available ? price.source() : null));
        }
        return new FlavorPriceView(pricingAt, prices);
    }

    private List<RentalPriceRuleEntity> matchingRules(String typeId, Instant pricingAt) {
        int minute = pricingAt.atZone(properties.getZoneId()).toLocalTime().toSecondOfDay() / 60;
        return priceRules.findEffectiveRules(typeId, pricingAt).stream()
                .filter(rule -> rule.matchesMinute(minute))
                .toList();
    }

    // Each period can have a different winner. Scope only breaks equal-rate ties.
    private static RentalPriceRuleEntity findBestRule(List<RentalPriceRuleEntity> rules, Unit unit) {
        return rules.stream()
                .filter(rule -> rule.discountRate(unit).compareTo(BigDecimal.ONE) < 0)
                .min(Comparator.comparing((RentalPriceRuleEntity rule) -> rule.discountRate(unit))
                        .thenComparing(rule -> rule.getHypervisorTypeId() == null)
                        .thenComparing(RentalPriceRuleEntity::getId))
                .orElse(null);
    }

    private static ResolvedPrice resolvePrice(HypervisorTypeEntity type, Unit unit, List<RentalPriceRuleEntity> rules) {
        BigDecimal original = switch (unit) {
            case MINUTE -> throw new Unavailable();
            case HOUR -> type.getOriginalHourlyPayPrice();
            case DAY -> type.getOriginalDailyPayPrice();
            case WEEK -> type.getOriginalWeeklyPayPrice();
            case MONTH -> type.getOriginalMonthlyPayPrice();
        };
        BigDecimal discount = switch (unit) {
            case MINUTE -> throw new Unavailable();
            case HOUR -> type.getDiscountHourlyPayPrice();
            case DAY -> type.getDiscountDailyPayPrice();
            case WEEK -> type.getDiscountWeeklyPayPrice();
            case MONTH -> type.getDiscountMonthlyPayPrice();
        };

        // A time slot always discounts the original unit price, never the already discounted price.
        BigDecimal applied = original;
        PriceSource source = PriceSource.ORIGINAL;
        if (discount != null && (original == null || discount.compareTo(original) < 0)) {
            applied = discount;
            source = PriceSource.DISCOUNT;
        }
        var rule = findBestRule(rules, unit);
        if (rule != null && original != null) {
            BigDecimal slot = applied.multiply(rule.discountRate(unit));
            return new ResolvedPrice(original, discount, slot, PriceSource.TIME_SLOT, rule.getId());
        }
        return new ResolvedPrice(original, discount, applied, source, null);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static int billingUnits(int gpuCount) {
        if (gpuCount < 0) throw new IllegalArgumentException("Invalid GPU count");
        return gpuCount == 0 ? 1 : gpuCount;
    }

    private static BigDecimal calculateAmount(BigDecimal unitPrice, int units, int quantity) {
        if (unitPrice == null) return null;
        return unitPrice.multiply(BigDecimal.valueOf(units)).multiply(BigDecimal.valueOf(quantity))
                .setScale(2, RoundingMode.HALF_UP);
    }

    private static boolean isPurchasable(BigDecimal amount) {
        return amount != null && amount.signum() > 0 && amount.precision() <= 19;
    }
}
