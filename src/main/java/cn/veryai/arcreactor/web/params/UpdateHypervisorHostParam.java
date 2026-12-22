package cn.veryai.arcreactor.web.params;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class UpdateHypervisorHostParam {
    @NotBlank
    @Size(max = 255)
    private String name;
    private String description;
    @JsonAlias("hypervisorType")
    @Size(max = 255)
    private String hypervisorTypeId;
    @JsonAlias("cpuType")
    @Size(max = 255)
    private String cpuTypeId;
    @JsonAlias("ramType")
    @Size(max = 255)
    private String ramTypeId;
    @JsonAlias("diskType")
    @Size(max = 255)
    private String diskTypeId;
    @JsonAlias("gpuType")
    @Size(max = 255)
    private String gpuTypeId;
    @PositiveOrZero
    private int gpus;
}
