"""Plan catalog rows and resolve legacy references against the target MySQL catalog."""

import json
import re
from collections import defaultdict
from datetime import UTC, datetime
from uuid import NAMESPACE_URL, uuid5

from rental_hardware import (
    DEFAULT_DISK_TYPE, DEFAULT_RAM_TYPE, DRIVERS, GPU_TYPES, PREVIOUS_DRIVER_VERSIONS, REGION_ORDER, TOPOLOGY,
    code, cpu_key, flag, identifier,
    integer, model_gpu, model_values,
)
from rental_target import CATALOG_FIELDS, MigrationError


def unique(matches, label):
    if len(matches) > 1:
        raise MigrationError(f"{label} 匹配到多个目标，请先消除歧义")
    return matches[0] if matches else None


def stable_id(table, key):
    # Use the same provisional ID on dry-run, apply and retries, regardless of cursor order.
    return str(uuid5(NAMESPACE_URL, json.dumps(["arcreactor", "enqcloud", table, key])))


def optional_cluster_id(value):
    return value if value and value.strip() else None


def optional_text(doc, key):
    value = doc.get(key)
    if value is not None and (not isinstance(value, str) or len(value) > 255):
        raise ValueError(f"镜像字段 {key} 格式错误或过长")
    return value


def restriction_ids(values, field):
    # A dropped or malformed restriction could turn a private category into an unrestricted one.
    if not isinstance(values, list):
        raise ValueError(f"{field} 必须为数组")
    ids = {identifier(value, field) for value in values}
    if any("," in value for value in ids):
        raise ValueError(f"{field} 中的 ID 不能包含逗号")
    return ids


def csv_ids(values):
    encoded = ",".join(sorted(values))
    if len(encoded.encode()) > 65535:
        raise ValueError("镜像分类限制列表超过 TEXT 容量")
    return encoded


