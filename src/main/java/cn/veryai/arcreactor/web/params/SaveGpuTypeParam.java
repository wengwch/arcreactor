package cn.veryai.arcreactor.web.params;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class SaveGpuTypeParam {
    @NotBlank
    @Size(max = 255)
    private String name;
    @Size(max = 255)
    private String vendorName;
    @Size(max = 255)
    private String vendorCode;
    @Size(max = 255)
    private String productName;
    @Size(max = 255)
    private String productCode;
    private String description;
    @NotNull
    @Schema(description = "GPU 类型是否标记为中国制造。", defaultValue = "false")
    private Boolean madeInChina = false;
    /** 单卡显存容量，单位 GB。 */
    @PositiveOrZero
    private long vram;
    @Size(max = 255)
    private String gpuDriverId;
}
