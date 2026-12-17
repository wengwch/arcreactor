package cn.veryai.arcreactor.actor.order.model;

import cn.veryai.arcreactor.actor.lease.model.RentalPlan;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Objects;

public record OrderTerms(RentalPlan effectivePlan, BigDecimal amount) implements Serializable {
    public OrderTerms {
        Objects.requireNonNull(effectivePlan);
        amount = amount.setScale(2);
        if (amount.signum() < 0 || amount.precision() > 19) throw new IllegalArgumentException("Invalid amount");
    }
}
