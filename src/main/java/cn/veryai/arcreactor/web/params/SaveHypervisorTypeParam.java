package cn.veryai.arcreactor.web.params;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class SaveHypervisorTypeParam {
    @NotBlank
    @Size(max = 255)
    private String name;
    private String description;
    private int orderIdx;
    @Size(max = 255)
    private String regionId;
    @Size(max = 255)
    private String cpuTypeId;
    @Size(max = 255)
    private String ramTypeId;
    @Size(max = 255)
    private String diskTypeId;
    @Size(max = 255)
    private String gpuTypeId;
    @PositiveOrZero
    private int vcpuUnit;
    /** 内存分配单元，单位 GB。 */
    @PositiveOrZero
    private int ramUnit;
    @PositiveOrZero
    private int diskUnit;
    @NotNull
    private Boolean enabled = true;
    @NotNull
    private Boolean privately = false;
    @NotNull
    @Schema(description = "宿主机类型是否标记为中国制造，独立于关联 GPU 类型的标识。", defaultValue = "false")
    private Boolean madeInChina = false;
    @DecimalMin("0")
    @Digits(integer = 13, fraction = 6)
    private BigDecimal originalHourlyPayPrice;
    @DecimalMin("0")
    @Digits(integer = 13, fraction = 6)
    private BigDecimal originalDailyPayPrice;
    @DecimalMin("0")
    @Digits(integer = 13, fraction = 6)
    private BigDecimal originalWeeklyPayPrice;
    @DecimalMin("0")
    @Digits(integer = 13, fraction = 6)
    private BigDecimal originalMonthlyPayPrice;
    @DecimalMin("0")
    @Digits(integer = 13, fraction = 6)
    private BigDecimal discountHourlyPayPrice;
    @DecimalMin("0")
    @Digits(integer = 13, fraction = 6)
    private BigDecimal discountDailyPayPrice;
    @DecimalMin("0")
    @Digits(integer = 13, fraction = 6)
    private BigDecimal discountWeeklyPayPrice;
    @DecimalMin("0")
    @Digits(integer = 13, fraction = 6)
    private BigDecimal discountMonthlyPayPrice;
}
