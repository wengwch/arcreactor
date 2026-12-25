"""Read MongoDB rental history and validate instance, lease and order batches."""

from collections import Counter, defaultdict
from dataclasses import dataclass, field
from datetime import datetime, timedelta
from decimal import Decimal, InvalidOperation
from itertools import chain

from bson.decimal128 import Decimal128

SUB = "SERVER_SUBSCRIPTION"
REFUND = "SERVER_UNSUBSCRIPTION"
PLANS = {"HOURLY": "HOUR", "DAILY": "DAY", "WEEKLY": "WEEK", "MONTHLY": "MONTH"}
ZERO = Decimal("0.00")
CENT = Decimal("0.01")
MAX_AMOUNT = Decimal("99999999999999999.99")
SERVER_FIELDS = """
    _id userId remarks regionId regionName imageId imageDesc flavorId type cpuSpec gpuType gpuSpec
    hypervisorTypeName flavorName ramTypeName diskTypeName
    vcpus ram localDisk gpus vram hypervisorId osServerId osProjectId osImageId osFlavorId
    osPortId osSubPortId osTrunkId parentPortMacAddr fixedIpv4 subPortFixedIpv4
    osSubPortFloatingIpv4Id subPortFloatingIpv4 createTime unavailableTime payPeriod adminDelete subscriptionEndTime
""".split()
ORDER_FIELDS = """
    _id userId serverId orderType status amount paymentMethod experienceCouponId
    renewOrderId startTime endTime createTime
""".split()
TX_FIELDS = "_id orderId userId orderType status fromWalletType amount".split()


def related(collection, key, ids, fields, **filters):
    # Bound the size of each $in query, even for long-running hourly rentals.
    for start in range(0, len(ids), 500):
        yield from collection.find({key: {"$in": ids[start:start + 500]}, **filters}, fields)


def read_source(db):
    servers = list(db.server.find({"status": "DELETED", "vmStatus": "DELETED"}, SERVER_FIELDS))
    servers.sort(key=lambda s: str(s["_id"]))
    by_server = defaultdict(list)
    paid_ids = []
    counts = Counter(deleted=len(servers), blocked_leases=0, late_admin_refunds=0)
    for o in related(db.order, "serverId", [s["_id"] for s in servers], ORDER_FIELDS,
                     orderType={"$in": [SUB, REFUND]}):
        if o.get("status") != "PAID":
            counts["excluded_unpaid_orders"] += 1
            continue
        by_server[o["serverId"]].append(o)
        paid_ids.append(o["_id"])
    # Some old refund transactions have no orderType. Match by ID first.
    transactions = defaultdict(list)
    for t in related(db.transaction, "orderId", paid_ids, TX_FIELDS):
        transactions[t["orderId"]].append(t)
    # The migration re-reads the source before committing. Cursor order is not stable.
    for items in chain(by_server.values(), transactions.values()):
        items.sort(key=lambda row: str(row["_id"]))
    return servers, by_server, transactions, counts


def amount(value):
    try:
        d = value.to_decimal() if isinstance(value, Decimal128) else Decimal(str(value))
        if d.is_finite() and ZERO <= d <= MAX_AMOUNT and d == d.quantize(CENT):
            return d.quantize(CENT)
    except InvalidOperation:
        pass
    return None


def valid_id(value):
    return isinstance(value, str) and value.strip() == value and 0 < len(value) <= 255


def valid_time(value):
    return isinstance(value, datetime) and value.tzinfo is not None and value.year >= 1000


@dataclass
class Order:
    source: dict
    issues: set[str] = field(default_factory=set)
    blocked: bool = False
    late_admin_refund: bool = False

    def __post_init__(self):
        o = self.source
        self.id = o["_id"]
        self.start = o.get("startTime")
        self.end = o.get("endTime")
        self.price = amount(o.get("amount"))
        self.renew = o.get("renewOrderId") or ""
        self.coupon = o.get("experienceCouponId") or ""

    def block(self, reason):
        self.issues.add(reason)
        self.blocked = True

    def check(self, server, flows):
        o = self.source
        if not valid_id(self.id) or o.get("userId") != server.get("userId"):
            self.block("订单 ID 无效或用户与实例不符")
        if self.price is None:
            self.block("金额缺失、越界或超过两位小数")
        if not all(valid_time(x) for x in (self.start, self.end, o.get("createTime"))):
            self.block("订单时间无效")
        elif self.end <= self.start:
            # The legacy admin path records a zero refund even after expiry.
            # Require a unique match on both the wallet key and the paid period below.
            self.late_admin_refund = (
                o["orderType"] == REFUND and server.get("adminDelete") is True
                and self.price == ZERO and valid_id(self.renew)
                and self.start == server.get("unavailableTime")
                and self.end == server.get("subscriptionEndTime")
            )
            if not self.late_admin_refund:
                self.block("订单时间无效")
        if self.renew and not valid_id(self.renew):
            self.block("续费编号无效")
        if self.coupon and (not valid_id(self.coupon) or "," in self.coupon):
            self.block("券 ID 无法写入 coupon_ids")
        if o["orderType"] == SUB and (self.coupon or o.get("paymentMethod") == "COUPON"):
            if not self.coupon or self.price != ZERO:
                self.block("体验券金额或券 ID 异常")
        total = ZERO
        for t in flows:
            value = amount(t.get("amount"))
            if (t.get("userId") != o.get("userId") or t.get("orderType") not in (None, o["orderType"])
                    or t.get("status") != "SUCCESS" or t.get("fromWalletType") not in ("CASH", "POINTS")
                    or value is None):
                self.issues.add("流水用户、类型、状态或金额异常")
                continue
            total += value
        if self.price is not None and total != self.price:
            self.issues.add("流水合计与订单金额不符" if flows else "缺少交易流水")


