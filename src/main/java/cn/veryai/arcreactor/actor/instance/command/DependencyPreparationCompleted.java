package cn.veryai.arcreactor.actor.instance.command;

import cn.veryai.arcreactor.actor.instance.model.PreparedDependencies;
import cn.veryai.arcreactor.i18n.ErrorCode;

public record DependencyPreparationCompleted(long generation, String requestToken, PreparedDependencies dependencies,
    ErrorCode failureCode, String failure) implements WorkflowCommand {}
