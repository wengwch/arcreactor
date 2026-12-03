package cn.veryai.arcreactor.actor.instance.event;

/** Releases a completed update only after its database result has been committed. */
public record InstanceQosAcknowledged(String instanceId, String operationId, long version)
    implements InstanceWorkflowEvent {}
