package cn.veryai.arcreactor.web.params;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class SaveImageParam {
    @NotBlank
    @Size(max = 255)
    private String name;
    @Size(max = 255)
    private String distro;
    @Size(max = 255)
    private String version;
    @NotNull
    private Boolean enabled = false;
    @Size(max = 255)
    @JsonAlias("categoryId")
    private String imageCategoryId;
    @Size(max = 255)
    @JsonAlias("gpuDriver")
    private String gpuDriverId;
    @NotBlank
    @Size(max = 255)
    private String osImageId;
    @NotBlank
    @Size(max = 255)
    private String regionId;
}
