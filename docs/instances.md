# 创建实例

`POST /api/v1/instances`，请求头使用 `Content-Type: application/json`。
用户接口将认证身份的 `authentication.name` 写入 `CreateInstanceParam.userId`。客户端可以省略 `userId`，传入的值也会被忽略。
`local` 使用 `X-TEST-USERID`，其他环境使用 Bearer JWT，详见 [接口认证](running.md#接口认证)。

内部服务在 `/iapi/v1/instances` 下使用相同的子路径和请求体。创建、详情和变更操作须通过查询参数 `userId` 指定实例所有者，例如 `POST /iapi/v1/instances?userId={userId}`；列表查询的 `userId` 可选。
实例删除、QoS 历史和当前记录查询仅供内部服务调用。

```json
{
  "name": "gpu-instance-01",
  "flavorId": "demo-flavor-t4",
  "imageCategoryId": "demo-category-ubuntu",
  "hypervisorType": "demo-hv-t4",
  "hostname": "demo-gpu-01",
  "regionId": "demo-region"
}
```

上例中仅 `hostname` 可选，其余字段必填，各字段最多 255 个字符。`flavorId`、`imageCategoryId`、
`hypervisorType` 是本地数据库中的 ID。区域、镜像分类、规格和宿主机类型必须启用。

查询规格使用 `GET /api/v1/flavors?hypervisorTypeId={id}`，唯一的查询参数 `hypervisorTypeId` 必填。列表只返回该类型下已启用且 `gpus` 不超过单台 `ACTIVE` 宿主机最大剩余 GPU 数的规格。该类型无可用 GPU 时，上限为 0。
查询已启用规格的价格使用 `GET /api/v1/flavors/{flavorId}/price`。规格已停用或不存在时，接口返回业务错误码 `10901`。响应中的 `pricingAt` 是查询时刻。四个租赁周期统一按这个时刻计价。以下为响应中的价格对象示例。

```json
{
  "pricingAt": "2027-01-01T17:00:00Z",
  "prices": {
    "HOUR":  {"originalPrice": 20.00, "discountPrice": 16.00, "appliedPrice": 14.00, "source": "TIME_SLOT"},
    "DAY":   {"originalPrice": 320.00, "discountPrice": 260.00, "appliedPrice": 260.00, "source": "DISCOUNT"},
    "WEEK":  {"originalPrice": 1600.00, "discountPrice": null, "appliedPrice": 1600.00, "source": "ORIGINAL"},
    "MONTH": {"originalPrice": null, "discountPrice": null, "appliedPrice": null, "source": null}
  }
}
```

各周期金额为整台实例购买一个周期的价格，单位为元。`originalPrice` 是原价，`discountPrice` 是默认折扣价，`appliedPrice` 是当前最低价。未配置的价格返回 `null`。不可购买时实际价格和来源均为 `null`。界面可直接展示 `prices.HOUR.appliedPrice` 等字段，无需再次乘以 GPU 数。查询不锁价，跨时段下单时会按购买请求的计价时刻重新匹配。
GPU 实例的租约报价为单卡周期价 × 显卡数量 × 租期数量，纯 CPU 实例按单实例周期价乘以租期数量计费，详见[租约计价规则](rentals.md#方案价格与配置)。

查询镜像分类列表使用 `GET /api/v1/image-categories?hypervisorTypeId={id}`。`hypervisorTypeId` 取自所选规格的 `hypervisorType`，缺失或空白时返回 HTTP 400。
列表和详情仅返回已启用的镜像分类。列表按所选宿主机类型和当前认证用户（`authentication.name`）筛选，`hypervisorTypes` 和 `userWhitelist` 各自为空时表示该项不限制。
分类详情通过 `GET /api/v1/image-categories/{id}` 查询。分类已停用或不存在时，详情接口返回业务错误码 `10801`。列表中的每个分类和分类详情都只包含 `id`、`name`、`distro` 和 `version`。
具体镜像的查询和维护统一使用内部接口 `/iapi/v1/images`，列表支持按 `regionId` 和 `imageCategoryId` 筛选。
内部接口 `GET /iapi/v1/image-categories` 无需查询参数，按名称、ID 升序返回所有镜像分类的完整配置，包括已停用的分类。
内部接口使用 `POST /iapi/v1/image-categories` 新增分类，使用 `PUT` 或 `DELETE /iapi/v1/image-categories/{id}` 修改或删除分类。
镜像分类的 `hypervisorTypes` 和 `userWhitelist` 分别限制宿主机类型 ID 和实例所有者的用户 ID。每个集合为空时，该项不限制。
Java 属性和接口 JSON 使用字符串集合，数据库在 `image_category.hypervisor_types`、`user_whitelist` 两个 `TEXT` 列中保存逗号分隔的 ID，
例如 `type-a,type-b`。ID 不允许包含逗号，空集合写为空字符串，数据库 `NULL` 也按空集合读取。
已有数据库在执行 `sql/migrations/add-image-category-config.sql` 后，执行 `sql/migrations/store-image-category-sets-as-strings.sql`，
将原宿主机类型关联和 JSON 用户白名单转换为字符串；新库直接使用当前建表 SQL。
类型未获允许时返回 `11725`，用户未获允许时返回 `11726`。
服务端按分类 ID 读取镜像，再筛选所选区域内已启用且配置了 OpenStack 镜像 ID 的镜像。GPU 实例按规格的 `gpuTypeId` 查找驱动 ID，
优先选择 `gpuDriverId` 匹配的镜像，再回退到 `gpuDriverId` 为 `null` 的通用镜像。非 GPU 实例和未配置驱动的 GPU 实例只使用通用镜像。
同优先级选创建时间最新的镜像。创建时间为空的镜像在同优先级内排最后，时间相同则按名称、ID 升序选择。
此规则也适用于新租约创建实例。
分类不存在时返回 `10801`，分类停用或没有可用且兼容的镜像时返回 `11703`。规格须属于所选区域并匹配请求的宿主机类型。
示例中的 ID 需要替换为已配置并启用的实际资源。

SSH 用户取自分类的 `defaultUser`，默认是 `ubuntu`，应使用镜像中已有的账号。`cloudInitTemplateSuffix` 为空时使用 `cloud_init.yaml.ftl`，
填 `kylin` 时使用 `cloud_init_kylin.yaml.ftl`。模板无法加载或 SSH 用户名格式无效时返回 `11707`。
创建规格保存选定的 SSH 用户和模板后缀，异步渲染使用保存的值。

OpenStack 资源关联 ID 统一使用 `os_` 数据库列名，Java 属性和 JSON 字段使用 `os...` 驼峰名，
例如 `os_project_id` / `osProjectId`、`os_parent_port_id` / `osParentPortId`。
此约定覆盖项目、网络、子网、路由、端口、QoS、安全组、Nova、Share 和端口转发的资源 ID，
也覆盖集群配置中的项目、域、角色及默认区域。`instanceId`、`hypervisorId`、`shareId`、
`regionId` 等本地业务引用沿用原名。创建规格保存选中的 `imageCategoryId`、本地 `imageId`、`imageName`，以及提交给 Nova 的 `osImageId` 和 `osFlavorId`。
新库使用当前建表 SQL；已有表先补齐之前的字段迁移（包括 `add-instance-port-qos.sql`），
再执行 `sql/migrations/prefix-openstack-reference-fields.sql` 统一改名。
该脚本仅修改关系表字段，开发阶段不提供旧 Actor 事件、快照或旧接口字段名的兼容转换。

`hostname` 可选，使用宿主机记录 `hypervisor_host.hostname` 的值。省略、传 `null` 或空白字符串时自动调度；
指定时去除首尾空白并按大小写精确匹配，只在匹配的主机上预留资源。
主机仍需满足请求的区域、宿主机类型、ACTIVE 状态及 CPU、内存、磁盘、GPU 资源要求；
指定主机不存在、不符合条件或预留被拒绝时，实例创建以 `INSTANCE_RESOURCE_UNAVAILABLE` 失败。
hostname 约束保存在创建事件的 `InstanceSpec` 中，重启恢复调度时继续生效。

服务端从规格读取 vCPU、内存（GB）、磁盘（GB）和 GPU 数量，使用镜像和规格对应的 OpenStack ID
提交 Actor 创建流程。调度候选宿主机限定在所选区域和宿主机类型内，
并且必须处于 ACTIVE 状态且有足够资源；指定 hostname 时，数据库在候选数量限制之前完成筛选，
调度器的 `HostnameFilter` 再校验匹配结果。
`SchedulerService` 直接实现 `HypervisorPlacement`：通过 `HypervisorHostRepo` 查询候选并完成筛选、排名，
通过 `HypervisorActor` 执行预留、确认、取消和释放。各筛选器和评分器统一使用
`HypervisorPlacement.ScheduleRequest`，调度不再经过额外的候选查询、预留调用或请求转换包装层。
实例工作流仍先持久化目标主机和预留 ID，再请求该主机预留资源；查询候选本身不产生预留。
GPU 请求采用堆叠调度：满足全部资源要求后，优先选择可用 GPU 数量最少的宿主机，
使本次分配后的 GPU 余量尽量小。可用数量为 `gpus - used_gpus - reserved_gpu`，包含创建中的预留占用。
例如请求 1 张 GPU 时，剩余 2 张的主机优先于剩余 8 张的主机；CPU、内存评分只在 GPU 余量相同时比较，
两者权重各为 0.5，最后按宿主机 ID 稳定排序。数据库在候选 `LIMIT` 前也先按可用 GPU 数量升序排序。
请求不需要 GPU 时，按 CPU、内存综合评分选择宿主机。
磁盘需求取规格的 `disk`，以 `diskGb` 随创建请求和调度请求传递；宿主机在维护状态下人工同步
OpenStack 数据，启用时先向 Actor 提交容量和基础占用。候选查询和 Actor 最终预留都会检查剩余磁盘，
预留、确认、取消和释放均同步更新资源计数，可用磁盘等于 `disk - used_disk - reserved_disk_gb`。

## 服务端默认配置

创建接口保持上述请求字段，存储和网络配置通过 `application.yaml` 的
`instance.creation` 配置。至少需要配置以下两个环境变量：

```text
INSTANCE_SHARE_TYPE=<实际的 Manila CEPHFS share type 名称或 ID>
MANILA_FS_NAME=<实际的 Ceph 文件系统名称>
```

其余配置及默认值：

| 配置 | 环境变量 | 默认值 |
| --- | --- | --- |
| `share-size` | `INSTANCE_SHARE_SIZE` | 100 GB |
| `dependency-poll-interval` | `INSTANCE_DEPENDENCY_POLL_INTERVAL` | 2 秒，查询 UserActor 的资源状态 |
| `forwarding-ports` | `INSTANCE_FORWARDING_PORTS` | `22,8888`，每个内部端口独立分配公网端口 |
| `max-user-forwardings` | `INSTANCE_MAX_USER_FORWARDINGS` | 10，每位用户跨实例的用户转发上限 |
| `network-cidr` | `INSTANCE_NETWORK_CIDR` | `10.0.0.0/16` |
| `network-dns` | `INSTANCE_NETWORK_DNS` | 空，使用网络服务默认值 |
| `network-gateway` | `INSTANCE_NETWORK_GATEWAY` | 空，由 Neutron 分配 |
| `segmentation-id` | `INSTANCE_SEGMENTATION_ID` | 100 |
| `parent-port-bandwidth-limit.max-mbps` | `INSTANCE_PARENT_PORT_MAX_MBPS` | 100 Mbit/s |
| `sub-port-bandwidth-limit.max-mbps` | `INSTANCE_SUB_PORT_MAX_MBPS` | 100 Mbit/s |
| `host-routes` | 在 YAML 中配置目标网段到下一跳的映射 | 空对象 |

每个用户在同一区域内复用同一个共享存储和私有网络。区域应预先配置好工作流所需的
LOCAL、SHARED 网络和 OpenStack 集群连接；CIDR、DNS、VLAN 和静态路由应匹配实际环境。
当前区域还需通过内部接口 `POST /iapi/v1/floating-ips` 创建或登记至少一个用于转发的浮动 IP，示例见
`http/floating-ip-api.http`。创建实例时按区域读取已登记且 `status=ENABLED` 的地址，按名称、业务 ID 排序，
将其业务 ID 作为候选列表随创建事件持久化；不会在 HTTP 请求期间调用 OpenStack 创建转发。
没有候选地址时返回业务错误 `11718`，不提交实例工作流。
新建或登记浮动 IP 时，先提交状态为 `DISABLED` 的登记记录，再发送 `EnableFloatingIp`，
持久化 `FloatingIpEnabled` 保存启用状态、身份和初始端口位图后返回。
`FloatingIpService.create()` 使用 `NOT_SUPPORTED` 暂停调用方事务，通过 `TransactionTemplate` 只为登记插入开启短事务，
提交成功后才调用 Actor；OpenStack 调用和等待 Actor 回复均在该事务之外。
登记插入或提交失败时不发送启用命令；启用失败或超时不回滚已提交的登记记录，可按登记业务 ID 调用启用接口重试。
超时不表示 Actor 未启用，已持久化的启用事件仍会更新读模型。
创建参数不再接收 `portMask`。`initOpenstack=true` 时新建地址并使用空占用启用；
`initOpenstack=false` 时，`osFloatingIpId` 必填，`floatingIp` 必须是单个 IPv4 或 IPv6 地址，域名填在可选的 `domain` 字段。参数无效时返回业务错误 `11803`。
服务端在手工登记和自动启用前通过 `OpenStackClient.listPortForwardingExternalPorts()`
查询该浮动 IP 的现有转发规则，提取公网端口列表传给 Actor 计算占用。
查询失败则中止登记和启用；初始记录及创建响应的 `portMask` 根据查询结果生成，只记录 10000–40000 内的占用。
内部 `enable(identity, externalPorts)` 和 `EnableFloatingIp.externalPorts` 使用非 null 的 `List<Integer>` 传递公网端口；无占用时传空列表，由 Actor 生成启用事件中的位图。
创建响应的 `status="ENABLED"` 表示 Actor 已确认启用；数据库 `status` 由投影异步更新，投影完成后地址才进入实例候选列表。
`FloatingIpState.status` 使用 `Status` 枚举统一表示 `DISABLED`、`ENABLED`、`DESTROYING`、`DESTROYED`，初始为 `DISABLED`。
启用和禁用事件分别切换到 `ENABLED`、`DISABLED`；销毁开始切换到 `DESTROYING`，远端拒绝或出现异常后回到 `DISABLED`，销毁完成后进入 `DESTROYED`。
销毁操作尚未返回结果时保持 `DESTROYING`，失败后允许重新请求销毁；不再分别保存启用和销毁布尔标记。
`PUT /iapi/v1/floating-ips/{id}/disable` 禁止受理新的 claim，已有创建、查询、删除和恢复继续处理，当前位图保留。
`PUT /iapi/v1/floating-ips/{id}/enable` 无请求体；服务端使用登记的区域、项目和 OpenStack 浮动 IP ID，
调用 `OpenStackClient.listPortForwardingExternalPorts()` 查询现有公网端口，再发送 `EnableFloatingIp`。查询失败不发送启用命令。
`FloatingIpState.portMask()` 将整数列表转换为 `BitSet`，登记和启用流程共用该方法。
Actor 已启用时重复请求直接返回成功，保留当前位图；禁用时才将查询到的公网端口转换为位图，与当前 `usedPorts` 做 OR 合并。
既有占用全部保留，查询结果为空也不清除端口位；启用操作只增加占用。位图不区分占用来源，
TCP/UDP 共用同一端口位，只记录 `10000–40000` 范围内的占用。
同步前由操作人员先禁用浮动 IP，确认没有在途创建、删除或恢复请求，再调用启用接口；端口查询由服务端完成。
无在途请求由人工保证，Actor 不自动等待或增加在途请求冲突校验。
启用和禁用接口在 Actor 确认处理完成后返回 HTTP `202`；需要改变状态时先持久化事件，读模型随后更新。`{id}` 是登记表业务 ID。
`DELETE /iapi/v1/floating-ips/{id}` 销毁已禁用且没有端口占用的浮动 IP，无请求体；受理后返回 HTTP `202`，不等待 OpenStack 删除完成。
Actor 仍处于启用、销毁中状态或 `usedPorts` 非空时直接拒绝销毁，返回业务错误 `11808`；被拒绝的请求不会查询或删除 OpenStack 资源，也不会等待当前销毁完成。
满足本地条件后先持久化 `FloatingIpDestructionStarted`，`onDestroy` 立即回复 `true` 确认受理，再通过 `OpenStackClient.deleteFloatingIp()` 异步检查并删除登记项目中的地址。
删除方法检查项目归属；OpenStack 仍有端口转发（包括分配范围外和登记前的规则）或绑定实例端口时拒绝删除，不清理这些资源。
删除调用统一使用 `deleteCleanupResource()`；Neutron 返回或抛出 `409` 时均按拒绝处理，方法返回 `false`。其端口转发占用检查见[端口转发实现](https://github.com/openstack/neutron/blob/master/neutron/services/portforwarding/pf_plugin.py)。
远端拒绝或出现异常时持久化 `FloatingIpDestructionFailed`，结束本次销毁并恢复为 `DISABLED`，可再次调用销毁接口。
资源已经不存在或删除返回、抛出 `404` 均视为成功，其他异常继续向上传递；成功后持久化 `FloatingIpDestroyed` 并进入 `DESTROYED`。
销毁未成功的异步结果统一通过内部 `DestructionFailed` 消息交给 `onDestructionFailed`；`error` 为 `null` 表示明确拒绝，
`error` 非空时记录异常日志；两种情况都持久化失败事件，Actor 和读模型均恢复为 `DISABLED`。
异步结果消息不再携带 `replyTo`，完成、拒绝或失败时均不再次回复调用方；已销毁时重复请求及从未初始化的 Actor 均直接确认成功，不执行删除。
若等待 Actor 受理确认失败或超时，接口返回业务错误 `11809`，调用方应查询当前状态，不能据此判断销毁是否已开始。
销毁不会自动清理端口或改写 claim 历史。已有端口需先完成各自的清理流程；Actor 位图中的登记占用也会阻止销毁。
销毁期间禁止启用和创建转发，claim 查询及删除返回 `IN_PROGRESS`；销毁成功后返回 `DELETED`。
仍处于销毁中时，外部重复请求被拒绝且不能重新启用；失败事件持久化后恢复禁用状态，允许再次请求销毁。
Actor 在销毁结果尚未持久化时重启，恢复到 `DESTROYING` 后继续删除地址，不恢复转发创建或删除；已记录失败的销毁由调用方重试。
`GET /iapi/v1/floating-ips/{id}/status` 读取 `floating_ip.status`，成功时返回 HTTP `200`。响应的 `result` 为 `DISABLED`、`ENABLED`、`DESTROYING` 或 `DESTROYED`。
新登记记录的初始值为 `DISABLED`。启用、禁用或销毁请求受理后，查询可能暂时返回上一次投影的状态。销毁后可继续轮询，直到读到 `DESTROYED`。如果已观察到 `DESTROYING`，随后回到 `DISABLED` 表示销毁失败。
无登记记录时返回业务错误 `11804`，状态查询失败返回 `11810`。销毁后数据库保留登记记录和版本号，状态接口仍可查询该记录，资源候选列表会排除它。
Actor 直接按区域和浮动 IP ID 启动并恢复日志，不使用 `withStash` 等待启用。
禁用时提交新 claim 立即返回 `REJECTED`；相同 claim 的重复提交返回已有状态，查询和清理已有 claim 正常进行。
从未启用的 Actor 没有 claim，查询或协调返回 `NOT_FOUND`，删除按无资源处理并立即完成。
调用方必须先等待启用成功再创建转发；普通调用不查询 OpenStack 身份，也不隐式发送启用命令。
内部端口默认是 SSH `22` 和 JupyterLab `8888`；配置必须是包含 `22`、无重复的 `1–65535` 端口列表。
每个实例先创建一个专属安全组。每个转发的 FIP claim 就绪后，工作流放行相应内部端口的 IPv4 TCP/UDP 入站流量，来源为 `0.0.0.0/0`。
父端口和子端口创建时开启 port security，并只绑定该专属安全组；出站沿用 Neutron 新建安全组的默认规则。
安全组由实例工作流管理，FloatingIpActor 只负责公网端口分配和 TCP/UDP 转发。
端口转发通过 `ForwardingKind` 区分 `SYSTEM` 和 `USER`：实例创建时配置的全部转发均为 `SYSTEM`，
包括默认的 `22`、`8888`；实例创建完成后通过管理 API 新增的转发为 `USER`。
系统转发不支持单独删除，只能随整个实例删除；用户转发可以单独创建和删除。

实例的父端口和子端口各自绑定一个专用 QoS policy。OpenStack 端口创建方法内部先查询或创建
QoS policy，按需补建限速规则，再通过端口创建请求的 `qos_policy_id` 完成绑定，Actor 无需单独编排 QoS 创建和绑定。
创建和恢复查询结果通过 `PreparedNetwork.parentQos`、`subQos` 保存各端口的 `osPolicyId`、
`osIngressRuleId`、`osEgressRuleId` 和请求目标 `bandwidthLimit`，随 `NetworkPrepared` 一次持久化，并写入 `instance_view`；目标限速不代表重新读取到的实际规则参数。
准备时不限速则不新建规则，已有规则仍保留并记录 ID；没有对应规则时 ID 为 NULL，policy ID 始终保留，后续子端口和 Trunk 创建沿用前序 QoS 记录。
创建 Command 的 `spec.network.parentPortBandwidthLimit` 和 `spec.network.subPortBandwidthLimit`
分别携带父、子端口限速，随实例创建事件持久化；恢复时沿用提交时的值。
服务层直接使用以上配置中的 `PortBandwidthLimit` 作为这两个参数，直接发送 `CreateInstance` 命令的调用方可以逐实例传入不同限速：

```java
NetworkRequirement network = new NetworkRequirement(segmentationId, userNetworkSpec,
    PortBandwidthLimit.fromMaxMbps(100),   // 父端口：100 Mbit/s，派生突发 20 Mbit
    PortBandwidthLimit.fromMaxMbps(1000)); // 子端口：1000 Mbit/s，派生突发 200 Mbit
// 将 network 传入 InstanceSpec，再通过 CreateInstance 命令提交。
```

有限速时，每个端口按同一组参数补建缺失的 ingress、egress 规则。配置、API、Actor 模型和业务数据库统一使用整数 M：
`maxMbps` 表示 Mbit/s，`maxBurstMbits` 表示 Mbit；本项目约定 `1 M = 1024 K`，父子端口速率分别配置。
仅在调用 OpenStack 的边界将两个值乘以 1024，分别写入 Neutron 原有的 `max_kbps` 和 `max_burst_kbps` 字段，远端仍使用 K 单位。
规则字段和方向见 [OpenStack 带宽限速规则 API](https://docs.openstack.org/api-ref/network/v2/index.html#create-bandwidth-limit-rule)。
`PortBandwidthLimit` 只保存 `maxMbps`，其值须为 `0..2097151` 范围内的整数；`maxMbps = 0` 表示不创建限速规则。
父子端口的默认配置直接绑定 `PortBandwidthLimit`，只接受 `max-mbps`；上表 QoS 默认值以正式 YAML 为准，YAML 配置覆盖 Java 类内默认值，环境变量可继续覆盖。
实例创建和过期重置直接读取配置中的 `PortBandwidthLimit`，公开 QoS 更新先按下文规则将请求速率向下取整为 20 M 的整数倍，内部 QoS 更新使用请求原值，再通过 `PortBandwidthLimit.fromMaxMbps(int)` 构造限速对象；访问 `maxBurstMbits()` 时按对象中的 `maxMbps / 5` 计算 20% 的突发额度，按整数 M 向下取整。通用限速对象的计算示例为 `100 → 20`、`12 → 2`、`0 → 0`；默认配置和 Actor 模型不做 20 M 取整。
运行时限速对象及 Actor 事件、快照中的限速对象只保存 `maxMbps`，不保存突发额度；历史记录和实例投影仍写入并返回派生的突发值。默认配置和 HTTP 请求均不再单独指定突发额度。排查空 policy 时先检查 `maxMbps` 是否为 0。
调整默认配置影响之后提交的实例和之后触发的过期重置；创建中的工作流继续使用创建事件中持久化的限速值。
运行中实例的限速通过下文 QoS 管理 API 修改，修改意图和结果独立持久化，重启不从当前默认配置取值。
准备时按方向直接复用已有规则，即使带宽或突发值与请求不同也不修改；需要调整已有速率时使用 QoS 管理 API。
工作流按操作标记查找资源；人工触发实例删除后，先删除端口，再清理对应 QoS，包括未绑定端口的残留 policy。

## 创建流程与恢复

所有业务 Actor 的注册和引用获取统一由 `PekkoRuntime` 管理，提供 `hypervisorActor`、
`instanceActor`、`userActor` 和 `floatingIpActor` 四个入口。
`PekkoConfig` 在 Spring 单例构造完成后统一注册实体并启动投影，避免 Runtime 与调用服务形成循环依赖。
`SchedulerService`、`UserResources` 和 `FloatingIpForwardings` 通过 Runtime 获取引用，再发送各自的业务命令。
运行时配置的读取方法集中在 `PekkoRuntime.Config` 内部类中，通过 `PekkoRuntime.getConfig()` 访问。
`HypervisorActor` 创建时传入 `HypervisorSettings`，预留结果保留时长和清理间隔由 Runtime
读取 `cloud.reservation` 配置后组装，Actor 内部通过 settings 使用。
宿主机、实例、用户资源和浮动 IP 的 Actor ask 共用 `cloud.ask-timeout`（默认 3 秒），通过 `PekkoRuntime.getConfig().getAskTimeout()` 获取。

`cloud.instance.actor-idle-timeout` 仅控制 `InstanceWorkflowActor` 的空闲回收时间，默认 `30m`，可用环境变量 `INSTANCE_ACTOR_IDLE_TIMEOUT` 覆盖，时长必须为正。
Pekko 只用经分片投递的消息刷新空闲计时。实例内部的轮询定时器和异步回调不会刷新计时，设置时应为 Nova 和 SSH 检查预留足够时间。

`InstanceService` 完成参数和本地资源校验后，构造包含实例所有者 `userId`、原始 Share 和网络规格的 `InstanceSpec`，
通过 `PekkoRuntime.instanceActor(instanceId)` 直接 ask `CreateInstance`。
依赖准备完成前，`ShareRequirement.shareId`、实例状态中的 `shareId` 及 `instance_view.share_id` 均为空，不使用占位 ID。
创建请求等待 Actor 受理时使用 `cloud.ask-timeout`。用户及内部实例查询直接读取数据库投影。
InstanceActor 持久化 `InstanceCreationRequested` 和 `SchedulingStarted`，进入 `SCHEDULING` 并立即回复受理；
`SchedulingStarted` 保存 `reservationId`，其值继续使用 `instanceId`，调度、预留及恢复直接读取状态中的同一 ID。
此阶段仅根据区域、宿主机类型和 CPU、内存、磁盘、GPU 规格查询、排序候选宿主机，不发送资源预留命令。
调度结果统一通过 `SchedulingCompleted` 返回，携带 generation、请求 token、候选结果和失败信息。
每个 `HypervisorPlacement.Candidate` 同时携带宿主机 ID 和 hostname，直接复用候选查询中的名称。
结果处理先校验 `SCHEDULING` 阶段、generation 和 token，再清除在途请求标识，忽略不匹配的迟到或重复回调。
调度异常、缺少结果或没有候选主机时，实例创建以 `INSTANCE_RESOURCE_UNAVAILABLE` 失败。内部诊断信息记录具体原因。
选定候选后先持久化 `HypervisorReservationStarted`，记录当前宿主机的 ID、hostname 和剩余候选，沿用状态中的预留 ID，
进入 `RESERVING_RESOURCES` 后才向该宿主机发送预留命令。
`InstanceWorkflowState.hostname` 保存当前候选的实际名称，`remainingHypervisors` 为每个剩余候选保存 ID 和 hostname；
候选切换时一起更新当前 ID 和名称，恢复时沿用已持久化的值，`InstanceSpec.hostname` 仍只表示创建请求中的可选筛选条件。
本次候选状态和事件结构沿用开发阶段约定，不提供旧事件或快照的兼容转换。
收到明确的 `UNAVAILABLE` 才选择下一候选，仍须先持久化新的预留目标再发送命令；
`UNKNOWN` 表示预留结果未确认，保留同一宿主机和预留 ID 重试，不切换宿主机，避免同时占用多台宿主机的资源。
首次请求之外的最大重试次数由 `src/main/resources/application.conf` 中的 `cloud.instance.reservation.max-retries` 配置，默认 `3`，间隔为 `cloud.instance.poll.initial-delay`；异常或缺少结果也按 `UNKNOWN` 处理。
Runtime 的 `Config` 读取该配置并传入 `InstanceWorkflowSettings.maxResourceReservationRetries`，负数在 `InstanceWorkflowSettings` 初始化时被拒绝。
达到配置上限后结果仍为 `UNKNOWN` 时记录 `INSTANCE_RESOURCE_UNAVAILABLE` 并进入 `FAILED`，停止重试，保留宿主机和预留 ID，等待显式删除。配置为 `0` 时，首次请求结果为 `UNKNOWN` 即按此流程失败。
重试次数由 `RetryResourceReservation` 和 `ResourceReservationCompleted` 传递，不持久化；切换候选宿主机或 Actor 恢复时从 0 重新计数。
宿主机不可用或资源不足时，HypervisorActor 先持久化 `ReservationRejected` 再回复拒绝；
拒绝记录保留期间，同一预留 ID 的后续请求返回 `RESERVATION_UNAVAILABLE`，不再分配资源。
因此先前结果未知的迟到预留请求不会在实例已切换到另一候选后又占用原宿主机。
候选耗尽或预留被明确拒绝时进入 `FAILED`，不启动依赖和实例专属资源的创建。
预留成功后持久化包含宿主机 ID 和 hostname 的 `HypervisorSelected` 及 `DependencyPreparationStarted`，清空剩余候选，
进入 `PREPARING_DEPENDENCIES` 后异步调用 `InstanceDependencyPreparer.prepare()`，准备用户项目、检查区域 SHARED 网络，
再等待系统 Share 和用户网络就绪。准备器依次调用 `createProject()`、`createShare()`、`createNetwork()`，其中 `createShare()` 接收 `SYSTEM` 类型的规格。
创建请求持久化后即返回当前状态，首次受理为 `IN_PROGRESS`，已有资源直接返回其当前状态。
仅当创建或查询返回 `IN_PROGRESS` 时，准备器才按 `dependency-poll-interval` 轮询。项目和网络分别使用 `getProject()` 和 `getNetwork()`，
系统 Share 每次都按用户和区域调用 `getSystemShare(userId, regionId)`。创建回复为 `IN_PROGRESS` 时，即使未返回 `shareId` 也可轮询。
任一依赖返回 `READY` 时继续下一步，返回 `NOT_FOUND`、`FAILED` 或 `REJECTED` 时立即结束准备，实例创建失败。
依赖准备没有整体截止时间，每次创建和查询 ask 的超时由 `cloud.ask-timeout` 控制。项目、系统 Share 或网络的任一次创建或查询抛出异常（包括 `TimeoutException`）时，
本次实例依赖准备立即失败。正常创建和重启恢复遵循相同规则。
结果统一通过 `DependencyPreparationCompleted` 命令回到 InstanceActor，携带 generation、请求 token、依赖结果和失败信息。
结果处理先校验 `PREPARING_DEPENDENCIES` 阶段、generation 和 token，再清除在途请求标识；不匹配的迟到或重复回调直接忽略。
依赖资源准备失败或没有返回依赖结果时记录 `INSTANCE_PREPARATION_FAILED`。内部诊断信息保留异常类型和原始业务数字码。创建配置无效时记录 `INSTANCE_OPERATION_FAILED`。
成功后持久化 `DependenciesPrepared`，保存项目 ID、系统 Share 的 `READY` 回复中的逻辑 `shareId`、访问数据和父子网络/子网 ID，
再创建专属安全组，随后进入网络准备阶段，依次创建父端口、子端口和 Trunk。
原始请求规格保持不变，重复请求仍按原始规格判断幂等。
准备失败直接持久化实例 `FAILED` 及失败码，用户级依赖资源继续保留。
若 Actor 恢复时仍处于 `SCHEDULING`，通过 `startScheduling()` 使用原请求重新查询、排序候选，此阶段尚未发送预留命令。
若处于 `RESERVING_RESOURCES`，通过 `requestResourceReservation()` 使用已持久化的宿主机和预留 ID 重新提交预留，
已受理的相同预留幂等返回，结果仍不明确时在同一宿主机上按 `cloud.instance.reservation.max-retries` 配置上限重试，耗尽后失败；只有明确不可用才按已保存的候选顺序推进。
这样即使预留成功后回复丢失或应用重启，也不会因重新调度而遗留另一台宿主机的预留；进入后续阶段后不再调度。
若仍处于 `PREPARING_DEPENDENCIES`，保留选定的宿主机和资源预留，通过 `requestDependencies()` 使用原始规格重新执行准备器：
同规格创建命令直接复用已有 `READY` 资源，只有回复 `IN_PROGRESS` 的资源才继续查询。恢复时系统 Share 同样按用户和区域轮询。
项目、网络或 Share 已失败时，新的同规格创建命令会重新发起对应资源的创建。
当前 `pekko.cluster.sharding.remember-entities = off`，应用启动不会主动唤醒所有历史实例。
实例 Actor 在收到面向该实例的工作流消息后恢复，准备器的创建和查询消息会唤醒对应 UserActor。
这些资源由 UserActor 持久化管理：`projects` 以 OpenStack `clusterId` 为 key，
同一用户在同一集群的多个区域复用一个项目；用户网络按 `regionId` 复用。
Share 状态按逻辑 `shareId` 保存。UserActor 按区域和应用类型复用 Share，每个用户在每个区域最多创建一个 `SYSTEM` Share 和一个 `USER` Share。
实例依赖准备只创建或复用 `SYSTEM` Share，不会选取用户通过 API 创建的 `USER` Share。

UserActor 根据持久化的资源状态判断创建进度。资源处于 `CREATING` 时，同规格请求只返回当前状态，不会再次调用 OpenStack。
每次收到 `RecoveryCompleted`，UserActor 都在 `recoverState` 中取消定时器，生成新的 UUID 作为 `recoveryToken`，再按持久化状态继续工作。
同一恢复周期内，项目、网络、Share 和清理共用这个 token。它只保存在 Actor 内存中，不写入事件或快照。

发起异步操作时，Actor 捕获当前 `recoveryToken`，成功和失败回调都带回该值。轮询消息和清理阶段完成消息也携带发送时的 token。
UserActor 在分派内部消息前先校验 token，丢弃恢复前的回调和定时器消息。
同一恢复周期内，Actor 按资源 ID 和当前阶段处理结果。同一资源的操作串行推进，失败后收到重试请求才重新发起操作。
重试沿用当前 `recoveryToken`，它无法区分同一恢复周期内对同一资源的两次请求。

清理优先于资源创建。清理进行中只调用 `recoverCleanup`，清理失败时等待外部重试。
未发起清理或清理已完成时，Actor 只恢复处于 `CREATING` 的项目、网络和 Share，沿用已保存的规格和已确认的资源 ID。
恢复时不向自身发送创建命令，也不重复写入创建事件。`READY` 保持不变，`FAILED` 等待新的同规格创建请求。

UserActor 调用 `createProjectWithAdminRole()`，先在集群配置的默认 Domain 中按名称查询项目，
存在则复用，不存在才创建，然后授予管理员角色，全部成功后才标记 `READY`。
`CreateProject` 先通过 `ProjectStateChanged(UserProjectState project)` 持久化完整的 `CREATING` 状态，再异步调用 OpenStack。
结果通过 `ProjectReady` 或 `ProjectFailed` 命令回到 Actor。Actor 用同一事件类型记录带有 OpenStack 项目 ID 的 `READY` 状态，或带有失败原因的 `FAILED` 状态。
项目处于 `CREATING` 或 `READY` 时，同名创建命令只返回当前状态。名称不同的请求会被拒绝。
Actor 不保存调用方的等待列表。
已有项目为 `FAILED` 时，同名 `CreateProject` 会清除失败信息并启动重试。
Actor 持久化重试后的完整 `CREATING` 状态，立即回复 `IN_PROGRESS`，重新执行幂等创建。
项目创建流程等待 OpenStack 调用结果，成功记录 `READY`，调用失败记录 `FAILED`，不设置创建截止时间。
恢复时，`executeProject` 使用已保存的集群 ID 和项目名称，按 Domain 和名称查找并复用项目，缺失时才创建，然后完成管理员授权。
Actor 校验 `recoveryToken` 后，按 `clusterId` 查找项目，仅在项目仍处于 `CREATING` 时接受创建结果。
项目投影写入 `user_cluster_project`，主键为 `(user_id, cluster_id)`，建表定义见 `sql/read-model.sql`。
用户网络使用 `NetworkStateChanged(UserNetworkState network)` 持久化完整状态。`CreateNetwork` 先记录 `CREATING`，再调用
`createUserNetwork()`，依次校验 LOCAL 网络、创建用户网络、子网、路由和路由接口。
每条网络状态事件都记录 `clusterId`，网络按 `regionId` 复用；
已有网络只接受相同集群和相同规格的创建命令。
全部成功后，`NetworkReady` 命令触发 Actor 持久化带有资源 ID 的 `READY` 状态。
调用失败时，`NetworkFailed` 命令触发 Actor 持久化带有失败原因的 `FAILED` 状态。调用方通过 `getNetwork()` 查询结果。
首次 `createNetwork()` 在创建意图持久化后立即返回。网络处于 `CREATING` 或 `READY` 时，同规格创建命令只返回当前状态。
已有网络为 `FAILED` 时，同规格 `CreateNetwork` 会清除失败信息，并持久化重试后的完整 `CREATING` 状态。
Actor 立即回复 `IN_PROGRESS`，再执行幂等创建。
重试要求原 OpenStack 项目仍为 `READY`，不允许切换项目。
恢复时，`executeNetwork` 使用已保存的网络规格和 `osProjectId` 继续创建。
Actor 校验 `recoveryToken` 后，按 `regionId` 查找网络，仅在网络仍处于 `CREATING` 时接受创建结果。
客户端按项目和名称分别查找已有网络、子网、路由，校验网络的归属和可见性。
路由接口按路由和子网查找，缺失时才创建。复用前会校验接口所属的项目、网络和设备类型。查到多个匹配资源时直接失败。
网络创建流程等待 OpenStack 调用结果，不设置业务截止时间。
网络资源 ID 在整个网络就绪时一次持久化。调用失败后，流程不自动回滚，可能留下部分已创建的远端资源。后续重试由同规格创建请求触发。

Share 的应用类型由 `ShareKind` 区分。`SYSTEM` 用于实例依赖，`USER` 由用户通过 API 创建。两者都属于对应的 UserActor。
用户接口从认证身份取得所有者，内部接口通过必填查询参数 `userId` 指定所有者。两组接口共用创建请求体和响应结构。

| 操作 | 用户接口 | 内部接口 |
| --- | --- | --- |
| 创建共享存储 | `POST /api/v1/shares` | `POST /iapi/v1/shares?userId={userId}` |
| 查询共享存储详情 | `GET /api/v1/shares/{shareId}` | `GET /iapi/v1/shares/{shareId}?userId={userId}` |
| 查询共享存储列表 | — | `GET /iapi/v1/shares`，可按 `userId`、`regionId`、`kind`、`phase` 筛选 |

创建时提交以下 JSON 请求体。

```json
{
  "regionId": "<区域 ID>",
  "size": 100,
  "shareType": "<Manila CEPHFS Share Type>"
}
```

创建接口固定使用 `USER` 类型和 `CEPHFS` 协议，`size` 为正整数，单位为 GiB。
创建请求不接收 `shareId`，由 UserActor 内部生成并随响应返回。
在同一区域重复提交相同规格时，接口返回同一 `USER` Share 的 ID。已有 Share 的规格与请求不一致时，UserActor 拒绝创建。
接口先准备该区域所属集群的用户项目，再提交 Share 创建命令，受理后返回 HTTP `202`；
Share 的实际创建和访问授权异步进行，使用返回的逻辑 `shareId` 查询进度。
查询接口按所有者 ID 和 `shareId` 读取 `user_region_share`。记录尚未投影、不存在或属于其他用户时，查询返回业务 `code = 404`。
用户 Share 独立保存，实例创建继续复用该用户在区域内的系统 Share。
创建与查询返回 `ShareView`，包含 `shareId`、`userId`、`regionId`、`kind`、`phase`、规格、
`osShareId`、`exportLocationPath` 和失败原因；不返回 `accessKey`。查询成功使用 HTTP `200`。

Share 的创建和访问授权都由 Manila 异步完成，流程只保留三种状态：

```text
CREATING → READY
    └──→ FAILED
FAILED ──同规格 CreateShare──→ CREATING
```

`ShareSpec.kind` 是必填的应用类型，`shareType` 表示 Manila 的存储类型，两者分别保存。
规格还包含区域、项目 ID、容量和协议。系统 Share 的 Manila 名称为 `veryai:sys:<token>`，用户 Share 的名称为 `veryai:user:<token>`。
`token` 由用户 ID 和逻辑 Share ID 生成，重试和恢复沿用同一名称。两种 Share 的描述均与各自的名称相同。

CephX 授权、Share 投影和实例准备器统一使用格式为 `veryai_<UUID>` 的访问用户名。该 UUID 由 `userId` 和 `regionId` 确定。
同一用户在同一区域的 `SYSTEM` 和 `USER` Share 使用同一用户名。
实例准备器将系统 Share 的用户名、资源 ID、导出路径和 access key 保存到 `PreparedShare`。
cloud-init 使用其中的 `accessTo` 和 access key 挂载系统 Share。

`CreateShare` 只携带规格和回复地址。UserActor 按区域和应用类型查找已有记录。
首次创建时生成 UUID 作为逻辑 `shareId`，同规格的后续请求复用该 ID。
已有记录处于 `CREATING` 或 `READY` 时直接返回当前状态，处于 `FAILED` 时允许同规格重试。规格不同则拒绝请求。
UserActor 用 `ShareStateChanged(UserShareState share)` 保存每次变更后的完整 Share 状态。
首次创建时，先持久化带逻辑 ID 和规格的 `CREATING` 状态，再回复 `IN_PROGRESS` 并异步调用 Manila。
Manila 返回 `osShareId` 后，Actor 写入一条状态事件。轮询确认 Share 为 `AVAILABLE` 且取得非管理员专用的
export location ID 和路径后，再写入一条状态事件，然后提交 CephX 授权。取得访问规则 ID 时也单独写入状态事件。
这些中间步骤分别保存已确认的资源字段，阶段均为 `CREATING`。
访问规则变为 `ACTIVE` 且取得 access key 时，Actor 持久化带凭据的 `READY` 状态。
调用错误或远端返回失败时，Actor 持久化 `FAILED` 状态、失败原因及已确认的资源 ID。
已知逻辑 ID 时，调用 `getShare(userId, shareId)` 查询。也可直接调用 `getSystemShare(userId, regionId)` 查询该用户在指定区域的 `SYSTEM` Share，查无记录时返回 `NOT_FOUND`。
处于 `FAILED` 的 Share 收到同规格 `CreateShare` 时，UserActor 持久化重试后的完整 `CREATING` 状态。
此次事件沿用逻辑 `shareId` 和规格，保留已确认的 Manila Share、导出位置、授权规则 ID 和导出路径，
清空 access key 和失败信息。Actor 回复 `IN_PROGRESS` 后从首个未完成步骤继续，复用已确认的资源。

等待阶段统一通过单次定时器查询：首次查询、恢复后的查询和阶段切换后的查询，
均先等待 `share.poll-interval`（默认 2 秒）。正常轮询在查询完成后，若资源尚未就绪或暂不可见（404），
再安排下一次单次定时器；本次查询完成到下一次查询之间等待 `share.poll-interval`，其他调用错误直接失败。
`PollShare` 携带从 1 开始的 `attempt`，仅由定时器触发查询；`ShareExportChecked`、`ShareAccessChecked`
透传本次尝试次数。资源尚未就绪时，结果处理器安排 `attempt + 1` 的下一轮。等待期间和未就绪的查询都不写日志，取得有效资源字段时才持久化新的 Share 状态。
等待导出位置和等待访问授权两个阶段各最多执行 15 次轮询，404 和其他未就绪结果都计入次数。
第 16 次 `PollShare` 触发时直接持久化 `FAILED` 状态，将未就绪的阶段写入失败原因，并取消轮询定时器。
进入新的轮询阶段、失败重试或 Actor 恢复时，从第 1 次开始；尝试次数只随消息传递，不持久化。

恢复时，`recoverState` 将每个处于 `CREATING` 的 `UserShareState` 直接传给 `advanceShare`。
它沿用原 `shareId`，根据已持久化的字段从首个未完成步骤继续。后续步骤由异步结果和单次定时器推进。

| 已持久化字段 | 下一步 |
| --- | --- |
| 缺少 `osShareId` | 按项目 ID 和名称精确查找 Share，缺失时创建 |
| 已有 Share ID，但缺少 `osExportLocationId` 或 `exportLocationPath` | 查询 Share 和 export location，未就绪时继续轮询 |
| 已有 Share 和完整 export location，但缺少 `osGrantAccessId` | 按 Share、访问类型和用户名查找授权，缺失时创建 |
| Share、export location 和访问规则 ID 均完整 | 查询访问规则，等待 `ACTIVE` 和 access key |

新建 CephX 授权时请求 `RW` 权限。复用已有授权时，客户端按表中条件匹配，未额外校验权限级别。
查找 Share 或授权时，若有多个匹配结果，流程直接失败。
Share 的定时器、轮询命令和异步回调均使用 `shareId` 定位，同一区域的系统 Share 和用户 Share 独立推进。
Share 集合在事件和快照中以 `shareId` 为键保存。
`PollShare` 和异步回调都要通过 `recoveryToken` 和 `CREATING` 阶段校验。各步骤还会检查已保存的资源字段。
恢复前的轮询结果不会消耗新一轮的查询次数，也不会覆盖新定时器。
Share 流程等待 OpenStack 调用结果，不设置业务超时或截止时间；异步资源尚未就绪时按上述尝试次数上限轮询。
Share 创建失败后不执行自动回滚。

创建前查询已有资源用于恢复和复用；OpenStack 查询与创建不是一个原子操作。
`recoveryToken` 只能过滤 Actor 收到的旧消息，无法取消 OpenStack 已受理的请求。若旧请求在恢复时仍由远端执行，仍可能发生并发创建。
发现多个匹配资源时流程会记录失败，保留资源供核对。

Share、用户网络和路由的投影见下方“用户资源读模型”。
接口失败或单个实例失败不会删除这些共享资源。
InstanceActor 包含以下主要阶段：

```text
SCHEDULING → RESERVING_RESOURCES → PREPARING_DEPENDENCIES → PREPARING_SECURITY_GROUP
  → PREPARING_NETWORK
  → PREPARING_FORWARDING → PROVISIONING → CONFIRMING → ACTIVE
任一创建阶段失败 → FAILED
ACTIVE / FAILED / DELETE_FAILED → 外部发送 DeleteInstance → DELETING_NOVA → DELETING_FORWARDINGS
  → DELETING_NETWORK → DELETING_SECURITY_GROUP → CANCELLING_RESERVATION
  → RELEASING_ALLOCATION → DELETED
任一删除阶段检查次数耗尽 → DELETE_FAILED
```

HTTP 创建流程在网络就绪后进入 `PREPARING_FORWARDING`，依次完成 22、8888 两个内部端口的映射。
每个内部端口使用独立的 UUID claim ID，分配一个 `10000–40000`
范围内的公网端口，同时创建 TCP/UDP 转发，目标为实例父端口的 IPv4 地址。
每个端口分别按候选顺序尝试浮动 IP；分配前确认地址无效或端口耗尽时可切换到下一个候选。
候选列表 `floatingIpIds` 保存 `floating_ip.id`，实例创建、查询、删除和恢复均通过此内部 ID 定位 FIP Actor。
系统转发初始化使用创建实例时保存的候选列表。创建用户转发时，服务按实例所在区域重新查询可用浮动 IP，
将有序且去重的业务 ID 列表传入 `CreateInstanceForwarding`。工作流受理后将这份列表保存到转发状态，供候选切换和恢复使用。
两个端口可能落在不同浮动 IP 上，调用方应分别使用查询结果中的地址和公网端口。
`InstanceForwardingWorkflow` 统一处理转发创建、删除、候选切换、轮询、恢复和安全组规则维护，直接依赖 `FloatingIpForwardings` 和 `OpenStackClient`。
命令和结果在实例 Actor 的同一邮箱中处理，事件仍写入原实例日志。
用户管理使用 `CreateInstanceForwarding`、`DeleteInstanceForwarding`，不再携带 `instanceInitialization`、`scope` 或实例阶段的 generation。
系统转发初始化、实例转发清理及对应阶段恢复统一通过内部 `ReconcileInstanceForwardings` 检查并推进当前阶段：
初始化时逐个准备系统端口，清理时按 claim ID 顺序逐条删除转发并检查是否全部完成；删除失败由 `CheckDeletion` 定时重试。
两类入口只共用转发执行逻辑，用户操作的受理、拒绝和回复不参与实例创建、删除编排。
创建先持久化 `ForwardingCreationRequested`，再按 claim ID 提交创建和查询。
FIP 返回有效的 `READY` 后，处理器补建该内部端口缺失的 TCP、UDP 入站规则，再持久化 `ForwardingCreated`。
明确失败则持久化 `ForwardingCreationFailed`，转发状态同时保存失败代码和原因。
创建或查询 FIP claim 的 ask 同步异常、异步失败保留原始异常类型和信息，通过 `ForwardingStatusCompleted.failure` 传回并记录日志。
这类异常表示结果不确定，继续查询当前浮动 IP 上的原 claim，不据此记录创建失败或切换候选；查询明确返回 `NOT_FOUND` 时仍使用原 claim ID 和规格重提创建。
转发结果校验和安全组规则操作继续按原有规则区分明确失败与可重试异常。
转发创建结果或删除成功持久化后发送 `ReconcileInstanceForwardings`。命令的 `generation` 和 `stateVersion` 分别取自当时的 `pollingGeneration` 和 `stateVersion`，实例主流程校验两者仍一致后再推进。
转发删除失败只持久化结果并取消该转发的查询定时器，由主流程已有的 `CheckDeletion` 安排后续重试，不发送立即推进命令。
系统端口全部 `READY` 后才持久化 `NovaCreationStarted` 并进入 `PROVISIONING`；系统端口失败由主流程记录实例创建失败。
用户端口创建完成或失败只更新转发状态。
实例状态以 `claimId` 为键保存当前转发 `forwardingStates`，每个 `InstanceForwardingState` 同时保存生命周期和可空的 `InstanceForwardingResources resources`。
实例视图使用的 SSH 和 Jupyter 浮动 IP、域名和公网端口保存在 `connectionEndpoints` 中，删除转发后仍保留最后确认的值。
`InstanceForwardingResources` 仅保存 `osFloatingIpId`、浮动 IP 地址、域名、公网端口以及 TCP/UDP 规则 ID。
`claimId`、`internalPort`、`kind` 由 `InstanceForwardingState` 保存，内部 `floatingIpId` 由候选列表与当前索引确定；FIP 返回结果的标识和规格在接收时校验。
创建就绪前 `resources` 为空，`ForwardingCreated` 携带含资源的就绪状态；删除中和删除失败时保留已确认资源，切换候选浮动 IP 时清空资源。
命令、回调和删除直接按 `claimId` 定位；内部端口保留为转发属性，创建前按内部端口检查占用，初始化和 SSH 检查也按内部端口查找。
尚未发起请求的系统端口直接读取 `InstanceSpec.forwarding`，不创建占位状态。删除完成后移除该 claim，释放相应端口；同一端口重新创建时使用新的 `claimId`。
转发状态直接保存 claim、候选浮动 IP、阶段和代次；`kind` 区分系统初始化和用户管理流程。当前结构用于开发阶段，不提供旧格式转发事件及实例快照的兼容转换。
`osFloatingIpId` 由 FIP Actor 返回并保存在 `InstanceForwardingState.resources` 中，转发操作通过内部 `floatingIpId` 和 `claimId` 发起。
创建受理前校验 `forwarding` 必须存在且包含内部端口 `22`，不满足时直接拒绝，不记录创建事件。
正常创建和恢复在网络准备完成后均进入 `PREPARING_FORWARDING`；各阶段使用第一步已选定的宿主机。
转发阶段不设置整体等待超时，保留轮询以等待异步创建完成。
重启后沿用已持久化的候选、claim ID、内部端口和已完成映射，对仍处于 `CREATING` 的转发直接调用 `requestCreation(..., true)` 提交创建。
`FloatingIpActor.onCreate` 对相同 claim ID 和规格返回已有 claim 或保留结果；没有记录时才按正常校验受理创建，已完成端口不会重建。
转发结果与实例阶段分别持久化；恢复时重新检查已保存的转发状态，即使进程在结果写入后、阶段推进前中断，也能继续进入下一阶段或记录原失败。

FloatingIpActor 的实体 key 为 `floating_ip.id`，通过 `PekkoRuntime.floatingIpActor(floatingIpId)` 获取。
`FloatingIpIdentity` 持久化内部 `floatingIpId`，以及 OpenStack 调用所需的区域、项目和 `osFloatingIpId`。
FloatingIpActor 的 claim 状态为 `CREATING`、`READY`、`FAILED`、`DELETING`、`DELETE_FAILED`、`DELETED`。
创建失败使用 `FAILED`，删除失败使用 `DELETE_FAILED`，不再保存 `paused` 标记。
`CreatePortForwarding` 根据 Actor 当前总位图 `usedPorts` 选择端口，将 `ForwardingCreationRequested` 和
`ForwardingPortAllocated` 一起持久化，然后返回 `IN_PROGRESS` 并立即调用 `OpenStackClient.createPortForwardings()`；
端口耗尽时持久化创建和失败事件并返回 `FAILED`，不调用 OpenStack。
不再保存 `order` 或通过全局 `Drive` 排队，不同 claim 的 OpenStack 异步操作可以并行执行。
创建不调用 `prepareForwardingTarget`，也没有内部端口预留 ask；分配端口只依据本地位图。
`executeCreation()` 在一次异步操作中查询并复用已有 TCP、UDP 规则，按协议补建缺失规则；整套流程成功发送 `ForwardingReady` 并持久化
`ForwardingBecameReady`，失败发送 `ForwardingFailed` 并持久化 `ForwardingCreationFailed`。
`onReady` 和 `onFailed` 只记录结果，不发起删除。
Actor 不再逐协议保存创建阶段，也不记录查询尝试次数。
端口选择和预留均在 Actor 内串行处理，使用最新位图，避免不同 claim 分配到同一端口。
每次分配从 `10000–40000` 内随机位置开始向后查找，到末尾仍未找到时从范围起点继续查找；
位图中已占用的端口会跳过，整个范围都已占用才返回端口耗尽。恢复已有预留时沿用原端口。
每个 claim 分别跟踪当前操作标识，同一 claim 不会同时发起创建和删除；回调仅清除自己的操作标识，
其他 claim 的回调以及重启前的迟到回调不会使当前操作失效。
异步结果直接发送携带 token 的 `ForwardingReady`、`ForwardingFailed`、`DeletionCompleted` 或 `DeletionFailed`。
各处理方法先校验并清除匹配的 token，再校验 generation 和阶段、记录对应业务事件。
恢复调用生成新 token；就绪结果不完整时直接记录创建失败，避免重复消费同一次回调的 token。
端口预留沿用本次创建的 generation，统一由最终结果完成该操作。

`createPortForwardings()` 先校验浮动 IP 存在且属于请求项目，再以 `internal_port_id=spec.osInternalPortId()` 过滤转发列表，
按 claim 和协议对应的操作标识查找并校验 TCP、UDP 规则，补建缺失协议。
相同 claim 和规格的重复调用复用已有规则 ID；上次只完成一种协议时，重试只补建另一种协议。
创建事件不保存截止时间，SDK 方法和 Actor 均不额外设置创建超时；底层 HTTP 超时仍按 SDK 配置执行。
规则描述中的操作标识为 `veryai:pf:<claimId>:<protocol>`，协议为 `TCP` 或 `UDP`，供正常创建和恢复时定位资源。
`signalHandler` 收到 `RecoveryCompleted` 后通过 `recoverState → recoverClaim` 按持久化状态分流。
`CREATING` 复用 `executeCreation → OpenStackClient.createPortForwardings()` 恢复，沿用已持久化的 claim、规格和公网端口，
与正常创建使用同一套项目归属校验、规则查询和补建逻辑。
恢复先按 `internal_port_id` 查询一次当前浮动 IP 中目标 Neutron 端口的转发列表，按 claim 和协议对应的操作标识定位 TCP、UDP，
校验公网端口、内部端口、目标 Neutron 端口、固定 IP、协议和规则 ID。
两条规则均存在时直接复用并返回就绪；只存在一条时只补建另一条，都不存在时才创建两条。
两种协议均完成校验后才补建；操作标识重复、参数不一致或规则 ID 缺失时进入 `FAILED` 并保留端口，等待核对。
恢复沿用已预留端口、不增加创建超时；结果通过同一套 Ready/Failed 消息和事件记录。
`DELETING` 复用 `executeDeletion → OpenStackClient.deletePortForwardings()` 恢复，沿用已持久化的 claim、规格和资源，
与正常删除使用同一套项目归属校验、规则查询和幂等删除逻辑。
按持久化的 TCP、UDP 规则 ID 逐条查询；ID 缺失时先以 `internal_port_id` 过滤列表，再按 claim、协议操作标识定位，
校验公网端口、内部端口、目标端口、固定 IP、协议和规则 ID 后继续删除，已不存在的跳过。
两条规则均确认删除后通过 `ForwardingDeleted` 释放端口并更新投影，失败则通过 `ForwardingDeletionFailed` 进入 `DELETE_FAILED`。
恢复不增加超时；操作标识重复或规格不匹配时保留端口，等待外部核对。
禁用浮动 IP 不阻止已受理创建、删除的恢复，也不阻止外部删除命令。
中断前已在远端创建但尚未持久化结果的规则，也能通过操作标识发现并复用。
恢复只处理 `CREATING` 和 `DELETING`；`FAILED`、`DELETE_FAILED` 不会自动重试。

删除使用 `ForwardingDeletionStarted`、`ForwardingDeleted` 和 `ForwardingDeletionFailed`
分别记录开始、完成和失败。
FIP Actor 统一使用 `DeletePortForwarding` 按 `claimId` 删除，不区分转发类型或调用场景。
实例 Actor 只接受用户转发的单条删除请求；
实例整体清理使用同一删除命令清理两种类型。已开始但因重启中断的删除恢复时复用相同的删除入口。
删除通过独立的命令和事件执行。`CREATING` 状态拒绝删除并返回 `REJECTED`，
不写事件、不记录删除意图，也不改变创建状态；调用方需在创建进入 `READY` 或 `FAILED` 后重新发送删除命令。
因此不再保存删除意图字段；重启后仍按 `CREATING` 恢复创建。
实例删除和删除恢复均从 `forwardingStates` 取得系统与用户转发，复用逐条删除流程，
使用每条记录的内部 `floatingIpId` 和 `claimId` 调用 `delete` 和 `get`。
删除返回 `DELETED` 后还需完成该内部端口的专属安全组规则清理；返回 `IN_PROGRESS` 后通过 `get` 继续查询，
查询仍为 `IN_PROGRESS` 只等待，`READY`、`FAILED`、`NOT_FOUND` 时重新提交删除并确认结果。
`DELETE_FAILED` 持久化为单条删除失败，实例清理仅重试未完成的记录。
列表为空时直接完成该步骤；全部转发及其专属规则清理完成后才持久化 `InstanceForwardingsDeleted` 并进入 `DELETING_NETWORK`。
系统转发清理已就绪的映射和当前已开始创建的 claim。用户转发清理 `forwardingStates` 中登记的全部用户转发。
因此用户创建失败或未保存远端资源 ID 时，仍能按已持久化的转发标识清理可能存在的 claim。
创建结果尚未返回的系统或用户转发也保留内部 `floatingIpId`，删除和恢复无需重新查询数据库确定 Actor。
外部对尚未创建的 claim 发送单个删除命令时，FloatingIpActor 同样记录 `ForwardingDeleted`，
在 `outcomes` 中保存已删除标记，阻止保留期内的迟到创建，不调用 OpenStack，也不改变端口位图。
FloatingIpActor 不再提供实例级批量删除命令，也不保存实例级取消记录。
同一 claim 已有删除请求在执行时，重复删除只返回当前进度，不并发提交删除。
转发的安全组规则清理由 `deleteInstanceForwardingAccess()` 执行，保留项目归属、操作标记和规则精确匹配校验。
规则删除统一使用 `deleteCleanupResource()`，404 视为已删除，其他异常继续向上传递。

`deletePortForwardings()` 支持重复调用：按已保存的 TCP/UDP 规则 ID 先查询规则详情，校验操作标识和规格后才调用删除接口。
方法返回 `CompletionStage<Void>`，正常完成即确认删除；Actor 根据异常发送 `DeletionCompleted` 或 `DeletionFailed`，不再判断布尔结果。
规则 ID 缺失时以 `internal_port_id=spec.osInternalPortId()` 查询当前浮动 IP 的转发列表，
按 claim、协议对应的操作标识定位并校验，补齐待删除的规则 ID。
查询返回空或 404 时直接视为已删除；删除统一使用 `deleteCleanupResource()`，删除成功或返回、抛出 404 均视为完成，其他失败继续向上传递。
浮动 IP 已不存在，或归属校验后查询转发列表返回 404 时，也视为完成；删除后不复查，操作标识重复或规格不匹配则失败。
上次只删除一种协议时，重试跳过已不存在的规则并继续删除另一种协议。
两条规则都删除完成后，通过 `ForwardingDeleted` 直接清除该 claim 的端口位，不再区分占用来源。
因此创建成功但响应未持久化的规则，也可由外部触发的删除流程发现并清理。
删除流程不额外设置超时，事件和 claim 不保存删除截止时间；Actor 直接等待 OpenStackClient 的异步结果，
底层 HTTP 超时仍按 SDK 配置执行。删除失败后进入 `DELETE_FAILED`，保留资源、端口占用和失败原因；
外部再次发送删除命令时，通过 `ForwardingDeletionStarted` 回到 `DELETING` 并重试。
应用重启时，`DELETING` claim 自动恢复删除，`DELETE_FAILED` 等待外部命令。
删除完成后进入 `DELETED`；创建失败时保留 `FAILED`、失败原因和已占用端口，等待外部决定是否删除。

`claims` 仅保留仍需处理的完整记录。端口耗尽等未分配资源的失败，以及确认删除完成的 claim，
立即移入精简的 `outcomes`，仅保存 `FAILED`／`DELETED`、失败原因和完成时间。
`claims` 不保留 `DELETED` 或未占用端口的 `FAILED`；`onCreate` 检查重复服务时直接匹配全部 claim 的
`instanceId`、`osInternalPortId` 和 `internalPort`，匹配即拒绝创建。
对于 `claims` 中的记录，`onDelete` 拒绝 `CREATING` 后只需检查在途操作；有在途操作时返回当前进度，
否则记录 `ForwardingDeletionStarted` 并执行删除。
`FloatingIpState.updated()` 只更新 claim；`allocated()` 保存已分配的 claim 并直接置位，
创建命令计算事件位图和应用 `ForwardingPortAllocated` 事件均使用该分配方法。
公网端口范围由 `FloatingIpActor.availablePort()` 保证，事件重放沿用已持久化的端口。
`creationFailed()` 按是否持有端口直接保留失败 claim 或移入 `outcomes`，保留已有端口位图。
同一浮动 IP 的每个公网端口由单个 claim 独占；`deleted()` 直接移除 claim、清除其已预留的端口位并写入删除结果，
无需遍历其他 claim。删除流程已拒绝 `CREATING`，进入 `deleted()` 的现存 claim 必定持有端口，可直接清位；
claim 不存在时不修改位图。
失败和删除直接构造最终状态，普通状态更新不再承担端口分配和释放。
`ForwardingSpec` 使用 record 默认构造方法，`kind` 非空、标识字段非空且非空白以及 `internalPort` 在 `1–65535` 范围内均由调用方保证。
`CreatePortForwarding` 的 `claimId` 非空且非空白、`replyTo` 非空由调用方保证，保留接收 `ForwardingSpec` 的重载构造方法。
`DeletePortForwarding` 和 `GetPortForwarding` 使用 record 默认构造方法，`claimId` 非空且非空白、`replyTo` 非空由调用方保证。
`ForwardingClaim` 使用 record 默认构造方法，`floatingIpId` 非空且非空白、`spec`、`phase` 和 `resources` 非空均由调用方保证。
`ForwardingOutcome.from()` 直接转换终态记录，调用方保证传入不持有端口的 `FAILED` 或 `DELETED` claim。
`ForwardingOutcome` 使用 record 默认构造方法，终态约束和 `completedAt` 非空均由调用方保证。
仍在 `claims` 中的记录通过完整 `ForwardingSpec` 校验重复创建，相同 claim ID 携带不同参数会被拒绝。
仍占用端口或处于创建、就绪、删除中的 claim 不会被清理，`DELETE_FAILED` 保留完整记录等待重试。
进入 `outcomes` 后，保留期内按相同 `claimId` 查询或重复创建均返回原终态，不再比较请求参数，终态回复的 `claim` 为 `null`。
尚未创建就收到删除命令的 claim 也保存在 `outcomes` 中；迟到的创建请求返回 `DELETED`，不会发起 OpenStack 创建。
已压缩的无资源失败结果收到删除命令时，也通过 `ForwardingDeleted` 转为 `DELETED`，保留失败原因。

`cloud.fip.outcome-retention` 默认 `24h`，`outcome-cleanup-interval` 默认 `10m`。
Actor 恢复后立即检查一次，之后定期将过期记录 ID 持久化为 `ForwardingOutcomesCleaned` 再移除。
`claims` 与 `outcomes` 中的 `claimId` 互斥；`expiredOutcomes()` 仅按 `completedAt <= cutoff` 筛选过期结果。
完成时间来自事件，事件重放不会重新开始保留期，重复查询或重复删除也不会延长已删除结果的保留期。
过期清理后查询返回 `NOT_FOUND`，旧 claim ID 不再保证幂等；保留期应覆盖调用方可能重试的时间范围。
清理终态记录不改变 `portmask`，不发起 OpenStack 删除，也不删除 journal 历史事件，已有 projection 可以继续消费。

创建失败统一返回 `FAILED`，删除失败返回 `DELETE_FAILED`；超时或响应丢失等结果仍保留已占用端口，等待外部核对或清理。
不提供显式恢复命令；重启恢复继续 `CREATING`、`DELETING`，已失败的操作不会重新执行。
失败资源由外部删除命令清理；删除失败后通过再次发送删除命令重试。
实例创建阶段的系统转发失败且仍持有端口时，实例工作流进入 `FAILED`，不切换浮动 IP，也不自动发送删除命令。
人工发送 `DeleteInstance` 后，实例删除流程才向 FloatingIpActor 发送外部删除命令。
只有没有占用端口的失败才允许继续尝试其他候选。

Cloud-init 显式指定 JupyterLab 的 `ServerApp.port=8888`、`ServerApp.port_retries=0`，
使监听端口与转发目标保持一致；端口占用时不会自动改用其他端口。
参数定义见 [Jupyter Server 配置文档](https://jupyter-server.readthedocs.io/en/stable/other/full-config.html#ServerApp.port)。
`forwarding-ports` 配置转发目标和安全组放行端口，镜像中的 SSH/JupyterLab 服务仍须监听对应内部端口。

依赖就绪后先持久化 `SecurityGroupPreparationStarted`，再调用 `prepareInstanceSecurityGroup()`
按项目 ID 和名称查询实例专属安全组。查到唯一同名组且描述匹配时复用其 ID，未找到时创建，
同名组有多个或描述不匹配时失败。安全组就绪后持久化 `SecurityGroupPrepared`，记录安全组 ID，再开始创建端口。失败使用
`InstanceProvisioningFailed` 记录失败原因并进入 `FAILED`，不重新提交失败的安全组创建流程。
安全组名称和描述统一为 `veryai:sg:{instanceId}`。重启处于 `PREPARING_SECURITY_GROUP` 时直接调用 `startSecurityGroupPreparation()`，
复用正常创建的 `prepareInstanceSecurityGroup()` 请求和 `SecurityGroupPreparationCompleted` 结果处理，按相同条件查找并复用安全组，缺失时创建。
准备阶段直接等待异步调用结果，不设置业务截止时间。
恢复中的查找与创建并非原子操作，旧请求在远端继续执行时仍可能出现重复创建窗口。

父端口、子端口和 Trunk 统一在一个网络准备阶段创建：

| 阶段 | 创建意图事件 | 就绪事件 | OpenStack 调用 |
| --- | --- | --- | --- |
| `PREPARING_NETWORK` | `NetworkPreparationStarted` | `NetworkPrepared` | 调用 `prepareInstanceNetwork()`，依次查询并补齐父子端口、QoS、子端口专属浮动 IP 和 Trunk |

Actor 通过 `requestNetwork()` 调用 `OpenStackClient.prepareInstanceNetwork()`，
由客户端顺序编排父端口 → 子端口 → Trunk；中间资源在链内传递，全部成功后才发送 `NetworkPreparationCompleted`。
整个网络准备使用一个请求标识，阶段、执行代次及请求标识共同过滤迟到结果。
Actor 重启或停止后，先前启动的网络创建或恢复仍可能继续执行后续 OpenStack 调用。
成功后一起持久化 `NetworkPrepared` 和 `ForwardingPreparationStarted`，再启动端口转发创建。
重启处于 `PREPARING_NETWORK` 时直接调用 `requestNetwork()`，复用正常创建的 `NetworkPreparationCompleted` 结果处理并持久化。

OpenStackClient 的 `prepareInstanceNetwork()` 依次调用 `prepareInstanceParentPort()`、
`prepareInstanceSubPort()` 和 `prepareInstanceTrunk()`。
三个方法均按项目和原操作标识查询并复用已有资源，只补齐缺失部分。
父端口负责端口及 QoS，子端口负责端口、QoS 和专属浮动 IP，Trunk 负责父子端口的 VLAN 组合。
相同操作标识和规格的重复调用沿用已有资源 ID；整组资源已经就绪时不重新创建。
父子端口均先按项目和名称查询或创建 QoS policy，有限速时补齐缺失方向的带宽规则，再按项目和端口名称查询端口，存在直接复用，缺失才创建。
按项目和名称查询或创建的 policy 不再重复校验项目和名称，仍检查创建结果非空及策略 ID。
QoS 准备按方向复用已有规则，有限速且缺失时才创建；创建遇到 409 时重新查找目标方向，仍缺失则抛出原异常。
创建返回须非空，已有规则和返回规则不再重复校验内容；`PreparedPortQos` 直接记录两个方向的规则 ID 和请求目标，不额外检查完整性或在末尾重复查询。
端口查询共用 `findInstancePort()`，使用 `project_id` 和 `name` 过滤；复用端口时不再核对网络、MAC、安全组或 QoS 绑定。
父子端口均从目标子网取固定 IP，缺少可用 IP 时失败；子端口随后以 `project_id` 和 `port_id` 查询专属浮动 IP，存在直接复用，缺失才创建。
浮动 IP 创建遇到 409 时按相同项目和子端口 ID 重查，查到即复用；创建返回须非空，查询和创建结果均须有 ID 和地址，不再按描述过滤或核对返回内容的项目、外部网络和端口绑定。
已有 Trunk 按项目和名称查询后直接复用其 ID，名称使用原操作标记；缺失时才一次创建携带父端口、子端口及 VLAN 的 Trunk，创建返回须非空。
Trunk 创建遇到 409 时重新查询，存在即复用；准备流程不检查已有 Trunk 的绑定，也不补挂子端口。
私有 `findInstanceTrunk()` 供准备和删除流程使用，以 `project_id` 和 `name`（原操作标记）过滤并直接使用查询结果，返回唯一结果或 `null`，匹配多个时失败。
正常创建和恢复共用准备方法，成功后执行下一步；调用异常或缺少结果时持久化 `FAILED`，保留资源等待人工删除。
安全组和网络准备均不安排阶段轮询；重启恢复由 Actor 重新调用正常请求，生成新 token，使用原阶段和 generation 校验回调，忽略旧请求的迟到结果。
网络恢复通过 `prepareInstanceNetwork()` 复用同一条父端口 → 子端口 → Trunk 准备链，不再提供单独的网络资源恢复方法。
端口、浮动 IP 或 Trunk 查询匹配多个资源时明确失败。

`NetworkPreparationStarted` 先持久化空的网络资源记录，确保网络准备中途失败后仍能进入网络清理。
`NetworkPrepared` 一次保存父端口 ID、MAC、固定 IP、父子端口 QoS policy/规则 ID，
子端口 ID、固定 IP、浮动 IP ID 和地址，以及 Trunk ID。
状态查询和数据库投影在整组网络资源就绪后一次更新，准备过程中保持 `PREPARING_NETWORK`。
中途失败或重启时，父子端口、QoS 和 Trunk 通过同一实例操作标识查询，未持久化的子端口浮动 IP 通过已发现子端口的项目和 ID 查询；人工删除沿用这些查找方式清理部分资源。
子端口浮动 IP 从用户路由出口对应的 `LOCAL` 网络分配，依赖准备时将该网络 ID 保存到
`NetworkRequirement.osSubFloatingNetworkId`，重启后继续使用同一网络。
分配时指定子端口 ID 和固定 IP，在描述中写入实例操作标识供追踪，后续查询不依赖描述；取得浮动 IP 的 ID 和地址后继续准备 Trunk，
整条网络创建链成功后持久化 `NetworkPrepared`。
内部实例详情的顶层字段 `osSubFloatingNetworkId`、`osSubFloatingIpId`、`subFloatingIpAddress` 对应 `instance_view` 的
`os_sub_floating_network_id`、`os_sub_floating_ip_id`、`sub_floating_ip_address`。
该地址属于实例网络资源，父端口的 22、8888 转发继续使用原有候选浮动 IP。
网络准备不设置等待截止时间，当前步骤成功后才执行下一步。
实例在 `PROVISIONING` 阶段提交 Nova 创建请求，随后轮询 VM 状态和 SSH 连通性。
`InstanceLaunchPreparer` 独立负责 cloud-init 参数组装、通过 `CloudInitRenderer` 渲染模板，以及组装 `CreateServerRequest`，
异步返回准备好的请求；模板渲染沿用虚拟线程，参数准备和渲染失败仍包装为提交前失败。
`CreateServerRequest.hostname` 直接使用状态中已持久化的 hostname；`OpenStackClient.createServer()` 校验名称非空后传给 Nova，
不再根据宿主机 ID 查询 `hypervisor_host`，目标区域与集群的校验继续保留。
`createServer()` 先按目标区域、项目和固定名称 `veryai_<instanceId>` 分页查询，与 `findInstanceServer()` 共用名称生成和查找逻辑。
Nova 的 [`name` 查询参数](https://docs.openstack.org/api-guide/compute/server_concepts.html) 支持正则匹配，查询时转义名称并添加首尾锚点，返回结果再核对项目和完整名称，不依赖 metadata 中的操作标识。
`CreateServerRequest` 不包含 `operationId`。`OpenStackClient.createServer()` 直接将实例 ID 和请求 ID 写入 Nova metadata 的 `veryai_instance_id` 和 `veryai_request_id`，`InstanceSpec` 和 `CreateServerRequest` 均无需传递 metadata。
查到唯一匹配实例时直接返回其当前状态；完整查询确认不存在后才提交创建。查询异常、分页异常或多个匹配结果均直接失败，不继续创建。
查询与创建并非原子操作，该检查复用已可见的实例，不能保证并发请求在远端只创建一次。
`InstanceWorkflowActor` 衔接 Nova 提交，处理 generation、请求 token、异步回调和持久化状态推进。
`NovaCreationStarted` 仅携带实例 ID 和开始时间，将时间保存为 `provisioningStartedAt`；该时间非空表示已持久化 Nova 创建意图，失败和删除阶段继续保留。
`NovaServerCreated` 记录已观察到的实例 ID 和 Nova 状态。轮询时只有资源 ID、Nova 状态或工作流阶段发生变化才持久化事件。
创建请求异常或未返回实例时，直接持久化 `InstanceProvisioningFailed` 并进入 `FAILED`，保留资源等待人工删除。
`requestProvisioningCheck()` 在已有实例 ID 时按 ID 查询，缺少实例 ID 时使用固定名称查找实例，
正常轮询和重启恢复共用这条查询链，不重新提交 Nova 创建。
`cloud.instance.provisioning.max-poll-attempts` 限制 `PROVISIONING`、重启和重建各自的检查总次数，默认 `60`，包含首次检查，必须大于 0。
`PekkoRuntime.Config.getInstanceProvisioningMaxPollAttempts()` 读取该配置并传入 `InstanceWorkflowSettings.maxProvisioningPollAttempts`，非正数在 settings 初始化时被拒绝。
`CheckProvisioning` 和 `ProvisioningChecked` 传递从 1 开始的 attempt，计数不写入领域事件或持久化状态；每次实际 Nova 查询计一次，`ACTIVE` 后同轮 SSH 检查不额外计数。
暂时查询错误和尚未就绪的结果均消耗次数；等待在途请求时重新安排同一次检查，不递增 attempt。
最后一次检查成功仍正常推进。达到上限仍未就绪时记录 `INSTANCE_CREATE_TIMEOUT` 并进入 `FAILED`，保存该轮已观察到的 Nova 状态和资源，取消创建定时器，保留资源等待显式删除。

每轮先查询 Nova 状态，返回 `ACTIVE` 后在同一轮探测 SSH。如果 SSH 暂未连通且检查次数尚未耗尽，投影会记录 Nova 状态为 `ACTIVE`，实例阶段仍为 `PROVISIONING`。
`InstanceSshChecker` 通过 `forwardingResourcesByInternalPort(22)` 读取对应转发状态中的 `resources`，
使用对应的 `floatingIp:externalPort` 和创建规格中的 SSH 用户名调用 `SSHValidator`，
不连接浮动 IP 的固定 `22` 端口，也不使用子端口独立分配的浮动 IP。
探测在虚拟线程中执行，连接和读取超时各设为 5 秒，不阻塞 Actor。
SSH 握手后的认证拒绝也视为连通，不使用实例密码登录；这一步不验证账号凭据或 cloud-init 是否全部完成。
连接暂时不通且未达到检查次数上限时保持 `PROVISIONING`，下一轮重新查询 VM 状态。此时实例仍在创建中，删除请求会被拒绝。
缺少内部端口 `22` 的转发、公网地址、TCP 规则 ID，或 SSH 探测抛出异常时，记录 `SSH_CHECK_FAILED`，
保留资源等待人工删除。检查成功后持久化独立的 `SshConnectivityVerified`，
进入 `CONFIRMING`，资源预留确认成功后才进入 `ACTIVE`；投影同步这些阶段。
确认结果统一通过 `ConfirmCompleted` 返回，携带 generation、请求 token、retryCount 和 `ReservationResult`；异常或空结果归为 `UNKNOWN`。
结果处理先校验 `CONFIRMING` 阶段、generation 和 token，再清除在途请求标识，忽略不匹配的迟到或重复回调。
`SUCCEEDED` 持久化 `ReservationConfirmedForInstance` 和 `InstanceActivated`。`REJECTED` 以 `INSTANCE_RESOURCE_UNAVAILABLE` 失败。
`UNKNOWN` 通过 `RetryConfirm` 定时器按 `cloud.instance.poll.initial-delay` 重试，正常创建和恢复共用 `startConfirm()` 及结果处理。
确认的最大重试次数由 `cloud.instance.confirm.max-retries` 独立配置，默认 `3`，表示首次确认之外最多重试 3 次；配置为 `0` 时不重试。
`PekkoRuntime.Config.getInstanceConfirmMaxRetries()` 读取该配置并传入 `InstanceWorkflowSettings.maxConfirmationRetries`，负数在 settings 初始化时被拒绝。
达到上限后结果仍为 `UNKNOWN` 时记录 `INSTANCE_RESOURCE_UNAVAILABLE` 并进入 `FAILED`，保留已创建资源和预留信息，等待显式删除。
`RetryConfirm` 和 `ConfirmCompleted` 传递重试次数，首次为 0，不持久化；Actor 恢复时从 0 重新计数。
重启处于 `PROVISIONING` 时，直接调用 `requestProvisioningCheck()`，attempt 从 1 重新计数；先查询 VM 状态，再按相同条件探测已保存的 SSH 转发目标，结果通过 `ProvisioningChecked` 处理。

实例端口/QoS/Trunk 和 Nova 的创建意图先持久化，再调用 OpenStack。
Actor 恢复时仍处于 `PREPARING_NETWORK`，通过 `requestNetwork()` 调用 `prepareInstanceNetwork()`，沿用先准备 QoS、再按项目和名称复用或创建父子端口的顺序，随后准备子端口浮动 IP 和 Trunk；
恢复时已有 Trunk 直接复用，缺失才按父子端口及 VLAN 创建；整组就绪后持久化 `NetworkPrepared` 并进入端口转发准备。
子端口恢复同样以 `project_id` 和 `port_id` 查询浮动 IP，存在即复用，缺失才创建；
多个匹配结果或返回结果缺少 ID、地址时失败。
安全组和网络恢复沿用正常创建的失败处理，暂时连接故障、OpenStack 5xx、限流或资源校验失败都会记录准备失败，不再由独立恢复流程安排重试。
查找与创建并非原子操作，旧请求在远端继续执行时仍可能产生重复资源，不能保证远端恰好创建一次。
重复资源会被明确拒绝并保留，供人工核对。
Nova 恢复仍只查询，不重新发送创建请求。尚未保存服务器 ID 且按项目和固定名称未查到实例时，
记录 `INSTANCE_CREATE_UNCONFIRMED` 并进入 `FAILED`。已保存服务器 ID 但查询返回 404 时，
记录 `INSTANCE_NOT_FOUND`。两种情况都保留资源与预留，等待人工核对后触发删除。
已找到且尚未就绪的 Nova 实例在检查次数上限内继续查询，明确返回 `ERROR` 时进入 `FAILED`；
暂时无法完成查询时在相同上限内重试，不提前释放资源。
查询被明确拒绝、固定名称匹配多个实例或查询结果结构异常时记录 `INSTANCE_STATUS_QUERY_FAILED` 并进入 `FAILED`。`408`、`429`、`5xx` 等暂时查询错误按上述检查次数上限继续轮询。

`RecoveryCompleted` 清除在途标识和定时器后，按持久化阶段重新进入正常请求或查询入口，复用原有结果处理、事件持久化和阶段推进。
调度、预留、依赖准备、安全组和网络准备直接复用对应请求；`PROVISIONING` 只恢复 Nova/SSH 检查，`CONFIRMING` 通过 `RetryConfirm` 单次定时器重新开始确认资源预留，重试次数从 0 计数。
端口转发和重启/重建操作委托各自工作流恢复，删除阶段复用正常删除流程；不再使用独立的恢复类、恢复命令或恢复定时器。
恢复重新生成请求 token，调度和确认结果也携带 generation 与 token；各结果处理器按阶段及请求标识过滤迟到回调，状态查询和重复受理仍正常响应。
恢复与正常流程使用相同的失败策略：调度、依赖准备及 SSH 探测异常记录失败；资源预留和确认结果未知时分别按 `cloud.instance.reservation.max-retries`、`cloud.instance.confirm.max-retries` 配置上限重试，耗尽后失败；Nova 暂时查询错误也计入 `cloud.instance.provisioning.max-poll-attempts` 上限。
恢复当前阶段时沿用原有资源操作标识，不额外设置恢复超时。
端口转发创建恢复直接复用 `requestCreation(..., true)`，使用原 claim ID 和规格重复提交，由 FIP Actor 返回已有状态或受理尚未创建的 claim。
claim 就绪后检查安全组规则并补齐缺失协议，即使重启前只创建了一条规则也能继续。
端口转发创建和删除恢复统一通过 `request(..., true)` 提交，删除分支直接复用 `requestDeletion(..., true)`，无需先查询 claim。
网络恢复查询并补齐整组网络资源，Nova 恢复只查询已有实例。
当前操作确认完成并持久化明确的就绪事件后，通过原结果处理器启动下一项尚未执行的操作。
Actor 通过 `invoke()` 将调用异步接口时同步抛出的异常转换为失败的 `CompletionStage`，再通过 `pipeToSelf` 返回原有结果命令；各阶段继续负责自己的失败分类和状态推进。

创建失败统一持久化 `InstanceProvisioningFailed`，保留失败原因以及 Nova、专属安全组、父子端口、
Trunk、QoS、子端口浮动 IP 和端口转发等已创建资源；端口创建失败时也不自动删除专用 QoS。
进入 `FAILED` 后停止实例创建的定时任务，忽略迟到的创建结果，重启恢复也不会发起删除。
已提交到其他 Actor 或 OpenStack 的请求可能继续完成，实例失败不会取消用户级项目、Share 或网络准备。
不再提供创建失败后自动清理的配置开关，也不会因为修改配置或重启应用而启动清理。

内部服务可通过 `DELETE /iapi/v1/instances/{instanceId}?userId={userId}` 删除运行中或处于 `FAILED`、`DELETE_FAILED` 的实例，服务层发送 `DeleteInstance`。
该入口允许对 `ACTIVE`、`FAILED` 实例开始删除，并允许 `DELETE_FAILED` 实例重试删除；创建中的实例会拒绝，业务错误码为 `11721`。
用户转发创建、删除、QoS 修改、重启或重建尚在进行时也拒绝实例删除，避免管理请求与资源清理同时执行。
`InstanceDeletionStarted` 持久化后进入 `DELETING_NOVA` 并返回 HTTP `202`，所有删除阶段及 `DELETED` 下的重复删除请求均幂等受理。
删除按以下六个阶段执行，当前阶段完成后先持久化明确的完成事件，再执行下一阶段：

| 当前阶段 | 完成事件 | 下一阶段 |
| --- | --- | --- |
| `DELETING_NOVA` | `NovaServerDeleted` | `DELETING_FORWARDINGS` |
| `DELETING_FORWARDINGS` | `InstanceForwardingsDeleted` | `DELETING_NETWORK` |
| `DELETING_NETWORK` | `InstanceNetworkDeleted` | `DELETING_SECURITY_GROUP` |
| `DELETING_SECURITY_GROUP` | `InstanceSecurityGroupDeleted` | `CANCELLING_RESERVATION` |
| `CANCELLING_RESERVATION` | `InstanceReservationCancelled` | `RELEASING_ALLOCATION` |
| `RELEASING_ALLOCATION` | `InstanceDeleted` | `DELETED` |

没有对应资源的阶段也持久化完成事件后推进。事件保留已知资源信息，阶段变化同时更新执行代次，
配合每次请求的标识过滤迟到回调；同一次删除中，已经完成的阶段不因后续阶段重试而再次执行。
Nova 删除提交与查询、网络删除、安全组删除、取消预留和释放分配串行执行，共用一个 `deletionRequestToken`。
结果处理先校验阶段、generation 和 token，再清除在途标识；转发仍按 claim 管理并发请求。
网络删除、安全组删除、取消预留和释放分配统一通过 `DeletionStepCompleted` 返回执行时的阶段、generation、token、成功标记和失败原因。
网络及安全组删除正常完成时标记成功；取消预留和释放分配仅在返回 `SUCCEEDED` 时标记成功，
`UNKNOWN`、`REJECTED`、空结果和异常均保留当前阶段并按原 `CheckDeletion` 机制重试，即使失败原因为空也不会推进。
成功后仍按阶段分别持久化 `InstanceNetworkDeleted`、`InstanceSecurityGroupDeleted`、`InstanceReservationCancelled`、`InstanceDeleted`；
前三个事件推进下一阶段，`InstanceDeleted` 完成实例删除并停止删除定时器。
`cloud.instance.deletion.max-poll-attempts` 限制每个删除阶段的有效进度检查次数，默认 `60`，必须大于 0，通过 `InstanceWorkflowSettings.maxDeletionPollAttempts` 使用。
每阶段最初的清理动作不计数，后续 `CheckDeletion` 携带从 1 开始的 attempt；Actor 在内存中记录当前次数，不写入事件或持久化状态。
非转发阶段等待在途请求时沿用同一次检查，不递增次数。
进入新阶段、Actor 恢复和外部再次发起删除时从 0 重新计数；同阶段的 `NovaDeletionAccepted` 不重置次数。
最后一次检查完成清理时照常推进。达到上限仍未完成时持久化 `InstanceDeletionFailed`，失败码为 `INSTANCE_DELETE_TIMEOUT`，进入 `DELETE_FAILED`、停止定时器并保留剩余资源。
`DELETE_FAILED` 不属于 `isDeleting()`，保留失败码、原因和 `failedAt`，并拒绝重启、重建。
删除失败后重启不会自动重试；再次发送 `DeleteInstance` 从 Nova 阶段重新按幂等语义检查整条删除链，已不存在的资源按成功处理。
新的 `InstanceDeletionStarted` 会将 `novaDeletionAccepted` 重置为 `false`，允许新一轮删除重新提交 Nova 请求；普通 Actor 恢复保留持久化的受理标记。

`onDelete` 持久化删除意图后，已有 Nova 实例 ID 时直接调用 `requestNovaDeletion()` 提交删除；
缺少服务器 ID 但 `provisioningStartedAt` 非空时，先按固定名称查询实例；未记录创建意图时记录 `NovaServerDeleted` 并推进。
`requestNovaDeletionStatus()` 只查询 Nova，查询结果通过 `NovaDeletionChecked` 返回；
存在且尚未受理删除时，调用独立的 `requestNovaDeletion()` 提交删除，结果通过 `NovaDeletionSubmitted` 返回。
`OpenStackClient.deleteServer(ServerTarget, osServerId)` 异步执行先查后删逻辑：先按服务器 ID 查询，存在时校验项目归属，再统一通过 `deleteCleanupResource()` 删除；
查询返回空或 404、删除时返回或抛出 404 均按已不存在处理，其他异常继续向上传递；查询失败或项目不匹配时不发送删除请求。
删除请求被接受后持久化 `NovaDeletionAccepted`，保存服务器 ID，阶段仍为 `DELETING_NOVA`。
此后按 `cloud.instance.poll.max-delay` 定时查询该 ID，不重复提交已受理的删除请求。
服务器仍存在或查询失败时在检查次数上限内保持当前阶段；确认不存在（404）后记录 `NovaServerDeleted`，才开始删除端口转发。

`DELETING_FORWARDINGS` 通过内部 `ReconcileInstanceForwardings` 调用 `deleteInstanceForwardings()`，与准备转发一样逐条推进。
删除方法统一处理等待、失败重试和阶段完成，按 claim ID 顺序选择一条剩余记录，委托 `InstanceForwardingWorkflow.delete()` 删除。
存在 `DELETING` 记录时先等待其完成，结果持久化并移除记录后再处理下一条；恢复出的多条在途删除也先等待完成，不继续启动其他记录。
进入或恢复转发清理阶段时，以及上一条转发删除成功后，实例会用当前的 `pollingGeneration` 和 `stateVersion` 发送推进命令，立即处理下一条记录，包括此前的 `DELETE_FAILED`。因此检查上限为 `1` 时，失败转发也能先获得一次实际删除机会。
本次转发删除再次失败时只记录结果，不发送推进命令，等待主流程的 `CheckDeletion`。失败事件会更新 `stateVersion`，排队中的旧推进命令因版本不匹配而失效。用户的单条删除命令仍独立校验和回复。
`CheckDeletion` 校验 generation、检查次数及上限后调用同一清理方法，允许重试 `DELETE_FAILED`；
已有检查定时器不会因转发结果通知而延期。
每条转发先持久化 `ForwardingDeletionRequested`，再通过 `requestDeletion()` 提交删除或查询状态。
删除返回 `DELETED` 后清理该内部端口的专属安全组规则，两步完成才记录 `ForwardingDeleted`；
`IN_PROGRESS` 表示已受理，随后通过 `get` 等待最终状态。结果通知到达后，实例主流程确认转发集合为空，
再记录 `InstanceForwardingsDeleted` 并推进到网络清理；存在 `DELETE_FAILED` 时由主流程安排阶段重试。
进入 `DELETING_FORWARDINGS` 即启动主流程的 `CheckDeletion`，检查剩余转发记录；各 claim 的独立查询继续进行，子请求在途也计入主流程检查次数，切换到下一条转发不重置次数。
达到上限时，同批将仍处于 `DELETING` 的转发通过 `ForwardingDeletionFailed` 置为 `DELETE_FAILED`，避免在途操作标记阻止外部重新删除实例。
查询仍在删除中的 claim 不重复发送删除命令，查到需要删除或重试的 claim 时只对这些记录再次提交。
查询异常或未确认的结果保持当前阶段，不能作为删除成功处理。

`DELETING_NETWORK` 通过 `findInstancePort()` 按项目和名称查找子端口并校验项目归属。
浮动 IP 清理保留已保存的 `osSubFloatingIpId`，并针对已记录和按名称发现的子端口 ID，复用 `findInstanceSubPortFloatingIp()` 按 `project_id`、`port_id` 查询，汇总结果后按 ID 去重删除；查询匹配多个浮动 IP 时失败。
随后复用 `findInstanceTrunk()` 查找并删除 Trunk，再删除子端口、通过 `findInstancePort()` 查找并删除父端口，最后统一删除对应的 QoS；任一端口删除失败都不会进入 QoS 删除。
QoS policy 删除统一使用 `deleteCleanupResource()`，返回或抛出 404 均视为已删除，其他失败仍中断当前阶段并重试。
已解除绑定的浮动 IP 可凭已保存的 ID 清理；未持久化的浮动 IP 通过已发现的子端口查找，未记录且已解除绑定的地址无法通过端口查询发现。
父子端口和 Trunk 均在删除前校验项目归属。浮动 IP、父子端口和 Trunk 查询无结果或返回 404 时视为不存在，删除返回或抛出 404 时按已删除处理，其他异常停止当前阶段并按原机制重试。
创建响应丢失、端口 ID 尚未持久化时，仍通过原操作标记查找父子端口及其浮动 IP；即使端口已不存在，也继续按标记清理遗留的 QoS policy。
网络清理完成后持久化 `InstanceNetworkDeleted`，再在 `DELETING_SECURITY_GROUP` 按项目和操作标识清理专属安全组及规则，
包括创建成功但响应未持久化的安全组。
安全组删除保留项目归属、名称和描述中的操作标记校验，统一使用 `deleteCleanupResource()`；返回或抛出 404 均视为已删除，其他失败按原机制重试。

端口转发按 `cloud.instance.poll.initial-delay` 查询进行中的删除；主流程按 `cloud.instance.poll.max-delay` 在每阶段的检查次数上限内检查、重试，不额外设置删除截止时间。
普通进度查询不产生事件；端口转发逐条持久化删除意图和结果，阶段完成后记录相应完成事件，Nova 删除受理另由 `NovaDeletionAccepted` 记录。
重启时仍处于删除阶段的实例继续清理，端口转发由独立处理器恢复逐条删除，实例主流程重新检查阶段是否完成；
各删除阶段按 `cloud.instance.poll.max-delay` 安排 `CheckDeletion`，从 0 重新计数，复用正常删除的请求、结果处理和阶段推进。
恢复 Nova 阶段时从 `requestNovaDeletionStatus()` 进入，已有 `NovaDeletionAccepted` 就只查询；尚未记录受理则先查询，存在才提交删除。
网络删除、安全组删除、取消预留和释放分配通过 `startDeletionStage()` 重新执行当前阶段的幂等操作。
恢复端口转发阶段时，对实例中仍处于 `DELETING` 的转发直接使用原 claim ID 提交删除。
FIP Actor 对执行中的删除返回当前进度，对已删除的 claim 返回完成；已有 `DELETE_FAILED` claim 则重新尝试删除。
后续继续查询进度，确认删除后补齐安全组规则清理；其他阶段只重做该阶段尚未确认完成的幂等操作。
每个删除阶段的完成事件持久化后，通过 `startDeletionStage()` 进入下一阶段；同一次删除不回到已经完成的阶段。

宿主机资源预留不设置 TTL，也不自动过期释放。创建中、重启后及创建失败后均保留预留资源，
成功时通过确认命令转为分配；实例删除先在 `CANCELLING_RESERVATION` 取消预留，
确认成功后持久化 `InstanceReservationCancelled`，进入 `RELEASING_ALLOCATION`，通过 `HypervisorPlacement.release()`
发送 `ReleaseResources(instanceId)` 释放已确认分配。释放成功才持久化 `InstanceDeleted` 并进入 `DELETED`。
释放根据宿主机实际保存的 allocation 处理，覆盖宿主机已确认但实例工作流未收到确认回复的情况；
`ResourcesReleased` 使 Actor 移除分配，并由投影异步扣减数据库中的已用资源及实例数量。
取消或释放结果未确认时在检查次数上限内保留各自阶段，正常删除和恢复均按同一流程重试当前操作。
预留或分配已经不存在时返回成功，重试和重启恢复不会重复扣减资源。
已结束的预留结果（包括 `ReservationRejected` 记录的拒绝终态）仍按 `cloud.reservation.outcome-retention` 定期清理，
该清理不影响进行中的预留和分配。拒绝记录只保存预留 ID 和终态时间，不增加资源占用；
对应投影只推进 `projection_version`，不修改容量、预留或已用计数。
用户级项目、Share 和网络由多个实例复用，实例删除不会删除这些资源。
查询接口及 `instance_view` 投影展示当前具体删除阶段，保留已知资源 ID 和失败原因供排查；删除次数耗尽时显示 `DELETE_FAILED` 及新的删除失败信息。
删除接口等待受理超时返回 `11719`，未能确认受理返回 `11720`；这些错误不等于删除已撤销，应先查询实例状态。

## 返回值

Actor 持久化受理请求后，接口即返回 HTTP `202 Accepted`；项目、Share、用户网络准备以及
实例安全组、网络、端口转发和 Nova 创建都在工作流中异步执行。等待 Actor 受理期间使用 Spring MVC 异步响应。
`INSTANCE_CREATE_REQUEST_TIMEOUT` 默认为 30 秒，只需覆盖 Actor 受理等待时间
（`cloud.ask-timeout` 默认 3 秒），不再覆盖依赖准备时间。
受理后的依赖准备失败可通过 `GET /api/v1/instances/{instanceId}` 查询。投影更新后，响应中的
`phase` 和 `failureCode` 表示失败状态和原因。事件、状态和投影保存 `ErrorCode` 的枚举名称。实例接口只原样返回 `Scope.INSTANCE_FAILURE` 范围内的错误码，其他非空白值统一返回 `INSTANCE_OPERATION_FAILED`。非空白的 `failureMessage` 统一显示本地化的操作失败提示。已创建的用户级资源继续保留。
响应沿用全局 `RespWrapper`，`result` 包含：

```json
{
  "code": 200,
  "result": {
    "instanceId": "生成的实例 UUID",
    "requestId": "生成的请求 UUID",
    "username": "clouduser",
    "password": "自动生成的登录密码",
    "jupyterToken": "自动生成的 Jupyter token"
  }
}
```

密码和 token 使用 `SecureRandom` 独立生成，返回时并不表示实例已处于 ACTIVE 状态。
参数校验和业务错误通过现有国际化异常处理器返回；创建请求确认超时表示受理结果未确定。
ask 和底层 HTTP 的通信超时继续保留，不作为实例工作流的整体截止时间，也不会自动释放宿主机预留。

## 查询用户实例

用户接口从认证身份的 `authentication.name` 取得用户 ID，内部接口通过必填查询参数 `userId` 指定所有者。
两者均在 `instance_view` 中限定实例归属。用户实例列表和详情返回 `InstanceView`，省略以 `os` 开头的字段。内部实例列表和详情可查询 OpenStack 资源 ID。
查询详情或端口转发时，该用户的实例记录尚未投影或不存在会返回业务 `code = 404`。
投影异步更新，创建或变更请求返回 HTTP `202` 后，列表、详情和转发记录可能稍后才反映这次操作。

| 用户接口 | 内部接口 | 参数与结果 |
| --- | --- | --- |
| `GET /api/v1/instances` | `GET /iapi/v1/instances[?userId={userId}]` | 从 `instance_view` 查询实例列表；内部接口省略 `userId` 时查询全部用户，可按 `regionId`、`phase` 筛选 |
| `GET /api/v1/instances/{instanceId}` | `GET /iapi/v1/instances/{instanceId}?userId={userId}` | 从 `instance_view` 查询单个实例的详情和连接信息 |
| `GET /api/v1/instances/{instanceId}/forwardings` | `GET /iapi/v1/instances/{instanceId}/forwardings?userId={userId}` | 从 `port_forwarding` 查询该实例的端口转发记录 |

当前用户可通过 `PUT /api/v1/instances/{instanceId}/remark` 修改自己实例的备注，适用于所有实例状态。
请求体示例为 `{"remark":"训练环境"}`。`remark` 必须是字符串，最多 21845 个 UTF-16 代码单元，传入空字符串可清空备注。
接口直接更新 `instance_view.remark`，成功返回 HTTP `204`。后续查询可从实例视图的 `remark` 字段读取备注。

`phase` 使用 `InstancePhase` 的枚举名称，例如 `ACTIVE`、`FAILED`、`DELETE_FAILED`、`DELETED`，大小写须一致。
省略 `phase` 时包含所有阶段，包括已删除的记录。列表按 `created_at DESC, instance_id ASC` 排序，
一次返回符合条件的全部记录，无匹配项时 `result` 为 `[]`。

响应沿用 `RespWrapper`，字段按 `instance_view` 列名转为 camelCase，包含名称、备注、用户、区域、
资源规格、实例阶段、已投影的资源 ID、限速值、失败信息和 `projectionVersion`。
租约关联的 `instance` 也使用 `projectionVersion` 表示实例投影版本。
从旧版实例详情迁移时，改从顶层读取 `parentMaxMbps` 等网络字段。内部实例详情还提供 `osParentPortId`。实例详情提供逻辑 `shareId`，
对应的 Manila `osShareId` 可从共享存储详情读取。原先使用内嵌 `forwardings` 的客户端应调用端口转发接口，其结果包含各次尝试及删除历史。
列表和详情均返回 `hostname`，直接读取事件投影写入的 `instance_view.hostname`；宿主机事件尚未投影时为 `null`。
列表和详情均返回 `imageCategoryId`、`imageId` 和 `imageName`。内部接口还返回 `osImageId`。
`imageName` 在选定镜像时由发行版和版本用空格连接生成，例如 `ubuntu 24.04`。缺少的部分取自分类，两项都缺失时使用镜像名称。创建和重建的投影直接使用事件中的镜像快照，删除实例后仍可查询该快照。
本地规格 ID 见 `flavorId`，规格引用的 CPU 和 GPU 类型名称见 `cpuName`、`gpuName`。
名称在创建实例或受理租约时保存，投影直接使用创建事件中的规格快照。零 GPU 规格的 `gpuName` 为 `null`，缺少硬件类型记录时对应名称也为 `null`。
公开和内部实例列表、详情均返回 `vram`，表示实例总显存，单位为 GB；租约关联的 `instance` 同样返回该字段。
创建实例或受理租约时保存 `InstanceFlavor.vram` 快照，再随实例事件投影写入 `instance_view.vram`。规格目录的 `flavor.vram` 已包含 GPU 数量，不再乘以 GPU 数量，例如两张 16 GB 显卡对应 `vram=32`。
无 GPU 的实例返回 `vram=0`。投影直接写入创建事件的显存快照。
列表和详情均包含以下连接字段。账号凭据来自实例创建规格，公网地址和端口在对应转发确认创建时更新。

| 字段 | 含义 |
| --- | --- |
| `sshPort` | 内部端口 `22` 对应的公网端口 |
| `sshUsername` | 创建规格中的 SSH 用户名 |
| `sshPasswd` | 创建规格中的 SSH 密码 |
| `sshIP` | 内部端口 `22` 对应的浮动 IP |
| `sshDomain` | SSH 浮动 IP 的域名，未配置时为 `null` |
| `jupyterIP` | 内部端口 `8888` 对应的浮动 IP |
| `jupyterDomain` | Jupyter 浮动 IP 的域名，未配置时为 `null` |
| `jupyterToken` | 创建规格中的 Jupyter token |
| `jupyterPort` | 内部端口 `8888` 对应的公网端口 |

建立连接时，客户端可以优先选用对应服务的域名，域名为空时使用该服务的浮动 IP。
对应端口从未确认过转发时，公网端口为 `0`，IP 和域名均为 `null`。删除转发或整个实例后保留最后确认的 IP、域名和端口。同一内部端口的新转发就绪后同时更新三项。
数据库 `instance_view` 的 `ssh_ip`、`jupyter_ip` 保存浮动 IP，`ssh_domain`、`jupyter_domain` 保存可选域名。
已有数据库升级时，暂停写入并等待实例和浮动 IP 投影追平，再执行[实例连接域名迁移脚本](../sql/migrations/separate-instance-connection-domains.sql)。若历史转发无法唯一确定旧域名对应的 IP，迁移会保留域名并将 IP 留空。此时可重建实例读模型并重放实例事件来恢复 IP。
QoS 返回父子端口当前已确认的 `parentMaxMbps`、`parentMaxBurstMbits`、`subMaxMbps`、`subMaxBurstMbits`，不返回 `qosUpdate`。
QoS 操作记录通过历史和当前记录接口读取。端口转发通过转发查询接口读取。
实例和端口转发响应中的时间字段统一返回 ISO 8601 格式的 UTC 字符串，以 `Z` 结尾，小数秒可有可无。前端按展示时区转换，示例见[接口时间](running.md#接口时间)。
以下仅展示列表中的部分字段：

```json
{
  "code": 200,
  "result": [
    {
      "instanceId": "实例 UUID",
      "userId": "test-user-003",
      "name": "test-instance-003",
      "regionId": "Test-SH-01",
      "phase": "ACTIVE",
      "hostname": "demo-gpu-01",
      "imageCategoryId": "demo-category-ubuntu",
      "imageId": "demo-image-ubuntu",
      "imageName": "ubuntu 24.04",
      "flavorId": "demo-flavor-t4",
      "cpuName": "x86_64 64-core CPU (example)",
      "gpuName": "NVIDIA T4 16 GB",
      "vram": 16,
      "sshPort": 10000,
      "sshUsername": "clouduser",
      "sshPasswd": "创建时的登录密码",
      "sshIP": "203.0.113.10",
      "sshDomain": "gateway.example.com",
      "jupyterIP": "203.0.113.10",
      "jupyterDomain": "gateway.example.com",
      "jupyterToken": "创建时的 Jupyter token",
      "jupyterPort": 10001,
      "parentMaxMbps": 100,
      "parentMaxBurstMbits": 20,
      "subMaxMbps": 50,
      "subMaxBurstMbits": 10,
      "createdAt": "2026-11-17T02:00:00Z",
      "updatedAt": "2026-11-17T02:01:00Z"
    }
  ]
}
```

按上例访问 SSH 可执行 `ssh -p 10000 clouduser@gateway.example.com`，密码取自 `sshPasswd`。
JupyterLab 的示例地址为 `http://gateway.example.com:10001/lab?token=<jupyterToken>`。
`ACTIVE` 表示 SSH 连通性检查已通过且资源预留已确认。JupyterLab 和其他 cloud-init 服务可能仍在启动。

## 获取 VNC 地址

`GET /api/v1/instances/{instanceId}/vnc` 获取当前认证用户实例的 noVNC 控制台地址，无请求体。
成功返回 HTTP `200`，响应 `result` 为 `VNCURL` 对象，通过 `url` 字段返回控制台地址，例如：

```json
{"code":200,"result":{"url":"https://console.example.com/vnc_auto.html?token=example"}}
```

接口先通过 `instance_view` 校验实例归属，再直接调用 `OpenStackClient`，使用实例记录中的区域、项目和 Nova 服务器 ID 获取地址。
OpenStack 调用会核对服务器的项目归属，不限制本地 `phase` 为 `ACTIVE`，控制台是否可用由 Nova 判断。
URL 每次请求时获取，不写入 Actor 状态或读模型。实例不存在或不属于当前用户时返回业务 `code=404`；
服务器尚未创建、控制台返回空地址或 OpenStack 调用失败时返回业务 `code=11738`。

## 查询端口转发

用户及内部端口转发查询都通过 `instance_view` 核对实例归属后读取 `port_forwarding`。
公开接口过滤 `DELETED` 状态的转发，仍返回删除中的 `DELETING` 和删除失败的 `DELETE_FAILED`。内部接口返回全部状态，包括 `DELETED`。没有匹配的投影记录时返回 `[]`。
公开接口先返回 `SYSTEM`、再返回 `USER`，类型为空的记录排在最后。同一类型内按 `internalPort` 升序排列，端口为空的记录排在该组末尾。
公开接口返回 `claimId`、`floatingIp`、`kind`、`internalPort`、`externalPort`、`phase`、`failureMessage` 和时间等字段。
内部接口还返回 `floatingIpId` 和该转发记录的 `projectionVersion`。
以 `os` 开头的 OpenStack 资源标识仅在内部接口返回，包括浮动 IP、项目、内部端口和 TCP/UDP 规则 ID。
`claimId` 对应创建或删除接口返回的 `operationId`，也用于删除接口的 `claimId` 路径参数。
同一 claim 在不同候选浮动 IP 上的尝试按 `(floatingIpId, claimId)` 分别返回。
该查询读取异步投影，HTTP `202` 返回后可能暂时没有记录；`phase` 表示 FIP 规则状态，
实例安全组的放行或清理步骤由实例 Actor 继续执行，FIP 的 `READY`、`DELETED` 不代表这些步骤已完成。

## 实例重启与重建

重启、重建由独立的 `InstanceServerOperationWorkflow` 处理器负责受理校验、Nova 提交、
状态轮询、SSH 检查及恢复。处理器与 `InstanceWorkflowActor` 共用实例邮箱和事件日志，
Actor 仅分发相关命令、回放事件，并委托处理器重置请求状态和恢复轮询。

| 接口 | 请求内容 | 操作 |
| --- | --- | --- |
| `POST /api/v1/instances/{instanceId}/reboot` | 无请求体 | 对已有 Nova 实例执行 `HARD` 重启 |
| `POST /api/v1/instances/{instanceId}/rebuild` | 无请求体 | 使用实例当前镜像原地重建系统盘 |

受理时，Actor 使用实例视图当前记录的 `osImageId` 作为 Nova 重建系统盘的镜像。历史实例只记录了
`osImageId` 也可沿用该镜像。重建沿用原 Nova 实例、网络、端口转发、共享存储、资源分配和已保存的 cloud-init 数据。
[Nova API](https://docs.openstack.org/api-ref/compute/#rebuild-server-rebuild-action) 定义了系统盘重建及异步状态语义。

公开和内部接口每次提交重启或重建前，都按用户 ID 和实例 ID 查询 `instance_view`。只有该用户的实例且 `phase` 为 `ACTIVE` 时，服务才向 Actor 发送命令。
读模型处于 `REBOOTING`、`REBUILDING` 或 `FAILED` 时，再次提交也会被拒绝。已受理的操作可通过实例详情查询进度。
通过前置校验后，Actor 检查进行中的管理操作。若并发请求命中同一在途操作（重建时目标镜像也相同），Actor 返回已有的 `operationId`。
调用 OpenStack 前还会检查实例项目归属，要求远端没有正在执行的任务，状态为 `ACTIVE` 或 `ERROR`。

意图持久化后返回 HTTP `202` 和 `{"code":200,"result":{"operationId":"..."}}`。
通过实例详情或用户实例列表的 `phase` 查看进度。重启时为 `REBOOTING`，重建时为 `REBUILDING`，成功后恢复为 `ACTIVE`。
失败时 `phase` 为 `FAILED`，具体原因见 `failureCode` 和 `failureMessage`。
`failedAt` 仅在为空时写入异常时间；操作开始、执行中和再次失败均保留已有值，实例恢复 `ACTIVE` 时清空。
Nova 恢复 `ACTIVE`、没有在途任务且原 SSH 映射连通后才完成；重建还会确认目标镜像。
默认配置下，重启或重建的 60 次检查累计等待 11 分 15 秒，另计 Nova 请求和 SSH 探测耗时。调整实例 Actor 空闲回收时间不会改变检查次数和间隔。
重启和重建失败分别记录 `INSTANCE_REBOOT_FAILED` 和 `INSTANCE_REBUILD_FAILED`。两种操作达到轮询次数上限仍未就绪时均记录 `INSTANCE_OPERATION_FAILED`。Actor 拒绝、受理超时和受理未确认沿用管理操作错误码。

Actor 恢复后只查询，不重新提交重启或重建。已记录 Nova 受理的操作继续等待完成；
受理响应丢失时，通过 Nova 的重启或重建状态、任务标记确认受理。
无法确认是否受理时记录 `INSTANCE_REBOOT_UNCONFIRMED` 或 `INSTANCE_REBUILD_UNCONFIRMED`，供外部核实。
重启和重建各自的操作 ID 用于回调、重试和恢复，Nova 实例仍按服务器 ID 定位。

若旧库含有 `instance_view.server_operation`，待所有应用节点升级后可执行 `sql/migrations/remove-instance-server-operation.sql` 删除该列。

## 实例端口转发与 QoS 管理

实例处于 `ACTIVE` 且没有进行中的管理操作时，才接受新的用户转发创建、删除和 QoS 修改。
管理操作拥有独立状态，不改变实例的 `ACTIVE` 生命周期阶段；转发或 QoS 操作之间串行执行。
用户转发接口持久化操作意图后返回 HTTP `202`，不等待 OpenStack 完成；公开 QoS 接口在业务记录提交并发送更新命令后返回 HTTP `202`，内部 QoS 接口发送命令后即返回 HTTP `202`。
响应为 `{"code":200,"result":{"operationId":"..."}}`。QoS 响应不代表 Actor 已受理或远端更新成功。
公开 QoS Controller 调用 `InstanceQosService.update(userId, instanceId, param)`；内部 Controller 直接通过 `PekkoRuntime` 取得实例 Actor 并发送 `UpdateInstanceQos`，不经过 QoS Service，也不执行数据库查询或写入。
公开入口先按用户 ID 和实例 ID 查询 `instance_view`，确认实例属于该用户且 `phase` 为 `ACTIVE`，再查询一次 Actor，确认 `requestId` 非空且实例属于该用户。
内部入口只检查 `userId`、`instanceId` 非空白且长度不超过 255，再查询一次 Actor，确认 `requestId` 非空且 `userId` 匹配；ID 格式不符合要求时返回 `BAD_REQUEST`。内部更新不查询 `instance_view`，不要求实例已有投影记录。校验失败时，在发送更新命令前返回错误。
两个入口各自通过上述校验后，若两个端口参数均为空，即返回 HTTP `200` 和 `{"code":200,"result":{"operationId":null}}`，不检查 Actor 的 `ACTIVE` 状态或管理互斥，不写库或发送更新命令。
非空更新再检查这次查询得到的 Actor 状态为 `ACTIVE` 且 `hasPendingOperation()` 为 `false`，并使用同一次查询返回的 `stateVersion` 提交更新。
等待 Actor 受理的用户转发操作被拒绝时返回 `11722`，受理等待超时和结果未确认分别为 `11723`、`11724`；
结果不确定时先查询实例状态，再决定是否重试。QoS 发送后的 Actor 拒绝或执行失败不回传接口，也不修改已登记的业务记录。接口示例见 `http/instances.http`。

| 接口 | 请求内容 | `operationId` |
| --- | --- | --- |
| `POST /api/v1/instances/{instanceId}/forwardings` | `{"internalPort":8080}`，端口范围 `1–65535` | 新建用户转发的 `claimId` |
| `DELETE /api/v1/instances/{instanceId}/forwardings/{claimId}` | 无请求体，仅允许 `USER` | 被删除用户转发的 `claimId` |
| `PUT /api/v1/instances/{instanceId}/qos` | `parentPort` 可选，指定时必填 `expiresAt`；公开接口忽略 `subPort` | 有更新时为本次 `instance_qos_record.id`，否则为 `null` |
| `PUT /iapi/v1/instances/{instanceId}/qos?userId={userId}` | 仅有可选的 `parentPort`、`subPort`，不含 `expiresAt` | 有更新时为独立执行 UUID，不对应历史记录；否则为 `null` |

内部接口使用 `InternalUpdateInstanceQosParam`，按原始速率直接发送命令，允许降速、`0` 不限速以及超出公开更新配置范围。
非空更新生成独立执行 UUID，命令携带本次查询取得的 `stateVersion`，回复地址使用 `ignoreRef`。HTTP `202` 只表示命令已发送，不等待 Actor 受理或执行结果。
内部更新不创建历史记录、不切换或取消当前业务记录，也不登记过期任务；已有公开 QoS 当前记录到期时，扫描任务仍可能发送默认限速重置，覆盖此次内部调整，因此内部更新不保证永久保持目标速率。

创建用户转发前，服务根据数据库当前记录确认实例属于该用户且处于 `ACTIVE`，并检查内部端口在 1–65535 范围内。
同一实例上，未删除的 `SYSTEM` 和 `USER` 转发均占用内部端口。用户转发删除后，可再次申请该端口。
每位用户的配额按其所有实例中未删除的 `USER` 转发记录逐条统计，默认上限为 10 条。
转发记录异步写入，同时向多个实例提交创建请求时，已受理的请求可能尚未计入配额。

创建用户转发的请求体只需提供 `internalPort`。服务从实例所在区域选择状态为 `ENABLED` 且业务 ID、OpenStack 浮动 IP ID、地址和 OpenStack 项目 ID 均非空白的浮动 IP。没有候选地址时返回业务错误 `11718`。
FloatingIpActor 在位图空闲范围内按随机起点分配公网端口，同时建立 TCP、UDP 映射。FIP claim 就绪后，工作流校验转发结果，补齐该内部端口的 TCP/UDP IPv4 入站规则，再将用户转发标记为 `READY`。
通过 `GET /api/v1/instances/{instanceId}/forwardings` 按 `claimId` 查找转发记录，
可见 FIP 的 `CREATING`、`READY`、`FAILED`、`DELETING`、`DELETE_FAILED` 及资源和失败信息。
内部服务通过 `GET /iapi/v1/instances/{instanceId}/qos/history?userId={userId}` 和 `GET /iapi/v1/instances/{instanceId}/qos/current?userId={userId}` 查询公开 Service 登记的 QoS 业务记录，不能查询内部直接更新操作。
实例 Actor 保存当前转发状态，用于恢复尚未完成的操作；
已删除转发的完整历史通过 `port_forwarding` 查询。

删除用户转发前，服务按数据库记录确认实例属于当前用户且处于 `ACTIVE`，并按实例 ID 和 `claimId` 查找 `USER` 转发。
未登记的 `claimId`、其他实例的转发和 `SYSTEM` 转发均按资源不存在处理。
对于已登记的该实例用户转发，删除进行中或已完成时重复请求均幂等返回 HTTP `202`。

删除流程先等待 FIP claim 返回 `DELETED`，再删除实例安全组中该端口的专属规则，
两步完成后记录 `ForwardingDeleted`，并从实例的 `forwardingStates` 中移除该 claim 及其资源。
创建失败、删除失败均保留实例 `ACTIVE` 和操作记录，不自动补偿；失败的用户转发可通过删除接口清理，
`DELETE_FAILED` 可再次调用删除接口重试。删除整个实例仍统一清理全部 `SYSTEM`、`USER` 转发和专属安全组。

QoS 由独立的 `InstanceQosWorkflow` 负责更新受理、OpenStack 请求、回调校验、请求 token 和恢复，
与实例 Actor 共用邮箱和事件日志。公开更新、内部直接更新和定时过期重置统一使用 `UpdateInstanceQos`，
命令包含 `operationId`、父子端口目标、`stateVersion` 和回复地址。
`InstanceQosService` 先提交 QoS 业务记录，再通过 `tell` 发送更新命令，回复地址使用 `ignoreRef`；
service 不等待 Actor 受理或 OpenStack 执行结果，发送后即完成调用。
内部 Controller 直接 `tell` 相同命令，不登记业务记录；成功后同样由 `InstanceQosUpdated` 投影更新 `instance_view`。
Workflow 不保存截止时间、当前业务记录或替换关系，也不区分普通更新与过期重置。
`InstanceWorkflowActor` 分发命令、回放事件，并在恢复时重置 token；
实例处于 `ACTIVE` 时，继续执行 `qosUpdate.UPDATING` 中已持久化的目标参数。

内部 QoS 接口的父子端口修改示例：

```json
{
  "parentPort": {"maxMbps": 119},
  "subPort": {"maxMbps": 50}
}
```

省略或传 `null` 的端口保持不变并跳过该端口的速率检查；每个指定端口只需提供必填的 `maxMbps`，输入技术范围为 `0..2097151` 内的整数。
内部入口不做 20 M 取整、配置范围、当前带宽不得下降或当前基准配置检查，也不查询租约到期上限。上例直接发送父端口 `119`、子端口 `50`，分别派生突发额度 `23`、`10`，由 Actor 受理后保存执行意图；内部请求也可将已有正速率改为 `0`，取消限速。
公开入口先按 `maxMbps / 20 * 20` 向下取整，再检查目标是否位于该端口配置的闭区间 `[minMbps, maxMbps]`，之后校验目标不得低于当前基准，相等允许。公开更新的数据库登记和发送命令均使用取整后的目标，例如 `119 → 100`、`50 → 40`、`1..19 → 0`。
公开更新逻辑按父子端口分别使用 `InstanceQosProperties` 绑定的调整范围，内部入口跳过这些范围：

| 配置 | 环境变量 | 默认值 |
| --- | --- | --- |
| `instance.qos.parent-port.min-mbps` | `INSTANCE_QOS_PARENT_PORT_MIN_MBPS` | 20 Mbit/s |
| `instance.qos.parent-port.max-mbps` | `INSTANCE_QOS_PARENT_PORT_MAX_MBPS` | 100 Mbit/s |
| `instance.qos.sub-port.min-mbps` | `INSTANCE_QOS_SUB_PORT_MIN_MBPS` | 1000 Mbit/s |
| `instance.qos.sub-port.max-mbps` | `INSTANCE_QOS_SUB_PORT_MAX_MBPS` | 10000 Mbit/s |

启动时分别校验两组边界均在 `0..2097151` 内，且各自的 `min-mbps <= max-mbps`。默认配置等价于：

```yaml
instance:
  qos:
    parent-port:
      min-mbps: 20
      max-mbps: 100
    sub-port:
      min-mbps: 1000
      max-mbps: 10000
```

公开入口的范围检查针对取整后的目标；超出范围返回 `11737`，提示中包含对应端口实际配置的上下限。例如默认配置下父端口目标 `100`、子端口目标 `1000` 均在各自范围内，目标 `0`、`50` 分别低于两组下限；公开 Controller 当前忽略 `subPort`。
这些业务边界不改变创建默认值、过期重置或 Actor 模型的技术范围。
公开更新的当前基准优先使用 `instance_current_qos.recordId` 关联的历史记录中该端口的 `maxMbps`；没有当前记录，或当前历史记录未指定该端口时，使用 `instance_view` 中对应端口的速率。
存在当前记录但关联历史记录缺失，或指定端口最终基准缺失、超出 `0..2097151` 范围时，返回配置异常 `11735`；取整后的目标低于基准时返回 `11736`。
公开更新按数值比较：请求 `0` 或 `1..19` 均取整为 `0`；默认两组范围均不允许 `0`，先返回 `11737`。将对应端口的 `min-mbps` 放宽为 `0` 后，当前基准为正数仍返回 `11736`；只有当前基准也为 `0` 且其他校验通过时才允许登记，仍表示不限速。
每个端口的 `PortBandwidthLimit` 只保存目标 `maxMbps`：公开入口取整，内部入口保留原值；访问 `maxBurstMbits()` 时按该值除以 5 计算 20% 的突发额度并向下取整。请求不再提供 `maxBurstMbits`。
公开入口的非空更新必须提供 ISO 8601 格式的 UTC 过期时间 `expiresAt`，例如 `2026-11-30T16:00:00.000Z`，前端可使用 `Date.toISOString()` 生成；HTTP 入口保留参数校验，service 也会检查非空，直接调用 service 时缺失该值返回 `11733`。服务将其解析为 `Instant`，并随业务记录持久化，不依赖部署时区。内部请求没有 `expiresAt` 字段，也不登记到期处理。
公开更新的到期上限从租约读模型按 `userId` 和 `instanceId` 查询，租约实例的 `instanceId` 与 `leaseId` 相同；优先使用 `currentEndsAt`，否则使用 `lastPeriodEndsAt` 作为最近确认的截止时间。请求晚于该截止时间时返回 `11734`；没有租约或没有已知截止时间时，不附加到期上限。
同一条记录的父子端口共用这个截止时间；不要求至少购买 3 小时，已经到期的请求也可登记，后续由内置定时任务处理过期。
`OpenStackClient.updateInstanceQos()` 只校验和更新非空参数对应的端口；两个参数都为空时直接返回原网络记录，不调用 OpenStack。
管理 API 支持用 `{}` 或 `{"parentPort":null,"subPort":null}` 提交空更新。公开空更新可以省略 `expiresAt`，仍需通过读模型的归属、`ACTIVE` 校验及 Actor 的存在、归属校验；内部空更新只需通过 ID 格式与 Actor 的存在、归属校验，不依赖读模型。两者随后直接完成，不要求 Actor 当前为 `ACTIVE` 或没有进行中的管理操作，也不执行到期上限、速率取整、配置范围和当前基准检查。
`maxMbps` 单位为 Mbit/s，`maxBurstMbits` 单位为 Mbit，按本项目 `1 M = 1024 K` 的约定仅在 OpenStack 调用边界换算；同一端口的 ingress 和 egress 使用相同参数。
`maxMbps` 为 0 时，派生的 `maxBurstMbits` 也为 0；父子端口分别计算。
公开更新的派生值随登记目标写入历史记录；两种更新执行成功后均随实例资源投影返回派生值，字段仍为 `parentMaxBurstMbits`、`subMaxBurstMbits`。
底层执行的 `0 / 0` 表示删除该端口的限速规则、保留专属 QoS policy；公开更新仍须通过上述配置范围和不得低于当前基准的检查，内部更新允许取消限速。重新设置正速率时补齐所需规则。
操作只修改已有实例端口绑定的专属 policy，不重建端口或替换 policy。
QoS 修改保留初始规则查询和 409 冲突重查，按目标值更新已有规则或创建缺失规则；目标为 `0 / 0` 时删除规则，确认成功或 404 后移除本地记录。
创建、更新须返回非空结果，直接使用返回规则生成 `PreparedPortQos`，不重复校验内容或完整性，也不在末尾重新查询。
OpenStack 成功后，Actor 通过 `InstanceQosUpdated(instanceId, update, resources)` 保存返回规则和目标限速；
`network.parentQos`、`network.subQos` 保存最后确认的资源。失败不回滚已修改的远端规则，实例仍为 `ACTIVE`。

管理意图分别使用 `ForwardingCreationRequested`、`ForwardingDeletionRequested`、
`InstanceQosUpdateRequested` 持久化，成功和失败使用各自明确的结果事件。
重启后独立恢复已持久化的创建、删除和 QoS 修改意图：用户转发创建使用原 claim ID 和规格重复提交，再补充未完成的安全组规则；删除使用原 claim ID 直接重复提交，确认删除后清理安全组规则。
QoS 恢复由 `InstanceQosWorkflow.recover()` 继续执行已持久化的 `UPDATING` 意图，沿用原目标参数和操作标识；已结束的成功或失败结果不自动重试。
`InstanceQosUpdate` 保存 `operationId`、`phase`、`parentPort`、`subPort`、`failure`、`stateVersion` 和 `completedAt`。
请求、成功和失败事件中的 `update.stateVersion` 都记录该事件生效后的实例状态版本。
`InstanceWorkflowState` 只保留一个 `InstanceQosUpdate qosUpdate`，用于保存最新执行及其结果。
Actor 执行阶段为 `UPDATING`、`READY`、`FAILED`，只有 `UPDATING` 阻止新的更新、删除、重启、重建等管理操作；
完成或失败后自动解除互斥，最新结果保留到下一次执行覆盖，无需外部确认。
`inProgressQos()` 只选择 `UPDATING`，供请求、回调和恢复使用。网络删除后也保留最新 `qosUpdate` 供诊断。
Actor 在邮箱中校验实例状态、管理互斥和命令携带的 `stateVersion`，但公开 service 和内部 Controller 均不处理发送后的拒绝回复。
数据库中的业务阶段由独立的 `InstanceQosPhase` 表示，与 Actor 的执行阶段无关。

### QoS 历史、当前记录和定时过期重置

公开非空更新通过 `InstanceQosService.update` 的读模型和 Actor 校验后，使用同一次 Actor 查询取得的 `stateVersion` 提交命令。实例投影异步更新，查询接口返回的 `projectionVersion` 可能滞后。
登记事务检查租约到期上限、锁定当前记录并核对端口速率基准。随后将旧当前记录标为 `CANCELLED`，插入保存取整目标的 `READY` 记录并切换当前记录。内部直接更新不参与此流程。
事务提交后发送 `UpdateInstanceQos`，不等待受理、完成或失败结果，不进行结果对账、补偿或重发。
公开 QoS 接口返回 HTTP `202` 仅表示业务记录已登记且更新命令已发送，不保证 Actor 已受理或远端已成功。

| 表 | 内容 |
| --- | --- |
| `instance_qos_record` | 公开 Service 登记的 QoS 目标历史，以 UUID 字符串 `id` 为主键；保存 `instance_id`、取整后的父子端口登记目标、`expires_at`、业务阶段、登记切换字段及取消/过期时间；不包含内部直接更新 |
| `instance_current_qos` | 每个实例由公开 Service 登记且尚未过期或取消的最新 QoS 目标，以独立 UUID 字符串 `id` 为主键，`instance_id` 唯一；通过 `record_id` 关联同一实例的历史记录 `id`，并保存 `expires_at`、`READY` 阶段、`switched_at` 和 `replaced_record_id`；内部直接更新不改变该记录 |
| `instance_view` 的 QoS 字段 | `InstanceProjection` 根据 `NetworkPrepared` 和 `InstanceQosUpdated` 保存最后确认的父子端口 policy、规则和速率，统一使用 `projection_version` 做投影幂等保护 |

业务记录阶段只有 `READY`、`EXPIRED`、`CANCELLED`。`READY` 表示已登记当前目标，`switchedAt` 表示数据库登记切换时间，二者均不表示远端更新已确认。
更新命令的 `stateVersion` 取自提交前读取的 `InstanceWorkflowState.stateVersion`，由 Actor 在受理时校验。QoS 业务表不保存该版本。
旧记录的 `cancelledAt` 与新记录的 `switchedAt` 使用同一个登记时间；两张业务表的 `replacedRecordId` 均保存上一条历史记录的 `id`，由事务中锁定的旧当前记录的 `recordId` 确定，首次登记时为 `null`。
当前表仅保存 `READY` 记录，直到新目标登记、过期处理或实例资源清理时切换或移除。
初次登记当前记录时生成独立的 UUID `id`；替换当前目标时保留该行的 `id`，仅更新关联历史记录的 `recordId` 等目标字段。
当前行删除后再次登记会生成新的 `id`；`instance_id` 唯一约束保证每个实例最多一行当前记录。
每次公开非空更新生成新历史记录的 UUID `id`，并将同一个值用于 Workflow 命令和 API 响应中的 `operationId`；历史表不再单独保存 `operation_id`。内部直接更新的 `operationId` 是独立执行 UUID，不对应历史记录。
历史记录取消或过期时保留其 `id`，更新条件使用 `instanceId` 与 `recordId`，其中 `recordId` 就是历史记录的 `id`。空更新和登记前校验失败不产生记录。

两个内部查询接口先通过 `instance_view` 核对 `userId` 和实例 ID，再按实例 ID 读取公开 Service 维护的 QoS 业务表；它们不能查询内部直接更新操作。
若该用户的实例记录尚未投影或不存在，返回业务 `code = 404`。归属校验通过后，查询成功返回 HTTP `200`。

| 接口 | 数据来源 | `result` |
| --- | --- | --- |
| `GET /iapi/v1/instances/{instanceId}/qos/history?userId={userId}` | `instance_qos_record` | 全部已登记目标的历史记录数组，按 `createdAt` 倒序、`id` 升序排列，不分页，无记录时为 `[]` |
| `GET /iapi/v1/instances/{instanceId}/qos/current?userId={userId}` | `instance_current_qos` | 最新登记的当前目标，无记录时为 `null` |

字段按表结构平铺为 camelCase。历史记录返回 `id`、`instanceId`、`phase`、`expiresAt`、`switchedAt`、`replacedRecordId`，
父子端口的 `parentMaxMbps`、`parentMaxBurstMbits`、`subMaxMbps`、`subMaxBurstMbits`，
以及 `createdAt`、`updatedAt`、`cancelledAt`、`expiredAt`。
当前记录返回 `id`、`instanceId`、`recordId`、`phase`、`expiresAt`、`switchedAt`、`replacedRecordId`、`createdAt`、`updatedAt`；
通过 `recordId` 匹配历史记录的 `id` 获取目标参数，公开更新接口响应中的 `operationId` 也可直接匹配该历史 `id`。查询接口不返回内部直接更新或执行失败信息，也不触发更新或过期处理。
响应中的时间字段统一使用 ISO 8601 UTC 字符串，以 `Z` 结尾，小数秒可有可无。首次登记的 `replacedRecordId`、未指定的端口参数或未发生的取消/过期时间为 `null`。

`instance_view` 的 QoS 速率和配套资源字段统一由 `InstanceProjection` 根据成功资源事件写入，service 不写实例视图。
数据库中的当前目标与实例详情中的最后确认速率可能暂时或持续不一致：数据库提交后进程中断、Actor 拒绝命令或 OpenStack 更新失败，都不会回滚已登记业务记录。
内部直接更新成功也只改变 Actor 资源与实例投影，公开 Service 登记的当前目标保持原样。
后续公开更新的不得降速检查仍优先使用已有当前记录关联的登记目标，不自动改用内部执行值；没有当前记录时仍回退实例视图。
调用方若需要再次更新，须发起新的请求；service 不从业务记录恢复尚未送达 Actor 的命令，也不补偿已失败更新。
Actor 只恢复自己已持久化且仍为 `UPDATING` 的执行；远端部分失败时已完成的端口修改不自动回滚。

`InstanceQosExpiryScanner.scan()` 直接叠加 Spring `@Scheduled` 和 `@SchedulerLock`，按固定延迟执行，由 `@EnableScheduling` 启用，任务生命周期由 Spring 管理。
扫描使用 ShedLock Redis 共享锁 `InstanceQosExpiryScanner.scan`，竞争失败时跳过；连接与参数见[定时扫描锁](running.md#定时扫描锁)。锁只覆盖同步扫描与派发，不等待异步 QoS 业务完成。
获取锁后在方法内检查应用就绪状态，未就绪时提前返回，仍遵守 `lockAtLeastFor`；应用关闭时由 Spring 停止任务，该任务不依赖 `cloud.projection.enabled`。
关闭投影时，service 的过期处理仍运行，但实例视图不会随成功资源事件更新。
扫描间隔由 `instance.qos.scan-interval` 配置，默认 `1m`，可通过 `INSTANCE_QOS_SCAN_INTERVAL` 覆盖。
任务只扫描当前表中的实例，按 `instance_id` 游标分页，每页 200 条、每次最多 50 页；未扫描完时在本节点内存跨 tick 保留游标。
初始 QoS 字段随 `NetworkPrepared` 投影写入，不等待定时扫描。
内部直接更新不创建或取消当前记录；已有公开当前记录到期后仍会进入以下重置流程，可能覆盖内部调整。

service 的 `expire` 处理先查询 Actor；实例有进行中的管理操作时暂不处理过期，后续扫描仍可处理尚存的当前记录。
当前目标到期且实例为 `ACTIVE` 时，在事务中锁定当前记录并重新核验截止时间，
先将关联历史记录的 `phase` 改为 `EXPIRED`，更新 `expiredAt`、`updatedAt`，再删除当前记录。
事务提交后，通过普通 `UpdateInstanceQos` 发送 `InstanceCreationProperties` 当前配置的父子端口默认速率及各自按 20% 派生的突发额度；本次重置使用新生成的独立 UUID 作为命令 `operationId`，不新增历史记录。
过期重置不执行公开更新的 20 M 取整、配置范围、不得降低速率或租约到期上限检查，直接使用当前默认配置；Actor 的执行规则不因此改变。
普通更新省略的端口也会重置；`0 / 0` 表示取消限速。命令不携带截止时间，Workflow 按普通限速更新执行。
`EXPIRED` 表示业务记录已完成过期登记，不表示默认限速已在远端生效。
已发出的重置不等待结果、不重试；当前记录已移除，之后扫描不会因为该次命令被拒绝、丢失或执行失败而再次重置。
过期处理保留原 `expiresAt`、`switchedAt`、`replacedRecordId` 和登记目标，不新增业务历史行，也不在历史表保存默认限速快照。

实例网络删除成功时将 `NetworkPreparation.deleted` 标为 `true`，保留网络资源 ID 和最新执行结果供诊断。
该标记在后续删除步骤失败进入 `DELETE_FAILED` 时仍然保留。service 发现网络准备状态为空、网络已确认删除或实例为 `DELETED` 时，
在事务中取消当前业务记录并删除当前记录，不再发送 QoS 命令；仅开始删除或网络删除前发生失败时不按已删除网络清理。
租约 Actor 直接发起的实例删除也由同一扫描流程清理，不依赖 HTTP 删除入口。

QoS 命令、事件和快照统一使用 `stateVersion`，开发阶段不兼容旧字段名。
QoS 业务表按 `sql/read-model.sql` 的最终定义创建；已有旧表删除后重建 `instance_qos_record` 和 `instance_current_qos`，不迁移旧记录。
QoS 业务表由 service 直接维护，不通过重放实例投影重建；
Actor 事件和快照用于恢复已经受理且未完成的执行。过期处理由内置定时任务触发，不提供单独的过期 HTTP API。

## 用户资源清理

清理依次删除 UserActor 管理的全部区域网络、`SYSTEM` 和 `USER` Share，以及用户在各集群中的受管项目。
它不删除实例或平台预置的 LOCAL 网络，也不代替实例及其附着资源的删除流程。

每个集群的受管项目都确认已删除后，本轮清理才进入 `COMPLETED`。此时 `remainingNetworks`、`remainingShares` 和 `remainingProjects` 均为 0。
如果旧版清理已返回 `COMPLETED` 但仍有受管项目，再次提交清理请求会启动新一轮清理，删除剩余项目。

| 接口 | 请求 | 成功响应 |
| --- | --- | --- |
| `POST /iapi/v1/users/{userId}/cleanup` | 无请求体 | 清理意图持久化后返回 HTTP `202` 和当前清理状态 |
| `GET /iapi/v1/users/{userId}/cleanup` | 无请求体 | HTTP `200`，从 UserActor 查询清理阶段、当前资源、剩余数量和失败信息 |

以上为内部管理接口，`userId` 通过路径指定，使用应用用户 ID，不是 OpenStack Project ID。
`local` 环境可匿名调用，其他环境由调用服务使用 `client_credentials` 获取的 access token 通过[接口认证](running.md#接口认证)。

成功响应的 `result` 包含 `userId`、`phase`、`currentResourceId`、`remainingNetworks`、
`remainingShares`、`remainingProjects` 和 `failureMessage`。
GET 只读取 UserActor 当前状态。尚未发起清理时，`phase` 为 `IDLE`，剩余数量取自 Actor 管理的网络、Share 和项目。
清理期间，`currentResourceId` 是当前阶段按 Java 字符串顺序排列的第一个资源 ID。清理失败时，该字段为失败资源 ID。
UserActor 通过 `UserState.hasUnfinishedResources()` 检查项目、Share 和网络的持久化状态。
只要有资源处于 `CREATING`，就拒绝清理请求，不记录清理意图。资源均为 `READY` 或 `FAILED` 时才允许开始清理。
清理进行中及清理 `FAILED` 时，
`CreateProject`、`CreateShare`、`CreateNetwork` 均被拒绝，直到清理完成后才恢复创建。
拒绝沿用全局业务错误包装，以 HTTP `200` 返回业务 `code = 409`。

```text
IDLE → NETWORKS → SHARES → PROJECTS → COMPLETED
                 任一步失败 → FAILED
FAILED ──外部 POST 重试──→ 继续清理剩余资源
```

UserActor 用 `UserCleanupStateChanged(UserCleanupState cleanup)` 持久化每次阶段变更后的完整清理状态。
受理时记录 `NETWORKS`。网络清理完毕时记录 `SHARES`，Share 清理完毕时记录 `PROJECTS`，项目阶段结束时记录 `COMPLETED`。
每确认一个资源在 OpenStack 中已不存在，Actor 就持久化对应的 `UserNetworkDeleted(regionId)`、`UserShareDeleted(shareId)` 或
`UserProjectDeleted(clusterId)`，从自身状态移除该资源，再清理下一个。
在 `PROJECTS` 阶段，`currentResourceId` 是当前项目所属的 `clusterId`。
网络清理包含该用户网络对应的路由和接口；Share 清理逐个处理系统 Share 和所有用户 Share。
网络清理允许 `network:dhcp` 和 `network:distributed` 系统端口存在，由 Neutron 随子网和网络删除清理。
路由接口仍须匹配该项目、路由、网络和子网，解绑后再删除路由；记录的接口 ID 已不存在时，
按这些关联重新查找并校验接口。其他端口仍阻止清理，失败信息包含端口 ID 和 `device_owner`。

清理过程中重复 POST 返回当前进度，不同时启动另一轮。调用失败时，Actor 持久化一条 `UserCleanupStateChanged`，
其中包含 `FAILED` 阶段、失败资源 ID 和失败原因。失败资源和剩余资源保留在 Actor 状态中；已确认删除的资源不恢复，也不执行自动补偿。
`FAILED` 不自动重试，外部再次 POST 才继续清理剩余资源。
若远端资源仍被实例或其他资源占用，OpenStack 的 in-use 错误会使清理失败；解除占用后再重试。

UserActor 恢复时，`recoverState` 只对进行中的清理调用 `recoverCleanup`。
删除回调、轮询消息和阶段完成消息都要通过 `recoveryToken`、清理阶段和当前资源 ID 校验。
恢复时先查询当前资源，查询结果回到 Actor 并通过校验后，才决定下一步。
资源已删除时记录删除事件。资源仍存在时，只有恢复查询（`RECOVERY`）会重新提交删除，常规轮询（`POLL`）只安排下一次查询。
当前阶段没有剩余资源时直接进入下一阶段。清理处于 `FAILED` 时仍阻止创建，等待外部重试。
清理不设置业务截止时间，HTTP 仅等待 Actor 受理，不等待整个清理完成。
ask 和底层 HTTP 的通信超时不代表清理已撤销，调用方应通过 GET 确认当前进度。

## 用户资源读模型

`UserProjection` 处理项目、Share 和网络的状态变更及删除确认事件。用户从事件持久化 ID `User|<userId>`
解析；Share 按 `(user_id, share_id)` 唯一保存，网络和路由仍按 `(user_id, region_id)` 唯一保存。
`user_region_share.share_kind` 保存 `SYSTEM` 或 `USER`，`share_type` 继续保存 Manila 类型。
UserActor 串行处理同一用户的创建命令，保证每个区域的两种 Share 各自最多创建一个。
投影写入、共享详情查询和删除确认均使用主键 `(user_id, share_id)` 定位对应的 Share。

| 表 | 事件 | 保存内容 |
| --- | --- | --- |
| `user_cluster_project` | `ProjectStateChanged` | 项目名称、OpenStack 项目 ID、状态和失败原因 |
| `user_region_share` | `ShareStateChanged` | Share 应用类型、规格、名称、描述、访问用户名、Manila ID、导出路径、授权规则 ID、access key、状态和失败原因 |
| `user_region_network` | `NetworkStateChanged` | 请求的网段、DNS、网关，以及项目、LOCAL 网络、用户网络和子网 ID、状态和失败原因 |
| `user_region_router` | `NetworkStateChanged` | 路由、接口端口及关联网络/子网 ID，以及所属网络流程的状态和失败原因 |

项目、网络和 Share 都投影 `CREATING`、`READY`、`FAILED` 三种状态。项目创建时保存名称，
就绪时保存 OpenStack 项目 ID，失败时保存失败原因；使用项目映射时应筛选 `phase = 'READY'`。
投影直接读取 `ProjectStateChanged.project` 或 `NetworkStateChanged.network` 中的完整状态。每条事件均可独立写入读模型。
每条 `ShareStateChanged` 都携带完整的 `UserShareState`。投影读取事件中的规格、阶段、资源字段和失败原因，按逻辑 Share ID 写入读模型。
失败后重试的事件将投影更新为 `CREATING`，保留已确认的资源 ID 和导出路径，并清空 access key 和失败信息。
投影按创建时的命名规则写入名称和描述。处理新事件和回放已有事件时，均根据事件所属用户的 ID 和 Share 的区域 ID
生成 CephX 访问用户名，写入 `user_region_share.access_to`。
等待查询没有改变状态时不写事件；查询次数不作为持久化状态或投影字段。

router 由用户网络流程创建。每条 `NetworkStateChanged` 在同一个 JDBC 事务内更新网络、路由两条记录及版本；
该事务提交、处理器成功完成后，R2DBC 投影再独立保存 offset。
`CREATING` 状态包含请求规格和项目 ID，`READY` 状态一次补齐网络、子网、路由及接口 ID，`FAILED` 状态记录失败原因。
router 表中的 `phase` 表示整个用户网络流程，不表示 Neutron 路由运行状态。
网络表的网关和 DNS 来自请求规格；若网关由 Neutron 自动分配，投影中的 `gateway` 保持为空。

清理确认事件物理删除相应的读模型记录：

| 事件 | 删除范围 |
| --- | --- |
| `UserNetworkDeleted` | 按 `(user_id, region_id)` 删除 `user_region_router` 和 `user_region_network` |
| `UserShareDeleted` | 按 `(user_id, share_id)` 删除 `user_region_share` |
| `UserProjectDeleted` | 按 `(user_id, cluster_id)` 删除 `user_cluster_project` |

每条 DELETE 均要求 `projection_version` 小于删除事件的日志序号，避免旧删除事件移除更新的记录。
同一 User 的日志按序消费；同一事件涉及的网络、路由删除在一个 JDBC 事务内提交，Share、项目也先提交业务事务，
成功后再由 R2DBC 投影独立保存 offset。重复删除已不存在的记录不产生额外变化。
这些表不保留删除墓碑；新投影从头重放时，旧创建事件可能暂时重新插入已删除资源，消费到删除事件后才恢复最终状态。

项目和三个区域资源表均使用事件日志序号 `projection_version` 防止旧事件或重复事件覆盖最新状态。
Project、网络和 Share 的创建、就绪、失败事件通过 upsert 写入资源状态；即使就绪或失败事件先于创建事件
到达，也能插入完整记录，后到的创建事件不会清空资源 ID 或回退状态。
`created_at` 保留当前资源生命周期中已应用事件的最早时间，旧版本事件不会回填这个字段，避免删除后重建的资源被上一个生命周期改写；
`updated_at` 取最新版本事件时间。它们不是远端资源的创建和更新时间。`share_id` 是用户范围内的逻辑 Share ID，`os_share_id` 才是 Manila ID，
`size_gib` 的单位为 GiB。Share 状态为 `READY` 时，投影将访问凭据写入 `access_key`，其余阶段该字段为 NULL；
该字段同样受 `projection_version` 保护，旧事件不会清空已就绪的 access key。

执行 `sql/read-model.sql` 初始化读模型表。`user-resources-r2dbc-v1` 投影消费 User 事件更新读模型，
查询结果在投影追上事件日志后完整可见。
R2DBC 进度、事务边界及重建流程见[统一投影说明](running.md#r2dbc-投影与重建)；首次重放追平前保持业务入口暂停。
已有数据库待所有应用节点升级后，执行[清理进度表迁移](../sql/migrations/drop-user-resource-cleanup.sql)删除旧表。
对于含有旧生成列 `system_region_id` 的 `user_region_share` 表，先停止所有旧版用户资源投影，再执行
`sql/migrations/drop-share-system-region-id.sql` 移除旧唯一索引和生成列。该脚本保留已有 Share 行及投影偏移量。

已有 `instance_view` 表需执行 `sql/migrations/add-instance-subport-floating-ip.sql` 增加子端口浮动 IP 字段。
QoS 资源记录对应 `os_parent_qos_policy_id`、`os_parent_qos_ingress_rule_id`、`os_parent_qos_egress_rule_id`
及同名 `os_sub_qos_*` 字段；已有表先使用 `sql/migrations/add-instance-port-qos.sql` 增加这六个字段，
再执行 `sql/migrations/prefix-openstack-reference-fields.sql` 统一改名。

## 浮动 IP 读模型

`FloatingIpProjection` 消费 `FloatingIpActor` 的事件，投影名为 `floating-ip-r2dbc-v1`，
与其他投影一起由 `cloud.projection.enabled` 和 `cloud.projection.slice-ranges` 控制。
投影按事件中的内部 `floatingIpId` 匹配 `floating_ip.id`，直接更新已登记记录的 `status`、`port_mask`
和 `projection_version`。`status` 是非空 `VARCHAR(16)`，登记时默认为 `DISABLED`；实体和 Actor 共用 `FloatingIpState.Status` 枚举，JSON 使用枚举名称。
`FloatingIpEnabled`、`FloatingIpDisabled` 分别写入 `ENABLED`、`DISABLED`。
`FloatingIpDestructionStarted` 写入 `DESTROYING`，拒绝或异常产生的 `FloatingIpDestructionFailed` 恢复为 `DISABLED`，两者保留当前端口位图。
`FloatingIpDestroyed` 写入 `DESTROYED` 并清空端口位图。
销毁后的登记记录作为投影墓碑保留，普通查询不返回这些记录；`projection_version` 阻止旧事件和重复事件覆盖销毁状态。
Actor 保证 `DESTROYED` 为终态，`updateState` 只按事件版本更新，不再额外判断当前 `status`。
名称、描述、外部网络、地址和可选域名 `domain` 等字段仍由登记流程维护；域名最多 255 字符，省略、`null` 或空白均保存为 `NULL`。

`FloatingIpEnabled`、`FloatingIpDisabled`、`ForwardingPortAllocated` 和 `ForwardingDeleted`
携带事件生效后的完整端口位图 `usedPortMask`，投影将该总位图编码为标准 Base64 字符串，
写入 `floating_ip.port_mask` 的非空 `TEXT` 字段。空位图保存为空字符串 `''`，登记流程使用相同编码。
`FloatingIpEnabled` 只包含 `identity` 和合并后的完整 `usedPortMask`，恢复和投影使用事件中的合并结果；
状态中不再保存占用来源或单独的导入位图。
分配公网端口时置位，TCP/UDP 清理完成、Actor 释放端口后清位；失败或清理未完成时继续保留占用。
claim 已不存在时，`ForwardingDeleted` 携带当前位图，投影仍更新版本而不释放任何端口。
禁用后的启用请求将服务端查询到的占用并入总位图，同步前由人工确认无在途请求；启用和禁用均不释放任何端口。
位图第 0 位对应公网端口 10000。Actor 内部仍使用 `BitSet`，事件中的 `usedPortMask` 仍为
`BitSet.toByteArray()` 生成的 `byte[]`；Base64 转换只用于读模型存储，读取字符串后可先 Base64 解码，
再通过 `BitSet.valueOf()` 恢复位图。
分配和释放事件同时携带当时的枚举 `status`，与位图共用版本保护；禁用期间的清理不会重新启用浮动 IP。

同一投影同时将端口转发生命周期写入 `port_forwarding`，主键为
`(floating_ip_id, claim_id)`，同一 claim 在不同候选浮动 IP 上的尝试分别保存。
`floating_ip_id` 与 FIP Actor 的实体 key 一致；`region_id` 和 `os_floating_ip_id` 保留为资源信息及查询字段。
记录包含用户、实例、项目、`kind`（`SYSTEM`／`USER`）、目标 Neutron 端口、固定 IP、内部/公网端口、浮动 IP 地址及可空域名 `domain`、
TCP/UDP 规则 ID、阶段、失败原因、版本和创建/更新/删除时间。

| 事件 | 端口转发记录 |
| --- | --- |
| `ForwardingCreationRequested` | 写入请求规格和创建时的浮动 IP 域名，阶段为 `CREATING` |
| `ForwardingPortAllocated` | 写入预留的公网端口 |
| `ForwardingBecameReady` | 写入 TCP/UDP 规则 ID，阶段为 `READY` |
| `ForwardingCreationFailed` | 阶段为 `FAILED`，记录失败原因 |
| `ForwardingDeletionStarted` | 阶段为 `DELETING` |
| `ForwardingDeletionFailed` | 阶段为 `DELETE_FAILED`，记录失败原因 |
| `ForwardingDeleted` | 阶段为 `DELETED`，记录删除时间 |

浮动 IP 销毁开始、失败和完成事件同时更新 Actor 状态和登记记录的 `status`，不修改端口转发历史。
删除后保留已知的映射参数和规则 ID，供查询历史；这些字段不表示仍然占用端口，端口分配以 Actor 位图为准。
删除尚未创建的 claim 也写入 `DELETED` 记录，请求规格字段及 `kind` 为空。
Actor 清理过期 `outcomes` 时不删除这些数据库记录；同一 claim ID 在保留期后重新创建时，较新的创建事件重置该记录。
实例关联的端口转发统一从 `port_forwarding` 按 `instance_id` 查询。

创建请求、就绪、失败和删除开始等事件不改变位图。claim 状态和已删除结果继续保存在 Actor 事件及快照中。
快照保存枚举 `status`、`identity`、`claims`、`outcomes` 和总位图 `usedPorts`，不再分别保存 `enabled`、`destroying`、`destroyed`，也不包含 `importedPortMask`。
端口位图事件、实体和读模型统一使用 `status`，不再传递或保存 `enabled`、`destroyed` 布尔字段。
启用时 `identity` 非空以及 `usedPorts` 非空由调用方保证；构造方法保留两张 Map 的 `Map.copyOf()` 和 `BitSet` 克隆，
`usedPorts()` 访问器同样返回克隆，防止外部修改内部状态。
恢复保留快照及启用事件中的总位图，再按分配和删除事件更新相应端口位，
不从 `claims` 重建整个位图，登记时导入的其他端口占用继续保留。
任意命令都能触发 Actor 的日志恢复；Actor 从事件和快照恢复身份、总位图及转发状态，
未进入销毁流程时，恢复完成后继续处理 `CREATING`、`DELETING`，禁用状态也不跳过这些已受理的操作；
`DELETE_FAILED` claim 等待外部删除命令重试。
`status=DESTROYING` 时恢复仅继续删除浮动 IP；`status=DESTROYED` 时不再执行 OpenStack 资源操作。
同步总位图时使用从当次查询的完整 OpenStack 规则列表提取的公网端口整数列表。

`projection_version` 默认是 0，随后保存最近一次启停、端口位图或销毁状态事件的日志序号，只有更新的事件才能覆盖状态和位图。
`port_forwarding.projection_version` 保存该 claim 最近消费的事件序号，重复或旧事件不会覆盖较新状态。
登记记录在发送 Actor 启用命令前已提交，销毁后仍保留；`updateState` 返回 0 时直接忽略旧事件和重复事件，不再二次查询版本。
`status`、位图、端口转发记录及版本在同一个 JDBC 事务中提交，成功后 R2DBC 投影再独立保存 offset；转发更新事件缺少对应创建记录时，
投影仍报错而不推进 offset，避免丢失转发更新。投影不调用 Actor 或 OpenStack。
投影只更新已有 `floating_ip` 登记行，不创建名称、地址等登记元数据；升级前须核对这些基础记录。
事务重试及重建流程见[统一投影说明](running.md#r2dbc-投影与重建)。
浮动 IP 登记表使用 `sql/floating-ips.sql` 初始化，直接保存 `status` 和投影版本。内部接口通过 `projectionVersion` 返回投影版本。
`DESTROYING` 由销毁开始事件投影，未完成的销毁会在 Actor 恢复后的完成或失败事件中继续更新状态。
当前状态与事件结构直接用于开发阶段，不提供历史事件兼容转换。
端口转发表随 `sql/read-model.sql` 初始化，也可单独执行 `sql/migrations/add-port-forwarding-projection.sql`。
本次实体 key 和端口转发表主键调整按开发阶段重新初始化数据，不转换旧事件、快照、投影进度或旧表记录。
已有端口转发表可执行 `sql/migrations/add-port-forwarding-kind.sql` 增加类型字段；脚本不回填未知的历史类型。
缺少域名字段时执行 `sql/migrations/add-port-forwarding-domain.sql`，已有记录的域名为空；删除转发时保留该记录的原域名。
已有当前投影进度时，新增表不会自动补齐之前消费的事件；重建该读模型需要从创建事件开始重放。

## 实例读模型

`InstanceProjection` 将实例工作流状态和已确认的 QoS 速率、配套资源字段写入 `instance_view`。
投影名为 `instance-view-r2dbc-v1`，共用查询配置、R2DBC 进度及重建流程见[统一投影说明](running.md#r2dbc-投影与重建)。
`InstanceQosService` 维护 `instance_qos_record`、`instance_current_qos` 中的已登记目标，不写实例视图。
端口转发记录统一由 `FloatingIpProjection` 写入 `port_forwarding`，建表定义均位于 `sql/read-model.sql`。
`instance_view.os_security_group_id` 保存实例专属安全组 ID；本次状态和事件结构调整不提供历史数据兼容转换。
网络准备统一使用 `PREPARING_NETWORK`、`NetworkPreparationStarted` 和 `NetworkPrepared`，
不提供旧网络阶段、事件或快照的兼容转换。

创建事件写入名称、用户、集群、区域、资源规格、请求的逻辑 Share ID、VLAN 和
`SCHEDULING` 状态，以及创建规格中的 `ssh_username`、`ssh_passwd`、`jupyter_token`，项目及父子网络/子网 ID 暂为空。
`SchedulingStarted` 单独写入 `reservation_id`，值来自事件中的 `reservationId`，此时宿主机尚未选定，`hypervisor_id` 和 `hostname` 为空。
`HypervisorReservationStarted` 和 `HypervisorSelected` 将事件中的 `hypervisorId`、`hostname` 一起写入，并更新为 `RESERVING_RESOURCES` 阶段，
保留由 `SchedulingStarted` 写入的 `reservation_id`。
候选切换时同步更新 ID 和名称，沿用 `projection_version` 校验，重复或旧事件不会覆盖较新的选择；后续阶段更新保留 hostname。
`NovaCreationStarted` 仅将投影阶段更新为 `PROVISIONING`，`NovaServerCreated` 写入服务器 ID 和 Nova 状态。
`DependencyPreparationStarted` 再更新为 `PREPARING_DEPENDENCIES`；
`DependenciesPrepared` 补齐项目 ID、实际复用的逻辑 Share ID、父子网络和子网 ID；
`SecurityGroupPreparationStarted` 更新安全组准备阶段，`SecurityGroupPrepared` 写入专属安全组 ID；
`NetworkPreparationStarted` 更新为 `PREPARING_NETWORK`，`NetworkPrepared` 一次写入父子端口、
子端口浮动 IP、Trunk 资源，以及初始的父子端口 QoS policy、规则 ID 和限速值。`ForwardingPreparationStarted` 将实例投影置为 `PREPARING_FORWARDING`。
`ForwardingCreated` 写入内部端口 `22` 或 `8888` 对应的浮动 IP、可选域名和公网端口。其他转发事件只推进实例投影版本和时间，删除后保留最后确认的连接信息。
转发详情及历史统一由 FIP 事件投影到 `port_forwarding`。
`InstanceQosUpdated` 使用事件中的完整 `PreparedNetwork` 写入父子端口的 QoS policy、规则 ID 和当前限速字段
`parent_max_mbps`、`parent_max_burst_mbits`、`sub_max_mbps`、`sub_max_burst_mbits`；成功的到期重置同样通过该事件写入重置后的资源和速率。
未指定更新的端口保留在完整资源结果中，投影按结果中的两组 QoS 资源一起写入。
QoS 请求和失败事件只推进实例投影版本及更新时间，不改写这些资源字段。
QoS 资源更新与其他实例投影统一使用 `projection_version` 做幂等保护，防止旧事件或重复事件覆盖新状态。
`instance_view` 按 `sql/read-model.sql` 的最终定义创建。
已有库升级时，[合并增量脚本](../sql/migrations/migrate-rental-coupons-and-pricing.sql)中的 `ALTER TABLE instance_view` 会删除 `description`，并将 `remark` 改为 `TEXT`，保留已有备注。若只升级实例视图，应在旧版读写节点停用后仅执行这条语句。完整脚本还会[变更租赁表并删除旧体验券表](rentals.md#租赁数据初始化)。
`instance_view` 不再保存 `qos_update` JSON，已登记目标的业务阶段、截止时间和历史由独立 QoS 表及查询接口提供；重置执行成功且事件被投影时写入重置后的速率。
初始端口 QoS 字段在 `NetworkPrepared` 被投影后即可查询，不等待实例进入 `ACTIVE` 或下一轮过期扫描。
业务记录先登记目标，实例视图在成功资源事件被投影后才更新；发送或执行失败不会撤销业务登记，因此两者也可能持续不一致。
关闭 `cloud.projection.enabled` 后视图停止更新，service 仍执行业务登记和过期处理。
部署这项写入职责调整不会自动补齐已消费事件对应的缺失 QoS 字段；这些字段会在下一次成功资源事件投影时更新，
或通过重建实例读模型并从创建事件开始重放补齐。仅重置投影进度会被已有 `projection_version` 拦截。
这些管理事件不改变实例的 `ACTIVE` 阶段。
重启、重建的请求、Nova 受理、完成和失败事件同步实例生命周期阶段。
完成事件更新已确认的 `os_image_id` 和 Nova 状态。重建成功时根据完成事件中的镜像快照写入目标镜像的 `image_category_id`、`image_id`、`image_name`，缺少快照时不补查当前镜像目录；失败事件保存失败代码及原因。
请求和受理事件保留 `failed_at`，失败事件仅在其为空时写入异常时间；完成事件和 `InstanceActivated` 在实例进入 `ACTIVE` 时清空 `failed_at`。
新库使用 `sql/read-model.sql`，已有 `instance_view` 可执行
`sql/migrations/add-instance-network-management.sql` 增加两列 JSON 和四列限速值，不转换旧事件或快照。
该历史脚本中的 `user_forwardings`、`qos_update` JSON 均已停用，部署不再读写这些列的代码后，分别执行
`sql/migrations/remove-instance-user-forwardings.sql`、`sql/migrations/remove-instance-qos-update.sql` 删除旧列；新库不再创建这两列。
QoS 删列迁移保留已有速率、独立 QoS 表、事件日志和投影偏移量，无需重建实例读模型。
缺少 hostname 列时先执行 `sql/migrations/add-instance-hostname.sql`；脚本只加列，不回填历史名称，已消费的宿主机事件不会自动重新投影。
已有库若缺少镜像目录字段，需按 `sql/read-model.sql` 补齐 `instance_view` 表结构。实例列表和详情均读取该表中的 `image_category_id`、`image_id`、`image_name`。创建事件缺少镜像快照时，这些字段为 `null`，投影不查询当前镜像目录补齐。
部署前执行 `sql/migrations/rename-image-category-id.sql`，将 `image` 和 `instance_view` 的 `category_id` 原地改名为 `image_category_id`。实例和租约的事件及快照统一使用 `imageCategoryId`。
本地规格 ID 和硬件名称直接来自创建事件中的规格快照。创建事件缺少该快照时，`flavor_id`、`cpu_name`、`gpu_name` 为 `null`，投影不查询当前规格目录补齐。
新库使用 [sql/read-model.sql](../sql/read-model.sql) 创建 `instance_view.vram`，类型为 `INT NOT NULL DEFAULT 0`。实例创建事件携带总显存快照，投影直接保存该值。
缺少 SSH/Jupyter 连接字段时先执行 `sql/migrations/add-instance-connection-fields.sql`；脚本只加列，历史记录的账号凭据和 IP 为 `null`、端口为 `0`。
已有实例需重建实例读模型并从创建事件开始重放，才能补齐这些字段；仅重置投影进度会被已有 `projection_version` 拦截。
已有库若缺少 `remark` 列，先执行[新增实例备注脚本](../sql/migrations/add-instance-remark.sql)。备注由接口直接写入，重建读模型前应备份 `instance_id` 和 `remark`，待重放完成后按实例 ID 恢复备注。
旧 `nova_operation_id` 列可在部署不再读写该字段的代码后，通过 `sql/migrations/remove-instance-nova-operation-id.sql` 删除；新库、实例状态和查询接口均不再包含该字段。
`InstanceDeletionStarted` 将实例投影置为 `DELETING_NOVA`；各资源清理完成事件分别推进到上表中的下一删除阶段。
`NovaDeletionAccepted` 保存服务器 ID 并保持 `DELETING_NOVA`，只有 `InstanceDeleted` 才将投影置为 `DELETED`。
删除阶段切换保留已有资源 ID 和失败信息，便于查询进度及排查。
`InstanceDeletionFailed` 复用失败字段更新，将投影置为 `DELETE_FAILED` 并写入删除失败码和详情，仅在 `failed_at` 为空时记录异常时间，保留已有资源 ID。
实例阶段及 `projection_version` 在同一个 JDBC 事务内提交；处理器成功完成后，R2DBC 投影再独立保存 offset。
`os_project_id`、`os_image_id`、`os_flavor_id`、网络、子网、端口及共享存储 ID
来自事件中的 OpenStack 资源，`hypervisor_type` 是应用中的宿主机类型 ID。
`memory_gb`、`disk_gb` 和总显存 `vram` 的单位为 GB。
SSH 密码和 Jupyter token 随创建事件写入此表，查询接口通过 `sshPasswd`、`jupyterToken` 返回；共享存储访问凭据不写入此表。

每次状态更新以日志序号 `projection_version` 判断新旧，忽略相同或更早的事件，
避免重放时覆盖较新的状态和资源信息。进入 `ACTIVE` 时清除失败信息。
项目、网络等资源的字段在相应资源就绪事件投影后填入，之前保持为空。
宿主机和预留 ID 在发送预留命令前即写入，是否已预留成功需结合当前阶段判断。
新增的预留阶段、事件和状态字段不提供旧事件或快照的兼容转换。
查询实例的就绪映射时，从 `port_forwarding` 按 `instance_id` 和 `phase = 'READY'` 筛选，
并结合实例阶段判断可用性；删除和失败记录仍保留在该表中。
读模型反映已提交的事件处理结果，持久化 offset 可能稍后保存；HTTP `202` 返回时记录及最终状态可能尚未可见。
原有 `instance_port_forwarding` 表可通过 `sql/migrations/remove-instance-port-forwarding.sql` 删除；
该脚本保留 `port_forwarding`、Actor 持久化数据和投影进度。

## 宿主机资源读模型

宿主机类型通过 `regionId` 指定所属区域，数据库列为 `hypervisor_type.region_id`。已有数据库在部署前执行 [区域字段迁移脚本](../sql/migrations/add-hypervisor-type-region-id.sql)。旧记录的区域初始为 `NULL`，可通过 `PUT /iapi/v1/hypervisor-types/{id}` 配置。

宿主机类型和 GPU 类型分别通过布尔字段 `madeInChina` 标记是否为中国制造。两个标识由管理员独立设置，不根据厂商或关联关系推断，也不影响定价和调度。

公开和内部的宿主机类型、GPU 类型列表都支持可选查询参数 `madeInChina`。传 `true` 只返回标记为中国制造的类型，传 `false` 只返回未标记的类型，省略时不按此字段筛选。

`GET /api/v1/hypervisor-types` 只按宿主机类型自身的标识筛选，可与 `regionId`、`gpuVendorCode` 组合使用。如需查询关联 GPU 的标识，可用 `gpuTypeId` 匹配 `GET /api/v1/gpu-types` 返回的 `id`，读取对应的 `madeInChina`。

内部接口 `/iapi/v1/hypervisor-types` 和 `/iapi/v1/gpu-types` 的列表、详情、创建和更新响应均返回各自的 `madeInChina`。创建和 PUT 更新时，传入 `"madeInChina": true` 表示标记为中国制造，省略该字段按 `false` 保存，显式传入 `null` 会被拒绝。

已有数据库在部署前执行 [中国制造标识迁移脚本](../sql/migrations/add-made-in-china-to-hardware-types.sql)。`hypervisor_type.made_in_china` 和 `gpu_type.made_in_china` 的已有记录默认均为 `false`，可按实际情况修改。

宿主机元数据和资源账目统一保存在 `hypervisor_host`，调度直接查询该表。
`HypervisorProjection` 的投影名为 `hypervisor-resource-r2dbc-v1`，共用查询配置、R2DBC 进度及重建流程见[统一投影说明](running.md#r2dbc-投影与重建)。
宿主机查询统一通过 `HypervisorHostRepo` 和 `HypervisorHostMapper`；调度候选复用
`HypervisorHostEntity` 映射，再转换为调度器的 `HypervisorCandidate`。
新库使用 `sql/hypervisors.sql`；已有主机表可执行
`sql/migrations/remove-hypervisor-availability-zone.sql` 删除已移除的可用区字段。
`hypervisor_status` 表示 Actor 的 `ACTIVE`、`DRAINING`、`MAINTENANCE` 状态；
原有 `status`、`state` 仍表示 OpenStack 服务状态。
总容量只保留 `vcpus`、`ram`、`disk`、`gpus`；占用只保留 `used_vcpus`、`used_ram`、
`used_disk`、`used_gpus`，包含维护时导入的基础占用和随后由本系统确认的分配。
`reserved_*` 表示实例创建中的临时预留，与 OpenStack 的宿主机保留资源不同；
后者已包含在同步的基础占用中。`available_*` 是生成列，等于总容量减去 `used_*` 和 `reserved_*`。
内存和磁盘统一使用 GB，主机查询返回这些字段及 `projectionVersion`、`updatedAt`。

| 操作 | `reserved_*` | `used_*` | `running_vms` |
| --- | --- | --- | --- |
| 预留 | 增加请求资源 | 不变 | 不变 |
| 确认 | 扣减预留 | 增加确认分配 | +1 |
| 取消 | 扣减预留 | 不变 | 不变 |
| 释放 | 不变 | 扣减该实例的分配，保留基础占用 | -1 |

维护操作按以下顺序执行：

1. 人工同步 OpenStack 数据，将 CPU、内存、磁盘的总量和占用写入维护中的 `hypervisor_host`，并将 `used_gpus` 重置为 `0`。
2. 人工修改主机类型和 GPU 数量，直接保存到主机表。
3. 调用 `PUT /iapi/v1/hypervisor-hosts/{id}/enable`，服务读取主机记录，先发送 `UpdateCapacity`，
   收到成功回复后再发送 `EnableHypervisor`。

人工同步和修改 GPU 数量不发送 Actor 更新命令。Actor 仅在 `MAINTENANCE` 且没有预留、分配时
接受 `UpdateCapacity`，通过 `CapacityUpdated` 一并持久化总容量和基础占用，投影更新主机资源及版本。
基础占用取提交时主机表的 `used_*`，保存为 Actor 的 `baselineUsage`；重启从事件或快照恢复，
不会重新查询 OpenStack 并重复叠加。内存总量和占用均按 MB 除以 1024 换算为 GB，使用整数除法。
Nova 的主机接口不提供 GPU 容量和占用。单台同步和区域批量同步都会将本次同步到的维护中主机的 `used_gpus` 清零，保留人工配置的 `gpus` 和 `gpu_type`，不修改 `reserved_gpu`。重新启用时，Actor 以零作为 GPU 基础占用。同步前应确认没有其他系统占用该主机的 GPU。

进入维护前必须释放全部预留及分配；同步前还需确认没有在途的 Nova 创建、删除请求。
Actor 的计数为空不能证明外部操作已经结束。
区域同步在获取数据后通过同一个数据库事务写入，写入失败时整体回滚；非维护状态的主机跳过同步，
上游列表中缺失的主机不会自动删除。新主机也按上述顺序同步、配置并启用。
候选查询按区域、宿主机类型、可选 hostname、状态和可用资源过滤，最终仍由 Actor 原子校验资源并预留。

`projection_version` 保存最近一次资源或状态事件的日志序号，同一行内的容量、资源增减、
维护状态和维护计划共用该版本保护，重复或旧事件不会重复计数或覆盖新状态。
设置维护计划时，请求体中的 `expectedMaintenanceTime` 使用 ISO 8601 格式的 UTC 字符串，例如 `2026-11-25T10:30:00.000Z`。宿主机 Actor 将 `allocations` 中已确认且未释放的实例 ID 写入排空事件。投影按这些 ID 批量更新对应实例视图的预计维护时间，与宿主机的更新在同一事务中提交。
重新启用宿主机时，投影将 `hypervisor_host.hypervisor_status` 更新为 `ACTIVE`，并在同一事务中清空宿主机和本次维护计划所记录实例的预计维护时间。
实例视图通过 `expectedMaintenanceTime` 返回维护时间，使用 ISO 8601 UTC 字符串，例如 `2026-11-25T10:30:00Z`。
已有数据库在升级前需执行[实例维护时间迁移](../sql/migrations/add-instance-expected-maintenance-time.sql)添加该列。初始值为 `NULL`，在设置维护计划时按事件中的实例 ID 写入。
`hypervisor_host.expected_maintenance_time` 和 `instance_view.expected_maintenance_time` 均使用 `DATETIME(6)` 保存 UTC 时间。旧库中这两个列原本也是 `DATETIME`，切换 UTC 时必须按历史实际写入时区转换已有值，不能仅改连接配置；步骤见[数据库时间](running.md#数据库时间)。
`running_vms` 只统计 Actor 已确认且未释放的实例分配，与资源增减在同一条 SQL 中更新，
并与 `projection_version` 在同一 JDBC 事务中提交，成功后 R2DBC 投影再独立保存 offset。`CapacityUpdated` 将预留计数和 `running_vms` 置零，
此时 Actor 已保证没有预留和分配；人工同步、修改 GPU 数量及单独更新状态不修改这些计数。
分配明细保留在 Actor 的 `allocations` 中，用于释放、幂等判断和重启恢复。
主机必须先登记；若更新事件对应的主机记录不存在，投影报错并停止推进 offset，避免丢失资源账目。
迁移时若发现主机已被物理删除而历史日志仍保留，须先核对并处理登记数据与日志的对应关系，不能直接跳过事件。
已有较高版本的资源行会跳过更早事件，更换投影名称不能自动纠正过去漏事件造成的资源计数偏差。

新库执行 `sql/hypervisors.sql` 创建包含资源字段的主机表，再执行 `sql/read-model.sql` 创建实例、用户等读模型表。
[投影版本列改名脚本](../sql/migrations/rename-projection-version.sql)只修改数据库列名。宿主机 Actor 快照使用 `stateVersion`，不兼容旧字段名。
以下重建步骤仅适用于仍使用旧版宿主机资源计数结构的开发库。该结构不提供旧资源计数、事件或快照的兼容转换。
这类开发库需在停止应用后重建宿主机资源读模型，并清理对应 Hypervisor 的旧日志、快照及投影进度，
恢复应用后重新同步主机、配置 GPU 并启用，不能只重置表里的计数而保留旧 Actor 状态。
`CREATE TABLE IF NOT EXISTS` 不会修改已有表结构，旧 `hypervisor_resource` 表不再使用。
原有 `instance_allocation` 表可通过 `sql/migrations/remove-instance-allocation.sql` 删除；
该脚本只删除旧表，不重置主机计数、事件版本或投影进度。
