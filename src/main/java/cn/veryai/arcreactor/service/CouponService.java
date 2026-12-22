package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.actor.instance.model.InstanceSpec;
import cn.veryai.arcreactor.actor.lease.model.RentalPlan;
import cn.veryai.arcreactor.actor.order.model.CouponReservation;
import cn.veryai.arcreactor.actor.order.model.CouponType;
import cn.veryai.arcreactor.actor.order.model.PriceQuote;
import cn.veryai.arcreactor.actor.order.model.PricingContext;
import cn.veryai.arcreactor.actor.order.model.PurchaseScene;
import cn.veryai.arcreactor.entity.CouponEntity;
import cn.veryai.arcreactor.entity.CouponEntity.CouponBenefit;
import cn.veryai.arcreactor.entity.CouponEntity.CouponConditions;
import cn.veryai.arcreactor.entity.CouponEntity.DiscountBenefit;
import cn.veryai.arcreactor.entity.CouponEntity.Status;
import cn.veryai.arcreactor.entity.CouponEntity.TrialBenefit;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.mapper.CouponMapper;
import cn.veryai.arcreactor.repo.FlavorRepo;
import cn.veryai.arcreactor.repo.GpuTypeRepo;
import cn.veryai.arcreactor.repo.HypervisorTypeRepo;
import cn.veryai.arcreactor.vo.TrialVoucherView;
import cn.veryai.arcreactor.web.params.CreateTrialVoucherParam;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CouponService {
    private final CouponMapper couponMapper;
    private final FlavorRepo flavors;
    private final GpuTypeRepo gpuTypes;
    private final HypervisorTypeRepo hypervisorTypes;
    private final Clock clock;

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    /** Only thrown before a successful mutation, so the caller can commit a definitive rejection. */
    public static final class Rejected extends RuntimeException {
        private final ErrorCode reason;

        private Rejected(ErrorCode reason) {
            super(reason.name());
            this.reason = reason;
        }
    }

    @Transactional
    public TrialVoucherView issue(CreateTrialVoucherParam param) {
        String userId = param.getUserId();
        if (StringUtils.isBlank(userId) || userId.length() > 255) {
            throw new BaseException(ErrorCode.COUPON_INVALID_REQUEST);
        }
        Instant now = now();
        Instant validFrom = Objects.requireNonNullElse(param.getValidFrom(), now).truncatedTo(ChronoUnit.MICROS);
        Instant expiresAt = param.getExpiresAt() == null ? null : param.getExpiresAt().truncatedTo(ChronoUnit.MICROS);
        if (expiresAt == null || !expiresAt.isAfter(now) || !expiresAt.isAfter(validFrom)) {
            throw new BaseException(ErrorCode.COUPON_EXPIRY_INVALID);
        }
        if (param.getHours() <= 0) throw new BaseException(ErrorCode.COUPON_TRIAL_HOURS_INVALID);
        Set<String> gpuTypeIds = Objects.requireNonNullElse(param.getGpuType(), Set.of());
        for (String gpuTypeId : gpuTypeIds) {
            if (StringUtils.isBlank(gpuTypeId) || gpuTypeId.length() > 255 || gpuTypeId.contains(",")) {
                throw new BaseException(ErrorCode.COUPON_INVALID_REQUEST);
            }
            if (gpuTypes.findById(gpuTypeId) == null) throw new BaseException(ErrorCode.GPU_TYPE_NOT_FOUND);
        }
        CouponEntity coupon = new CouponEntity();
        coupon.setId(UUID.randomUUID().toString());
        coupon.setUserId(userId);
        coupon.setName(param.getName());
        coupon.setDescription(param.getDescription());
        coupon.setTrialRules(new TrialBenefit(param.getHours()),
                new CouponConditions(gpuTypeIds, Set.of(PurchaseScene.INITIAL)));
        coupon.setValidFrom(validFrom);
        coupon.setCreatedAt(now);
        coupon.setExpiresAt(expiresAt);
        coupon.setStatus(Status.AVAILABLE);
        couponMapper.insert(coupon);
        return TrialVoucherView.from(coupon, now);
    }

    public List<TrialVoucherView> list(String userId, Boolean available, String flavorId) {
        String id = StringUtils.trimToNull(flavorId);
        if (StringUtils.isBlank(userId) || id != null && (id.length() > 255 || id.contains(","))) {
            throw new BaseException(ErrorCode.COUPON_INVALID_REQUEST);
        }
        var flavor = id == null ? null : flavors.findById(id);
        if (id != null) {
            if (flavor == null || !flavor.isEnabled()) throw new BaseException(ErrorCode.FLAVOR_NOT_FOUND);
            if (flavor.getGpus() <= 0 || StringUtils.isBlank(flavor.getGpuTypeId())) return List.of();
        }
        Instant now = now();
        return couponMapper.list(userId, CouponType.TRIAL, null, now).stream()
                .filter(c -> available == null || available == c.isAvailable(now))
                .map(c -> TrialVoucherView.from(c, now))
                .filter(v -> flavor == null || v.hours() >= flavor.getGpus()
                        && matchesGpuType(v.gpuType(), flavor.getGpuTypeId()))
                .toList();
    }

    public List<TrialVoucherView> listInternal(String userId, Status status) {
        if (userId != null && (userId.isBlank() || userId.length() > 255)) {
            throw new BaseException(ErrorCode.COUPON_INVALID_REQUEST);
        }
        Instant now = now();
        return couponMapper.list(userId, CouponType.TRIAL, status, now).stream()
                .map(c -> TrialVoucherView.from(c, now))
                .toList();
    }

    public TrialVoucherView get(String userId, String id) {
        CouponEntity coupon = couponMapper.findById(id);
        requireOwnedCoupon(coupon, userId, CouponType.TRIAL);
        return TrialVoucherView.from(coupon, now());
    }

    @Transactional
    public TrialVoucherView disable(String userId, String id) {
        CouponEntity coupon = couponMapper.findByIdForUpdate(id);
        requireOwnedCoupon(coupon, userId, CouponType.TRIAL);
        Instant now = now();
        Status status = coupon.effectiveStatus(now);
        if ((status != Status.AVAILABLE && status != Status.NOT_STARTED) || couponMapper.disable(id) != 1) {
            throw new BaseException(ErrorCode.COUPON_DISABLE_CONFLICT);
        }
        coupon.setStatus(Status.DISABLED);
        return TrialVoucherView.from(coupon, now);
    }

    private static void requireOwnedCoupon(CouponEntity coupon, String userId, CouponType type) {
        if (coupon == null || coupon.getType() != type || !Objects.equals(userId, coupon.getUserId())) {
            throw new BaseException(ErrorCode.COUPON_NOT_FOUND);
        }
    }

    private static void requireCouponIds(List<String> couponIds) {
        if (couponIds == null || couponIds.isEmpty()) {
            throw new Rejected(ErrorCode.COUPON_INVALID_REQUEST);
        }
        var seen = new HashSet<String>();
        for (String id : couponIds) {
            if (StringUtils.isBlank(id) || id.length() > 255 || id.contains(",") || !seen.add(id)) {
                throw new Rejected(ErrorCode.COUPON_INVALID_REQUEST);
            }
        }
    }

    public List<String> validateForLease(InstanceSpec spec, List<String> couponIds) {
        try {
            requireCouponIds(couponIds);
            var selected = couponMapper.findByIds(couponIds);
            requireSelection(selected, couponIds.size(), spec.userId());
            String gpuTypeId = spec.flavor() == null ? null : spec.flavor().gpuTypeId();
            if (selected.stream().anyMatch(c -> c.getType() == CouponType.TRIAL)) {
                var type = hypervisorTypes.findById(spec.hypervisorTypeId());
                if (type == null || StringUtils.isBlank(gpuTypeId) || !gpuTypeId.equals(type.getGpuTypeId())) {
                    throw new Rejected(ErrorCode.COUPON_GPU_TYPE_MISMATCH);
                }
            }
            Instant at = now();
            for (var coupon : selected) {
                var eligible = requireEligible(coupon, gpuTypeId, spec.gpuCount(), PurchaseScene.INITIAL, at);
                if (eligible.benefit() instanceof TrialBenefit trial && trial.gpuHours() < spec.gpuCount()) {
                    throw new Rejected(ErrorCode.COUPON_TRIAL_HOURS_INSUFFICIENT);
                }
            }
            // Keep request order and use canonical IDs even with a case-insensitive collation.
            return selected.stream().map(CouponEntity::getId).toList();
        } catch (Rejected rejected) {
            throw new BaseException(rejected.reason);
        }
    }

    private record EligibleCoupon(String id, CouponType type, CouponBenefit benefit) {}

    /** Valid only in the transaction holding the coupon row locks. */
    public record PreparedCoupons(List<EligibleCoupon> selected, Instant lockedAt, RentalPlan grantedPlan) {
        static final PreparedCoupons NONE = new PreparedCoupons(List.of(), null, null);

        List<CouponReservation> evaluate(PriceQuote quote) {
            if (selected.isEmpty()) return List.of();
            var ordered = selected.stream().sorted(Comparator
                    .comparingInt((EligibleCoupon c) -> c.type().priority()).thenComparing(EligibleCoupon::id)).toList();
            var reservations = new HashMap<String, CouponReservation>();
            BigDecimal remaining = quote == null ? BigDecimal.ZERO : quote.baseAmount();
            for (var coupon : ordered) {
                BigDecimal discount = switch (coupon.benefit()) {
                    case TrialBenefit ignored -> BigDecimal.ZERO;
                    case DiscountBenefit benefit -> {
                        BigDecimal amount = benefit.discountAmount(quote.baseAmount(), remaining)
                                .setScale(2, RoundingMode.HALF_UP).min(remaining);
                        // Protect explicitly selected coupons that would provide no discount.
                        if (amount.signum() <= 0) throw new Rejected(ErrorCode.COUPON_NOT_APPLICABLE);
                        yield amount;
                    }
                };
                remaining = remaining.subtract(discount);
                reservations.put(coupon.id(), new CouponReservation(coupon.id(), coupon.type(), discount));
            }
            // Calculation order is server-defined. Snapshots retain the original selection order.
            return selected.stream().map(c -> reservations.get(c.id())).toList();
        }
    }

    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = Rejected.class)
    public PreparedCoupons prepare(PricingContext context) {
        var selected = loadForUpdate(context.couponPreference().couponIds(), context.userId());
        Instant lockedAt = couponMapper.currentDatabaseTime();
        var eligible = selected.stream().map(c -> requireEligible(c, context.gpuTypeId(),
                context.gpuCount(), context.scene(), lockedAt)).toList();
        RentalPlan grantedPlan = null;
        for (var coupon : eligible) {
            if (coupon.benefit() instanceof TrialBenefit trial) {
                long minutes = Math.ceilDiv(trial.gpuHours() * 60L, context.gpuCount());
                if (minutes > Integer.MAX_VALUE) throw new Rejected(ErrorCode.COUPON_UNAVAILABLE);
                grantedPlan = new RentalPlan(RentalPlan.Unit.MINUTE, (int) minutes);
            }
        }
        return new PreparedCoupons(eligible, lockedAt, grantedPlan);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(String orderId, String userId, PreparedCoupons prepared) {
        var ids = prepared.selected().stream().map(EligibleCoupon::id).toList();
        if (ids.isEmpty()) return;
        if (couponMapper.lockAll(ids, userId, orderId, prepared.lockedAt()) != ids.size()) {
            throw new IllegalStateException("Incomplete coupon lock for " + orderId);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void verifyLocked(String orderId, String userId, List<CouponReservation> reservations) {
        try {
            var selected = boundCoupons(orderId, userId, reservations);
            if (selected.stream().anyMatch(c -> c.getStatus() != Status.LOCKED)) {
                throw new Rejected(ErrorCode.COUPON_NOT_LOCKED);
            }
        } catch (Rejected conflict) {
            // A wallet operation may already have succeeded. Keep the order pending for reconciliation.
            log.error("Inconsistent coupon binding, orderId={}", orderId, conflict);
            throw new IllegalStateException("Inconsistent coupon binding for " + orderId, conflict);
        }
    }

    /** Release this order's coupons on wallet lock failure or settlement within the start grace period. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void release(String orderId, String userId, List<CouponReservation> reservations) {
        verifyLocked(orderId, userId, reservations);
        var ids = reservations.stream().map(CouponReservation::couponId).toList();
        if (couponMapper.releaseAll(ids, userId, orderId) != ids.size()) {
            throw new IllegalStateException("Incomplete coupon release for " + orderId);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = Rejected.class)
    public void consume(String orderId, String userId, List<CouponReservation> reservations) {
        var selected = boundCoupons(orderId, userId, reservations);
        var pending = selected.stream().filter(c -> c.getStatus() == Status.LOCKED)
                .map(CouponEntity::getId).toList();
        if (!pending.isEmpty() && couponMapper.consumeAll(pending, userId, orderId) != pending.size()) {
            throw new IllegalStateException("Incomplete coupon consumption for " + orderId);
        }
    }

    private List<CouponEntity> boundCoupons(String orderId, String userId, List<CouponReservation> reservations) {
        if (reservations == null || reservations.stream().anyMatch(Objects::isNull)) {
            throw new Rejected(ErrorCode.COUPON_INVALID_REQUEST);
        }
        var ids = reservations.stream().map(CouponReservation::couponId).toList();
        var selected = loadForUpdate(ids, userId);
        requireBindings(orderId, selected, reservations);
        return selected;
    }

    private static void requireSelection(List<CouponEntity> selected, int expectedCount, String userId) {
        if (selected.size() != expectedCount) throw new Rejected(ErrorCode.COUPON_NOT_FOUND);
        for (var coupon : selected) requireCouponOwner(coupon, userId);
        if (!CouponType.canCombine(selected.stream().map(CouponEntity::getType).toList())) {
            throw new Rejected(ErrorCode.COUPON_INVALID_REQUEST);
        }
    }

    private List<CouponEntity> loadForUpdate(List<String> ids, String userId) {
        requireCouponIds(ids);
        // SQL locks by primary key. Restore selection order for payment snapshots.
        var selected = couponMapper.findByIdsForUpdate(ids);
        requireSelection(selected, ids.size(), userId);
        var byId = selected.stream().collect(Collectors.toMap(CouponEntity::getId, Function.identity()));
        if (!byId.keySet().containsAll(ids)) throw new Rejected(ErrorCode.COUPON_BINDING_CONFLICT);
        return ids.stream().map(byId::get).toList();
    }

    private static void requireBindings(String orderId, List<CouponEntity> selected,
                                        List<CouponReservation> reservations) {
        if (reservations.size() != selected.size()) {
            throw new Rejected(ErrorCode.COUPON_BINDING_CONFLICT);
        }
        for (int i = 0; i < selected.size(); i++) {
            var coupon = selected.get(i);
            var saved = reservations.get(i);
            if (coupon.getLockedOrderId() == null) throw new Rejected(ErrorCode.COUPON_NOT_LOCKED);
            if (!orderId.equals(coupon.getLockedOrderId()) || saved == null
                    || !coupon.getId().equals(saved.couponId()) || coupon.getType() != saved.type()) {
                throw new Rejected(ErrorCode.COUPON_BINDING_CONFLICT);
            }
            if (coupon.getStatus() != Status.LOCKED && coupon.getStatus() != Status.USED) {
                throw new Rejected(ErrorCode.COUPON_NOT_LOCKED);
            }
        }
    }

    private static EligibleCoupon requireEligible(CouponEntity coupon, String gpuTypeId,
                                                   int gpuCount, PurchaseScene scene, Instant at) {
        requireAvailable(coupon, at);
        if (coupon.getLockedOrderId() != null) throw new Rejected(ErrorCode.COUPON_UNAVAILABLE);
        CouponBenefit benefit = switch (coupon.getType()) {
            case TRIAL -> requireEligibleTrialBenefit(coupon, gpuTypeId, gpuCount, scene);
        };
        return new EligibleCoupon(coupon.getId(), coupon.getType(), benefit);
    }

    private static void requireCouponOwner(CouponEntity coupon, String userId) {
        if (coupon == null) throw new Rejected(ErrorCode.COUPON_NOT_FOUND);
        if (!Objects.equals(userId, coupon.getUserId())) throw new Rejected(ErrorCode.COUPON_USER_MISMATCH);
    }

    private static void requireAvailable(CouponEntity coupon, Instant now) {
        switch (coupon.effectiveStatus(now)) {
            case NOT_STARTED -> throw new Rejected(ErrorCode.COUPON_NOT_STARTED);
            case LOCKED -> throw new Rejected(ErrorCode.COUPON_ALREADY_LOCKED);
            case USED -> throw new Rejected(ErrorCode.COUPON_ALREADY_USED);
            case EXPIRED -> throw new Rejected(ErrorCode.COUPON_EXPIRED);
            case DISABLED -> throw new Rejected(ErrorCode.COUPON_UNAVAILABLE);
            case AVAILABLE -> { }
        }
    }

    private static TrialBenefit requireEligibleTrialBenefit(CouponEntity coupon, String gpuTypeId, int gpuCount,
                                                           PurchaseScene scene) {
        if (coupon.getRuleVersion() != 1) {
            throw new Rejected(ErrorCode.COUPON_UNAVAILABLE);
        }
        CouponConditions conditions;
        TrialBenefit benefit;
        try {
            conditions = Objects.requireNonNull(coupon.couponConditions());
            benefit = Objects.requireNonNull(coupon.trialBenefit());
        } catch (JacksonException | NullPointerException invalidRules) {
            throw new Rejected(ErrorCode.COUPON_UNAVAILABLE);
        }
        if (scene != PurchaseScene.INITIAL || !conditions.scenes().contains(scene)) {
            throw new Rejected(ErrorCode.COUPON_UNAVAILABLE);
        }
        if (gpuCount <= 0 || StringUtils.isBlank(gpuTypeId) || !matchesGpuType(conditions.gpuTypeIds(), gpuTypeId)) {
            throw new Rejected(ErrorCode.COUPON_GPU_TYPE_MISMATCH);
        }
        return benefit;
    }

    private static boolean matchesGpuType(Set<String> gpuTypeIds, String gpuTypeId) {
        return gpuTypeIds.isEmpty() || gpuTypeIds.contains(gpuTypeId);
    }
}
