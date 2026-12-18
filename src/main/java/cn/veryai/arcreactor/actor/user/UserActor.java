package cn.veryai.arcreactor.actor.user;

import cn.veryai.arcreactor.actor.user.command.CreateShare;
import cn.veryai.arcreactor.actor.user.command.GetShare;
import cn.veryai.arcreactor.actor.user.command.GetSystemShare;
import cn.veryai.arcreactor.actor.user.command.CreateProject;
import cn.veryai.arcreactor.actor.user.command.GetProject;
import cn.veryai.arcreactor.actor.user.command.CreateNetwork;
import cn.veryai.arcreactor.actor.user.command.GetNetwork;
import cn.veryai.arcreactor.actor.user.command.UserCommand;
import cn.veryai.arcreactor.actor.user.command.CleanUserResources;
import cn.veryai.arcreactor.actor.user.command.GetUserCleanup;
import cn.veryai.arcreactor.actor.user.event.ShareStateChanged;
import cn.veryai.arcreactor.actor.user.event.UserEvent;
import cn.veryai.arcreactor.actor.user.event.UserCleanupStateChanged;
import cn.veryai.arcreactor.actor.user.event.UserNetworkDeleted;
import cn.veryai.arcreactor.actor.user.event.UserShareDeleted;
import cn.veryai.arcreactor.actor.user.event.UserProjectDeleted;
import cn.veryai.arcreactor.actor.user.event.ProjectStateChanged;
import cn.veryai.arcreactor.actor.user.event.NetworkStateChanged;
import cn.veryai.arcreactor.actor.user.model.NetworkResources;
import cn.veryai.arcreactor.actor.user.model.ShareKind;
import cn.veryai.arcreactor.actor.user.model.ShareSpec;
import cn.veryai.arcreactor.actor.user.model.UserShareNaming;
import cn.veryai.arcreactor.actor.user.model.UserShareState;
import cn.veryai.arcreactor.actor.user.model.UserShareState.Phase;
import cn.veryai.arcreactor.actor.user.model.UserState;
import cn.veryai.arcreactor.actor.user.model.UserCleanupState;
import cn.veryai.arcreactor.actor.user.model.UserProjectState;
import cn.veryai.arcreactor.actor.user.model.UserNetworkState;
import cn.veryai.arcreactor.actor.user.reply.ShareReply;
import cn.veryai.arcreactor.actor.user.reply.ProjectReply;
import cn.veryai.arcreactor.actor.user.reply.NetworkReply;
import cn.veryai.arcreactor.actor.user.reply.UserCleanupReply;
import cn.veryai.arcreactor.openstack.OpenStackClient;
import cn.veryai.arcreactor.openstack.OpenStackOperationException;
import java.util.Comparator;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.TimerScheduler;
import org.apache.pekko.cluster.sharding.typed.javadsl.EntityTypeKey;
import org.apache.pekko.persistence.typed.PersistenceId;
import org.apache.pekko.persistence.typed.RecoveryCompleted;
import org.apache.pekko.persistence.typed.javadsl.CommandHandler;
import org.apache.pekko.persistence.typed.javadsl.Effect;
import org.apache.pekko.persistence.typed.javadsl.EventHandler;
import org.apache.pekko.persistence.typed.javadsl.EventSourcedBehavior;
import org.apache.pekko.persistence.typed.javadsl.RetentionCriteria;
import org.apache.pekko.persistence.typed.javadsl.SignalHandler;
import org.openstack4j.api.exceptions.ResponseException;
import org.openstack4j.model.manila.Access;
import org.openstack4j.model.manila.Share;
import org.openstack4j.model.manila.ShareExportLocation;
import org.openstack4j.model.manila.actions.AccessOptions;
import org.openstack4j.openstack.manila.domain.ManilaShareCreate;

/** Owns one user's cluster projects, regional networks and shared storage. */
public final class UserActor extends EventSourcedBehavior<UserCommand, UserEvent, UserState> {
  public static final String ENTITY_TYPE = "User";
  public static final EntityTypeKey<UserCommand> TYPE_KEY =
      EntityTypeKey.create(UserCommand.class, ENTITY_TYPE);
  private static final int MAX_SHARE_POLL_ATTEMPTS = 15;

  private final String userId;
  private final ActorContext<UserCommand> context;
  private final TimerScheduler<UserCommand> timers;
  private final OpenStackClient client;
  private final UserShareSettings settings;
  // All internal messages carry the token captured when their work was started.
  private String recoveryToken;

  private interface InternalCommand extends UserCommand {
    String recoveryToken();
  }

