package cn.veryai.arcreactor.web.params;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class SaveRegionParam {
    @NotBlank
    @Size(max = 255)
    private String name;
    private String desc;
    private int orderIdx;
    @Schema(description = "所属集群 ID。省略、传 null 或空白时解除绑定，区域自动停用。")
    @Size(max = 255)
    private String clusterId;
    @NotNull
    private Boolean enabled = true;
}
