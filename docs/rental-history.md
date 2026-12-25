# 迁移 enqcloud 区域、硬件、规格、镜像、历史租赁和体验券

[scripts/migrate.py](../scripts/migrate.py) 是迁移的唯一执行入口。脚本读取 MongoDB 源数据和 MySQL 目标数据，按 [Flyway V12](../db/migration/V12__allow_null_region_cluster_id.sql) 表结构生成迁移计划。**默认 dry-run**，只读取两个数据库并输出汇总。正式迁移可新增记录、更正旧版迁移生成的驱动版本并补齐历史实例的空镜像分类。脚本不会建表、删除记录或调用钱包和云平台。

## 选择迁移阶段

| 阶段 | 可写入的目标表 | 本次清单的预计候选数 |
| --- | --- | --- |
| 1 · `base` | `region` | 4 |
| 1 · `base` | `cpu_type`、`ram_type`、`disk_type` | 11、1、1 |
| 1 · `base` | `gpu_driver`、`gpu_type` | 9、18 |
| 1 · `base` | `hypervisor_type` | 北京 12、上海 12、区域留空 2 |
| 1 · `base` | `flavor` | 北京 17、上海 39，含 11 条停用规格 |
| 1 · `base` | `image_category`、`image` | 2 个分类、44 条镜像，含 17 条未分类的停用镜像 |
| 2 · `history` | `instance_view`、`lease_view`、`order_view`、`coupon` | 按订单、流水和券的核对结果确定 |

- **第一阶段**用 `--stage base`。从 MongoDB 读取区域、机型、宿主机、规格、镜像分类和镜像，生成 10 张基础表的迁移计划，不访问历史业务集合或目标历史表。已用旧版脚本初始化过基础数据的环境可再次运行此阶段补录镜像目录。
- **第二阶段**用 `--stage history`。脚本按同一份配置重新匹配源清单和 MySQL 已有基础数据，核对全部基础记录的迁移字段，只复用已落库的 ID。已有完整且一致的基础数据时，可以直接执行第二阶段。缺失或冲突时停止，不补写基础数据。源清单已下架的旧规格仍可保留在历史快照中。
- **整批迁移**用 `--stage all` 或省略 `--stage`。可在基础数据尚未入库时一次预览全部 14 张表，包括已有历史实例的镜像分类回填。

基础阶段不依赖 V11。历史阶段和整批模式支持在 V10 上预检查，`missing_target_columns` 列出跳过比对的快照列。正式写入历史数据前必须应用 V11。若计划新增未绑定区域且 `region.cluster_id` 仍不允许为空，`requires_v12` 为 `true`，应用 V12 后才能提交。升级后应重新核对报告。

历史实例、租约和订单仅供查询，不生成 Pekko 事件或支付快照。重建投影时需要保留这批数据。体验券是业务数据，迁入的有效未用券可以实际使用。

## 本地配置与预检查

在仓库根目录操作。脚本需要 Python 3.11 或更高版本，`uv` 根据脚本声明安装 PyMongo 和 PyMySQL。首次使用时如没有本地配置，可复制模板。

```sh
cp -n scripts/migration.example.toml scripts/migration.local.toml
chmod 600 scripts/migration.local.toml
```

在 `scripts/migration.local.toml` 填写连接信息。该文件已被 Git 忽略。也可以用 `--config <路径>` 指定其他 TOML 文件。环境变量优先于文件。

| 配置项 | 环境变量 | 说明 |
| --- | --- | --- |
| `mysql.host`、`mysql.port` | `MYSQL_HOST`、`MYSQL_PORT` | 端口默认为 3306 |
| `mysql.database`、`mysql.user` | `MYSQL_DATABASE`、`MYSQL_USER` | 目标库名和用户名 |
| `mysql.password` | `MYSQL_PASSWORD` | 省略后用隐藏输入提示 |
| `mysql.ssl_ca` | `MYSQL_SSL_CA` | 可选，提供 CA 文件时校验证书与主机名 |
| `mongo.uri` | `MONGODB_URI` | 省略后用隐藏输入提示。用户名或密码中的特殊字符需 URL 编码，例如 `@` 写成 `%40` |
| `mongo.database` | `MONGODB_DATABASE` | 覆盖 URI 路径中的库名。URI 只有 `authSource` 时须另填业务库名 |

可以先迁移历史数据，后续再绑定 OpenStack 集群。脚本只查询 `openstack_cluster.id`，不会创建集群。按照[配置模板](../scripts/migration.example.toml)核对以下配置。已有本地文件可以直接补充这些段。

