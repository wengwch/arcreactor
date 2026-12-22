package cn.veryai.arcreactor.entity;

import java.util.HashSet;
import java.util.Set;

import lombok.Data;
import lombok.experimental.FieldNameConstants;

@FieldNameConstants(innerTypeName = "F")
@Data
public class ImageCategoryEntity {
  private String id;
  private String name;
  private String distro;
  private String version;
  private boolean enabled;
  private String defaultUser = "ubuntu";
  private String cloudInitTemplateSuffix;
  private Set<String> hypervisorTypeIds = new HashSet<>(0);
  private Set<String> userWhitelist = new HashSet<>(0);
}
