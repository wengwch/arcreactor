package cn.veryai.arcreactor.actor.order.model;

import java.util.EnumMap;
import java.util.List;

public enum CouponType {
    TRIAL(1, true, 0);

    private final int maxPerOrder;
    private final boolean exclusive;
    private final int priority;

    CouponType(int maxPerOrder, boolean exclusive, int priority) {
        this.maxPerOrder = maxPerOrder;
        this.exclusive = exclusive;
        this.priority = priority;
    }

    public int priority() {
        return priority;
    }

    public boolean grantsPlan() {
        return this == TRIAL;
    }

    public static boolean canCombine(List<CouponType> types) {
        var counts = new EnumMap<CouponType, Integer>(CouponType.class);
        int planCount = 0;
        for (var type : types) {
            if (type == null || type.exclusive && types.size() > 1
                    || counts.merge(type, 1, Integer::sum) > type.maxPerOrder) return false;
            if (type.grantsPlan() && ++planCount > 1) return false;
        }
        return true;
    }
}
