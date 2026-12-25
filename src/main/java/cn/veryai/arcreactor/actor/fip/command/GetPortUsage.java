package cn.veryai.arcreactor.actor.fip.command;

import cn.veryai.arcreactor.actor.fip.reply.PortUsageReply;
import org.apache.pekko.actor.typed.ActorRef;

public record GetPortUsage(ActorRef<PortUsageReply> replyTo) implements FloatingIpCommand {}
