package cn.veryai.arcreactor.actor.order.command;

/** One-shot retry of the order's pending lock or settlement. */
public record RetryOrderOperation() implements OrderCommand {}
