package cn.veryai.arcreactor.actor.lease.event;

import cn.veryai.arcreactor.actor.order.model.PurchaseScene;

/** Accepts renewal before checking the instance or settling the previous period. */
public record RenewalStarted(PurchaseScene scene) implements LeaseEvent {}
