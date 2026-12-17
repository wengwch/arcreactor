package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.actor.lease.model.RentalPlan;
import cn.veryai.arcreactor.actor.order.model.PriceSource;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

@Schema(description = "查询时刻各租赁周期的整台实例价格，单位为元。")
public record FlavorPriceView(Instant pricingAt, Map<RentalPlan.Unit, PeriodPrice> prices) {

    @Schema(description = "原价、默认折扣价、当前实际价格和价格来源。不可购买时实际价格和来源为 null。")
    public record PeriodPrice(BigDecimal originalPrice, BigDecimal discountPrice,
                              BigDecimal appliedPrice, PriceSource source) {}
}
