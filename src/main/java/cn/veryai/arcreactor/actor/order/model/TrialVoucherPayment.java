package cn.veryai.arcreactor.actor.order.model;

import java.io.Serializable;

/** Immutable voucher binding saved with the order, including the GPU-hour allowance captured at creation. */
public record TrialVoucherPayment(String voucherId, String gpuType, int hours) implements Serializable {
  public TrialVoucherPayment {
    if (voucherId == null || voucherId.isBlank() || gpuType == null || gpuType.isBlank()) {
      throw new IllegalArgumentException("Voucher and GPU type are required");
    }
  }

  public static boolean sameBinding(TrialVoucherPayment expected, TrialVoucherPayment actual) {
    if (expected == null || actual == null) return expected == actual;
    return expected.voucherId().equals(actual.voucherId()) && expected.gpuType().equals(actual.gpuType());
  }
}