  public record ShareCreateCompleted(String shareId, String recoveryToken, String osShareId)
      implements InternalCommand {}
  /** Null export fields mean the share or export location is not ready yet. */
  public record ShareExportChecked(String shareId, String recoveryToken,
      int attempt, String osExportLocationId, String exportPath) implements InternalCommand {}
  public record ShareAccessCreateCompleted(String shareId, String recoveryToken,
      String osGrantAccessId) implements InternalCommand {}
  /** A null access key means the access rule is not ready yet. */
  public record ShareAccessChecked(String shareId, String recoveryToken,
      int attempt, String accessKey) implements InternalCommand {
    @Override
    public String toString() {
      return "ShareAccessChecked[shareId=" + shareId + ", attempt=" + attempt + ", accessKey=<redacted>]";
    }
  }
  public record ShareFailed(String shareId, String recoveryToken, String failure)
      implements InternalCommand {}
  public record PollShare(String shareId, String recoveryToken, int attempt)
      implements InternalCommand {}
  public record ProjectReady(String clusterId, String recoveryToken, String osProjectId)
      implements InternalCommand {}
  public record ProjectFailed(String clusterId, String recoveryToken, String failure)
      implements InternalCommand {}
  public record NetworkReady(String regionId, String recoveryToken, NetworkResources resources)
      implements InternalCommand {}
  public record NetworkFailed(String regionId, String recoveryToken, String failure)
      implements InternalCommand {}
  public record CleanupDeletionSubmitted(String recoveryToken, UserCleanupState.Phase phase,
      String resourceId) implements InternalCommand {}
  public record CheckCleanupDeletion(String recoveryToken, UserCleanupState.Phase phase,
      String resourceId) implements InternalCommand {}
  public enum CleanupCheck { RECOVERY, POLL }
  public record CleanupDeletionChecked(String recoveryToken, UserCleanupState.Phase phase,
      String resourceId, CleanupCheck check, boolean deleted) implements InternalCommand {}
  public record CleanupStageCompleted(String recoveryToken, UserCleanupState.Phase phase)
      implements InternalCommand {}
  public record CleanupDeletionFailed(String recoveryToken, UserCleanupState.Phase phase,
      String resourceId, String failure) implements InternalCommand {}
  private enum CleanupTimerKey { POLL }

  public static Behavior<UserCommand> create(String userId, OpenStackClient client,
      UserShareSettings settings) {
    return Behaviors.setup(context -> Behaviors.withTimers(
        timers -> new UserActor(userId, context, timers, client, settings)));
  }

  private UserActor(String userId, ActorContext<UserCommand> context,
      TimerScheduler<UserCommand> timers, OpenStackClient client,
      UserShareSettings settings) {
    super(PersistenceId.of(ENTITY_TYPE, userId));
    if (!hasText(userId)) throw new IllegalArgumentException("userId is required");
    this.userId = userId;
    this.context = context;
    this.timers = timers;
    this.client = Objects.requireNonNull(client, "client");
    this.settings = Objects.requireNonNull(settings, "settings");
  }

  @Override
  public UserState emptyState() {
    return new UserState(Map.of(), Map.of(), Map.of(), null);
  }

  @Override
  public CommandHandler<UserCommand, UserEvent, UserState> commandHandler() {
    return newCommandHandlerBuilder().forAnyState()
        .onCommand(this::isStaleInternalCommand, ignored -> Effect().none())
        .onCommand(CleanUserResources.class, this::onCleanUserResources)
        .onCommand(GetUserCleanup.class, this::onGetUserCleanup)
        .onCommand(CleanupDeletionSubmitted.class, this::onCleanupDeletionSubmitted)
        .onCommand(CheckCleanupDeletion.class, this::onCheckCleanupDeletion)
        .onCommand(CleanupDeletionChecked.class, this::onCleanupDeletionChecked)
        .onCommand(CleanupStageCompleted.class, this::onCleanupStageCompleted)
        .onCommand(CleanupDeletionFailed.class, this::onCleanupDeletionFailed)
        .onCommand(CreateShare.class, this::onCreateShare)
        .onCommand(GetShare.class, this::onGetShare)
        .onCommand(GetSystemShare.class, this::onGetSystemShare)
        .onCommand(ShareCreateCompleted.class, this::onShareCreated)
        .onCommand(ShareExportChecked.class, this::onShareExportChecked)
        .onCommand(ShareAccessCreateCompleted.class, this::onShareAccessCreated)
        .onCommand(ShareAccessChecked.class, this::onShareAccessChecked)
        .onCommand(ShareFailed.class, this::onShareFailed)
        .onCommand(PollShare.class, this::onPollShare)
        .onCommand(CreateProject.class, this::onCreateProject)
        .onCommand(GetProject.class, this::onGetProject)
        .onCommand(ProjectReady.class, this::onProjectReady)
        .onCommand(ProjectFailed.class, this::onProjectFailed)
        .onCommand(CreateNetwork.class, this::onCreateNetwork)
        .onCommand(GetNetwork.class, this::onGetNetwork)
        .onCommand(NetworkReady.class, this::onNetworkReady)
        .onCommand(NetworkFailed.class, this::onNetworkFailed)
        .build();
  }

  private boolean isStaleInternalCommand(UserCommand command) {
    return command instanceof InternalCommand internal
        && (recoveryToken == null || !recoveryToken.equals(internal.recoveryToken()));
  }

