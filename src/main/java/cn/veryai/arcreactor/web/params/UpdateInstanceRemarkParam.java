package cn.veryai.arcreactor.web.params;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class UpdateInstanceRemarkParam {
    @NotNull
    @Size(max = 255)
    @Schema(description = "实例备注，最多 255 个 UTF-16 代码单元。传入空字符串可清空。")
    private String remark;
}
