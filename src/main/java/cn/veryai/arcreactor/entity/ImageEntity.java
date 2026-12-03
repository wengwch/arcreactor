package cn.veryai.arcreactor.entity;

import java.time.Instant;

import lombok.Data;
import lombok.experimental.FieldNameConstants;

@FieldNameConstants(innerTypeName = "F")
@Data
public class ImageEntity {
  private String id;
  private String name;
  private String distro;
  private String version;
  private boolean enabled;
  private String imageCategoryId;
  private String gpuDriverId;
  private String osImageId;
  private String regionId;
  private Instant createdAt;
}
