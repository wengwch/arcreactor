"""Legacy enums and projected MongoDB input for the in-memory MySQL catalog."""

from decimal import Decimal, InvalidOperation
from typing import NamedTuple

from rental_target import MigrationError


# Defaults for hardware types absent from MongoDB.
DEFAULT_RAM_TYPE = "通用内存"
DEFAULT_DISK_TYPE = "通用SSD"

# Default versions from enabled image names. P800 uses Ubuntu's version for the shared driver.
# TS_BI100 and HUAWEI_ASCEND have no matching image and retain their previous placeholders.
DRIVERS = {
    "NVIDIA": ("NVIDIA", "NVIDIA", "580.178.04"),
    "TS_MR100": ("天数智铠100", "天数", "5.5.0"),
    "TS_BI100": ("天数天垓100", "天数", "1.0.0"),
    "KLX_P800": ("昆仑芯P800", "昆仑芯", "5.45.0.0"),
    "METAX": ("沐曦", "沐曦", "3.7.2.x"),
    "BIREN": ("壁仞", "壁仞", "1.10.1.0"),
    "HUAWEI_ASCEND": ("华为昇腾", "华为", "1.0.0"),
    "HUAWEI_ATLAS": ("华为ATLAS", "华为", "26.1.1"),
    "CAMBRICON_MLU": ("寒武纪", "寒武纪", "6.2.29-7"),
}

# Only these old defaults may be corrected on rows created by the original migration.
PREVIOUS_DRIVER_VERSIONS = {
    "NVIDIA": "580", "KLX_P800": "1.0.0", "METAX": "1.0.0", "BIREN": "1.0.0",
    "HUAWEI_ATLAS": "1.0.0", "CAMBRICON_MLU": "1.0.0",
}


class Gpu(NamedTuple):
    vendor: str
    product: str
    vram: int
    label: str
    driver: str

    @property
    def name(self):
        return f"{DRIVERS[self.driver][1]} {self.label}"


GPU_TYPES = {
    "TS_BI100": Gpu("TS", "BI100", 32, "天垓100", "TS_BI100"),
    "TS_MR100": Gpu("TS", "MR100", 32, "智铠100", "TS_MR100"),
    "NV_4090": Gpu("NV", "4090", 24, "4090(24G)", "NVIDIA"),
    "NV_5090": Gpu("NV", "5090", 32, "5090(32G)", "NVIDIA"),
    "NV_PRO6000": Gpu("NV", "PRO6000", 96, "PRO 6000(96G)", "NVIDIA"),
    "NV_PRO5000_48G": Gpu("NV", "PRO5000", 48, "PRO 5000(48G)", "NVIDIA"),
    "NV_PRO5000": Gpu("NV", "PRO5000_72G", 72, "PRO 5000(72G)", "NVIDIA"),
    "NV_PRO4500": Gpu("NV", "PRO4500", 32, "PRO 4500(32G)", "NVIDIA"),
    "NV_PRO4000": Gpu("NV", "PRO4000", 24, "PRO 4000(24G)", "NVIDIA"),
    "NV_A100": Gpu("NV", "A100", 40, "A100(40G)", "NVIDIA"),
    "NV_B300": Gpu("NV", "B300", 288, "B300(288G)", "NVIDIA"),
    "KLX_P800": Gpu("KLX", "P800", 96, "P800", "KLX_P800"),
    "ASCEND_910B3": Gpu("HUAWEI", "910B3", 64, "昇腾910B", "HUAWEI_ASCEND"),
    "ATLAS_300IDUO": Gpu("HUAWEI", "300IDUO", 96, "ATLAS 300I DUO", "HUAWEI_ATLAS"),
    "BILI_106B": Gpu("BIREN", "BILI106B", 32, "壁砺106B", "BIREN"),
    "BILI_110E": Gpu("BIREN", "BILI110E", 128, "壁砺110E", "BIREN"),
    "XIYUN_C500": Gpu("METAX", "XIYUNC500", 64, "曦云C500", "METAX"),
    "CAMBRICON_MLU370X4": Gpu("CAMBRICON", "MLU370X4", 24, "MLU370-X4", "CAMBRICON_MLU"),
}