  private Effect<UserEvent, UserState> onCleanUserResources(UserState state, CleanUserResources command) {
    if (state.hasUnfinishedResources()) {
      command.replyTo().tell(cleanupReply(state, UserCleanupReply.Status.REJECTED,
          "Project, share and network creation must finish before cleanup"));
      return Effect().none();
    }
    if (state.cleanup() != null && (state.cleanup().active()
        || state.cleanup().phase() == UserCleanupState.Phase.COMPLETED
            && state.networks().isEmpty() && state.shares().isEmpty() && state.projects().isEmpty())) {
      command.replyTo().tell(cleanupReply(state, UserCleanupReply.Status.ACCEPTED, null));
      return Effect().none();
    }
    UserCleanupState started = UserCleanupState.started();
    return Effect().persist(new UserCleanupStateChanged(started)).thenRun(next -> {
      timers.cancel(CleanupTimerKey.POLL);
      command.replyTo().tell(cleanupReply(next, UserCleanupReply.Status.ACCEPTED, null));
      continueCleanup(next);
    });
  }

  private Effect<UserEvent, UserState> onGetUserCleanup(UserState state, GetUserCleanup command) {
    command.replyTo().tell(cleanupReply(state, state.cleanup() == null
        ? UserCleanupReply.Status.NOT_STARTED : UserCleanupReply.Status.ACCEPTED, null));
    return Effect().none();
  }

  private UserCleanupReply cleanupReply(UserState state, UserCleanupReply.Status status, String detail) {
    return new UserCleanupReply(status, userId, state.cleanup(), cleanupResourceId(state),
        state.networks().size(), state.shares().size(), state.projects().size(), detail);
  }

  private static String cleanupResourceId(UserState state) {
    if (state.cleanup() == null) return null;
    return switch (state.cleanup().phase()) {
      case NETWORKS -> state.networks().keySet().stream().sorted().findFirst().orElse(null);
      case SHARES -> state.shares().keySet().stream().sorted().findFirst().orElse(null);
      case PROJECTS -> state.projects().keySet().stream().sorted().findFirst().orElse(null);
      case FAILED -> state.cleanup().resourceId();
      case COMPLETED -> null;
    };
  }

  private static boolean matchesCleanup(UserState state, UserCleanupState.Phase phase, String resourceId) {
    return state.cleanup() != null && state.cleanup().active() && state.cleanup().phase() == phase
        && Objects.equals(cleanupResourceId(state), resourceId);
  }

  private void continueCleanup(UserState state) {
    UserCleanupState cleanup = state.cleanup();
    if (cleanup == null || !cleanup.active()) return;
    String token = recoveryToken;
    String resourceId = cleanupResourceId(state);
    if (resourceId == null) {
      context.getSelf().tell(new CleanupStageCompleted(token, cleanup.phase()));
      return;
    }
    CompletionStage<Void> operation;
    try {
      operation = switch (cleanup.phase()) {
        case NETWORKS -> client.deleteUserNetwork(state.networks().get(resourceId));
        case SHARES -> client.deleteUserShare(userId, state.shares().get(resourceId));
        case PROJECTS -> client.deleteUserProject(userId, state.projects().get(resourceId));
        default -> throw new IllegalStateException("Cleanup is not active");
      };
    } catch (RuntimeException error) { operation = CompletableFuture.failedFuture(error); }
    context.pipeToSelf(operation, (ignored, error) -> error == null
        ? new CleanupDeletionSubmitted(token, cleanup.phase(), resourceId)
        : cleanupFailure(cleanup, token, resourceId, error));
  }

  private Effect<UserEvent, UserState> onCleanupDeletionSubmitted(UserState state, CleanupDeletionSubmitted command) {
    if (!matchesCleanup(state, command.phase(), command.resourceId())) return Effect().none();
    scheduleCleanupCheck(state.cleanup(), command.resourceId());
    return Effect().none();
  }

  private Effect<UserEvent, UserState> onCheckCleanupDeletion(UserState state, CheckCleanupDeletion command) {
    if (!matchesCleanup(state, command.phase(), command.resourceId())) return Effect().none();
    checkCleanupDeletion(state, command.resourceId(), CleanupCheck.POLL);
    return Effect().none();
  }

  private void recoverCleanup(UserState state) {
    String resourceId = cleanupResourceId(state);
    if (resourceId == null) {
      UserCleanupState cleanup = state.cleanup();
      context.getSelf().tell(new CleanupStageCompleted(recoveryToken, cleanup.phase()));
      return;
    }
    checkCleanupDeletion(state, resourceId, CleanupCheck.RECOVERY);
  }

