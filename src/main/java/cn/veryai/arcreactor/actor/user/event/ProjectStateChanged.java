package cn.veryai.arcreactor.actor.user.event;

import cn.veryai.arcreactor.actor.user.model.UserProjectState;
import java.util.Objects;

/** Records the complete state of one cluster project after a creation step. */
public record ProjectStateChanged(UserProjectState project) implements UserEvent {
  public ProjectStateChanged {
    Objects.requireNonNull(project, "project");
    if (project.phase() == UserProjectState.Phase.READY
        && (project.clusterId() == null || project.clusterId().isBlank()
            || project.osProjectId() == null || project.osProjectId().isBlank())) {
      throw new IllegalArgumentException("ready project must have cluster and project IDs");
    }
  }
}
