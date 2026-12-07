package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.entity.GpuTypeEntity;

public record GpuTypeView(
        String id,
        String name,
        String vendorName,
        String vendorCode,
        String productName,
        String productCode,
        String description,
        int vram) {
    public static GpuTypeView from(GpuTypeEntity type) {
        return new GpuTypeView(type.getId(), type.getName(), type.getVendorName(), type.getVendorCode(),
                type.getProductName(), type.getProductCode(), type.getDescription(), type.getVram());
    }
}
