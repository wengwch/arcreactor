package cn.veryai.arcreactor.actor.hypervisor.projection.mybatis;

import cn.veryai.arcreactor.actor.hypervisor.model.ResourceCapacity;
import cn.veryai.arcreactor.actor.hypervisor.model.ResourceRequest;
import cn.veryai.arcreactor.actor.hypervisor.model.ResourceUsage;
import cn.veryai.arcreactor.enums.HypervisorStatus;
import java.time.Instant;
import java.util.Set;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface HypervisorProjectionMapper {
    int updateCapacity(
            @Param("hypervisorId") String hypervisorId,
            @Param("capacity") ResourceCapacity capacity,
            @Param("usage") ResourceUsage usage,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    /** A used-resource delta confirms (+1) or releases (-1) one instance; zero leaves its count unchanged. */
    int applyResourceDelta(
            @Param("hypervisorId") String hypervisorId,
            @Param("resources") ResourceRequest resources,
            @Param("reservationMultiplier") int reservationMultiplier,
            @Param("usedMultiplier") int usedMultiplier,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateStatus(
            @Param("hypervisorId") String hypervisorId,
            @Param("status") HypervisorStatus status,
            @Param("expectedMaintenanceTime") Instant expectedMaintenanceTime,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateInstanceMaintenanceTime(
            @Param("instanceIds") Set<String> instanceIds,
            @Param("expectedMaintenanceTime") Instant expectedMaintenanceTime);

    int advanceProjectionVersion(
            @Param("hypervisorId") String hypervisorId,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    Long findProjectionVersion(@Param("hypervisorId") String hypervisorId);
}
