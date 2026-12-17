package cn.veryai.arcreactor.actor.fip.projection.mybatis;

import cn.veryai.arcreactor.actor.fip.event.ForwardingBecameReady;
import cn.veryai.arcreactor.actor.fip.event.ForwardingCreationFailed;
import cn.veryai.arcreactor.actor.fip.event.ForwardingCreationRequested;
import cn.veryai.arcreactor.actor.fip.event.ForwardingDeleted;
import cn.veryai.arcreactor.actor.fip.event.ForwardingDeletionFailed;
import cn.veryai.arcreactor.actor.fip.event.ForwardingDeletionStarted;
import cn.veryai.arcreactor.actor.fip.event.ForwardingPortAllocated;
import cn.veryai.arcreactor.actor.fip.model.FloatingIpIdentity;
import cn.veryai.arcreactor.actor.fip.model.FloatingIpState.Status;
import java.time.Instant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface FloatingIpProjectionMapper {
  int updateState(
      @Param("identity") FloatingIpIdentity identity,
      @Param("status") Status status,
      @Param("portMask") String portMask,
      @Param("projectionVersion") long projectionVersion);

  int upsertForwardingCreated(
      @Param("event") ForwardingCreationRequested event,
      @Param("projectionVersion") long projectionVersion,
      @Param("updatedAt") Instant updatedAt);

  int updateForwardingAllocated(
      @Param("event") ForwardingPortAllocated event,
      @Param("projectionVersion") long projectionVersion,
      @Param("updatedAt") Instant updatedAt);

  int updateForwardingReady(
      @Param("event") ForwardingBecameReady event,
      @Param("projectionVersion") long projectionVersion,
      @Param("updatedAt") Instant updatedAt);

  int updateForwardingCreationFailed(
      @Param("event") ForwardingCreationFailed event,
      @Param("projectionVersion") long projectionVersion,
      @Param("updatedAt") Instant updatedAt);

  int updateForwardingDeletionStarted(
      @Param("event") ForwardingDeletionStarted event,
      @Param("projectionVersion") long projectionVersion,
      @Param("updatedAt") Instant updatedAt);

  int updateForwardingDeletionFailed(
      @Param("event") ForwardingDeletionFailed event,
      @Param("projectionVersion") long projectionVersion,
      @Param("updatedAt") Instant updatedAt);

  int upsertForwardingDeleted(
      @Param("event") ForwardingDeleted event,
      @Param("projectionVersion") long projectionVersion,
      @Param("updatedAt") Instant updatedAt,
      @Param("deletedAt") Instant deletedAt);

  Long findForwardingProjectionVersion(
      @Param("identity") FloatingIpIdentity identity,
      @Param("claimId") String claimId);
}
