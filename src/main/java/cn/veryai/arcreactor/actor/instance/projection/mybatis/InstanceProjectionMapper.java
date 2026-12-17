package cn.veryai.arcreactor.actor.instance.projection.mybatis;

import cn.veryai.arcreactor.actor.instance.model.InstanceForwardingResources;
import cn.veryai.arcreactor.actor.instance.model.InstancePhase;
import cn.veryai.arcreactor.actor.instance.model.InstanceSpec;
import cn.veryai.arcreactor.actor.instance.model.InstanceServerOperation;
import cn.veryai.arcreactor.actor.instance.model.PreparedDependencies;
import cn.veryai.arcreactor.actor.instance.model.PreparedNetwork;
import java.time.Instant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface InstanceProjectionMapper {
    int upsertCreated(
            @Param("instanceId") String instanceId,
            @Param("requestId") String requestId,
            @Param("spec") InstanceSpec spec,
            @Param("phase") InstancePhase phase,
            @Param("projectionVersion") long projectionVersion,
            @Param("createdAt") Instant createdAt,
            @Param("updatedAt") Instant updatedAt);

    int updatePhase(
            @Param("instanceId") String instanceId,
            @Param("phase") InstancePhase phase,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateProjectionVersion(
            @Param("instanceId") String instanceId,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateConnection(
            @Param("instanceId") String instanceId,
            @Param("internalPort") int internalPort,
            @Param("resources") InstanceForwardingResources resources,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateDeleted(
            @Param("instanceId") String instanceId,
            @Param("phase") InstancePhase phase,
            @Param("deletedAt") Instant deletedAt,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateDependencies(
            @Param("instanceId") String instanceId,
            @Param("phase") InstancePhase phase,
            @Param("dependencies") PreparedDependencies dependencies,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateScheduling(
            @Param("instanceId") String instanceId,
            @Param("phase") InstancePhase phase,
            @Param("reservationId") String reservationId,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateHypervisor(
            @Param("instanceId") String instanceId,
            @Param("phase") InstancePhase phase,
            @Param("hypervisorId") String hypervisorId,
            @Param("hostname") String hostname,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateSecurityGroup(
            @Param("instanceId") String instanceId,
            @Param("phase") InstancePhase phase,
            @Param("osSecurityGroupId") String osSecurityGroupId,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateNetwork(
            @Param("instanceId") String instanceId,
            @Param("phase") InstancePhase phase,
            @Param("network") PreparedNetwork network,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateQos(
            @Param("instanceId") String instanceId,
            @Param("network") PreparedNetwork network,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateServerOperation(
            @Param("instanceId") String instanceId,
            @Param("phase") InstancePhase phase,
            @Param("operation") InstanceServerOperation operation,
            @Param("novaStatus") String novaStatus,
            @Param("osImageId") String osImageId,
            @Param("failureCode") String failureCode,
            @Param("failedAt") Instant failedAt,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateNovaServer(
            @Param("instanceId") String instanceId,
            @Param("phase") InstancePhase phase,
            @Param("osServerId") String osServerId,
            @Param("novaStatus") String novaStatus,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateNovaDeletion(
            @Param("instanceId") String instanceId,
            @Param("phase") InstancePhase phase,
            @Param("osServerId") String osServerId,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);

    int updateFailure(
            @Param("instanceId") String instanceId,
            @Param("phase") InstancePhase phase,
            @Param("failureCode") String failureCode,
            @Param("failureMessage") String failureMessage,
            @Param("failedAt") Instant failedAt,
            @Param("projectionVersion") long projectionVersion,
            @Param("updatedAt") Instant updatedAt);
}
