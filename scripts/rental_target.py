"""Read the existing catalog, then compare and insert the selected migration tables."""

import json
from datetime import UTC, datetime

# Dependency order is also the insert order. Never select credentials from openstack_cluster.
CATALOG_FIELDS = {
    "region": "id, name, cluster_id, description, order_idx, enabled",
    "cpu_type": "id, name",
    "ram_type": "id, name",
    "disk_type": "id, name",
    "gpu_driver": "id, name, version",
    "gpu_type": "id, vendor_code, product_code, vram",
    "hypervisor_type": "id, name, region_id, cpu_type_id, ram_type_id, disk_type_id, gpu_type_id",
    "flavor": "id, region_id, os_flavor_id, hypervisor_type_id",
    "image_category": "id, name",
    "image": "id, region_id, os_image_id, created_at",
}
HISTORY_KEYS = {"instance_view": "instance_id", "lease_view": "lease_id", "order_view": "order_id", "coupon": "id"}
KEYS = {**dict.fromkeys(CATALOG_FIELDS, "id"), **HISTORY_KEYS}
STAGE_TABLES = {"base": tuple(CATALOG_FIELDS), "history": tuple(HISTORY_KEYS), "all": tuple(KEYS)}
SNAPSHOT_NAMES = ("region_name", "hypervisor_type_name", "flavor_name", "ram_type_name", "disk_type_name")
PAGE = 500


class MigrationError(Exception):
    """Safe to display without including raw database errors or connection details."""


def placeholders(values):
    return "(" + ", ".join(["%s"] * len(values)) + ")"


def start(cur, apply, stage):
    cur.execute("SET SESSION time_zone = '+00:00'")
    cur.execute("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ")
    if apply:
        cur.execute("SET SESSION sql_mode = CONCAT_WS(',', NULLIF(@@SESSION.sql_mode,''), 'STRICT_ALL_TABLES')")
        cur.execute("START TRANSACTION READ WRITE")
    else:
        cur.execute("START TRANSACTION READ ONLY")
    # History reads the catalog but only writes the four business tables.
    required = CATALOG_FIELDS if stage == "base" else KEYS
    cur.execute("SELECT TABLE_NAME AS t, ENGINE AS engine FROM information_schema.tables "
                f"WHERE table_schema = DATABASE() AND table_name IN {placeholders(required)}", tuple(required))
    tables = {row["t"] for row in cur.fetchall() if row["engine"] == "InnoDB"}
    if tables != set(required):
        missing = ", ".join(sorted(set(required) - tables))
        raise MigrationError(f"目标库缺少迁移表或表引擎不是 InnoDB，请核对 {missing}")
    missing_names = []
    if stage != "base":
        cur.execute("SELECT COLUMN_NAME AS col FROM information_schema.columns "
                    "WHERE table_schema = DATABASE() AND table_name = 'instance_view'")
        columns = {r["col"] for r in cur.fetchall()}
        missing_names = [name for name in SNAPSHOT_NAMES if name not in columns]
        if apply and missing_names:
            raise MigrationError("instance_view 缺少名称快照列，请先应用 Flyway V11 再执行 --apply")
    return missing_names


def requires_v12(cur, missing):
    if not any(r["cluster_id"] is None for r in missing.get("region", ())):
        return False
    cur.execute("SELECT IS_NULLABLE AS nullable FROM information_schema.columns "
                "WHERE table_schema = DATABASE() AND table_name = 'region' AND column_name = 'cluster_id'")
    column = cur.fetchone()
    return not column or column["nullable"] != "YES"


def read_lock(apply, *, shared=False):
    if not apply:
        return ""
    return " FOR SHARE" if shared else " FOR UPDATE"


def catalog(cur, apply, stage):
    cur.execute("SELECT id FROM openstack_cluster" + read_lock(apply, shared=True))
    clusters = {row["id"] for row in cur.fetchall()}
    existing = {}
    # History only needs stable mappings. Reserve gaps for inserts in the other stages.
    lock = read_lock(apply, shared=stage == "history")
    for table, fields in CATALOG_FIELDS.items():
        cur.execute(f"SELECT {fields} FROM {table}" + lock)
        existing[table] = list(cur.fetchall())
    return clusters, existing


def db_value(value):
    if isinstance(value, datetime):
        return value.astimezone(UTC).replace(tzinfo=None)
    return value


def equal(column, wanted, actual):
    if column in ("conditions", "benefit"):
        return json.loads(wanted) == json.loads(actual)
    if column in ("hypervisor_type_ids", "user_whitelist"):
        # The application's StringSetCsvTypeHandler reads NULL and '' as the same empty set.
        return set(wanted.split(",")) == set((actual or "").split(","))
    return db_value(wanted) == actual


def pages(values):
    for offset in range(0, len(values), PAGE):
        yield values[offset:offset + PAGE]


def select_related(cur, table, columns, column, ids, lock):
    # Table and column names come exclusively from the fixed row builders.
    for page in pages(ids):
        sql = f"SELECT {columns} FROM {table} WHERE {column} IN {placeholders(page)}"
        cur.execute(sql + lock, tuple(page))
        yield from cur.fetchall()