  private void checkCleanupDeletion(UserState state, String resourceId, CleanupCheck check) {
    UserCleanupState cleanup = state.cleanup();
    String token = recoveryToken;
    CompletionStage<Boolean> operation;
    try {
      operation = switch (cleanup.phase()) {
        case NETWORKS -> client.isUserNetworkDeleted(state.networks().get(resourceId));
        case SHARES -> client.isUserShareDeleted(userId, state.shares().get(resourceId));
        case PROJECTS -> client.isUserProjectDeleted(userId, state.projects().get(resourceId));
        default -> throw new IllegalStateException("Cleanup is not active");
      };
    } catch (RuntimeException error) { operation = CompletableFuture.failedFuture(error); }
    context.pipeToSelf(operation, (deleted, error) -> {
      if (error != null) return cleanupFailure(cleanup, token, resourceId, error);
      if (deleted == null) return cleanupFailure(cleanup, token, resourceId,
          new IllegalStateException("Deletion query returned no result"));
      return new CleanupDeletionChecked(token, cleanup.phase(), resourceId, check, deleted);
    });
  }

  private Effect<UserEvent, UserState> onCleanupDeletionChecked(UserState state, CleanupDeletionChecked command) {
    if (!matchesCleanup(state, command.phase(), command.resourceId())) return Effect().none();
    if (!command.deleted()) {
      if (command.check() == CleanupCheck.RECOVERY) continueCleanup(state);
      else scheduleCleanupCheck(state.cleanup(), command.resourceId());
      return Effect().none();
    }
    UserEvent event = switch (command.phase()) {
      case NETWORKS -> new UserNetworkDeleted(command.resourceId());
      case SHARES -> new UserShareDeleted(command.resourceId());
      case PROJECTS -> new UserProjectDeleted(command.resourceId());
      default -> throw new IllegalStateException("Cleanup is not active");
    };
    return Effect().persist(event).thenRun(this::continueCleanup);
  }

  private Effect<UserEvent, UserState> onCleanupStageCompleted(UserState state, CleanupStageCompleted command) {
    if (!matchesCleanup(state, command.phase(), null)) return Effect().none();
    UserCleanupState.Phase nextPhase = switch (command.phase()) {
      case NETWORKS -> UserCleanupState.Phase.SHARES;
      case SHARES -> UserCleanupState.Phase.PROJECTS;
      case PROJECTS -> UserCleanupState.Phase.COMPLETED;
      default -> throw new IllegalStateException("Cleanup is not active");
    };
    return Effect().persist(new UserCleanupStateChanged(state.cleanup().advance(nextPhase)))
        .thenRun(this::continueCleanup);
  }

  private Effect<UserEvent, UserState> onCleanupDeletionFailed(UserState state, CleanupDeletionFailed command) {
    if (!matchesCleanup(state, command.phase(), command.resourceId())) return Effect().none();
    UserCleanupState failed = state.cleanup().failed(command.resourceId(), command.failure());
    return Effect().persist(new UserCleanupStateChanged(failed))
        .thenRun(next -> timers.cancel(CleanupTimerKey.POLL));
  }

  private void scheduleCleanupCheck(UserCleanupState cleanup, String resourceId) {
    timers.startSingleTimer(CleanupTimerKey.POLL,
        new CheckCleanupDeletion(recoveryToken, cleanup.phase(), resourceId),
        settings.pollInterval());
  }

  private static CleanupDeletionFailed cleanupFailure(UserCleanupState cleanup, String token,
      String resourceId, Throwable error) {
    Throwable cause = rootCause(error);
    ResponseException response = responseCause(cause);
    String detail = cause instanceof OpenStackOperationException && cause.getCause() == null
        ? cause.getMessage() : "Cleanup failed: " + cause.getClass().getSimpleName()
            + (response == null ? "" : " (HTTP " + response.getStatus() + ")");
    return new CleanupDeletionFailed(token, cleanup.phase(), resourceId, detail);
  }

  private Effect<UserEvent, UserState> onCreateNetwork(UserState state, CreateNetwork command) {
    if (state.cleanupBlocksCreation()) {
      command.replyTo().tell(new NetworkReply(NetworkReply.Status.REJECTED, userId, command.spec().regionId(), null,
          "User cleanup must complete before creating resources"));
      return Effect().none();
    }
    UserNetworkState existing = state.networks().get(command.spec().regionId());
    if (existing != null) {
      if (!existing.clusterId().equals(command.clusterId()) || !existing.spec().equals(command.spec())) {
        command.replyTo().tell(new NetworkReply(NetworkReply.Status.REJECTED, userId, command.spec().regionId(), null,
            "This user already has a network specification in this region"));
        return Effect().none();
      }
      if (existing.phase() != UserNetworkState.Phase.FAILED) {
        command.replyTo().tell(NetworkReply.from(userId, existing));
        return Effect().none();
      }
    }
    UserProjectState project = state.projects().get(command.clusterId());
    if (project == null || project.phase() != UserProjectState.Phase.READY) {
      command.replyTo().tell(new NetworkReply(NetworkReply.Status.REJECTED, userId,
          command.spec().regionId(), null, "The user cluster project must be READY before creating a network"));
      return Effect().none();
    }
    if (existing != null && !Objects.equals(existing.osProjectId(), project.osProjectId())) {
      command.replyTo().tell(new NetworkReply(NetworkReply.Status.REJECTED, userId,
          command.spec().regionId(), null, "Network creation must use the original OpenStack project"));
      return Effect().none();
    }
    UserNetworkState requested = existing == null
        ? UserNetworkState.requested(command.clusterId(), command.spec(), project.osProjectId())
        : existing.retry();
    return Effect().persist(new NetworkStateChanged(requested)).thenRun(() -> {
      command.replyTo().tell(NetworkReply.from(userId, requested));
      executeNetwork(requested);
    });
  }

