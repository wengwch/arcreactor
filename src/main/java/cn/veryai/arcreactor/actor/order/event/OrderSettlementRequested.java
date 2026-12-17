package cn.veryai.arcreactor.actor.order.event;

import cn.veryai.arcreactor.actor.order.model.SettlementContext;

public record OrderSettlementRequested(SettlementContext settlementContext) implements OrderEvent {}