class CatalogPlan:
    def __init__(self, source, target, config):
        self.clusters, self.existing = target
        self.config = config
        self.options = config.get("initialization", {})
        self.rows = {table: [] for table in CATALOG_FIELDS}
        self.conflicts = []
        self.mappings = []
        self.regions = {}
        self.cpus = {}
        self.model_cpus = {}
        self.drivers = {}
        self.driver_version_changes = {}
        self.gpus = {}
        self.hosts = {}
        self.flavors = {}
        self.os_flavors = set()
        self.image_categories = {}
        self.images = {}
        self._regions(source["regions"])
        self._hardware()
        self._models(source)
        for flavor in source["flavors"]:
            self.add_flavor(flavor)
        self._image_categories(source["image_categories"])
        self._images(source["images"])

    def find(self, table, **fields):
        return unique([r for r in self.existing[table]
                       if all(r[k] == v for k, v in fields.items())], table)

    def bind(self, table, source_key, values, existing, *, original_id=None):
        region_id = values.get("region_id")
        pk = existing["id"] if existing else original_id or stable_id(table, [region_id, source_key])
        identifier(pk, table + ".id")
        if not existing and self.find(table, id=pk):
            self.conflicts.append((table, pk, "目标 ID 已用于其他映射"))
        row = dict(values, id=pk)
        self.rows[table].append(row)
        self.mappings.append((table, source_key, pk, "复用" if existing else "新增",
                              values.get("cluster_id"), region_id, values.get("hypervisor_type_id"),
                              values.get("gpu_type_id"), values.get("os_flavor_id"),
                              values.get("image_category_id"), values.get("gpu_driver_id"),
                              values.get("os_image_id")))
        return row

    def _regions(self, regions):
        order = {key: i for i, key in enumerate(REGION_ORDER)}
        overrides = self.config.get("cluster_map", {})
        default_cluster = self.options.get("default_cluster_id")
        for i, doc in enumerate(regions):
            old = identifier(doc["_id"], "region._id")
            name = identifier(doc.get("name"), "region.name")
            mapped = self.config.get("region_map", {}).get(old)
            current = self.find("region", id=mapped or old)
            if mapped and not current:
                raise MigrationError(f"region_map 指定的目标区域不存在，源区域 {old}")
            if not mapped:
                same_name = [r for r in self.existing["region"] if code(r["name"]) == code(name)]
                if current and same_name and current not in same_name:
                    raise MigrationError(f"区域 {old} 的 ID 和名称指向不同目标")
                if not current:
                    current = unique(same_name, "region.name")
            configured = optional_cluster_id(overrides.get(old, default_cluster))
            if current:
                # Compare the stored row as-is, even when an old blank cluster ID means disabled.
                values = {k: v for k, v in current.items() if k != "id"}
                cluster = optional_cluster_id(current["cluster_id"])
                if old in overrides and cluster != configured:
                    self.conflicts.append(("region", old, "已有区域与 cluster_map 指定的集群不一致"))
            else:
                cluster = configured
                values = dict(name=name, cluster_id=cluster, description=doc.get("desc"),
                              order_idx=order.get(old, len(order) + i),
                              enabled=flag(doc, "enabled") and cluster is not None)
            if cluster is not None and cluster not in self.clusters:
                self.conflicts.append(("region", old, "目标集群不存在，请配置 default_cluster_id 或 cluster_map"))
            row = self.bind("region", old, values, current, original_id=old)
            self.regions[old] = row if cluster is not None else dict(row, cluster_id=None, enabled=False)
        for section in ("region_map", "cluster_map"):
            if self.config.get(section, {}).keys() - self.regions.keys():
                raise MigrationError(f"[{section}] 包含源 region 中不存在的区域 ID")

    def _type(self, table, name):
        key = cpu_key(name) if table == "cpu_type" else name
        if table == "cpu_type":
            if key in self.cpus:
                return self.cpus[key]
            found = unique([r for r in self.existing[table] if cpu_key(r["name"]) == key], table)
        else:
            found = self.find(table, name=name)
        row = self.bind(table, name, {"name": found["name"] if found else name}, found,
                        original_id=stable_id(table, [None, key]))
        if table == "cpu_type":
            self.cpus[key] = row
        return row

    def _hardware(self):
        ram = identifier(self.options.get("ram_type_name", DEFAULT_RAM_TYPE), "ram_type_name")
        disk = identifier(self.options.get("disk_type_name", DEFAULT_DISK_TYPE), "disk_type_name")
        self.ram = self._type("ram_type", ram)
        self.disk = self._type("disk_type", disk)
        versions = self.config.get("driver_versions", {})
        if versions.keys() - DRIVERS.keys():
            raise MigrationError("driver_versions 包含未知的驱动代码")
        for key, (name, vendor, default) in DRIVERS.items():
            version = identifier(versions.get(key, default), "driver_versions." + key)
            current = self.find("gpu_driver", name=name, version=version)
            previous = PREVIOUS_DRIVER_VERSIONS.get(key)
            if current is None and previous and version == default:
                # Preserve both GPU and image references. Only correct our original generated ID.
                old_id = stable_id("gpu_driver", [key, previous])
                current = self.find("gpu_driver", id=old_id, name=name, version=previous)
                if current:
                    self.driver_version_changes[old_id] = dict(code=key, name=name, vendor_name=vendor,
                                                               old_version=previous, version=version)
            self.drivers[key] = self.bind("gpu_driver", key, dict(
                name=name, version=version, vendor_name=vendor), current,
                original_id=stable_id("gpu_driver", [key, version]))
        for key, spec in GPU_TYPES.items():
            current = unique([r for r in self.existing["gpu_type"]
                              if (code(r["vendor_code"]), code(r["product_code"])) ==
                              (spec.vendor, spec.product)], "gpu_type " + key)
            driver = self.drivers[spec.driver]
            values = dict(name=spec.name, vendor_name=driver["vendor_name"], vendor_code=spec.vendor,
                          product_name=spec.label, product_code=spec.product, vram=spec.vram,
                          made_in_china=spec.vendor != "NV", gpu_driver_id=driver["id"],
                          pci_passthrough_alias=f"PGPU_{spec.vendor}_{spec.product}")
            self.gpus[key] = self.bind("gpu_type", key, values, current)

    def gpu(self, raw):
        gpu = self.gpus.get(code(raw))
        if not gpu or "," in gpu["id"]:
            raise ValueError("未知 GPU 类型或无效目标 ID")
        return gpu["id"]

    def _models(self, source):
        areas = defaultdict(set)
        for doc in source["hosts"] + source["flavors"]:
            model = code(doc.get("type"))
            model_gpu(model, doc.get("gpuType"))
            region = identifier(doc.get("regionId"), "regionId")
            if region not in self.regions:
                raise MigrationError(f"{model} 的区域未在源 region 中登记")
            areas[model].add(region)

        overrides = self.config.get("host_map", {})
        used_overrides = set()
        for doc in source["models"]:
            model, gpu, cpu, fields = model_values(doc)
            self.model_cpus[model] = cpu
            cpu_id = self._type("cpu_type", cpu)["id"] if cpu else None
            for old in sorted(areas.pop(model, ())) or [None]:
                rid = self.regions[old]["id"] if old else None
                values = dict(fields, region_id=rid, cpu_type_id=cpu_id, ram_type_id=self.ram["id"],
                              disk_type_id=self.disk["id"], gpu_type_id=self.gpu(gpu))
                scoped = f"{old}/{model}"
                key = scoped if scoped in overrides else model
                current = None
                if key in overrides:
                    current = self.find("hypervisor_type", id=overrides[key])
                    if not current or (key == scoped and current["region_id"] != rid):
                        raise MigrationError(f"host_map 指定的机型不存在或区域不符，源机型 {model}")
                    # An unqualified override only applies to its own region.
                    if current["region_id"] != rid:
                        current = None
                if current:
                    used_overrides.add(key)
                    values["name"] = current["name"]
                else:
                    current = self.find("hypervisor_type", region_id=rid, name=values["name"])
                self.hosts[old, model] = self.bind("hypervisor_type", model, values, current)
        if areas:
            raise MigrationError("宿主机或规格引用了机型表中缺失的机型")
        if overrides.keys() - used_overrides:
            raise MigrationError("[host_map] 包含未匹配到对应区域和机型的配置")

    def resolve(self, doc):
        old, model = doc.get("regionId"), code(doc.get("type"))
        if not isinstance(old, str) or old not in self.regions:
            raise ValueError("无法匹配旧区域")
        gpu = self.gpus[model_gpu(model, doc.get("gpuType"))]
        host = self.hosts.get((old, model))
        if not host:
            raise ValueError("该区域未关联此机型")
        return self.regions[old], host, gpu

    def _image_categories(self, categories):
        by_model = defaultdict(list)
        for (_, model), host in self.hosts.items():
            by_model[model].append(host["id"])
        for doc in categories:
            key = identifier(doc["_id"], "image_category._id")
            name = identifier(doc.get("name"), "image_category.name")
            user = identifier(doc.get("defaultUser", "ubuntu"), "defaultUser")
            if not re.fullmatch(r"[a-z_][a-z0-9_-]{0,31}", user):
                raise MigrationError(f"镜像分类 {key} 的默认 SSH 用户无效")
            models = restriction_ids(doc.get("hypervisorTypes", []), "hypervisorTypes")
            host_ids = []
            for model in sorted(models):
                if code(model) not in by_model:
                    raise MigrationError(f"镜像分类 {key} 引用未知机型，不能取消机型限制")
                host_ids.extend(by_model[code(model)])
            users = restriction_ids(doc.get("userWhitelist", []), "userWhitelist")
            values = dict(name=name, distro=optional_text(doc, "distro"), version=optional_text(doc, "version"),
                          enabled=flag(doc, "enabled"), default_user=user,
                          cloud_init_template_suffix=optional_text(doc, "cloudInitTemplateSuffix"),
                          hypervisor_type_ids=csv_ids(restriction_ids(host_ids, "hypervisor_type_ids")),
                          user_whitelist=csv_ids(users))
            current = self.find("image_category", id=key)
            if not current and self.find("image_category", name=name):
                self.conflicts.append(("image_category", key, "同名镜像分类已占用其他 ID"))
            self.image_categories[key] = self.bind("image_category", key, values, current, original_id=key)

    def _images(self, images):
        default_created_at = datetime.now(UTC)
        os_keys = set()
        for doc in images:
            key = identifier(doc["_id"], "image._id")
            old = identifier(doc.get("regionId"), "image.regionId")
            if old not in self.regions:
                raise MigrationError(f"镜像 {key} 引用未知区域")
            region_id = self.regions[old]["id"]
            os_id = identifier(doc.get("osImageId"), "image.osImageId")
            if (region_id, os_id) in os_keys:
                raise MigrationError(f"镜像 {key} 的 OpenStack ID 在同一区域重复")
            os_keys.add((region_id, os_id))
            category_id = doc.get("categoryId")
            if category_id is not None:
                category_id = identifier(category_id, "image.categoryId")
                if category_id not in self.image_categories:
                    raise MigrationError(f"镜像 {key} 引用未知分类")
            enabled = flag(doc, "enabled")
            if enabled and category_id is None:
                raise MigrationError(f"启用的镜像 {key} 缺少分类")
            driver_code = doc.get("gpuDriver")
            if driver_code is not None:
                driver_code = code(identifier(driver_code, "image.gpuDriver"))
                if driver_code not in self.drivers:
                    raise MigrationError(f"镜像 {key} 引用未知 GPU 驱动，不能当作通用镜像")
            if flag(doc, "gpuDriverInstalled") != (driver_code is not None):
                raise MigrationError(f"镜像 {key} 的驱动安装标记与驱动代码不一致")
            current = self.find("image", id=key)
            created = doc.get("createTime")
            if created is None:
                if current is None:
                    created = default_created_at
                elif current["created_at"] is not None:
                    # MySQL returns UTC DATETIME values without tzinfo. Reuse them on retries.
                    created = current["created_at"].replace(tzinfo=UTC)
            elif not isinstance(created, datetime) or created.tzinfo is None or created.year < 1000:
                raise MigrationError(f"镜像 {key} 的创建时间无效")
            values = dict(name=identifier(doc.get("name"), "image.name"), distro=optional_text(doc, "distro"),
                          version=optional_text(doc, "version"), enabled=enabled, image_category_id=category_id,
                          gpu_driver_id=self.drivers[driver_code]["id"] if driver_code else None,
                          os_image_id=os_id, region_id=region_id, created_at=created)
            by_os = self.find("image", region_id=region_id, os_image_id=os_id)
            if by_os and by_os["id"] != key:
                self.conflicts.append(("image", key, "同一区域的 OpenStack 镜像已绑定其他 ID"))
            self.images[key] = self.bind("image", key, values, current, original_id=key)

    def flavor_values(self, doc):
        region, host, gpu = self.resolve(doc)
        model = code(doc.get("type"))
        ram, gpus, vram = (integer(doc, k) for k in ("ram", "gpus", "vram"))
        if ram % 1024:
            raise ValueError("规格内存无法按 1024 整除为 GB")
        if gpu["vram"] * gpus != vram:
            raise ValueError("规格显存与机型单卡显存和卡数不一致")
        numa, sockets = TOPOLOGY.get(model, (2, 2))
        return dict(region_id=region["id"], hypervisor_type_id=host["id"],
                    cpu_type_id=host["cpu_type_id"], ram_type_id=host["ram_type_id"],
                    disk_type_id=host["disk_type_id"], gpu_type_id=host["gpu_type_id"],
                    vcpus=integer(doc, "vcpus"), ram=ram // 1024, disk=integer(doc, "localDisk"),
                    gpus=gpus, vram=vram, numa_node_cnt=numa, socket_cnt=sockets)

    def add_flavor(self, doc):
        key = identifier(doc["_id"], "flavor._id")
        os_id = identifier(doc.get("osFlavorId"), "osFlavorId")
        values = self.flavor_values(doc)
        values.update(os_flavor_id=os_id, name=identifier(doc.get("name"), "flavor.name"),
                      description=doc.get("description"), enabled=flag(doc, "enabled"))
        os_key = (values["region_id"], os_id)
        if key in self.flavors or os_key in self.os_flavors:
            raise MigrationError("源规格 ID 或同一区域的 OpenStack 规格 ID 重复")
        current = self.find("flavor", id=key)
        by_os = self.find("flavor", region_id=os_key[0], os_flavor_id=os_id)
        if current and by_os and current != by_os:
            self.conflicts.append(("flavor", key, "规格 ID 和 OpenStack ID 指向不同记录"))
        row = self.bind("flavor", key, values, current or by_os, original_id=key)
        self.flavors[key] = row
        self.os_flavors.add(os_key)

    def instance_links(self, server):
        """Bind by the source region/model first, even when a historical flavor was retired."""
        region, host, _ = self.resolve(server)
        refs = dict(region_id=region["id"], cluster_id=region["cluster_id"],
                    hypervisor_type_id=host["id"], region_name=region["name"],
                    hypervisor_type_name=host["name"], ram_type_name=self.ram["name"],
                    disk_type_name=self.disk["name"], flavor_name=None, image_category_id=None)
        # Resolve independently of flavor availability. Never guess from an image name.
        image = self.images.get(server.get("imageId"))
        if image is not None:
            if image["region_id"] != region["id"] or image["os_image_id"] != server.get("osImageId"):
                raise ValueError("实例与镜像的区域或 OpenStack 镜像 ID 冲突")
            refs["image_category_id"] = image["image_category_id"]
        # A historical CPU can differ from today's model. Fill only absent or blank snapshots.
        if not (server.get("cpuSpec") or "").strip():
            model_cpu = self.model_cpus[code(server["type"])]
            if model_cpu:
                refs["cpu_name"] = model_cpu
        flavor_id = server.get("flavorId")
        os_id = server.get("osFlavorId")
        if flavor_id is not None:
            identifier(flavor_id, "flavorId")
        if os_id is not None:
            identifier(os_id, "osFlavorId")
        flavor = self.flavors.get(flavor_id)
        if flavor is None:
            # Keep both snapshot IDs. Never guess from a similar card count or create a new SKU.
            occupied = self.find("flavor", id=flavor_id) if flavor_id else None
            if occupied and (occupied["region_id"] != region["id"]
                             or occupied["hypervisor_type_id"] != host["id"]
                             or (os_id and occupied["os_flavor_id"] != os_id)):
                raise ValueError("历史规格 ID 已被不一致的目标规格占用")
            refs.update(flavor_id=flavor_id, os_flavor_id=os_id)
            return refs, True
        if (flavor["region_id"] != region["id"] or flavor["hypervisor_type_id"] != host["id"]
                or (os_id and os_id != flavor["os_flavor_id"])):
            raise ValueError("实例与规格的区域、机型或 OpenStack 规格 ID 冲突")
        refs.update(flavor_id=flavor["id"], os_flavor_id=flavor["os_flavor_id"],
                    flavor_name=flavor["name"])
        return refs, False
