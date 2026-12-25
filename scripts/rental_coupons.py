"""Convert a legacy experience coupon independently of the rental history filter."""

import json
from datetime import UTC, datetime
from decimal import Decimal, InvalidOperation


COUPON_FIELDS = "_id userId name description totalHours gpuTypes status createTime expireTime".split()
USED_WITHOUT_EXPIRY = datetime(9999, 12, 31, 23, 59, 59, tzinfo=UTC)


def _valid_id(value):
    return isinstance(value, str) and value.strip() == value and 0 < len(value) <= 255


def _utc(value):
    if not isinstance(value, datetime) or value.utcoffset() is None or value.year < 1000:
        raise ValueError("体验券或关联订单的时间无效")
    return value.astimezone(UTC)


def _gpu_ids(codes, catalog):
    # Only an originally unrestricted coupon may get an empty target list.
    if codes is None:
        return []
    if not isinstance(codes, (list, tuple, set)) or not all(_valid_id(code) for code in codes):
        raise ValueError("体验券 GPU 限制格式无效")
    result = set()
    for code in sorted(set(codes)):
        gpu_id = catalog.gpu(code)
        if not _valid_id(gpu_id) or "," in gpu_id or gpu_id in result:
            raise ValueError("体验券 GPU 类型映射无效或重复")
        result.add(gpu_id)
    return sorted(result)


def _used_order(coupon, orders):
    if len(orders) != 1:
        raise ValueError("已使用体验券无法唯一匹配已支付订阅")
    order = orders[0]
    if (not _valid_id(order.get("_id")) or order.get("userId") != coupon["userId"]
            or order.get("experienceCouponId") != coupon["_id"]
            or order.get("orderType") != "SERVER_SUBSCRIPTION"
            or order.get("status") != "PAID" or order.get("paymentMethod") != "COUPON"):
        raise ValueError("体验券关联订单的归属、类型或状态不符")
    try:
        # str() also preserves the zero of BSON Decimal128 without converting to float.
        zero = Decimal(str(order.get("amount"))).is_zero()
    except InvalidOperation:
        zero = False
    if not zero:
        raise ValueError("体验券关联订单金额无效或非零")
    return order["_id"], _utc(order.get("createTime"))


def build_coupon(coupon: dict, orders: list[dict], catalog, now: datetime) -> dict:
    """Build a coupon row from all matching paid subscriptions, including non-deleted servers."""
    if (not _valid_id(coupon.get("_id")) or "," in coupon["_id"]
            or not _valid_id(coupon.get("userId"))):
        raise ValueError("体验券或用户 ID 无效")
    name, description = coupon.get("name"), coupon.get("description")
    if not isinstance(name, str) or not name.strip() or len(name) > 255:
        raise ValueError("体验券名称缺失或过长")
    if description is not None and (not isinstance(description, str) or len(description.encode()) > 65535):
        raise ValueError("体验券描述无效或过长")
    hours = coupon.get("totalHours")
    if not isinstance(hours, int) or isinstance(hours, bool) or not 0 < hours <= 2147483647:
        raise ValueError("体验券卡时必须为正整数且在 INT 范围内")

    status = coupon.get("status")
    if status not in ("USED", "AVAILABLE", "EXPIRED"):
        raise ValueError("未知体验券状态")
    now = _utc(now)
    start = _utc(coupon.get("createTime"))
    if coupon.get("expireTime") is None:
        if status != "USED":
            raise ValueError("未使用体验券缺失到期时间")
        expiry = USED_WITHOUT_EXPIRY
    else:
        expiry = _utc(coupon["expireTime"])
    if start > now or expiry <= start or (status == "EXPIRED" and expiry > now):
        raise ValueError("体验券有效期与创建时间或状态不符")

    order_id = used_at = None
    if status == "USED":
        # Legacy redemption and order creation occur together. No separate lock time was stored.
        order_id, used_at = _used_order(coupon, orders)
        if not start <= used_at < expiry or used_at > now:
            raise ValueError("体验券核销时间不在有效期内或晚于当前时间")
    elif orders:
        raise ValueError("未使用体验券已关联已支付订阅")

    conditions = {"gpuTypeIds": _gpu_ids(coupon.get("gpuTypes"), catalog), "scenes": ["INITIAL"]}
    return dict(
        id=coupon["_id"], user_id=coupon["userId"], type="TRIAL", name=name, description=description,
        rule_version=1, benefit=json.dumps({"gpuHours": hours}), conditions=json.dumps(conditions),
        # CouponMapper derives EXPIRED from AVAILABLE and expires_at at read time.
        status="USED" if status == "USED" else "AVAILABLE", valid_from=start, expires_at=expiry,
        locked_order_id=order_id, locked_at=used_at, used_at=used_at,
        created_at=start, updated_at=used_at or start,
    )
