package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.entity.HypervisorTypeEntity;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 实例规格各计费周期的原价和折扣价，单位为元。 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FlavorPriceView {
  private BigDecimal originalHourlyPayPrice;
  private BigDecimal originalDailyPayPrice;
  private BigDecimal originalWeeklyPayPrice;
  private BigDecimal originalMonthlyPayPrice;
  private BigDecimal discountHourlyPayPrice;
  private BigDecimal discountDailyPayPrice;
  private BigDecimal discountWeeklyPayPrice;
  private BigDecimal discountMonthlyPayPrice;

  public static FlavorPriceView from(HypervisorTypeEntity type, int gpuCount) {
    BigDecimal gpus = BigDecimal.valueOf(gpuCount);
    return new FlavorPriceView(
        total(type.getOriginalHourlyPayPrice(), gpus),
        total(type.getOriginalDailyPayPrice(), gpus),
        total(type.getOriginalWeeklyPayPrice(), gpus),
        total(type.getOriginalMonthlyPayPrice(), gpus),
        total(type.getDiscountHourlyPayPrice(), gpus),
        total(type.getDiscountDailyPayPrice(), gpus),
        total(type.getDiscountWeeklyPayPrice(), gpus),
        total(type.getDiscountMonthlyPayPrice(), gpus));
  }

  private static BigDecimal total(BigDecimal unitPrice, BigDecimal gpus) {
    return unitPrice == null ? null : unitPrice.multiply(gpus);
  }
}
