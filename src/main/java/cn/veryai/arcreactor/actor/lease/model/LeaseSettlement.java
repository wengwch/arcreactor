package cn.veryai.arcreactor.actor.lease.model;

import cn.veryai.arcreactor.actor.order.model.SettlementContext;
import java.io.Serializable;
import java.util.Objects;

public record LeaseSettlement(String orderId, SettlementContext context) implements Serializable {
  public LeaseSettlement {
    Objects.requireNonNull(context);
  }
}
