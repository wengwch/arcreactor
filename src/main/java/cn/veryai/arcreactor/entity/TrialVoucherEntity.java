package cn.veryai.arcreactor.entity;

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
    private Instant createdAt;
    private Instant expiresAt;
    private Status status;
    private String userId;
    private String lockedOrderId;
    private String lockedGpuType;
    private Integer lockedHours;
    private Instant lockedAt;
    private Instant usedAt;
}
