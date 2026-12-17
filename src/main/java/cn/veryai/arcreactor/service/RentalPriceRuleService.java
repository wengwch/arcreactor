package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.entity.RentalPriceRuleEntity;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.mapper.RentalPriceRuleMapper;
import cn.veryai.arcreactor.repo.HypervisorTypeRepo;
import cn.veryai.arcreactor.vo.RentalPriceRuleView;
import cn.veryai.arcreactor.web.params.SaveRentalPriceRuleParam;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RentalPriceRuleService {
    private final RentalPriceRuleMapper rules;
    private final HypervisorTypeRepo hypervisorTypes;
    private final Clock clock;

    public List<RentalPriceRuleView> list(String hypervisorTypeId, Boolean enabled) {
        return rules.list(hypervisorTypeId, enabled).stream()
                .map(RentalPriceRuleView::from)
                .toList();
    }

    public RentalPriceRuleView get(String id) {
        var rule = rules.findById(id);
        if (rule == null) throw new BaseException(ErrorCode.RENTAL_PRICE_RULE_NOT_FOUND);
        return RentalPriceRuleView.from(rule);
    }

    @Transactional
    public RentalPriceRuleView create(SaveRentalPriceRuleParam param) {
        Instant now = now();
        var rule = new RentalPriceRuleEntity();
        rule.setId(UUID.randomUUID().toString());
        rule.setCreatedAt(now);
        rule.setValidFrom(now);
        apply(rule, param, now);
        if (rules.insert(rule) != 1) throw new IllegalStateException("Failed to create rental price rule");
        return RentalPriceRuleView.from(rule);
    }

    @Transactional
    public RentalPriceRuleView update(String id, SaveRentalPriceRuleParam param) {
        var rule = rules.findByIdForUpdate(id);
        if (rule == null) throw new BaseException(ErrorCode.RENTAL_PRICE_RULE_NOT_FOUND);
        apply(rule, param, now());
        if (rules.update(rule) == 0) return get(id);
        return RentalPriceRuleView.from(rule);
    }

    @Transactional
    public void delete(String id) {
        if (rules.deleteById(id) == 0) throw new BaseException(ErrorCode.RENTAL_PRICE_RULE_NOT_FOUND);
    }

    private void apply(RentalPriceRuleEntity rule, SaveRentalPriceRuleParam param, Instant now) {
        if (param.startMinute().equals(param.endMinute())) {
            throw new BaseException(ErrorCode.RENTAL_PRICE_RULE_INVALID_WINDOW);
        }
        String typeId = param.hypervisorTypeId();
        if (typeId != null) {
            var type = hypervisorTypes.findById(typeId);
            if (type == null) throw new BaseException(ErrorCode.HYPERVISOR_TYPE_NOT_FOUND);
            typeId = type.getId();
        }

        Instant from = param.validFrom() == null ? rule.getValidFrom()
                : param.validFrom().truncatedTo(ChronoUnit.MICROS);
        Instant until = param.validUntil() == null ? null : param.validUntil().truncatedTo(ChronoUnit.MICROS);
        if (until != null && !until.isAfter(from)) {
            throw new BaseException(ErrorCode.RENTAL_PRICE_RULE_INVALID_VALIDITY);
        }

        rule.setHypervisorTypeId(typeId);
        rule.setName(param.name());
        rule.setDescription(param.description());
        if (param.enabled() != null) rule.setEnabled(param.enabled());
        rule.setStartMinute(param.startMinute());
        rule.setEndMinute(param.endMinute());
        rule.setHourlyDiscountRate(rate(param.hourlyDiscountRate()));
        rule.setDailyDiscountRate(rate(param.dailyDiscountRate()));
        rule.setWeeklyDiscountRate(rate(param.weeklyDiscountRate()));
        rule.setMonthlyDiscountRate(rate(param.monthlyDiscountRate()));
        rule.setValidFrom(from);
        rule.setValidUntil(until);
        rule.setUpdatedAt(now);
    }

    private static BigDecimal rate(BigDecimal value) {
        return value == null ? BigDecimal.ONE : value;
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
