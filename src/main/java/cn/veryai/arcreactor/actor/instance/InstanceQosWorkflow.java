package cn.veryai.arcreactor.actor.instance;

import cn.veryai.arcreactor.actor.instance.command.QosUpdateCompleted;
import cn.veryai.arcreactor.actor.instance.command.UpdateInstanceQos;
import cn.veryai.arcreactor.actor.instance.command.WorkflowCommand;
import cn.veryai.arcreactor.actor.instance.event.InstanceQosUpdateFailed;
import cn.veryai.arcreactor.actor.instance.event.InstanceQosUpdateRequested;
import cn.veryai.arcreactor.actor.instance.event.InstanceQosUpdated;
import cn.veryai.arcreactor.actor.instance.event.InstanceWorkflowEvent;
import cn.veryai.arcreactor.actor.instance.model.InstancePhase;
import cn.veryai.arcreactor.actor.instance.model.InstanceQosUpdate;
import cn.veryai.arcreactor.actor.instance.model.InstanceWorkflowState;
import cn.veryai.arcreactor.actor.instance.model.PreparedNetwork;
import cn.veryai.arcreactor.actor.instance.reply.InstanceMutationReply;
import cn.veryai.arcreactor.openstack.OpenStackClient;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.persistence.typed.javadsl.Effect;
import org.apache.pekko.persistence.typed.javadsl.EffectFactories;

/** Handles QoS updates in the instance mailbox using the instance's event journal. */
final class InstanceQosWorkflow {
  private final String instanceId;
  private final ActorContext<WorkflowCommand> context;
  private final OpenStackClient openStackClient;
  private final Clock clock;
  private final EffectFactories<InstanceWorkflowEvent, InstanceWorkflowState> effects;
  private String requestToken;

  InstanceQosWorkflow(String instanceId, ActorContext<WorkflowCommand> context,
      OpenStackClient openStackClient, Clock clock,
      EffectFactories<InstanceWorkflowEvent, InstanceWorkflowState> effects) {
    this.instanceId = instanceId;
    this.context = context;
    this.openStackClient = openStackClient;
    this.clock = clock;
    this.effects = effects;
  }

  Effect<InstanceWorkflowEvent, InstanceWorkflowState> onUpdate(
      InstanceWorkflowState state, UpdateInstanceQos command) {
    if (matches(state.qosUpdate(), command)) {
      command.replyTo().tell(InstanceMutationReply.accepted(command.operationId()));
      return effects.none();
    }
    if (state.stateVersion() != command.stateVersion()) {
      command.replyTo().tell(InstanceMutationReply.rejected("Instance state has changed"));
      return effects.none();
    }
    if (state.phase() != InstancePhase.ACTIVE || state.hasPendingOperation()) {
      command.replyTo().tell(InstanceMutationReply.rejected("Instance must be ACTIVE with no pending management operation"));
      return effects.none();
    }
    InstanceQosUpdate update = new InstanceQosUpdate(command.operationId(), InstanceQosUpdate.Phase.UPDATING,
        command.parentPort(), command.subPort(), null, state.stateVersion() + 1, null);
    return effects.persist(new InstanceQosUpdateRequested(instanceId, update)).thenRun(next -> {
      command.replyTo().tell(InstanceMutationReply.accepted(update.operationId()));
      request(next);
    });
  }

  private void request(InstanceWorkflowState state) {
    InstanceQosUpdate update = state.inProgressQos();
    if (state.phase() != InstancePhase.ACTIVE || update == null || requestToken != null) return;
    String token = UUID.randomUUID().toString();
    requestToken = token;
    CompletionStage<PreparedNetwork> request;
    try {
      request = openStackClient.updateInstanceQos(target(state), instanceId,
          state.networkPreparation().resources(), update.parentPort(), update.subPort());
    } catch (RuntimeException error) {
      request = CompletableFuture.failedFuture(error);
    }
    context.pipeToSelf(request, (resources, error) -> new QosUpdateCompleted(update.operationId(), token,
        resources, error == null ? null : rootCause(error).toString()));
  }

  Effect<InstanceWorkflowEvent, InstanceWorkflowState> onCompleted(
      InstanceWorkflowState state, QosUpdateCompleted command) {
    InstanceQosUpdate update = state.inProgressQos();
    if (state.phase() != InstancePhase.ACTIVE || update == null
        || !update.operationId().equals(command.operationId()) || requestToken == null
        || !requestToken.equals(command.requestToken())) return effects.none();
    requestToken = null;
    Instant completedAt = clock.instant();
    if (command.failure() != null || command.resources() == null) {
      InstanceQosUpdate failed = update.failed(
          command.failure() == null ? "QoS update returned no resources" : command.failure(),
          completedAt, state.stateVersion() + 1);
      return effects.persist(new InstanceQosUpdateFailed(instanceId, failed));
    }
    return effects.persist(new InstanceQosUpdated(instanceId,
        update.completed(completedAt, state.stateVersion() + 1), command.resources()));
  }

  void reset() {
    requestToken = null;
  }

  void recover(InstanceWorkflowState state) {
    // Reapply only saved in-progress intent; completed results remain available for diagnostics.
    request(state);
  }

  private static boolean matches(InstanceQosUpdate update, UpdateInstanceQos command) {
    return update != null && update.operationId().equals(command.operationId())
        && Objects.equals(update.parentPort(), command.parentPort())
        && Objects.equals(update.subPort(), command.subPort());
  }

  private static OpenStackClient.ServerTarget target(InstanceWorkflowState state) {
    return new OpenStackClient.ServerTarget(state.spec().clusterId(), state.osProjectId(), state.spec().region());
  }

  private static Throwable rootCause(Throwable error) {
    Throwable current = error;
    while ((current instanceof CompletionException || current instanceof ExecutionException)
        && current.getCause() != null) current = current.getCause();
    return current;
  }
}
