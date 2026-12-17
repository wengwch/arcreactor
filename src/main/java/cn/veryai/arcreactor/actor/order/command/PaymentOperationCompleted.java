package cn.veryai.arcreactor.actor.order.command;

import cn.veryai.arcreactor.actor.order.model.PaymentResult;

public record PaymentOperationCompleted(String token, PaymentResult result, String error) implements OrderCommand {}
