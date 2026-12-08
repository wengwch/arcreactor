package cn.veryai.arcreactor.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import lombok.Data;

@Data
public class TrialVoucherEntity {
    public enum Status { AVAILABLE, LOCKED, USED, DISABLED, EXPIRED }

    private String id;
    private String name;
    private String description;
    private Set<String> gpuType = new HashSet<>();
    private int hours;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant createdAt;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant expiresAt;
    private Status status;
    private String userId;
    private String lockedOrderId;
    private String lockedGpuType;
    private Integer lockedHours;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant lockedAt;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Instant usedAt;
}