  private Effect<UserEvent, UserState> onGetNetwork(UserState state, GetNetwork command) {
    UserNetworkState network = state.networks().get(command.regionId());
    command.replyTo().tell(network == null
        ? new NetworkReply(NetworkReply.Status.NOT_FOUND, userId, command.regionId(), null, "network not found")
        : NetworkReply.from(userId, network));
    return Effect().none();
  }

  private Effect<UserEvent, UserState> onNetworkReady(UserState state, NetworkReady command) {
    if (state.cleanupBlocksCreation()) return Effect().none();
    UserNetworkState network = state.networks().get(command.regionId());
    if (network == null || network.phase() != UserNetworkState.Phase.CREATING) return Effect().none();
    return Effect().persist(new NetworkStateChanged(network.ready(command.resources())));
  }

  private Effect<UserEvent, UserState> onNetworkFailed(UserState state, NetworkFailed command) {
    if (state.cleanupBlocksCreation()) return Effect().none();
    UserNetworkState network = state.networks().get(command.regionId());
    if (network == null || network.phase() != UserNetworkState.Phase.CREATING) return Effect().none();
    return Effect().persist(new NetworkStateChanged(network.failed(command.failure())));
  }

  private void executeNetwork(UserNetworkState network) {
    String token = recoveryToken;
    CompletionStage<NetworkResources> operation;
    try {
      String name = network.spec().name();
      operation = client.createUserNetwork(network.spec(), network.osProjectId(), name);
    } catch (RuntimeException error) { operation = CompletableFuture.failedFuture(error); }
    context.pipeToSelf(operation, (result, error) -> {
      if (error == null) {
        return result != null
            ? new NetworkReady(network.regionId(), token, result)
            : new NetworkFailed(network.regionId(), token, "Network creation returned no resources");
      }
      Throwable cause = rootCause(error);
      ResponseException response = responseCause(cause);
      String detail = cause instanceof OpenStackOperationException && cause.getCause() == null
          ? cause.getMessage() : "Network operation failed: " + cause.getClass().getSimpleName()
              + (response == null ? "" : " (HTTP " + response.getStatus() + ")");
      return new NetworkFailed(network.regionId(), token, detail);
    });
  }

  private Effect<UserEvent, UserState> onCreateProject(UserState state, CreateProject command) {
    if (state.cleanupBlocksCreation()) {
      command.replyTo().tell(new ProjectReply(ProjectReply.Status.REJECTED, userId, command.clusterId(), null,
          "User cleanup must complete before creating resources"));
      return Effect().none();
    }
    UserProjectState existing = state.projects().get(command.clusterId());
    if (existing != null) {
      if (!existing.name().equals(command.name())) {
        command.replyTo().tell(new ProjectReply(ProjectReply.Status.REJECTED, userId, command.clusterId(), null,
            "This user already has a project specification in this cluster"));
        return Effect().none();
      }
      if (existing.phase() != UserProjectState.Phase.FAILED) {
        command.replyTo().tell(ProjectReply.from(userId, existing));
        return Effect().none();
      }
    }
    UserProjectState requested = existing == null
        ? UserProjectState.requested(command.clusterId(), command.name())
        : existing.retry();
    return Effect().persist(new ProjectStateChanged(requested)).thenRun(() -> {
      command.replyTo().tell(ProjectReply.from(userId, requested));
      executeProject(requested);
    });
  }

  private Effect<UserEvent, UserState> onGetProject(UserState state, GetProject command) {
    UserProjectState project = state.projects().get(command.clusterId());
    command.replyTo().tell(project == null
        ? new ProjectReply(ProjectReply.Status.NOT_FOUND, userId, command.clusterId(), null, "project not found")
        : ProjectReply.from(userId, project));
    return Effect().none();
  }

  private Effect<UserEvent, UserState> onProjectReady(UserState state, ProjectReady command) {
    if (state.cleanupBlocksCreation()) return Effect().none();
    UserProjectState project = state.projects().get(command.clusterId());
    if (project == null || project.phase() != UserProjectState.Phase.CREATING) return Effect().none();
    return Effect().persist(new ProjectStateChanged(project.ready(command.osProjectId())));
  }

  private Effect<UserEvent, UserState> onProjectFailed(UserState state, ProjectFailed command) {
    if (state.cleanupBlocksCreation()) return Effect().none();
    UserProjectState project = state.projects().get(command.clusterId());
    if (project == null || project.phase() != UserProjectState.Phase.CREATING) return Effect().none();
    return Effect().persist(new ProjectStateChanged(project.failed(command.failure())));
  }

