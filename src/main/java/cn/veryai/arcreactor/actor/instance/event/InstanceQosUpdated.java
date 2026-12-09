package cn.veryai.arcreactor.actor.instance.event;

import cn.veryai.arcreactor.actor.instance.model.InstanceQosUpdate;
import cn.veryai.arcreactor.actor.instance.model.PreparedNetwork;

/** Confirms the execution result and the resulting network resources. */
public record InstanceQosUpdated(String instanceId, InstanceQosUpdate update,
    PreparedNetwork resources) implements InstanceWorkflowEvent {}

