package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.actor.order.model.TrialVoucherPayment;
import cn.veryai.arcreactor.entity.TrialVoucherEntity;
import cn.veryai.arcreactor.entity.TrialVoucherEntity.Status;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.repo.GpuTypeRepo;
import cn.veryai.arcreactor.repo.TrialVoucherRepo;
import cn.veryai.arcreactor.web.params.CreateTrialVoucherParam;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A voucher is locked to one order and consumed in full, including unused hours. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TrialVoucherService {
    private static final int MAX_GPU_TYPE_CSV_BYTES = 65_535;
    private final TrialVoucherRepo repo;
    private final GpuTypeRepo gpuTypes;

    public record OperationResult(boolean success, String error) {}

    public List<TrialVoucherEntity> list(String userId, Boolean available, String gpuType) {
        if (!hasText(userId)) throw new BaseException(ErrorCode.TRIAL_VOUCHER_INVALID_REQUEST);
        String gpuTypeId = StringUtils.trimToNull(gpuType);
        if (gpuTypeId != null && (gpuTypeId.length() > 255 || gpuTypeId.contains(","))) {
            throw new BaseException(ErrorCode.TRIAL_VOUCHER_INVALID_REQUEST);
        }
        // The query already maps expired unused vouchers to EXPIRED.
        return repo.findByUser(userId).stream()
                .filter(voucher -> available == null || available == (voucher.getStatus() == Status.AVAILABLE))
                .filter(voucher -> gpuTypeId == null || voucher.getGpuType().isEmpty()
                        || voucher.getGpuType().contains(gpuTypeId))
                .toList();
    }

    public List<TrialVoucherEntity> listInternal(String userId, Status status) {
        if (userId != null && (!hasText(userId) || userId.length() > 255)) {
            throw new BaseException(ErrorCode.TRIAL_VOUCHER_INVALID_REQUEST);
        }
        return repo.findAll(userId, status);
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
        String userId = param.getUserId();
        if (!hasText(userId) || userId.length() > 255) {
            throw new BaseException(ErrorCode.TRIAL_VOUCHER_INVALID_REQUEST);
        }
        Instant now = Instant.now();
        if (param.getExpiresAt() == null || !param.getExpiresAt().isAfter(now)) {
            throw new BaseException(ErrorCode.TRIAL_VOUCHER_EXPIRY_INVALID);
        }
        if (param.getHours() <= 0) throw new BaseException(ErrorCode.TRIAL_VOUCHER_HOURS_INVALID);
        Set<String> gpuTypeIds = Objects.requireNonNullElse(param.getGpuType(), Set.of());
        if (String.join(",", gpuTypeIds).getBytes(StandardCharsets.UTF_8).length > MAX_GPU_TYPE_CSV_BYTES) {
            throw new BaseException(ErrorCode.TRIAL_VOUCHER_INVALID_REQUEST);
        }
        for (String gpuTypeId : gpuTypeIds) {
            if (!hasText(gpuTypeId) || gpuTypeId.contains(",")) {
                throw new BaseException(ErrorCode.TRIAL_VOUCHER_INVALID_REQUEST);
            }
            if (gpuTypes.findById(gpuTypeId) == null) {
                throw new BaseException(ErrorCode.GPU_TYPE_NOT_FOUND);
            }
        }
        TrialVoucherEntity voucher = new TrialVoucherEntity();
        voucher.setId(UUID.randomUUID().toString());
        voucher.setName(param.getName());
        voucher.setDescription(param.getDescription());
        voucher.getGpuType().addAll(gpuTypeIds);
        voucher.setHours(param.getHours());
        voucher.setCreatedAt(now);
        voucher.setExpiresAt(param.getExpiresAt());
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

    /** Checks voucher eligibility and returns its full GPU-hour allowance for the payment snapshot. */
    public int validateForLease(String userId, String voucherId, String gpuType) {
        if (!hasText(userId) || !hasText(voucherId) || !hasText(gpuType)) {
            throw new BaseException(ErrorCode.TRIAL_VOUCHER_INVALID_REQUEST);
        }
        TrialVoucherEntity voucher = repo.findById(voucherId);
        ErrorCode error = validateIdentity(voucher, userId, gpuType);
        if (error != null) throw new BaseException(error);
        if (voucher.getHours() <= 0) {
            throw new BaseException(ErrorCode.TRIAL_VOUCHER_HOURS_INVALID);
        }
        error = availabilityError(voucher);
        if (error != null) throw new BaseException(error);
        return voucher.getHours();
    }

    @Transactional
    public OperationResult lock(String userId, String orderId, TrialVoucherPayment payment) {
        if (!validRequest(userId, orderId, payment)) return rejected(ErrorCode.TRIAL_VOUCHER_INVALID_REQUEST);
        TrialVoucherEntity voucher = repo.findByIdForUpdate(payment.voucherId());
        ErrorCode error = validateIdentity(voucher, userId, payment.gpuType());
        if (error != null) return rejected(error);
        if (voucher.getLockedOrderId() != null) {
            error = bindingError(voucher, orderId, payment.gpuType());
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
        ErrorCode error = validateIdentity(voucher, userId, payment.gpuType());
        if (error != null) return rejected(error);
        if (voucher.getLockedOrderId() == null) return rejected(ErrorCode.TRIAL_VOUCHER_NOT_LOCKED);
        error = bindingError(voucher, orderId, payment.gpuType());
        if (error != null) return rejected(error);
        if (voucher.getStatus() == Status.USED) return accepted();
        if (voucher.getStatus() != Status.LOCKED) return rejected(ErrorCode.TRIAL_VOUCHER_NOT_LOCKED);
        // Expiry and actual use duration do not release any part of an already locked voucher.
        if (repo.markUsed(voucher.getId(), orderId) != 1) {
            throw new IllegalStateException("Locked trial voucher changed during settlement");
        }
        return accepted();
    }

    private static ErrorCode validateIdentity(TrialVoucherEntity voucher, String userId, String gpuType) {
        if (voucher == null) return ErrorCode.TRIAL_VOUCHER_NOT_FOUND;
        if (!Objects.equals(voucher.getUserId(), userId)) return ErrorCode.TRIAL_VOUCHER_USER_MISMATCH;
        Set<String> allowedGpuTypes = voucher.getGpuType();
        if (allowedGpuTypes != null && !allowedGpuTypes.isEmpty() && !allowedGpuTypes.contains(gpuType)) {
            return ErrorCode.TRIAL_VOUCHER_GPU_TYPE_MISMATCH;
        }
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

    private static ErrorCode bindingError(TrialVoucherEntity voucher, String orderId, String gpuType) {
        if (!Objects.equals(voucher.getLockedOrderId(), orderId)) {
            return voucher.getStatus() == Status.USED
                    ? ErrorCode.TRIAL_VOUCHER_ALREADY_USED : ErrorCode.TRIAL_VOUCHER_ALREADY_LOCKED;
        }
        if (!Objects.equals(voucher.getLockedGpuType(), gpuType)) {
            return ErrorCode.TRIAL_VOUCHER_BINDING_CONFLICT;
        }
        return null;
    }

    private static boolean validRequest(String userId, String orderId, TrialVoucherPayment payment) {
        return hasText(userId) && hasText(orderId) && payment != null
                && hasText(payment.voucherId()) && hasText(payment.gpuType());
    }

    private static boolean hasText(String value) { return value != null && !value.isBlank(); }

    private static OperationResult accepted() { return new OperationResult(true, null); }

    private static OperationResult rejected(ErrorCode error) { return new OperationResult(false, error.name()); }
}
