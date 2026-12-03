package cn.veryai.arcreactor.web.params;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateInstanceParam {
  @NotBlank
  @Size(max = 255)
  private String name;
  @Size(max = 255)
  private String description;
  @NotBlank
  @Size(max = 255)
  private String flavorId;
  @NotBlank
  @Size(max = 255)
  @JsonAlias("categoryId")
  private String imageCategoryId;
  @NotBlank
  @Size(max = 255)
  private String hypervisorType;
  /** 可选的宿主机 hostname，指定后仅在匹配的主机上调度。 */
  @Size(max = 255)
  private String hostname;
  @NotBlank
  @Size(max = 255)
  private String regionId;
  @JsonProperty(access = JsonProperty.Access.READ_ONLY)
  private String userId;
}
