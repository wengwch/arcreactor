package cn.veryai.arcreactor.actor.user.projection.mybatis;

import cn.veryai.arcreactor.actor.user.model.UserCleanupState;
import cn.veryai.arcreactor.actor.user.model.UserNetworkState;
import cn.veryai.arcreactor.actor.user.model.UserProjectState;
import cn.veryai.arcreactor.actor.user.model.UserShareState;
import java.time.Instant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface UserProjectionMapper {
  int upsertCleanup(
      @Param("userId") String userId,
      @Param("cleanup") UserCleanupState cleanup,
      @Param("version") long version);

  int upsertProject(
      @Param("userId") String userId,
      @Param("project") UserProjectState project,
      @Param("version") long version,
      @Param("updatedAt") Instant updatedAt);

  int upsertShare(
      @Param("userId") String userId,
      @Param("share") UserShareState share,
      @Param("name") String name,
      @Param("description") String description,
      @Param("accessTo") String accessTo,
      @Param("version") long version,
      @Param("updatedAt") Instant updatedAt);

  int upsertNetwork(
      @Param("userId") String userId,
      @Param("network") UserNetworkState network,
      @Param("version") long version,
      @Param("updatedAt") Instant updatedAt);

  int upsertRouter(
      @Param("userId") String userId,
      @Param("network") UserNetworkState network,
      @Param("version") long version,
      @Param("updatedAt") Instant updatedAt);

  int deleteRouter(
      @Param("userId") String userId,
      @Param("regionId") String regionId,
      @Param("version") long version);

  int deleteNetwork(
      @Param("userId") String userId,
      @Param("regionId") String regionId,
      @Param("version") long version);

  int deleteShare(
      @Param("userId") String userId,
      @Param("shareId") String shareId,
      @Param("version") long version);

  int deleteProject(
      @Param("userId") String userId,
      @Param("clusterId") String clusterId,
      @Param("version") long version);
}
