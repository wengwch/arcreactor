package cn.veryai.arcreactor.actor.lease.model;

import cn.veryai.arcreactor.actor.order.model.OrderTerms;
import cn.veryai.arcreactor.actor.order.model.PricingContext;
import java.io.Serializable;
import java.util.Objects;

/** The request is immutable. Only PurchaseLocked supplies the confirmed terms. */
public record LeasePurchase(String orderId, long periodSeq, long planRevision,
    PricingContext pricingContext, OrderTerms confirmedTerms) implements Serializable {

  public LeasePurchase {
    Objects.requireNonNull(pricingContext);
  }

  public LeasePurchase(String orderId, long periodSeq, long planRevision, PricingContext request) {
    this(orderId, periodSeq, planRevision, request, null);
  }

  public LeasePurchase locked(OrderTerms terms) {
    return new LeasePurchase(orderId, periodSeq, planRevision, pricingContext, Objects.requireNonNull(terms));
  }
}
