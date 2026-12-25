# /// script
# requires-python = ">=3.11"
# dependencies = ["pymongo>=4.14,<5", "PyMySQL[rsa]>=1.1.2,<2"]
# ///
"""分阶段迁移基础数据和历史业务数据。默认只读，显式指定 --apply 才会写入。"""

import argparse
import csv
import getpass
import json
import os
import tomllib
from collections import Counter, defaultdict
from contextlib import closing
from datetime import UTC, datetime
from pathlib import Path

import pymysql
from pymongo import MongoClient, ReadPreference
from pymongo.errors import PyMongoError
from pymysql.err import MySQLError

from rental_catalog import CatalogPlan
from rental_coupons import COUPON_FIELDS, build_coupon
from rental_hardware import GPU_TYPES, read_catalog_source
from rental_history import ORDER_FIELDS, SUB, prepare_history, read_source, valid_id, valid_time
from rental_target import (
    HISTORY_KEYS, SNAPSHOT_NAMES, STAGE_TABLES, MigrationError,
    apply_and_verify, catalog, compare, requires_v12, start,
)

DEFAULT_CONFIG = Path(__file__).with_name("migration.local.toml")


def settings(path):
    config = {}
    if path or DEFAULT_CONFIG.exists():
        with (path or DEFAULT_CONFIG).open("rb") as f:
            config = tomllib.load(f)
    for section in ("mysql", "mongo", "initialization", "cluster_map", "driver_versions", "region_map", "host_map"):
        values = config.get(section, {})
        if not isinstance(values, dict):
            raise MigrationError(f"[{section}] 必须是 TOML 表")
        if section in ("mysql", "mongo"):
            continue
        for key, value in values.items():
            is_cluster = section == "cluster_map" or (section == "initialization" and key == "default_cluster_id")
            if is_cluster and isinstance(value, str) and not value.strip():
                continue
            if not valid_id(value):
                raise MigrationError(f"[{section}] 中的 {key} 配置无效")
    if config.get("initialization", {}).keys() - {"default_cluster_id", "ram_type_name", "disk_type_name"}:
        raise MigrationError("[initialization] 包含未知配置项")
    mysql = config.get("mysql", {})
    for name in ("host", "port", "user", "password", "database", "ssl_ca"):
        if "MYSQL_" + name.upper() in os.environ:
            mysql[name] = os.environ["MYSQL_" + name.upper()]
    if any(not isinstance(mysql.get(k), str) or not mysql[k].strip() for k in ("host", "user", "database")):
        raise MigrationError("请在本地配置或环境变量设置 MySQL 的 host、user、database")
    port = str(mysql.get("port", 3306))
    if not port.isdecimal() or not 1 <= int(port) <= 65535:
        raise MigrationError("MySQL 端口无效")
    args = dict(host=mysql["host"], port=int(port), user=mysql["user"], database=mysql["database"],
                charset="utf8mb4", autocommit=False, cursorclass=pymysql.cursors.DictCursor,
                connect_timeout=10, read_timeout=90, write_timeout=90)
    if mysql.get("ssl_ca"):
        args.update(ssl_ca=mysql["ssl_ca"], ssl_verify_cert=True, ssl_verify_identity=True)
    args["password"] = mysql["password"] if "password" in mysql else getpass.getpass("MySQL password: ")
    mongo = config.get("mongo", {})
    uri = os.getenv("MONGODB_URI") or mongo.get("uri") or getpass.getpass("MongoDB URI: ")
    if not isinstance(uri, str) or not uri.startswith(("mongodb://", "mongodb+srv://")):
        raise MigrationError("请设置正确的 MongoDB URI")
    return config, args, uri, os.getenv("MONGODB_DATABASE") or mongo.get("database")


def read_coupons(db):
    # Read independently of the deleted server filter. A holder need never have rented a server.
    vouchers = {c["_id"]: c for c in db.experience_coupon.find({}, COUPON_FIELDS)}
    links = defaultdict(list)
    query = {"orderType": SUB, "status": "PAID", "experienceCouponId": {"$exists": True, "$nin": [None, ""]}}
    for order in db.order.find(query, ORDER_FIELDS):
        if not valid_id(order["experienceCouponId"]):
            raise MigrationError("已付订单存在无法识别的体验券 ID")
        links[order["experienceCouponId"]].append(order)
    for orders in links.values():
        orders.sort(key=lambda o: str(o["_id"]))
    return vouchers, links


def read_history_source(db):
    return read_source(db), read_coupons(db)


