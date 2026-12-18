package cn.veryai.arcreactor.entity;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.FieldNameConstants;

@FieldNameConstants(innerTypeName = "F")
@Data
public class GpuTypeEntity {
    private String id;
    private String name;
    private String vendorName;
    private String vendorCode;
    private String productName;
    private String productCode;
    private String description;
    @Schema(description = "GPU 类型是否标记为中国制造。")
    private boolean madeInChina;
    /** 单卡显存容量，单位 GB。 */
    private int vram;
    private String pciPassthroughAlias;
    private String gpuDriverId;
}
