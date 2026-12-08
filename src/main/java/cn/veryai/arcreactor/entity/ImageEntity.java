package cn.veryai.arcreactor.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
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
  @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
  private Instant createdAt;
}
