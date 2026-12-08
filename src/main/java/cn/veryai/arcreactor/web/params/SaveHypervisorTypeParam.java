package cn.veryai.arcreactor.web.params;

import com.fasterxml.jackson.annotation.JsonAlias;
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
    @JsonAlias("cpuType")
    private String cpuTypeId;
    @Size(max = 255)
    @JsonAlias("ramType")
    private String ramTypeId;
    @Size(max = 255)
    @JsonAlias("diskType")
    private String diskTypeId;
    @Size(max = 255)
    @JsonAlias("gpuType")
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