  private void executeProject(UserProjectState project) {
    String token = recoveryToken;
    CompletionStage<String> operation;
    try {
      operation = client.createProjectWithAdminRole(
              project.clusterId(), project.name(), userId)
          .thenApply(prepared -> prepared == null ? null : prepared.getId());
    } catch (RuntimeException error) { operation = CompletableFuture.failedFuture(error); }
    context.pipeToSelf(operation, (result, error) -> {
      if (error == null) {
        return hasText(result)
            ? new ProjectReady(project.clusterId(), token, result)
            : new ProjectFailed(project.clusterId(), token, "Project creation returned no project ID");
      }
      Throwable cause = rootCause(error);
      ResponseException response = responseCause(cause);
      String detail = cause instanceof OpenStackOperationException && cause.getCause() == null
          ? cause.getMessage() : "Project operation failed: " + cause.getClass().getSimpleName()
              + (response == null ? "" : " (HTTP " + response.getStatus() + ")");
      return new ProjectFailed(project.clusterId(), token, detail);
    });
  }

  private Effect<UserEvent, UserState> onCreateShare(UserState state, CreateShare command) {
    if (state.cleanupBlocksCreation()) {
      command.replyTo().tell(new ShareReply(ShareReply.Status.REJECTED, null,
          "User cleanup must complete before creating resources"));
      return Effect().none();
    }
    ShareSpec spec = command.spec();
    UserShareState existing = state.sharesInRegion(spec.regionId(), spec.kind()).findFirst().orElse(null);
    if (existing != null) {
      if (!existing.spec().equals(spec)) {
        command.replyTo().tell(new ShareReply(ShareReply.Status.REJECTED, null,
            "The existing share has a different specification"));
        return Effect().none();
      }
      if (existing.phase() != Phase.FAILED) {
        command.replyTo().tell(ShareReply.from(existing));
        return Effect().none();
      }
    }
    UserShareState requested = existing == null
        ? UserShareState.requested(UUID.randomUUID().toString(), spec)
        : existing.retry();
    return Effect().persist(new ShareStateChanged(requested)).thenRun(() -> {
      command.replyTo().tell(ShareReply.from(requested));
      advanceShare(requested);
    });
  }

  private Effect<UserEvent, UserState> onGetShare(UserState state, GetShare command) {
    UserShareState share = state.shares().get(command.shareId());
    command.replyTo().tell(share == null
        ? new ShareReply(ShareReply.Status.NOT_FOUND, null, "share not found")
        : ShareReply.from(share));
    return Effect().none();
  }

  private Effect<UserEvent, UserState> onGetSystemShare(UserState state, GetSystemShare command) {
    ShareReply reply = state.sharesInRegion(command.regionId(), ShareKind.SYSTEM).findFirst()
        .map(ShareReply::from)
        .orElseGet(() -> new ShareReply(ShareReply.Status.NOT_FOUND, null, "system share not found"));
    command.replyTo().tell(reply);
    return Effect().none();
  }

  private Effect<UserEvent, UserState> onShareCreated(UserState state, ShareCreateCompleted command) {
    UserShareState share = state.shares().get(command.shareId());
    if (!matchesShare(state, share) || share.hasShare()) return Effect().none();
    return persistShareProgress(share.created(command.osShareId()));
  }

  private Effect<UserEvent, UserState> onShareExportChecked(UserState state, ShareExportChecked command) {
    UserShareState share = state.shares().get(command.shareId());
    if (!matchesShare(state, share) || !share.hasShare() || share.hasExportLocation()) return Effect().none();
    if (!hasText(command.osExportLocationId()) || !hasText(command.exportPath())) {
      scheduleSharePoll(share, command.attempt() + 1);
      return Effect().none();
    }
    return persistShareProgress(share.exportReady(command.osExportLocationId(), command.exportPath()));
  }

  private Effect<UserEvent, UserState> onShareAccessCreated(UserState state, ShareAccessCreateCompleted command) {
    UserShareState share = state.shares().get(command.shareId());
    if (!matchesShare(state, share) || !share.hasExportLocation() || share.hasAccessRule()) return Effect().none();
    return persistShareProgress(share.accessCreated(command.osGrantAccessId()));
  }

  private Effect<UserEvent, UserState> persistShareProgress(UserShareState share) {
    return Effect().persist(new ShareStateChanged(share)).thenRun(() -> advanceShare(share));
  }

  private Effect<UserEvent, UserState> onShareAccessChecked(UserState state, ShareAccessChecked command) {
    UserShareState share = state.shares().get(command.shareId());
    if (!matchesShare(state, share) || !share.hasAccessRule()) return Effect().none();
    if (!hasText(command.accessKey())) {
      scheduleSharePoll(share, command.attempt() + 1);
      return Effect().none();
    }
    return Effect().persist(new ShareStateChanged(share.ready(command.accessKey())))
        .thenRun(next -> stopSharePolling(command.shareId()));
  }

  private Effect<UserEvent, UserState> onShareFailed(UserState state, ShareFailed command) {
    UserShareState share = state.shares().get(command.shareId());
    if (!matchesShare(state, share)) return Effect().none();
    return Effect().persist(new ShareStateChanged(share.failed(command.failure())))
        .thenRun(next -> stopSharePolling(command.shareId()));
  }

