package cn.veryai.arcreactor.actor.user.projection.mybatis;

import cn.veryai.arcreactor.actor.user.model.UserNetworkState;
import cn.veryai.arcreactor.actor.user.model.UserProjectState;
import cn.veryai.arcreactor.actor.user.model.UserShareState;
import java.time.Instant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface UserProjectionMapper {
  int upsertProject(
      @Param("userId") String userId,
      @Param("project") UserProjectState project,
      @Param("projectionVersion") long projectionVersion,
      @Param("updatedAt") Instant updatedAt);

  int upsertShare(
      @Param("userId") String userId,
      @Param("share") UserShareState share,
      @Param("name") String name,
      @Param("description") String description,
      @Param("accessTo") String accessTo,
      @Param("projectionVersion") long projectionVersion,
      @Param("updatedAt") Instant updatedAt);

  int upsertNetwork(
      @Param("userId") String userId,
      @Param("network") UserNetworkState network,
      @Param("projectionVersion") long projectionVersion,
      @Param("updatedAt") Instant updatedAt);

  int upsertRouter(
      @Param("userId") String userId,
      @Param("network") UserNetworkState network,
      @Param("projectionVersion") long projectionVersion,
      @Param("updatedAt") Instant updatedAt);

  int deleteRouter(
      @Param("userId") String userId,
      @Param("regionId") String regionId,
      @Param("projectionVersion") long projectionVersion);

  int deleteNetwork(
      @Param("userId") String userId,
      @Param("regionId") String regionId,
      @Param("projectionVersion") long projectionVersion);

  int deleteShare(
      @Param("userId") String userId,
      @Param("shareId") String shareId,
      @Param("projectionVersion") long projectionVersion);

  int deleteProject(
      @Param("userId") String userId,
      @Param("clusterId") String clusterId,
      @Param("projectionVersion") long projectionVersion);
}
