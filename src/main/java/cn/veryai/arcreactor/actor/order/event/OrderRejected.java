package cn.veryai.arcreactor.actor.order.event;

/** A definitive payment rejection; transient failures use OrderOperationFailed and retry. */
public record OrderRejected(String error) implements OrderEvent {}