def gpu_summary(servers, vouchers, hardware):
    """Show all required mappings even if conversion stops at the first missing GPU."""
    needed = {s.get("gpuType") for s in servers if isinstance(s.get("gpuType"), str)}
    for c in vouchers:
        codes = c.get("gpuTypes")
        if isinstance(codes, list):
            needed.update(code for code in codes if isinstance(code, str))
    results = {}
    for code in sorted(needed):
        try:
            hardware.gpu(code)
            results[code] = "匹配"
        except ValueError as exc:
            results[code if code in GPU_TYPES else "未知型号"] = str(exc)
    return results


def plan_history(history, coupon_source, hardware):
    """Isolate whole leases and associated used coupons. Never promote a rejected row."""
    servers = {s["_id"]: s for s in history[0]}
    normal, flagged_orders, stats = prepare_history(history)
    issues = [("order", o.id, reason) for o in flagged_orders for reason in sorted(o.issues)]
    vouchers, links = coupon_source
    stats["gpu_types"] = gpu_summary(
        (servers[b["lease_view"][0]["lease_id"]] for b in normal), vouchers.values(), hardware)
    now = datetime.now(UTC)
    coupons = {}
    for key, c in vouchers.items():
        try:
            coupons[key] = build_coupon(c, links.get(key, []), hardware, now)
        except ValueError as exc:
            issues.append(("coupon", key, str(exc)))
    for key in links.keys() - vouchers.keys():
        issues.append(("coupon", key, "已付订阅引用的券不存在"))

    rows = {table: [] for table in HISTORY_KEYS}
    missing_flavors = []
    cpu_backfills = []
    cpu_names = Counter(preserved=0, backfilled=0, missing=0)
    linked_orders = set()
    mapped_hosts = Counter()
    for batch in normal:
        instance = batch["instance_view"][0]
        key = instance["instance_id"]
        try:
            links_for_instance, missing_flavor = hardware.instance_links(servers[key])
            # Source labels describe the rental at the time. Catalog labels only fill gaps.
            for name in SNAPSHOT_NAMES:
                if (instance[name] or "").strip():
                    links_for_instance.pop(name, None)
            instance.update(links_for_instance)
        except ValueError as exc:
            issues.append(("lease", key, str(exc)))
            continue
        invalid = False
        for o in batch["order_view"]:
            cid = o["coupon_ids"]
            if cid and (cid not in coupons or coupons[cid]["locked_order_id"] != o["order_id"]):
                issues.append(("order", o["order_id"], "无法确认体验券绑定，隔离整份租约"))
                invalid = True
        if invalid:
            continue
        original_cpu = servers[key].get("cpuSpec")
        if (original_cpu or "").strip():
            if instance["cpu_name"] != original_cpu:
                raise MigrationError("候选实例已有的 CPU 型号被改动，停止迁移")
            cpu_names["preserved"] += 1
        elif (instance["cpu_name"] or "").strip():
            cpu_names["backfilled"] += 1
            cpu_backfills.append((key, instance["region_id"], servers[key]["type"], instance["cpu_name"]))
        else:
            cpu_names["missing"] += 1
        if missing_flavor:
            missing_flavors.append((key, instance["region_id"], servers[key].get("type"),
                                    instance["flavor_id"], instance["os_flavor_id"]))
        mapped_hosts[instance["hypervisor_type_id"]] += 1
        linked_orders.update(o["order_id"] for o in batch["order_view"] if o["coupon_ids"])
        # Explicitly compare terminal defaults on rerun, including absence of live work.
        lease = batch["lease_view"][0]
        lease.update(current_order_id=None, current_plan_unit=None, current_plan_quantity=None,
                     current_starts_at=None, current_ends_at=None, pending_order_id=None,
                     pending_plan_unit=None, pending_plan_quantity=None, pending_plan_revision=None,
                     pending_starts_at=None, settlement_order_id=None, next_action_at=None, error=None)
        for order in batch["order_view"]:
            order["error"] = None
        for table, items in batch.items():
            rows[table].extend(items)

    coupon_statuses = Counter()
    for cid, row in coupons.items():
        if row["locked_order_id"] and row["locked_order_id"] not in linked_orders:
            issues.append(("coupon", cid, "已使用券的关联订单未纳入本次迁移"))
            continue
        rows["coupon"].append(row)
        status = row["status"]
        if status == "AVAILABLE" and row["expires_at"] <= now:
            status = "EXPIRED"
        coupon_statuses[status] += 1
    stats["missing_snapshot_names"] = {
        name: sum(not (row[name] or "").strip() for row in rows["instance_view"])
        for name in SNAPSHOT_NAMES
    }
    stats.update(mapped_host_types=len(mapped_hosts), cpu_names=cpu_names,
                 instances_with_missing_flavor=len(missing_flavors),
                 missing_flavor_ids=len({r[3] for r in missing_flavors if r[3]}),
                 isolated_leases=stats["source"]["eligible_leases"] - len(rows["lease_view"]),
                 source_coupons=len(vouchers), isolated_coupons=len(vouchers) - len(rows["coupon"]),
                 coupon_statuses=coupon_statuses)
    return rows, issues, stats, missing_flavors, cpu_backfills