def mark_overlaps(subscriptions):
    # The interval with the furthest end also covers nested/identical periods.
    longest = None
    for sub in subscriptions:
        if longest and sub.start < longest.end:
            longest.issues.add("租期重叠")
            sub.issues.add("租期重叠")
        if longest is None or sub.end > longest.end:
            longest = sub


def match_refunds(subscriptions, refunds):
    matched = {}
    max_end = max(sub.end for sub in subscriptions)
    for refund in refunds:
        if refund.late_admin_refund:
            candidates = [sub for sub in subscriptions if sub.renew == refund.renew
                          and sub.end == refund.end and sub.end == max_end and not sub.coupon]
        else:
            candidates = [
                sub for sub in subscriptions if sub.start <= refund.start < sub.end
                and (sub.renew == refund.renew if refund.renew else sub.end == refund.end)
            ]
        if len(candidates) != 1:
            refund.block("退订无法唯一匹配订阅")
            continue
        sub = candidates[0]
        if sub.id in matched:
            refund.block("同一订阅有多笔退订")
            matched[sub.id].block("同一订阅有多笔退订")
        if refund.price > sub.price:
            refund.block("退款超过原订阅金额")
        if refund.end != sub.end:
            refund.issues.add("退订与订阅的约定结束时间不符")
        matched[sub.id] = refund
    return matched


def instance_row(s):
    ram = s.get("ram")
    if ram is not None and (not isinstance(ram, int) or ram < 0 or ram % 1024):
        raise ValueError("ram 无法按 1024 整除为 GB")
    gpu_name = s.get("gpuSpec")
    row = dict(
        instance_id=s["_id"], user_id=s["userId"], name=gpu_name, remark=s.get("remarks"),
        region_id=s.get("regionId"), region_name=s.get("regionName"), os_project_id=s.get("osProjectId"),
        image_id=s.get("imageId"), image_name=s.get("imageDesc"), os_image_id=s.get("osImageId"),
        flavor_id=s.get("flavorId"), flavor_name=s.get("flavorName"), os_flavor_id=s.get("osFlavorId"),
        cpu_name=s.get("cpuSpec"), gpu_name=gpu_name,
        hypervisor_type_name=s.get("hypervisorTypeName"),
        hypervisor_id=s.get("hypervisorId"), ram_type_name=s.get("ramTypeName"), disk_type_name=s.get("diskTypeName"),
        vcpus=s.get("vcpus"), memory_gb=ram // 1024 if ram is not None else None,
        disk_gb=s.get("localDisk"), gpu_count=s.get("gpus"), vram=s.get("vram") or 0,
        os_nova_server_id=s.get("osServerId"), os_parent_port_id=s.get("osPortId"),
        parent_mac_address=s.get("parentPortMacAddr"), parent_fixed_ip=s.get("fixedIpv4"),
        os_sub_port_id=s.get("osSubPortId"), sub_fixed_ip=s.get("subPortFixedIpv4"),
        os_sub_floating_ip_id=s.get("osSubPortFloatingIpv4Id"),
        sub_floating_ip_address=s.get("subPortFloatingIpv4"), os_trunk_id=s.get("osTrunkId"),
        phase="DELETED", projection_version=0, created_at=s["createTime"],
        deleted_at=s["unavailableTime"], updated_at=s["unavailableTime"],
    )
    # V11 limits for the non-defaulted instance fields.
    limits = {"image_name": 511, "parent_mac_address": 17, "parent_fixed_ip": 45,
              "sub_fixed_ip": 45, "sub_floating_ip_address": 45}
    for key, value in row.items():
        if value is None or key in ("created_at", "updated_at", "deleted_at"):
            continue
        if key in ("vcpus", "memory_gb", "disk_gb", "gpu_count", "vram", "projection_version"):
            bits = 64 if key in ("memory_gb", "disk_gb", "projection_version") else 32
            if type(value) is bool or not isinstance(value, int) or not 0 <= value < 2 ** (bits - 1):
                raise ValueError(f"{key} 数值无效")
        elif not isinstance(value, str) or (len(value.encode()) > 65535 if key == "remark"
                                            else len(value) > limits.get(key, 255)):
            raise ValueError(f"{key} 文本无效或过长")
    return row


