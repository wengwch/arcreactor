package cn.veryai.arcreactor.web.params;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class UpdateInstanceRemarkParam {
    @NotNull
    @Size(max = 255)
    private String remark;
}
