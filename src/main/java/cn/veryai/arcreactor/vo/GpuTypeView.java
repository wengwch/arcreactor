package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.entity.GpuTypeEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class GpuTypeView {
    private String id;
    private String name;
    private String vendorName;
    private String vendorCode;
    private String productName;
    private String productCode;
    private String description;
    @Schema(description = "GPU 类型是否标记为中国制造。")
    private boolean madeInChina;
    private int vram;

    public static GpuTypeView from(GpuTypeEntity type) {
        return new GpuTypeView(type.getId(), type.getName(), type.getVendorName(), type.getVendorCode(),
                type.getProductName(), type.getProductCode(), type.getDescription(), type.isMadeInChina(), type.getVram());
    }
}
