package cn.veryai.arcreactor.web.params;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.HashSet;
import java.util.Set;

@Data
public class SaveImageCategoryParam {
    @NotBlank
    @Size(max = 255)
    private String name;
    @Size(max = 255)
    private String distro;
    @Size(max = 255)
    private String version;
    @NotNull
    private Boolean enabled = false;
    @NotBlank
    @Size(max = 255)
    private String defaultUser = "ubuntu";
    @Size(max = 255)
    private String cloudInitTemplateSuffix;
    @JsonAlias("hypervisorTypes")
    @NotNull
    private Set<@NotBlank @Size(max = 255) @Pattern(regexp = "[^,]+") String> hypervisorTypeIds = new HashSet<>(0);
    @NotNull
    private Set<@NotBlank @Size(max = 255) @Pattern(regexp = "[^,]+") String> userWhitelist = new HashSet<>(0);
}