REGION_ORDER = ("CN-BJ-01", "CN-SH-02", "CN-CD-01", "CN-SH-01")
TOPOLOGY = {"GPU_KLX_P800": (8, 2), "GPU_ASCEND_910B3": (4, 4)}
PRICES = {
    f"{kind}_{unit}_pay_price": f"{kind}{unit.title()}PayPrice"
    for kind in ("original", "discount")
    for unit in ("hourly", "daily", "weekly", "monthly")
}


def read_catalog_source(db):
    """Read only metadata used by the plan. Sort for the pre-commit source comparison."""
    def read(collection, fields):
        return list(collection.find({}, fields).sort("_id", 1))

    return {
        "regions": read(db.region, ["name", "desc", "enabled"]),
        "models": read(db.hypervisor_type_detail,
                       ["gpuType", "vcpuSpec", "vcpuUnit", "ramUnit", "diskUnit", "enabled",
                        "privately", "orderIdx", *PRICES.values()]),
        "hosts": read(db.hypervisor_host, ["regionId", "type", "gpuType"]),
        "flavors": read(db.flavor, ["name", "description", "regionId", "type", "gpuType",
                                    "osFlavorId", "enabled", "vcpus", "ram", "localDisk", "gpus", "vram"]),
        "image_categories": read(db.image_category, ["name", "distro", "version", "enabled", "defaultUser",
                                                      "cloudInitTemplateSuffix", "hypervisorTypes", "userWhitelist"]),
        "images": read(db.image, ["name", "distro", "version", "enabled", "categoryId", "regionId",
                                  "osImageId", "gpuDriver", "gpuDriverInstalled", "createTime"]),
    }


def code(value):
    return value.strip().upper() if isinstance(value, str) else ""


def cpu_key(name):
    return " ".join(code(name).replace("(R)", "").replace("®", "").split())


def identifier(value, field):
    if not isinstance(value, str) or not 0 < len(value) <= 255 or not value.strip() or value != value.strip():
        raise ValueError(f"{field} 缺失或格式错误")
    return value


def integer(doc, key):
    value = doc.get(key)
    if isinstance(value, bool) or not isinstance(value, int) or not 0 <= value <= 2147483647:
        raise ValueError(f"{key} 不是有效非负整数")
    return value


def flag(doc, key):
    value = doc.get(key)
    if not isinstance(value, bool):
        raise ValueError(f"{key} 不是布尔值")
    return value


def model_gpu(model, raw):
    expected = "TS_MR100" if model == "GPU_TS_MR100_BDZK" else model.removeprefix("GPU_")
    if not model.startswith("GPU_") or expected not in GPU_TYPES:
        raise ValueError("未知的旧宿主机类型")
    if raw is not None and code(raw) != expected:
        raise ValueError("旧宿主机类型与 GPU 类型不符")
    return expected


def price(value):
    if value is None:
        return None
    try:
        result = Decimal(str(value))
        if (result.is_finite() and 0 <= result < 10 ** 13
                and result == result.quantize(Decimal("0.000001"))):
            return result
    except InvalidOperation:
        pass
    raise MigrationError("机型价格超出 DECIMAL(19,6) 范围或格式无效")


def model_name(model, gpu_code):
    return GPU_TYPES[gpu_code].name + (" (BDZK)" if model == "GPU_TS_MR100_BDZK" else "")


def model_values(doc):
    # The model record takes precedence over snapshots of servers and flavors.
    model = code(doc["_id"])
    gpu_code = model_gpu(model, doc.get("gpuType"))
    spec = GPU_TYPES[gpu_code]
    cpu = doc.get("vcpuSpec")
    if model == "GPU_TS_BI100" and cpu in (None, "", "test-1"):
        cpu = None
    else:
        cpu = " ".join(identifier(cpu, "vcpuSpec").split())
    priority = doc.get("orderIdx")
    if priority is not None and (type(priority) is bool or not isinstance(priority, int)):
        raise ValueError("机型排序值无效")
    values = dict(name=model_name(model, gpu_code),
                  order_idx={100: 0, 1: 1, 0: 2, None: 2, -1: 3}.get(priority),
                  vcpu_unit=integer(doc, "vcpuUnit"), ram_unit=integer(doc, "ramUnit"),
                  disk_unit=integer(doc, "diskUnit"), enabled=flag(doc, "enabled"),
                  privately=flag(doc, "privately"), made_in_china=spec.vendor != "NV")
    if values["order_idx"] is None:
        raise ValueError("机型排序值未映射")
    values.update({column: price(doc.get(key)) for column, key in PRICES.items()})
    return model, gpu_code, cpu, values
