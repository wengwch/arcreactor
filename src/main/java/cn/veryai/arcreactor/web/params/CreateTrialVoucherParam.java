package cn.veryai.arcreactor.web.params;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Set;
import lombok.Data;

@Data
public class CreateTrialVoucherParam {
    @NotBlank
    @Size(max = 255)
    private String name;

    @Size(max = 65535)
    private String description;

    private Set<String> gpuType;

    @Positive
    private int hours;

    @NotNull
    @Future
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant expiresAt;

    @NotBlank
    @Size(max = 255)
    private String userId;
}
