package cn.veryai.arcreactor.web.params;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class SaveFlavorParam {
    @NotBlank
    @Size(max = 255)
    private String name;
    private String description;
    @PositiveOrZero
    private int vcpus;
    @NotNull
    @Positive
    private Integer numaNodeCnt;
    @NotNull
    @Positive
    private Integer socketCnt;
    /** 内存容量，单位 GB。 */
    @PositiveOrZero
    private int ram;
    @PositiveOrZero
    private int disk;
    @PositiveOrZero
    private int gpus;
    @NotBlank
    @Size(max = 255)
    private String hypervisorType;
    @Size(max = 255)
    @JsonAlias("cpuType")
    private String cpuTypeId;
    @Size(max = 255)
    @JsonAlias("ramType")
    private String ramTypeId;
    @Size(max = 255)
    @JsonAlias("diskType")
    private String diskTypeId;
    @Size(max = 255)
    @JsonAlias("gpuType")
    private String gpuTypeId;
    @NotBlank
    @Size(max = 255)
    private String regionId;
    @NotNull
    private boolean enabled = true;
    @NotBlank
    @Size(max = 255)
    private String osFlavorId;
}
