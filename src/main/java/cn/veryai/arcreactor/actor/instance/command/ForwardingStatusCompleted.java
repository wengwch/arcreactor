package cn.veryai.arcreactor.actor.instance.command;

import cn.veryai.arcreactor.actor.fip.reply.ForwardingReply;
import cn.veryai.arcreactor.i18n.ErrorCode;

/** A null reply without a failure code polls the same claim; failure preserves the original exception reason. */
public record ForwardingStatusCompleted(String claimId, long generation, String requestToken, int attempt, boolean submission,
    ForwardingReply reply, ErrorCode failureCode, String failure) implements WorkflowCommand {}
