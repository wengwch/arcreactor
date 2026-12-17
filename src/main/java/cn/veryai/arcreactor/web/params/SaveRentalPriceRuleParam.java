package cn.veryai.arcreactor.web.params;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

public record SaveRentalPriceRuleParam(
        @Schema(description = "宿主机类型 ID，省略或传 null 表示所有机型。")
        @Size(max = 255) @Pattern(regexp = ".*\\S.*") String hypervisorTypeId,

        @NotBlank @Size(max = 255) String name,
        @Size(max = 65535) String description,

        @Schema(description = "是否启用。省略或传 null 时，创建默认启用，修改沿用原开关状态。")
        Boolean enabled,

        @Schema(description = "计价时区每日起始分钟，含该分钟。")
        @NotNull @Min(0) @Max(1439) Integer startMinute,

        @Schema(description = "每日结束分钟，不含该分钟。1440 表示午夜，小于起始分钟表示跨午夜。")
        @NotNull @Min(1) @Max(1440) Integer endMinute,

        @Schema(description = "小时租原价的实付比例，0.8 表示八折。", defaultValue = "1", example = "0.8")
        @DecimalMin(value = "0", inclusive = false) @DecimalMax("1") @Digits(integer = 1, fraction = 6)
        BigDecimal hourlyDiscountRate,

        @Schema(description = "日租原价的实付比例。", defaultValue = "1")
        @DecimalMin(value = "0", inclusive = false) @DecimalMax("1") @Digits(integer = 1, fraction = 6)
        BigDecimal dailyDiscountRate,

        @Schema(description = "周租原价的实付比例。", defaultValue = "1")
        @DecimalMin(value = "0", inclusive = false) @DecimalMax("1") @Digits(integer = 1, fraction = 6)
        BigDecimal weeklyDiscountRate,

        @Schema(description = "月租原价的实付比例。", defaultValue = "1")
        @DecimalMin(value = "0", inclusive = false) @DecimalMax("1") @Digits(integer = 1, fraction = 6)
        BigDecimal monthlyDiscountRate,

        @Schema(description = "生效时间可设为过去的时间。省略或传 null 时，创建默认使用当前时间，修改沿用原生效时间。")
        Instant validFrom,

        @Schema(description = "失效时间须晚于生效时间。省略或传 null 时长期有效。")
        Instant validUntil) {}
