package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.entity.CpuTypeEntity;
import cn.veryai.arcreactor.entity.GpuTypeEntity;
import cn.veryai.arcreactor.entity.HypervisorTypeEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import lombok.Data;
import org.springframework.beans.BeanUtils;

/** 宿主机类型及其关联的 CPU、GPU 详情。 */
@Data
public class HypervisorTypeView {
    private String id;
    private String name;
    private String description;
    private int orderIdx;
    private String regionId;

    private String cpuTypeId;
    private String cpuTypeName;
    private String ramTypeId;
    private String diskTypeId;
    private String gpuTypeId;
    private String gpuTypeName;
    private String gpuVendorName;
    private String gpuVendorCode;
    private String gpuProductName;
    private String gpuProductCode;
    private String gpuDescription;
    /** 单卡显存容量，单位 GB。 */
    private Integer gpuVram;

    @Schema(description = "该类型下 hypervisorStatus 为 ACTIVE 的宿主机中，单台最大剩余 GPU 数，无可用 GPU 时为 0。")
    private int availableGpu;

    private int vcpuUnit;
    /** 内存分配单元，单位 GB。 */
    private int ramUnit;
    private int diskUnit;
    private boolean enabled;
    private boolean privately;
    @Schema(description = "宿主机类型是否标记为中国制造。")
    private boolean madeInChina;

    private BigDecimal originalHourlyPayPrice;
    private BigDecimal originalDailyPayPrice;
    private BigDecimal originalWeeklyPayPrice;
    private BigDecimal originalMonthlyPayPrice;

    private BigDecimal discountHourlyPayPrice;
    private BigDecimal discountDailyPayPrice;
    private BigDecimal discountWeeklyPayPrice;
    private BigDecimal discountMonthlyPayPrice;

    public static HypervisorTypeView from(
            HypervisorTypeEntity entity, CpuTypeEntity cpuType, GpuTypeEntity gpuType, int availableGpu) {
        HypervisorTypeView view = new HypervisorTypeView();
        BeanUtils.copyProperties(entity, view);
        view.setAvailableGpu(availableGpu);
        if (cpuType != null) {
            view.setCpuTypeName(cpuType.getName());
        }
        if (gpuType != null) {
            view.setGpuTypeName(gpuType.getName());
            view.setGpuVendorName(gpuType.getVendorName());
            view.setGpuVendorCode(gpuType.getVendorCode());
            view.setGpuProductName(gpuType.getProductName());
            view.setGpuProductCode(gpuType.getProductCode());
            view.setGpuDescription(gpuType.getDescription());
            view.setGpuVram(gpuType.getVram());
        }
        return view;
    }
}
