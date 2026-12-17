package cn.veryai.arcreactor.actor.order.model;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Objects;

/** Final business outcomes. Unknown outcomes are exceptions and keep the current operation pending. */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "kind")
@JsonSubTypes({
    @JsonSubTypes.Type(value = PaymentResult.Locked.class, name = "locked"),
    @JsonSubTypes.Type(value = PaymentResult.Settled.class, name = "settled"),
    @JsonSubTypes.Type(value = PaymentResult.InsufficientFunds.class, name = "insufficientFunds"),
    @JsonSubTypes.Type(value = PaymentResult.Rejected.class, name = "rejected")
})
public sealed interface PaymentResult extends Serializable {
    record Locked(OrderLockResult result) implements PaymentResult {
        public Locked { Objects.requireNonNull(result); }
    }
    record Settled(BigDecimal deductAmount) implements PaymentResult {
        public Settled { deductAmount = deductAmount.setScale(2); }
    }
    record InsufficientFunds() implements PaymentResult {}
    record Rejected(String code) implements PaymentResult {}
}
