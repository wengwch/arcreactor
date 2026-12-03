package cn.veryai.arcreactor.entity;

import lombok.Data;
import lombok.experimental.FieldNameConstants;

@FieldNameConstants(innerTypeName = "F")
@Data
public class GpuDriverEntity {
    private String id;
    private String name;
    private String vendorName;
    private String version;
    private String description;
}