  private Effect<UserEvent, UserState> onPollShare(UserState state, PollShare command) {
    UserShareState share = state.shares().get(command.shareId());
    if (!matchesShare(state, share) || !shareNeedsPolling(share)) return Effect().none();
    if (command.attempt() > MAX_SHARE_POLL_ATTEMPTS) {
      String step = share.hasExportLocation() ? "access rule" : "export location";
      return onShareFailed(state, new ShareFailed(share.shareId(), command.recoveryToken(),
          "Share " + step + " was not ready after " + MAX_SHARE_POLL_ATTEMPTS + " polling attempts"));
    }
    if (!share.hasExportLocation()) checkShareExport(share, command.attempt());
    else checkShareAccess(share, command.attempt());
    return Effect().none();
  }

  private void executeShareCreate(UserShareState share) {
    String token = recoveryToken;
    ShareSpec spec = share.spec();
    CompletionStage<String> operation;
    try {
      operation = client.createShare(spec.regionId(), spec.osProjectId(),
          ManilaShareCreate.builder()
              .name(UserShareNaming.name(userId, spec.kind(), share.shareId()))
              .description(UserShareNaming.description(userId, spec.kind(), share.shareId()))
              .size(spec.size()).shareProto(spec.shareProto()).shareType(spec.shareType()).build())
          .thenApply(created -> created == null ? null : created.getId());
    } catch (RuntimeException error) { operation = CompletableFuture.failedFuture(error); }
    context.pipeToSelf(operation, (osShareId, error) -> {
      if (error != null) return shareFailure(share, token, error);
      return hasText(osShareId)
          ? new ShareCreateCompleted(share.shareId(), token, osShareId)
          : new ShareFailed(share.shareId(), token, "Manila returned no share ID");
    });
  }

  private void checkShareExport(UserShareState share, int attempt) {
    String token = recoveryToken;
    ShareSpec spec = share.spec();
    CompletionStage<ShareExportLocation> operation;
    try {
      operation = client.getShare(spec.regionId(), spec.osProjectId(), share.osShareId())
          .thenCompose(current -> {
            if (current == null) return CompletableFuture.<ShareExportLocation>completedFuture(null);
            if (current.getStatus() == Share.Status.ERROR || current.getStatus() == Share.Status.ERROR_DELETING
                || current.getStatus() == Share.Status.DELETING || current.getStatus() == Share.Status.UNMANAGED) {
              throw new InvalidShareState("Share entered " + current.getStatus());
            }
            if (current.getStatus() != Share.Status.AVAILABLE) {
              return CompletableFuture.<ShareExportLocation>completedFuture(null);
            }
            return client.getShareExportLocation(spec.regionId(), spec.osProjectId(), share.osShareId())
                .thenApply(exports -> exports == null ? null : exports.stream()
                    .filter(export -> !Boolean.TRUE.equals(export.isAdminOnly()))
                    .filter(export -> hasText(export.getId()) && hasText(export.getPath()))
                    .min(Comparator.comparing(export -> !Boolean.TRUE.equals(export.isPreferred())))
                    .orElse(null));
          });
    } catch (RuntimeException error) { operation = CompletableFuture.failedFuture(error); }
    context.pipeToSelf(operation, (location, error) -> {
      if (error != null) {
        ResponseException response = responseCause(error);
        if (response != null && response.getStatus() == 404) {
          return new ShareExportChecked(share.shareId(), token, attempt, null, null);
        }
        return shareFailure(share, token, error);
      }
      return location == null
          ? new ShareExportChecked(share.shareId(), token, attempt, null, null)
          : new ShareExportChecked(share.shareId(), token, attempt, location.getId(), location.getPath());
    });
  }

  private void executeShareAccessCreate(UserShareState share) {
    String token = recoveryToken;
    ShareSpec spec = share.spec();
    CompletionStage<String> operation;
    try {
      operation = client.grantShareAccess(spec.regionId(), spec.osProjectId(), share.osShareId(),
          AccessOptions.create(Access.Level.RW, Access.Type.CEPHX,
              UserShareNaming.accessTo(userId, spec.regionId())))
          .thenApply(access -> access == null ? null : access.getId());
    } catch (RuntimeException error) { operation = CompletableFuture.failedFuture(error); }
    context.pipeToSelf(operation, (osGrantAccessId, error) -> {
      if (error != null) return shareFailure(share, token, error);
      return hasText(osGrantAccessId)
          ? new ShareAccessCreateCompleted(share.shareId(), token, osGrantAccessId)
          : new ShareFailed(share.shareId(), token, "Manila returned no access ID");
    });
  }

