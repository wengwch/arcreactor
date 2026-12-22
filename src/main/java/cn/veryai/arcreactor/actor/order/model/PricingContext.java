package cn.veryai.arcreactor.actor.order.model;

import cn.veryai.arcreactor.actor.instance.model.InstanceSpec;
import cn.veryai.arcreactor.actor.lease.model.RentalPlan;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/** Frozen once by PurchaseRequested. A null startsAt means delivery determines the start. */
public record PricingContext(
        String userId, String regionId, String hypervisorTypeId, String flavorId,
        String gpuTypeId, int gpuCount, RentalPlan requestedPlan, PurchaseScene scene,
        Instant pricingAt, Instant startsAt, CouponPreference couponPreference) implements Serializable {

    public PricingContext {
        Objects.requireNonNull(requestedPlan);
        Objects.requireNonNull(scene);
        Objects.requireNonNull(pricingAt);
        Objects.requireNonNull(couponPreference);
        if (userId == null || userId.isBlank() || hypervisorTypeId == null || hypervisorTypeId.isBlank()
                || gpuCount < 0) throw new IllegalArgumentException("Invalid pricing input");
    }

    public static PricingContext from(InstanceSpec spec, RentalPlan plan, PurchaseScene scene,
                                      Instant pricingAt, Instant startsAt, CouponPreference preference) {
        var flavor = spec.flavor();
        return new PricingContext(spec.userId(), spec.region(), spec.hypervisorTypeId(),
                flavor == null ? null : flavor.flavorId(), flavor == null ? null : flavor.gpuTypeId(),
                spec.gpuCount(), plan, scene, pricingAt, startsAt, preference);
    }
}