def table_counts(rows, missing):
    return {table: {"candidate": len(items), "new": len(missing[table]),
                    "existing": len(items) - len(missing[table])} for table, items in rows.items()}


def csv_cell(value):
    if valid_time(value):
        return value.astimezone(UTC).strftime("%Y-%m-%d %H:%M:%S.%f")
    if isinstance(value, str) and (value.lstrip().startswith(("=", "+", "-", "@"))
                                   or value.startswith(("\t", "\n", "\r"))):
        return "'" + value
    return value


def report_files(directory, stats, issues, mappings, missing_flavors, cpu_backfills, category_backfills):
    if not directory:
        return
    directory.mkdir(mode=0o700, parents=True, exist_ok=False)
    (directory / "summary.json").write_text(json.dumps(stats, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    if stats["stage"] == "history":
        mappings = [(table, key, pk, "缺失" if action == "新增" else action, *links)
                    for table, key, pk, action, *links in mappings]
    for file, header, records in (
        ("issues.csv", ["对象", "ID", "原因"], issues),
        ("mappings.csv", ["目标表", "源 ID、代码或名称", "目标 ID", "处理方式", "集群 ID",
                          "区域 ID", "机型 ID", "GPU 类型 ID", "OpenStack 规格 ID",
                          "镜像分类 ID", "GPU 驱动 ID", "OpenStack 镜像 ID"], mappings),
        ("missing_flavors.csv", ["实例 ID", "目标区域", "源机型", "保留的规格 ID", "保留的 OpenStack 规格 ID"],
         missing_flavors),
        ("cpu_backfills.csv", ["实例 ID", "目标区域", "源机型", "补齐的 CPU 型号"], cpu_backfills),
        ("image_category_backfills.csv", ["实例 ID", "目标区域", "镜像 ID", "OpenStack 镜像 ID", "镜像分类 ID"],
         category_backfills),
    ):
        if records is None:
            continue
        with (directory / file).open("x", encoding="utf-8-sig", newline="") as f:
            out = csv.writer(f)
            out.writerow(header)
            out.writerows([csv_cell(cell) for cell in record] for record in records)


def migrate(db, conn, config, args):
    metadata = read_catalog_source(db)
    if not all(metadata.values()):
        empty = ", ".join(key for key, items in metadata.items() if not items)
        raise MigrationError(f"未读到完整的基础数据，请核对 MongoDB 源库中的 {empty}")
    stage = args.stage
    # In combined mode, fetch history before taking exclusive catalog locks.
    history_source = read_history_source(db) if stage == "all" else None
    try:
        with conn.cursor() as cur:
            missing_names = start(cur, args.apply, stage)
            try:
                hardware = CatalogPlan(metadata, catalog(cur, args.apply, stage), config)
            except ValueError as exc:
                raise MigrationError(f"初始化数据无效，{exc}") from exc

            # The history stage must resolve every current catalog entry to a committed row.
            # Never use provisional IDs from a dry-run to build historical snapshots.
            rows = hardware.rows.copy()
            driver_changes = hardware.driver_version_changes if stage != "history" else {}
            missing, conflicts = compare(cur, rows, apply=args.apply, shared=stage == "history",
                                         driver_changes=driver_changes)
            conflicts.extend(hardware.conflicts)
            stats = {"source": {}}
            issues = []
            missing_flavors = cpu_backfills = category_report = None
            category_backfills = []
            if stage == "history":
                stats["base_missing"] = {t: len(items) for t, items in missing.items() if items}
                conflicts.extend((table, row["id"], "基础数据缺失，请先执行 --stage base")
                                 for table, items in missing.items() for row in items)
                rows, missing = {}, {}
                if not conflicts:
                    history_source = read_history_source(db)
            if history_source is not None:
                history_rows, issues, history_stats, missing_flavors, cpu_backfills = plan_history(
                    *history_source, hardware)
                absent, differences = compare(cur, history_rows, apply=args.apply, missing_names=missing_names,
                                              category_backfills=category_backfills)
                rows.update(history_rows)
                missing.update(absent)
                conflicts.extend(differences)
                stats.update(history_stats)
                category_report = [(r["instance_id"], r["region_id"], r["image_id"], r["os_image_id"],
                                    r["image_category_id"]) for r in category_backfills]
                stats["instance_image_categories"] = {
                    "missing": sum(r["image_category_id"] is None for r in rows["instance_view"]),
                    "new_with_category": sum(r["image_category_id"] is not None for r in missing["instance_view"]),
                    "backfills": len(category_backfills),
                    "backfills_by_category": Counter(hardware.image_categories[r["image_category_id"]]["name"]
                                                     for r in category_backfills),
                }

            stats["stage"] = stage
            stats["driver_version_changes"] = {
                change["code"]: {"old": change["old_version"], "new": change["version"]}
                for change in driver_changes.values()
            }
            stats["images"] = {
                "enabled": sum(r["enabled"] for r in hardware.images.values()),
                "uncategorized": sum(r["image_category_id"] is None for r in hardware.images.values()),
                "with_gpu_driver": sum(r["gpu_driver_id"] is not None for r in hardware.images.values()),
            }
            stats["missing_target_columns"] = missing_names
            stats["unbound_regions"] = [r["id"] for r in hardware.regions.values() if r["cluster_id"] is None]
            stats["requires_v12"] = requires_v12(cur, missing)
            stats["source"].update({k: len(v) for k, v in metadata.items()})
            stats["tables"] = table_counts(rows, missing)
            stats.update(mode="apply" if args.apply else "dry-run",
                         isolated_reasons=Counter(reason for _, _, reason in issues),
                         target_conflicts=len(conflicts),
                         conflict_reasons=Counter(reason for _, _, reason in conflicts),
                         conflicts_by_table=Counter(table for table, _, _ in conflicts))
            print(json.dumps(stats, ensure_ascii=False, indent=2), flush=True)
            report_files(args.report_dir, stats, issues + conflicts, hardware.mappings,
                         missing_flavors, cpu_backfills, category_report)
            if stage == "history" and history_source is None:
                raise MigrationError("基础数据缺失或冲突，历史数据未生成。请先用 --stage base 核对基础数据。")
            if stats["requires_v12"]:
                message = "新增未绑定集群的区域需要 region.cluster_id 允许 NULL，正式迁移前请先应用 Flyway V12。"
                if args.apply:
                    raise MigrationError(message)
                print(message)
            if conflicts:
                raise MigrationError("目标记录存在冲突，停止整批迁移。可用 --report-dir 查看冲突 ID 和字段")
            if not args.apply:
                conn.rollback()
                if missing_names:
                    print("目标库尚缺名称快照列，本次未比对这些列。正式迁移前请先应用 Flyway V11。")
                print("Dry-run 完成，未写库。")
                return
            apply_and_verify(cur, rows, missing, stage, category_backfills, driver_changes)
            if read_catalog_source(db) != metadata:
                raise MigrationError("迁移期间源基础数据发生变化，停止提交")
            # Capture late refunds and coupon claims only when migrating history.
            if history_source is not None and read_history_source(db) != history_source:
                raise MigrationError("迁移期间源租约、流水或体验券发生变化，停止提交")
        conn.commit()
    except BaseException:
        conn.rollback()
        raise
    print(f"已提交 {stage} 阶段迁移，复核和隔离记录未写入。")


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("--stage", choices=STAGE_TABLES, default="all",
                        help="base 仅基础数据，history 仅历史实例、租约、订单和体验券，all 整批迁移（默认）")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--dry-run", action="store_true", help="只读核对并输出汇总（默认）")
    mode.add_argument("--apply", action="store_true", help="只提交所选范围内通过预检查的记录")
    parser.add_argument("--config", type=Path, help="本地 TOML 配置，默认 scripts/migration.local.toml")
    parser.add_argument("--report-dir", type=Path, help="可选的新目录，保存汇总、映射、CPU 和镜像分类补齐、旧规格和异常清单")
    args = parser.parse_args()
    if args.report_dir and args.report_dir.exists():
        parser.error("报告目录已存在，请指定新目录")
    os.umask(0o077)
    try:
        config, mysql, uri, database = settings(args.config)
        with MongoClient(uri, tz_aware=True, serverSelectionTimeoutMS=10000, appname="rental-migration") as client:
            db = client.get_database(database or None)
            if args.apply:
                db = db.with_options(read_preference=ReadPreference.PRIMARY)
            with closing(pymysql.connect(**mysql)) as conn:
                migrate(db, conn, config, args)
    except MigrationError as exc:
        parser.exit(1, f"{exc}\n")
    except (PyMongoError, MySQLError, ValueError, OSError) as exc:
        # Driver messages may contain user data, SQL values or connection details.
        code = exc.args[0] if exc.args and isinstance(exc.args[0], int) else getattr(exc, "code", None)
        parser.exit(1, f"迁移失败 ({type(exc).__name__}, code={code})，请检查配置、连接、权限和表结构。\n")


if __name__ == "__main__":
    main()
