package cn.veryai.arcreactor.actor.order.command;

/** success=null retries; false is insufficient funds for a wallet or a voucher rejection with its error. */
public record WalletOperationCompleted(String token, Boolean success, String error) implements OrderCommand {}
