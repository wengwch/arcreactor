package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.actor.order.model.TrialVoucherPayment;
import cn.veryai.arcreactor.entity.TrialVoucherEntity;
import cn.veryai.arcreactor.entity.TrialVoucherEntity.Status;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.repo.GpuTypeRepo;
import cn.veryai.arcreactor.repo.TrialVoucherRepo;
import cn.veryai.arcreactor.web.params.CreateTrialVoucherParam;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A voucher is locked to one order and consumed in full, including unused hours. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TrialVoucherService {
    private final TrialVoucherRepo repo;
    private final GpuTypeRepo gpuTypes;

    public record OperationResult(boolean success, String error) {}

    public List<TrialVoucherEntity> list(String userId) {
        if (!hasText(userId)) throw new BaseException(ErrorCode.TRIAL_VOUCHER_INVALID_REQUEST);
        return repo.findByUser(userId);
    }

    public TrialVoucherEntity get(String userId, String id) {
        TrialVoucherEntity voucher = repo.findById(id);
        if (voucher == null || !Objects.equals(userId, voucher.getUserId())) {
            throw new BaseException(ErrorCode.TRIAL_VOUCHER_NOT_FOUND);
        }
        return voucher;
    }

    @Transactional
    public TrialVoucherEntity create(CreateTrialVoucherParam param) {
        String userId = param.userId();
        if (!hasText(userId) || userId.length() > 255) {
            throw new BaseException(ErrorCode.TRIAL_VOUCHER_INVALID_REQUEST);
        }
        Instant now = Instant.now();
        if (param.expiresAt() == null || !param.expiresAt().isAfter(now)) {
            throw new BaseException(ErrorCode.TRIAL_VOUCHER_EXPIRY_INVALID);
        }
        if (param.hours() <= 0) throw new BaseException(ErrorCode.TRIAL_VOUCHER_HOURS_INVALID);
        if (gpuTypes.findById(param.gpuType()) == null) throw new BaseException(ErrorCode.GPU_TYPE_NOT_FOUND);
        TrialVoucherEntity voucher = new TrialVoucherEntity();
        voucher.setId(UUID.randomUUID().toString());
        voucher.setName(param.name());
        voucher.setDescription(param.description());
        voucher.setGpuType(param.gpuType());
        voucher.setHours(param.hours());
        voucher.setCreatedAt(now);
        voucher.setExpiresAt(param.expiresAt());
        voucher.setStatus(Status.AVAILABLE);
        voucher.setUserId(userId);
        repo.insert(voucher);
        return voucher;
    }

    @Transactional
    public TrialVoucherEntity disable(String userId, String id) {
        TrialVoucherEntity voucher = repo.findByIdForUpdate(id);
        if (voucher == null || !Objects.equals(userId, voucher.getUserId())) {
            throw new BaseException(ErrorCode.TRIAL_VOUCHER_NOT_FOUND);
        }
        if (voucher.getStatus() != Status.AVAILABLE || repo.disable(id) != 1) {
            throw new BaseException(ErrorCode.TRIAL_VOUCHER_DISABLE_CONFLICT);
        }
        return get(userId, id);
    }

    /** Preflight only; lock repeats all checks in the database transaction. */
    public void validateForLease(String userId, String voucherId, String gpuType, int hours) {
        if (!hasText(userId) || !hasText(voucherId) || !hasText(gpuType)) {
            throw new BaseException(ErrorCode.TRIAL_VOUCHER_INVALID_REQUEST);
        }
        TrialVoucherEntity voucher = repo.findById(voucherId);
        ErrorCode error = validateIdentity(voucher, userId, gpuType, hours);
        if (error == null) error = availabilityError(voucher);
        if (error != null) throw new BaseException(error);
    }

    @Transactional
    public OperationResult lock(String userId, String orderId, TrialVoucherPayment payment) {
        if (!validRequest(userId, orderId, payment)) return rejected(ErrorCode.TRIAL_VOUCHER_INVALID_REQUEST);
        TrialVoucherEntity voucher = repo.findByIdForUpdate(payment.voucherId());
        ErrorCode error = validateIdentity(voucher, userId, payment.gpuType(), payment.hours());
        if (error != null) return rejected(error);
        if (voucher.getLockedOrderId() != null) {
            error = bindingError(voucher, orderId, payment.hours());
            if (error != null) return rejected(error);
            // A late retry must never reopen a settled voucher or fail because it has since expired.
            return voucher.getStatus() == Status.LOCKED || voucher.getStatus() == Status.USED
                    ? accepted() : rejected(ErrorCode.TRIAL_VOUCHER_BINDING_CONFLICT);
        }
        error = availabilityError(voucher);
        if (error != null) return rejected(error);
        try {
            if (repo.lock(voucher.getId(), userId, orderId, payment.gpuType(), payment.hours()) != 1) {
                // The row is locked; expiry can still advance between the SELECT and UPDATE.
                return rejected(ErrorCode.TRIAL_VOUCHER_EXPIRED);
            }
        } catch (DuplicateKeyException exception) {
            return rejected(ErrorCode.TRIAL_VOUCHER_BINDING_CONFLICT);
        }
        return accepted();
    }

    @Transactional
    public OperationResult settle(String userId, String orderId, TrialVoucherPayment payment) {
        if (!validRequest(userId, orderId, payment)) return rejected(ErrorCode.TRIAL_VOUCHER_INVALID_REQUEST);
        TrialVoucherEntity voucher = repo.findByIdForUpdate(payment.voucherId());
        ErrorCode error = validateIdentity(voucher, userId, payment.gpuType(), payment.hours());
        if (error != null) return rejected(error);
        if (voucher.getLockedOrderId() == null) return rejected(ErrorCode.TRIAL_VOUCHER_NOT_LOCKED);
        error = bindingError(voucher, orderId, payment.hours());
        if (error != null) return rejected(error);
        if (voucher.getStatus() == Status.USED) return accepted();
        if (voucher.getStatus() != Status.LOCKED) return rejected(ErrorCode.TRIAL_VOUCHER_NOT_LOCKED);
        // Expiry and actual use duration do not release any part of an already locked voucher.
        if (repo.markUsed(voucher.getId(), orderId) != 1) {
            throw new IllegalStateException("Locked trial voucher changed during settlement");
        }
        return accepted();
    }

    private static ErrorCode validateIdentity(TrialVoucherEntity voucher, String userId, String gpuType, int hours) {
        if (voucher == null) return ErrorCode.TRIAL_VOUCHER_NOT_FOUND;
        if (!Objects.equals(voucher.getUserId(), userId)) return ErrorCode.TRIAL_VOUCHER_USER_MISMATCH;
        if (!Objects.equals(voucher.getGpuType(), gpuType)) return ErrorCode.TRIAL_VOUCHER_GPU_TYPE_MISMATCH;
        if (hours <= 0 || hours > voucher.getHours()) return ErrorCode.TRIAL_VOUCHER_HOURS_INVALID;
        return null;
    }

    private static ErrorCode availabilityError(TrialVoucherEntity voucher) {
        return switch (voucher.getStatus()) {
            case AVAILABLE -> null;
            case LOCKED -> ErrorCode.TRIAL_VOUCHER_ALREADY_LOCKED;
            case USED -> ErrorCode.TRIAL_VOUCHER_ALREADY_USED;
            case EXPIRED -> ErrorCode.TRIAL_VOUCHER_EXPIRED;
            case DISABLED -> ErrorCode.TRIAL_VOUCHER_UNAVAILABLE;
        };
    }

    private static ErrorCode bindingError(TrialVoucherEntity voucher, String orderId, int hours) {
        if (!Objects.equals(voucher.getLockedOrderId(), orderId)) {
            return voucher.getStatus() == Status.USED
                    ? ErrorCode.TRIAL_VOUCHER_ALREADY_USED : ErrorCode.TRIAL_VOUCHER_ALREADY_LOCKED;
        }
        return Objects.equals(voucher.getLockedHours(), hours) ? null : ErrorCode.TRIAL_VOUCHER_BINDING_CONFLICT;
    }

    private static boolean validRequest(String userId, String orderId, TrialVoucherPayment payment) {
        return hasText(userId) && hasText(orderId) && payment != null
                && hasText(payment.voucherId()) && hasText(payment.gpuType());
    }

    private static boolean hasText(String value) { return value != null && !value.isBlank(); }

    private static OperationResult accepted() { return new OperationResult(true, null); }

    private static OperationResult rejected(ErrorCode error) { return new OperationResult(false, error.name()); }
}