def compare(cur, rows, *, apply=False, shared=False, missing_names=(), category_backfills=None,
            driver_changes=None):
    """Compare every imported field, including ownership, phases, money and coupon bindings."""
    lock = read_lock(apply, shared=shared)
    missing = {table: [] for table in rows}
    conflicts = []
    for table, items in rows.items():
        key = KEYS[table]
        if not items:
            continue
        wanted = {r[key]: r for r in items}
        if len({v.casefold() for v in wanted}) != len(items):
            raise MigrationError(f"{table} 源主键重复或仅大小写不同")
        found = set()
        # On a pre-V11 dry-run compare only columns that actually exist.
        fields = [k for k in items[0] if table != "instance_view" or k not in missing_names]
        columns = ", ".join(fields)
        for actual in select_related(cur, table, columns, key, list(wanted), lock):
            pk = actual[key]
            if pk not in wanted:
                conflicts.append((table, pk, "主键排序规则冲突"))
                continue
            found.add(pk)
            different = [k for k in fields if not equal(k, wanted[pk][k], actual[k])]
            if (table == "gpu_driver" and driver_changes and pk in driver_changes
                    and different == ["version"] and actual["version"] == driver_changes[pk]["old_version"]):
                continue
            # Only the initial history comparison may plan this change. Verification is strict.
            if (category_backfills is not None and table == "instance_view"
                    and different == ["image_category_id"] and actual["image_category_id"] is None
                    and actual["phase"] == "DELETED" and actual["projection_version"] == 0
                    and wanted[pk]["image_category_id"]):
                category_backfills.append(wanted[pk])
                continue
            if different:
                conflicts.append((table, pk, "目标字段不同 " + ", ".join(different)))
        missing[table] = [r for pk, r in wanted.items() if pk not in found]

    if "lease_view" not in rows:
        return missing, conflicts

    # An unexpected existing order would invalidate the paid period count and lease total.
    lease_ids = [row["lease_id"] for row in rows["lease_view"]]
    order_coupons = {row["order_id"]: row["coupon_ids"] for row in rows["order_view"]}
    for order in select_related(cur, "order_view", "order_id", "lease_id", lease_ids, lock):
        if order["order_id"] not in order_coupons:
            conflicts.append(("order_view", order["order_id"], "租约下已有计划外订单"))
    for coupon in select_related(cur, "coupon", "id, locked_order_id", "locked_order_id", list(order_coupons), lock):
        if order_coupons.get(coupon["locked_order_id"]) != coupon["id"]:
            conflicts.append(("coupon", coupon["id"], "订单已绑定其他券"))
    return missing, conflicts


def apply_and_verify(cur, rows, missing, stage, category_backfills, driver_changes):
    tables = STAGE_TABLES[stage]
    if rows.keys() != set(tables) or missing.keys() != set(tables):
        raise MigrationError("待写入表与所选迁移阶段不一致")
    if category_backfills and "instance_view" not in tables:
        raise MigrationError("基础阶段不能回填历史实例")
    if driver_changes and "gpu_driver" not in tables:
        raise MigrationError("历史阶段不能更正驱动版本")
    for pk, change in driver_changes.items():
        affected = cur.execute("UPDATE gpu_driver SET version = %s "
                               "WHERE id = %s AND name = %s AND vendor_name = %s AND version = %s",
                               (change["version"], pk, change["name"], change["vendor_name"], change["old_version"]))
        if affected != 1:
            raise MigrationError(f"驱动 {change['code']} 版本更正失败")
    for table in tables:
        if not missing[table]:
            continue
        columns = list(missing[table][0])
        sql = f"INSERT INTO {table} ({', '.join(columns)}) VALUES {placeholders(columns)}"
        for page in pages(missing[table]):
            params = [tuple(db_value(r[k]) for k in columns) for r in page]
            if cur.executemany(sql, params) != len(page):
                raise MigrationError(f"{table} 实际写入数量异常")

    if category_backfills:
        # Rows were locked and compared above. Never change a populated snapshot or a live projection.
        sql = ("UPDATE instance_view SET image_category_id = %(image_category_id)s "
               "WHERE instance_id = %(instance_id)s AND image_category_id IS NULL "
               "AND phase = 'DELETED' AND projection_version = 0 AND user_id = %(user_id)s "
               "AND region_id = %(region_id)s AND image_id = %(image_id)s AND os_image_id = %(os_image_id)s")
        for page in pages(category_backfills):
            if cur.executemany(sql, page) != len(page):
                raise MigrationError("历史实例镜像分类回填数量异常")

    absent, conflicts = compare(cur, rows, apply=True)
    if conflicts or any(absent.values()):
        raise MigrationError("写入后主键或字段核对失败")
    if "lease_view" not in rows:
        return
    expected = {r["lease_id"]: (r["period_seq"], r["total_amount"]) for r in rows["lease_view"]}
    for page in pages(list(expected)):
        cur.execute("SELECT lease_id, COUNT(*) AS n, SUM(deduct_amount) AS amount FROM order_view "
                    f"WHERE lease_id IN {placeholders(page)} GROUP BY lease_id", tuple(page))
        actual = {r["lease_id"]: (r["n"], r["amount"]) for r in cur.fetchall()}
        if actual != {key: expected[key] for key in page}:
            raise MigrationError("写入后订单笔数或净额与租约汇总不一致")