- `[initialization]` 中的 `default_cluster_id` 仅用于新增区域，省略或留空时不绑定集群。可在 `[cluster_map]` 逐区覆盖，例如 `"CN-SH-01" = "shanghai-cluster"`。设为 `"CN-SH-02" = ""` 时，该区域即使配置了共用集群也保持未绑定。指定的非空集群 ID 必须存在，已有区域与逐区配置冲突时不能提交。
- `ram_type_name`、`disk_type_name` 默认用「通用内存」和「通用SSD」。`[driver_versions]` 覆盖脚本默认值，已有本地配置请按[驱动版本清单](enqcloud-hardware.md#gpu-驱动)核对。清单按启用镜像名称整理，P800 采用 Ubuntu 的 `5.45.0.0`，Kylin 镜像为 `5.38.1.0`，共用一个驱动 ID。
- 可用 `[region_map]` 将源区域 ID 指向已有区域 ID。用 `[host_map]` 将源区域和机型指向已有 `hypervisor_type.id`，例如 `"CN-SH-01/GPU_TS_MR100" = "目标机型ID"`。旧配置中仅写机型代码的映射只在该目标机型所属区域生效。

```sh
# 预检查基础数据
uv run --script scripts/migrate.py --stage base --report-dir migration-output/base-01

# 基础数据已入库后，单独预检查历史数据
uv run --script scripts/migrate.py --stage history --report-dir migration-output/history-01

# 在一次只读事务中预览全部数据
uv run --script scripts/migrate.py --stage all --dry-run --report-dir migration-output/all-01
```

以上命令均使用 MySQL 只读事务，结束后回滚。`--report-dir` 可省略。每次指定新目录，避免覆盖以前的报告。报告含业务 ID，请妥善保管，建议放在已忽略的 `migration-output/` 下。报告反映提交前的计划，最终结果以程序退出状态和数据库为准。

| 文件 | 内容 |
| --- | --- |
| `summary.json` | 阶段、源数据、当前阶段各表候选、异常和冲突统计 |
| `mappings.csv` | 基础数据的源标识、目标区域、目标 ID、镜像分类、驱动和 OpenStack 镜像 ID 及处理方式。历史阶段标为「缺失」的 ID 仅用于排查 |
| `image_category_backfills.csv` | 已有历史实例中待回填的实例 ID、区域、镜像 ID、OpenStack 镜像 ID 和目标分类 ID |
| `cpu_backfills.csv` | 生成历史计划时，列出从机型表补齐 CPU 型号的候选实例、目标区域、源机型和补齐值 |
| `missing_flavors.csv` | 生成历史计划时，列出通过迁移筛选但缺少当前规格的实例、区域、机型及保留的两个规格 ID |
| `issues.csv` | 异常订单、隔离的租约或券、目标冲突的 ID 和原因 |

- `stage` 标识本次范围。`unbound_regions` 列出未绑定集群的目标区域 ID。`history` 的 `base_missing` 按表统计缺少的基础记录。基础核对失败时，`tables` 为空，可在 `issues.csv` 查看冲突。
- `driver_version_changes` 按驱动代码列出本次计划更正的旧版本和新版本。更正保留原驱动 ID，计入 `existing`。
- `source` 给出区域、机型、宿主机、规格、镜像分类和镜像计数。生成历史计划时还会统计已删除实例、无已付订阅实例、有效订阅及退订等数据。`late_admin_refunds` 是已识别的到期后管理员零元退订数。
- `images` 统计启用、未分类和带驱动的镜像。`instance_image_categories` 分别统计现有实例待回填数（`backfills`）、按分类细分的回填数、新增实例中带分类的数量（`new_with_category`）和仍缺分类的候选实例数（`missing`）。回填计入 `existing`，不计入 `new`。
- `source.blocked_leases` 统计无法完成转换的租约，`review_leases` 统计已完成转换但订单仍有异常的租约。两类租约均不写入。`anomalous_source_orders` 按源订单计数，同一订单的多个异常原因在 `issues.csv` 中分行列出。
- `cpu_names` 按候选实例统计原样保留（`preserved`）、按机型补齐（`backfilled`）和仍缺失（`missing`）的 CPU 型号。仅当 `server.cpuSpec` 缺失、为 null 或全为空白时，才使用匹配机型的 `hypervisor_type_detail.vcpuSpec` 补齐。已有型号会逐条核对，即使与机型表不同也保留原值。
- `missing_snapshot_names` 分别统计五个名称字段在候选实例中仍然缺失的数量。旧规格 ID 和实例明细见 `missing_flavors.csv`。
- `instances_with_missing_flavor` 和 `missing_flavor_ids` 分别统计候选实例中引用旧规格的实例数和不同旧规格 ID 数。原库 1,403 条已删除实例中有 272 条引用 9 个旧规格，这是筛选已付订阅及异常之前的数量。
- `gpu_types`、`mapped_host_types` 给出卡型匹配情况和已匹配的宿主机类型数。`isolated_leases`、`isolated_coupons` 是未纳入候选的租约和券数量。`isolated_reasons` 按原因统计，同一记录可有多种原因。
- 各表 `candidate` 为候选行数，`new` 为缺少的行数，`existing` 为主键已存在的行数。只有 `target_conflicts` 为零时才能提交。预检查不验证写权限。

## 初始化和映射规则

1. **区域**。按显式映射、源 ID、唯一名称依次匹配，复用已有区域的本地配置。新区域保留源 ID，绑定集群时沿用源启用状态，未绑定时写入 `cluster_id=NULL`、`enabled=false`。历史实例保留区域 ID 和名称，未绑定时实例的 `cluster_id` 也为空。新增硬件记录使用业务标识生成稳定的 UUIDv5，在输入和目标库不变时，预检查、正式迁移和重试使用相同 ID。
2. **硬件和机型**。用[旧卡型对照表](../scripts/rental_hardware.py)匹配唯一的 `vendor_code + product_code`。实例和体验券使用同一组 GPU ID。按 `hypervisor_host` 和 `flavor` 中的区域与机型代码建立关联，保留停用宿主机的关联。没有区域的机型保留一条空区域记录。按目标区域和机型名称复用已有记录，配置、价格、排序及 CPU 以 `hypervisor_type_detail` 为准。上海普通版智铠100 关联 8488C，历史实例的 `cpu_name` 保留原快照。
3. **规格**。只从 MongoDB 的 `flavor` 读取当前规格，按源区域和机型关联对应的 `hypervisor_type`，继承其硬件 ID。按规格 ID 或同一区域的 OpenStack 规格 ID 复用已有记录。新规格沿用原 ID。内存由 MB 换算为 GB，并核对卡数与总显存。
4. **镜像分类**。保留 `image_category._id`、启用状态、发行版、版本、默认用户和 cloud-init 模板后缀。缺少 `defaultUser` 时使用 `ubuntu`。按机型代码将 `hypervisorTypes` 展开为对应区域的机型 ID，与 `userWhitelist` 分别去重、排序并以逗号分隔保存。无法解析的机型限制或无效白名单会阻止迁移，避免错误放开访问权限。
5. **镜像**。保留 `image._id`、`osImageId` 和启用状态，按区域映射、`categoryId` 和 `gpuDriver` 关联目标记录。未分类的停用镜像保留空分类。未安装驱动的通用镜像留空驱动 ID。驱动代码未知或与安装标记不符时停止。`created_at` 优先使用源镜像的 `createTime`。该字段缺失或为 `null` 时，新增镜像统一使用生成迁移计划时的当前 UTC 时间，已有镜像保留原值（包括 `NULL`）。这里只迁移目录数据，启用前需核实对应 OpenStack 镜像和实际驱动版本。

`base` 和 `all` 先按名称和目标版本匹配驱动。找不到时，仅当原 ID 符合旧脚本的生成规则、驱动名称和厂商一致、版本仍是已知旧默认值，且配置采用新默认版本时，才计划原地更正 `gpu_driver.version`。GPU 类型和镜像的驱动关联保持不变。自定义版本不会触发此更正。`history` 只核对基础数据，若版本不符，先用 `base` 核对并处理。

## 历史业务数据

[历史数据转换模块](../scripts/rental_history.py) 负责筛选已支付订阅、匹配退订并核对交易流水。实例名取自旧实例的 `server.gpuSpec`，`instance_view.name` 与 `gpu_name` 保持一致。实例备注沿用 `server.remarks`。

`history` 和 `all` 按镜像 ID、映射后的区域和 OpenStack 镜像 ID 匹配分类，不依赖规格是否仍在售。缺少对应镜像或镜像未分类时，新增实例的分类留空。镜像 ID 存在但区域或 OpenStack ID 不符时隔离整份租约。

已有实例仅在 `phase='DELETED'`、`projection_version=0`、`image_category_id IS NULL` 且其余迁移字段完全一致时回填。只更新 `image_category_id`，保留历史镜像名称、时间和其他快照字段。已有非空分类与迁移计划不同会报冲突。回填与该阶段的新增记录一起提交或回滚。

以下五个快照字段优先保留旧实例自带的名称，缺失时按下表取值。此前已下架且未留存原名的规格保留空名称，仍可通过原规格 ID 追溯。

| 快照列 | 缺失时的来源 |
| --- | --- |
| `region_name` | 匹配区域的名称，原实例有 `regionName` 时保留原值 |
| `hypervisor_type_name` | 按原区域和机型代码匹配的机型名称 |
| `flavor_name` | 当前规格表中核对过区域、机型和 OpenStack ID 的规格名称 |
| `ram_type_name`、`disk_type_name` | 机型关联的内存和磁盘类型名称，取自本次初始化配置 |

1. **实例关联**。实例使用同一份区域、集群、机型和规格映射。原规格已从源表移除时，保留原 `flavor_id` 和 `os_flavor_id` 并列入 `missing_flavors.csv`。不会补建旧规格或按相似配置替换。仅缺少当前规格不影响迁移，查询时应允许规格关联为空。区域、机型或已有规格关联冲突时隔离整份租约。镜像、实际宿主机和用户 ID 沿用原值。
2. **范围和关联**。仅纳入 `status`、`vmStatus` 均为 `DELETED` 且同一用户有 `PAID` 订阅的实例，含体验券零元订阅。`server._id` 同时作为实例、租约 ID，订阅 `_id` 作为订单 ID。排除取消、充值、赠送订单。旧 RAM 除以 1024 换算为 GB，不读取 SSH 密码或 Jupyter Token。
3. **退款和租期**。退订须落在同实例、同用户订阅的 `[startTime, endTime)` 内，有续费编号时按编号匹配，否则按约定结束时间。原订阅金额减去退订单的 `amount` 得到净额。若管理员在到期时或之后删除且退款为零，仅在续费编号非空、唯一匹配末期、约定结束时间与实例末期一致、退订时间等于不可用时间时，按原订单到期全额消费。正常提前退订按退订时间结束，否则实际截止取不可用时间和约定结束时间中较早者。用 `unavailableTime` 近似删除时间。时间统一为 UTC。
4. **结算和异常**。实例、租约、订单按 `DELETED`、`TERMINATED`、`SETTLED` 保存，投影版本为 0。按订单 ID 和用户核对成功的 CASH 和 POINTS 流水，兼容旧流水缺少订单类型。零元体验券和零元退订允许无流水。历史净额沿用旧系统消费口径，冻结成功的流水不能证明钱包最终扣款。合并退款后每笔订阅保留一行。重复续费编号、租期重叠、流水不符、退订无法唯一匹配等异常会隔离整份租约，避免期数或净额与明细不符。
5. **体验券**。独立扫描 `experience_coupon`，持有人无需有历史实例。保留券 ID、用户、名称、说明和 GPU 卡时，规则为 `TRIAL`、版本 1、仅首期 `INITIAL`。受限券的每种 GPU 都须匹配，不会降级为通用券。以创建时间作为生效时间，过期状态由 `AVAILABLE` 和原到期时间动态计算。已用券必须唯一匹配同用户的已付零元体验券订单，保留 `USED` 和原订单 ID，锁定与核销时间用订单创建时间近似。仅已用的永久券用 `9999-12-31 23:59:59 UTC` 表示无期限。已用券与对应订单一并隔离，缺失有效期的未用券不写入。

## 正式写入

正式切换前应让旧系统停止基础数据和租赁变更、发券和核销，避免跨库重复用券。两个数据库之间没有分布式事务。MongoDB 始终只需读取权限。MySQL 需查询集群 ID 和基础表，涉及历史数据时还需读取历史表。正式写入需相应的锁定读取权限和所选阶段目标表的插入权限。更正驱动版本、回填已有实例时，分别需要 `gpu_driver.version` 和 `instance_view.image_category_id` 的更新权限。只有**显式使用完整的 `--apply`** 才会写入。

```sh
# 核对基础数据报告后，提交第一阶段
uv run --script scripts/migrate.py --stage base --apply

# 另行执行历史预检查并核对报告后，提交第二阶段
uv run --script scripts/migrate.py --stage history --apply
```

脚本重新从 MongoDB 主节点取数并重新匹配，不使用旧报告作输入。源异常按整组隔离，其他候选可以写入。除上述驱动版本更正和镜像分类回填外，目标端仅插入缺少的行，已有记录的迁移字段完全一致则跳过。目标同主键字段冲突、同一租约已有额外订单或同一订单绑定其他券时整批停止。

分阶段执行时，每个阶段独立提交一个 InnoDB 事务。历史阶段失败会回滚本次历史写入，已提交的基础数据保持不变。**省略 `--stage` 直接使用 `--apply` 会在同一事务中提交全部 14 张表的变更。**

提交前回读比对本阶段的目标行，复读源基础数据。涉及历史数据时还会逐租约核对订阅笔数和净额，并复读源业务数据。校验失败、源数据变化或写入异常时回滚当前事务。若提交时连接中断，可对同一阶段重新 dry-run 核对目标状态。已在新系统使用或锁定的券出现冲突时，须先核对业务状态，不能按旧状态覆盖。
