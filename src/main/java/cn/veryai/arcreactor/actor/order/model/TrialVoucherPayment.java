package cn.veryai.arcreactor.actor.order.model;

import java.io.Serializable;

/** Immutable voucher binding saved with the order before reserving the voucher. */
public record TrialVoucherPayment(String voucherId, String gpuType, int hours) implements Serializable {
  public TrialVoucherPayment {
    if (voucherId == null || voucherId.isBlank() || gpuType == null || gpuType.isBlank() || hours <= 0) {
      throw new IllegalArgumentException("Voucher, GPU type and positive trial hours are required");
    }
  }
}