def convert(s, orders, transactions):
    subs = [o for o in orders if o.source["orderType"] == SUB]
    refunds = [o for o in orders if o.source["orderType"] == REFUND]
    stop = s.get("unavailableTime")
    for o in orders:
        o.check(s, transactions.get(o.id, ()))
    if not valid_id(s["_id"]) or not valid_id(s.get("userId")):
        subs[0].block("实例或用户 ID 无效")
    if not valid_time(stop) or not valid_time(s.get("createTime")) or stop < s["createTime"]:
        subs[0].block("实例创建或不可用时间异常")
    if s.get("payPeriod") not in PLANS:
        subs[0].block("未知计费周期")
    if any(o.blocked for o in orders):
        return None

    subs.sort(key=lambda o: (o.start, o.end, o.id))
    mark_overlaps(subs)
    matched = match_refunds(subs, refunds)
    for sub in subs:
        refund = matched.get(sub.id)
        if (sub.start < s["createTime"] or sub.start > stop
                or (sub.start == stop and not (refund and refund.start == stop))):
            sub.block("起租时间不在实例生命周期内")
        if refund and refund.start != stop:
            refund.issues.add("退订时间与实例不可用时间不符")
        # The legacy service may skip a refund with less than five minutes remaining.
        if not refund and sub.end - stop >= timedelta(minutes=5) and not sub.coupon:
            sub.issues.add("提前至少五分钟停用但无退订记录")
    if any(o.blocked for o in orders):
        return None

    rows = []
    for sub in subs:
        refund = matched.get(sub.id)
        actual_end = min(refund.start if refund else stop, sub.end)
        created = sub.source["createTime"]
        updated = max(created, actual_end)
        if refund:
            updated = max(updated, refund.source["createTime"])
        rows.append(dict(
            order_id=sub.id, user_id=s["userId"], lease_id=s["_id"], coupon_ids=sub.coupon,
            amount=sub.price, period_starts_at=sub.start, period_ends_at=sub.end,
            period_actual_ends_at=actual_end, phase="SETTLED",
            deduct_amount=sub.price - (refund.price if refund else ZERO), projection_version=0,
            created_at=created, updated_at=updated,
        ))

    total = sum(row["deduct_amount"] for row in rows)
    if total > MAX_AMOUNT:
        subs[0].block("租约总额超过 DECIMAL(19,2)")
        return None
    try:
        instance = instance_row(s)
    except ValueError as exc:
        subs[0].block(str(exc))
        return None
    lease = dict(
        lease_id=s["_id"], user_id=s["userId"], phase="TERMINATED",
        period_seq=len(rows), total_amount=total, last_period_ends_at=max(sub.end for sub in subs),
        renewal_plan_unit=PLANS[s["payPeriod"]], renewal_plan_quantity=1, plan_revision=1,
        auto_renew=False, terminated_at=max(row["period_actual_ends_at"] for row in rows),
        projection_version=0, created_at=s["createTime"], updated_at=stop,
    )
    return {"instance_view": [instance], "lease_view": [lease], "order_view": rows}


def prepare_history(source):
    """Keep only complete leases and count those held for review separately from blocked leases."""
    servers, by_server, transactions, counts = source
    counts = counts.copy()
    eligible, flagged_orders = [], []
    keys = defaultdict(list)
    for s in servers:
        orders = [Order(o) for o in by_server.get(s["_id"], ())]
        subscriptions = [o for o in orders if o.source["orderType"] == SUB
                         and o.source.get("userId") == s.get("userId")]
        if not subscriptions:
            counts["excluded_without_paid_subscription"] += 1
            for o in orders:
                o.block("无同用户的已支付订阅")
                flagged_orders.append(o)
            continue
        counts["subscriptions"] += len(subscriptions)
        counts["refunds"] += sum(o.source["orderType"] == REFUND for o in orders)
        eligible.append((s, orders))
        for sub in subscriptions:
            if valid_id(sub.renew):
                keys[sub.renew].append(sub)
    for group in keys.values():
        if len(group) > 1:
            for sub in group:
                sub.issues.add("续费编号重复")

    normal = []
    review_leases = 0
    for s, orders in eligible:
        batch = convert(s, orders, transactions)
        flagged = [o for o in orders if o.issues]
        flagged_orders.extend(flagged)
        if batch is None:
            counts["blocked_leases"] += 1
            continue
        counts["late_admin_refunds"] += sum(o.late_admin_refund for o in orders)
        if flagged:
            review_leases += 1
        else:
            normal.append(batch)

    counts["eligible_leases"] = len(eligible)
    stats = dict(source=dict(counts), review_leases=review_leases,
                 anomalous_source_orders=len(flagged_orders))
    return normal, flagged_orders, stats