  private void checkShareAccess(UserShareState share, int attempt) {
    String token = recoveryToken;
    ShareAccessChecked pending = new ShareAccessChecked(share.shareId(), token, attempt, null);
    CompletionStage<ShareAccessChecked> operation;
    try {
      operation = client.getShareAccess(share.regionId(), share.spec().osProjectId(), share.osGrantAccessId())
          .thenApply(access -> {
            if (access == null) return pending;
            if (!share.osGrantAccessId().equals(access.getId())) {
              throw new InvalidShareState("Manila returned a different access rule");
            }
            if (access.getState() == Access.State.ERROR || access.getState() == Access.State.QUEUED_TO_DENY
                || access.getState() == Access.State.DENYING) {
              throw new InvalidShareState("Share access entered " + access.getState());
            }
            return access.getState() == Access.State.ACTIVE && hasText(access.getAccessKey())
                ? new ShareAccessChecked(share.shareId(), token, attempt, access.getAccessKey())
                : pending;
          });
    } catch (RuntimeException error) { operation = CompletableFuture.failedFuture(error); }
    context.pipeToSelf(operation, (result, error) -> {
      if (error == null) return result;
      ResponseException response = responseCause(error);
      if (response != null && response.getStatus() == 404) return pending;
      return shareFailure(share, token, error);
    });
  }

  private static ShareFailed shareFailure(UserShareState share, String token, Throwable error) {
    Throwable cause = rootCause(error);
    ResponseException response = responseCause(cause);
    // SDK responses may contain Ceph credentials; return only controlled error details.
    String detail = cause instanceof InvalidShareState ? cause.getMessage()
        : "Share operation failed at " + share.phase() + ": " + cause.getClass().getSimpleName()
            + (response == null ? "" : " (HTTP " + response.getStatus() + ")");
    return new ShareFailed(share.shareId(), token, detail);
  }

  private static boolean matchesShare(UserState state, UserShareState share) {
    return !state.cleanupBlocksCreation() && share != null && share.phase() == Phase.CREATING;
  }

  private static boolean shareNeedsPolling(UserShareState share) {
    return share.hasShare() && (!share.hasExportLocation() || share.hasAccessRule());
  }

  private void scheduleSharePoll(UserShareState share, int attempt) {
    timers.startSingleTimer(share.shareId(),
        new PollShare(share.shareId(), recoveryToken, attempt), settings.pollInterval());
  }

  private void stopSharePolling(String shareId) {
    timers.cancel(shareId);
  }

  private void advanceShare(UserShareState share) {
    if (share.terminal() || timers.isTimerActive(share.shareId())) return;
    if (!share.hasShare()) executeShareCreate(share);
    else if (!share.hasExportLocation()) scheduleSharePoll(share, 1);
    else if (!share.hasAccessRule()) executeShareAccessCreate(share);
    else scheduleSharePoll(share, 1);
  }

  @Override
  public EventHandler<UserState, UserEvent> eventHandler() {
    return newEventHandlerBuilder().forAnyState()
        .onEvent(UserCleanupStateChanged.class, (state, event) -> state.withCleanup(event.cleanup()))
        .onEvent(UserNetworkDeleted.class, (state, event) -> state.withoutNetwork(event.regionId()))
        .onEvent(UserShareDeleted.class, (state, event) -> state.withoutShare(event.shareId()))
        .onEvent(UserProjectDeleted.class, (state, event) -> state.withoutProject(event.clusterId()))
        .onEvent(ShareStateChanged.class, (state, event) -> state.updated(event.share()))
        .onEvent(ProjectStateChanged.class, (state, event) -> state.updated(event.project()))
        .onEvent(NetworkStateChanged.class, (state, event) -> state.updated(event.network()))
        .build();
  }

  @Override
  public SignalHandler<UserState> signalHandler() {
    return newSignalHandlerBuilder()
        .onSignal(RecoveryCompleted.class, (state, signal) -> recoverState(state))
        .build();
  }

  private void recoverState(UserState state) {
    timers.cancelAll();
    recoveryToken = UUID.randomUUID().toString();

    if (state.cleanupBlocksCreation()) {
      if (state.cleanup().active()) recoverCleanup(state);
      return;
    }

    state.projects().values().stream()
        .filter(project -> project.phase() == UserProjectState.Phase.CREATING)
        .forEach(this::executeProject);
    state.networks().values().stream()
        .filter(network -> network.phase() == UserNetworkState.Phase.CREATING)
        .forEach(this::executeNetwork);
    state.shares().values().stream()
        .filter(share -> share.phase() == Phase.CREATING)
        .forEach(this::advanceShare);
  }

  @Override
  public RetentionCriteria retentionCriteria() {
    return RetentionCriteria.snapshotEvery(100, 2);
  }

  private static boolean hasText(String value) {
    return value != null && !value.isBlank();
  }

  private static Throwable rootCause(Throwable error) {
    while (error instanceof CompletionException && error.getCause() != null) error = error.getCause();
    return error;
  }

  private static ResponseException responseCause(Throwable error) {
    for (Throwable cause = error; cause != null; cause = cause.getCause()) {
      if (cause instanceof ResponseException response) return response;
    }
    return null;
  }

  private static final class InvalidShareState extends RuntimeException {
    private InvalidShareState(String message) {
      super(message);
    }
  }
}
