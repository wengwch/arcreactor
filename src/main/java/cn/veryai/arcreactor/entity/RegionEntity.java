package cn.veryai.arcreactor.entity;

import lombok.Data;
import lombok.experimental.FieldNameConstants;

@FieldNameConstants(innerTypeName = "F")
@Data
public class RegionEntity {
  private String id;
  private String name;
  private String desc;
  private int orderIdx;
  private String clusterId;
  private boolean enabled;

  public boolean isEnabled() {
    return enabled && clusterId != null && !clusterId.isBlank();
  }
}
