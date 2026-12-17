# 应用启动

使用 JDK 21 或以上版本。应用使用 Pekko 的 `virtual-thread-executor`，应用 JVM 需要以下参数，
以便 Pekko 通过反射读取虚拟线程默认调度器的负载指标：

```text
--add-opens=java.base/java.lang=ALL-UNNAMED
```

## IntelliJ IDEA

在 `Run → Edit Configurations → ArcreactorApplication → Modify options → Add VM options`
中添加上述参数，再重新启动应用。该参数属于应用的 VM options；IDE 自身的 JVM 参数和
应用的 Program arguments 不控制这一权限。

## Maven

`pom.xml` 已在 `spring-boot-maven-plugin` 的 `jvmArguments` 中配置该参数，使用以下方式启动时自动生效：

```shell
./mvnw spring-boot:run
```

Spring Boot Maven 插件会创建应用 JVM；只设置 Maven 自身的 JVM 参数不能替代应用的
`jvmArguments`。参见 [Spring Boot 启动参数说明](https://docs.spring.io/spring-boot/maven-plugin/run.html)。

## 可执行 JAR

直接启动 JAR 时，参数放在 `-jar` 前面：

```shell
java --add-opens=java.base/java.lang=ALL-UNNAMED -jar target/arcreactor-0.0.1-SNAPSHOT.jar
```

## 数据库时间

数据库中表示绝对时间的日期时间列统一使用 `DATETIME(6)`，保存 UTC 日历时间，精度为微秒。
这包括业务表时间、Pekko 事件日志的 `db_timestamp`，以及投影的 `timestamp_offset`、`timestamp_consumed`。
`DATETIME` 本身不保存时区，因此 JDBC、R2DBC 和执行运维 SQL 的会话都必须按 UTC 读写。
已有 `BIGINT` 时间列保留原类型和数值，包括快照的 `write_timestamp`、投影管理表的 `last_updated`；
它们沿用框架的 epoch 时间约定，不参与日期时间列转换。
MyBatis XML 中的 `jdbcType=TIMESTAMP` 表示 JDBC 日期时间类型，不是 MySQL 物理列类型；
现有 `InstantTypeHandler` 和这些映射继续用于 `Instant` 与 `DATETIME(6)` 的读写。

JDBC URL 默认配置 `connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&preserveInstants=true`。
`DATABASE_URL` 仍可覆盖整个 URL，部署时提供的覆盖值也必须包含这三个参数，不能沿用旧的 `GMT+8` URL。
R2DBC 通过 `UtcMySqlConnectionFactoryOptionsCustomizer` 在 Pekko 构造连接选项后固定同样的三个参数，
确保连接编解码和 MySQL 会话都使用 UTC。`CURRENT_TIMESTAMP(6)`、`NOW(6)` 等函数依赖会话时区，
手工导入或写入这些表前也应设置 `SET SESSION time_zone = '+00:00'`。

Pekko 的 MySQL 查询使用 `UNIX_TIMESTAMP()` 处理时间分桶。要让该链路处理 2038 年之后的时间，
数据库需为 **MySQL 8.0.28 或以上版本，并运行在 64 位平台**；仅确认是 MySQL 8 不足以判断。
部署前可用 `SELECT VERSION(), @@version_compile_machine` 确认版本和构建平台。
较早的 MySQL 8.0 或 32 位环境仍受该函数的 2038 年范围限制，单独修改列类型不能解决查询链路的限制。
参见 [MySQL 8.0.28 的时间函数变更](https://dev.mysql.com/doc/relnotes/mysql/8.0/en/news-8-0-28.html)。

已有库按以下顺序切换；新库直接使用当前建表 SQL，不运行这份旧库迁移：

1. 暂停业务入口，停止所有应用节点、Actor 定时任务、到期扫描、投影及其他数据库写入者，等待在途事务结束。备份目标库的结构和数据，确保事件日志、读模型及投影进度来自同一备份点，并确认备份可恢复。
2. 分别核对 `hypervisor_host.expected_maintenance_time` 和 `instance_view.expected_maintenance_time` 已有值的实际历史时区。它们原本就是不含时区的 `DATETIME`，不能仅依据旧 JDBC URL 推断。若已有值代表北京时间，源偏移填 `+08:00`；已有值代表 UTC 或列全为空时填 `+00:00`。两个列的偏移可以不同；同一列混有多种偏移或受夏令时影响时，需要先按记录来源制定转换方案，不能套用一个固定偏移。
3. 审核 [UTC 日期时间迁移脚本](../sql/migrations/migrate-time-columns-to-utc-datetime.sql) 的列清单，编辑脚本顶部的三个 `SET` 值，再在已选择目标数据库的独立 MySQL 连接中执行整个脚本。三个变量的默认值都是 `NULL`，不能只在执行文件前设置会话变量，因为文件顶部会重新赋值。连接应开启 `autocommit`、没有未完成事务，并且不启用 `NO_BACKSLASH_ESCAPES`；不要用事务包裹脚本或使用客户端的 `--force` 选项跳过错误。
4. 确认脚本返回 `Complete`，且迁移标记中的 `completed_at` 非空后，再启动使用 UTC JDBC/R2DBC 配置的新版本。检查实际部署的 `DATABASE_URL` 已同步 UTC 参数，待投影恢复消费后再开放业务入口。

| 脚本顶部变量 | 必填值 |
| --- | --- |
| `@utc_datetime_migration_confirmation` | 完成停写及备份核验后填 `WRITES_STOPPED_AND_BACKUP_VERIFIED` |
| `@hypervisor_maintenance_source_utc_offset` | 宿主机维护时间的历史固定偏移，例如 `+08:00` 或 `+00:00` |
| `@instance_maintenance_source_utc_offset` | 实例维护时间的历史固定偏移，独立核对，例如 `+08:00` 或 `+00:00` |

填好脚本后，可在仓库根目录用 MySQL 客户端执行。以下 `DB_HOST`、`DB_USER`、`DB_NAME` 是待替换的连接信息，密码通过客户端提示输入：

```shell
mysql --host=DB_HOST --port=3306 --user=DB_USER --password --database=DB_NAME < sql/migrations/migrate-time-columns-to-utc-datetime.sql
```

源偏移必须使用 `±HH:MM`，范围为 `-13:59` 至 `+14:00`，即使列全为空也要显式填写。
脚本先在同一事务中将两个旧 `DATETIME` 维护时间按各自偏移转换为 UTC，并保存转换标记；
其他旧 `TIMESTAMP(6)` 列则在 `time_zone='+00:00'` 的会话中改为 `DATETIME(6)`，保留同一绝对时刻对应的 UTC 值。
迁移保留列的空值、默认值、`ON UPDATE` 和注释定义，不转换 `BIGINT` 时间字段、事件或快照载荷。
脚本结束时恢复该连接原有的时区及 `group_concat_max_len`；之后的手工写入仍需自行保证 UTC 会话。

迁移要求清单中的 48 个时间列存在且类型、精度符合预期，结构不匹配时会停止，需先核对实际结构。
没有本迁移标记、但原 `TIMESTAMP` 列已被改为 `DATETIME` 时也会拒绝执行，必须先核对之前的转换方式和数据时区。
较旧库缺少清单中的列时，应按实际结构制定迁移顺序，不能直接套用已改为 `DATETIME` 的新版本增量 DDL 后重跑。
DDL 会隐式提交，部分 DDL 失败时要继续停写，排查后使用**完全相同的源偏移**重新运行脚本，
不能直接重新启动旧时区应用。`_arcreactor_utc_datetime_migration` 保存源偏移、维护时间转换标记及完成时间；
重跑会跳过已完成的转换，不能删除或编辑标记以强制重跑，否则可能重复扣减历史偏移。
若从备份恢复，数据与迁移标记必须恢复到同一状态。脚本不由应用自动执行。

## R2DBC 投影与重建

六类事件投影统一使用 `R2dbcProjection.atLeastOnceAsync`，通过公共 `projection-query` 配置读取 R2DBC
`eventsBySlices`。该配置继承共享查询设置并关闭 `publish-events`，从数据库轮询及回溯读取事件，
避免从头重放时实时发布的新事件先于历史扫描推进消费进度；查询结果的可见延迟受轮询间隔影响。
R2DBC 投影管理 timestamp offset、每个 persistence ID 的序号及回溯事件。

每张表的 `projection_version` 由下表对应的投影维护，记录该行最近应用的事件序号（`envelope.sequenceNr()`）。
序号只在同一个 persistence ID 内比较。租约投影写入订单租期时不推进订单版本，宿主机投影写入实例维护时间时
也不推进实例版本。Java 实体和 API 响应统一使用 `projectionVersion`。升级时，客户端需同步改用新字段名。

| 投影 | 投影名称 | 维护版本的表 |
| --- | --- | --- |
| 宿主机资源 | `hypervisor-resource-r2dbc-v1` | `hypervisor_host` |
| 实例 | `instance-view-r2dbc-v1` | `instance_view` |
| 用户资源 | `user-resources-r2dbc-v1` | `user_cluster_project`、`user_region_share`、`user_region_network`、`user_region_router` |
| 浮动 IP 与端口转发 | `floating-ip-r2dbc-v1` | `floating_ip`、`port_forwarding` |
| 租约 | `lease-rental-r2dbc-v1` | `lease_view` |
| 订单 | `order-rental-r2dbc-v1` | `order_view` |

旧库从 `workflow_version` 和 `resource_version` 升级时，先停止所有旧版应用节点。
若缺少 `lease_view.created_at`，先执行依赖旧列名的[租约创建时间迁移](../sql/migrations/add-lease-created-at.sql)。
然后执行一次[投影版本列改名脚本](../sql/migrations/rename-projection-version.sql)。
脚本只改投影表的列名，保留原值和默认值，不转换 Actor 事件或快照。新库直接使用当前建表脚本。

`InstanceWorkflowState` 和 `HypervisorState` 使用 `stateVersion` 记录 Actor 当前状态版本。
`ReconcileInstanceForwardings`、`UpdateInstanceQos` 和 QoS 事件中的 `InstanceQosUpdate` 也使用 `stateVersion`。
投影异步消费事件，读模型的 `projectionVersion` 可能滞后。需要校验 Actor 当前状态的命令应使用查询 Actor 得到的 `stateVersion`。
开发阶段只读写 `stateVersion`，不兼容使用旧版本字段名的命令、事件和快照。

各处理器通过 `AsyncJdbcProjectionHandler` 执行 MyBatis 写入：同一事件涉及的业务字段和版本在同一个
JDBC 事务中先提交，处理器成功完成后，R2DBC 投影再独立保存 offset。两次提交不属于同一事务。
进程在业务提交后、offset 保存前退出时，事件会再次投递；保留的读模型行通过版本字段跳过已应用的事件，
防止重复计数或覆盖较新状态。用户资源删除按版本条件执行，重复删除已不存在的记录不产生额外变化。
投影只维护数据库读模型，不调用 Actor、OpenStack 或钱包接口。

六类投影共用 [sql/persistence.sql](../sql/persistence.sql) 定义的
`pekko_projection_timestamp_offset_store` 和 `pekko_projection_management`，按投影名称及分片范围区分进度。
新库直接使用该脚本初始化持久化表和投影进度表。

重建投影需要完整事件日志，以及 `hypervisor_host`、`floating_ip` 的基础登记行。
浮动 IP 投影不创建登记元数据，宿主机资源投影也要求对应的主机登记仍然存在。
重建期间暂停业务入口，按当前表结构准备读模型及对应的投影进度；启动后等待各分片追平并确认状态，再开放业务入口。
没有 R2DBC 进度的投影从保留的事件日志开始重放，已有进度的投影继续从保存的位置消费。

用户资源采用物理删除，不保存删除墓碑。首次从头重放时，早期创建事件可能暂时重新插入已删除的项目、网络、
路由或 Share；消费到对应删除事件后才恢复最终状态，因此不能在重放未追平时开放业务入口。
已有较高 `projection_version` 的行会跳过更早事件，重放不会自动修复过去漏事件
造成的历史资源计数或字段缺失；这类数据须结合完整日志另行核对、回填或有计划地重建。
只保留 Actor 快照不足以重建这些事件投影。

读模型中有由其他投影或接口维护的字段，例如订单的租期、实例的预计维护时间和备注。
清表重建需要分别安排这些字段的恢复，不能假设单一投影会补齐整张表。
租约、订单缺行的恢复条件及历史租期限制见[租约投影说明](rentals.md#投影与查询)。

## 定时扫描锁

租约到期扫描和实例 QoS 到期扫描使用 ShedLock 7.12.0 的 Spring、Redis 集成，
通过 `RedisLockProvider` 复用现有 `RedisConnectionFactory`，各节点共用同一个 Redis 数据库中的锁。
连接参数见 [Redis 会话](#redis-会话)，参见 [ShedLock Redis 官方说明](https://github.com/lukas-krecan/ShedLock#redis-using-spring-redisconnectionfactory)。

| 锁名 | 扫描间隔配置 | 环境变量 | 默认值 |
| --- | --- | --- | --- |
| `RentalDueScanner.scan` | `rental.scan-interval` | `RENTAL_SCAN_INTERVAL` | `1m` |
| `InstanceQosExpiryScanner.scan` | `instance.qos.scan-interval` | `INSTANCE_QOS_SCAN_INTERVAL` | `1m` |

两个 scanner 的 `scan()` 方法直接叠加 `@Scheduled` 和 `@SchedulerLock`，
获取锁后在方法内检查应用就绪状态及租约扫描的投影开关；提前返回也遵守 `lockAtLeastFor`。
每个锁的 `lockAtLeastFor` 使用对应扫描间隔；竞争锁失败的节点跳过本次执行，不等待。
`ShedLockConfig` 通过 `@EnableSchedulerLock(defaultLockAtMostFor = "10m")` 将最长锁时间固定为 `10m`；
同步扫描耗时须小于该值，任一扫描间隔不得超过该值。
锁保护同步扫描和消息派发，不等待异步 Actor 或 QoS 业务结束。
租约扫描的时间窗口进度与 QoS 扫描的分页游标均只保存在各节点内存中，不会因加锁成为全局进度。
租约重启后从当前时间前一天重新扫描；每轮成功派发后从本轮结束时间前 5 秒继续，可补扫回看范围内的晚到或回填投影，超过该范围的历史投影不会补扫，具体规则见[租约说明](rentals.md)。

## 虚拟线程负载指标告警

`Failed to get the default scheduler of virtual thread` 表示 Pekko 无法访问默认调度器。
Pekko 1.7.0 会捕获该异常并输出告警，虚拟线程执行器仍会创建。
当前 `virtual-thread-dispatcher` 配置为普通 `Dispatcher`，告警中出现 `BalancingDispatcher`
不表示应用配置了该类型。补齐上述 VM options 后重新启动即可开放所需的反射访问。

## 接口时间

请求体、查询参数和响应中的时间统一使用 ISO 8601 格式的 UTC 字符串，以 `Z` 结尾，例如 `2026-12-11T08:00:00Z` 或 `2026-12-11T08:00:00.123Z`。小数秒可有可无，客户端不应依赖固定的小数位数。前端可使用 `Date.toISOString()` 生成请求时间；服务通过 `Instant` 处理时间，响应不依赖部署时区。旧的无时区格式不再用于 API 时间，`API_TIME_ZONE` 配置已移除。

前端用 `new Date(value)` 解析响应时间，展示时按业务需要转换时区。例如以下代码显示北京时间，并对 `null` 或缺失值显示占位符：

```javascript
const formatBeijingTime = (value) => value == null
  ? "—"
  : new Date(value).toLocaleString("zh-CN", {
      timeZone: "Asia/Shanghai",
      hour12: false,
    });

formatBeijingTime("2026-12-11T08:00:00Z"); // 北京时间 2026 年 12 月 11 日 16:00:00
```

不要手动给 UTC 时间加减 8 小时；格式化时指定时区即可。

## Redis 会话

应用通过 `spring-boot-starter-session-data-redis` 自动配置 Spring Session，
将 Servlet `HttpSession` 存储到 Redis。参见 [Spring Boot 官方说明](https://docs.spring.io/spring-boot/4.1/reference/web/spring-session.html)。

启动前准备可访问的 Redis 服务，连接与会话参数支持通过环境变量覆盖：

| 环境变量 | 默认值 | 用途 |
| --- | --- | --- |
| `REDIS_HOST` | `localhost` | Redis 地址 |
| `REDIS_PORT` | `6379` | Redis 端口 |
| `REDIS_USERNAME` | 空 | Redis ACL 用户名 |
| `REDIS_PASSWORD` | 空 | Redis 密码 |
| `REDIS_DATABASE` | `0` | Redis 数据库编号 |
| `REDIS_CONNECT_TIMEOUT` | `3s` | 连接超时 |
| `REDIS_TIMEOUT` | `3s` | 读取超时 |
| `SESSION_TIMEOUT` | `30m` | 会话最大空闲时间 |
| `SESSION_REDIS_NAMESPACE` | `arc-reactor:session` | 会话键前缀 |

需要会话的业务通过 `HttpServletRequest.getSession()` 或注入 `HttpSession` 使用。
会话属性默认使用 Java 序列化，自定义属性对象需要实现 `Serializable`。
受保护的 `/api/**` 和 `/iapi/**` 请求使用无状态认证。

## 接口认证

`GET /api/v1/regions`、`GET /api/v1/regions/{id}`、`GET /api/v1/hypervisor-types`、`GET /api/v1/hypervisor-types/{id}` 和 `GET /api/v1/gpu-types` 在所有环境中均可匿名访问，也支持 `HEAD`。
其余 `/api/**` 接口要求认证。
用户接口在需要当前用户时通过 `@CurrentSecurityContext(expression = "authentication.name")`
取得应用用户 ID，再将其传给负责查询或变更的 Service。

`local` 环境允许匿名调用全部 `/iapi/**` 接口。业务所需的目标 `userId` 通过接口参数传入。
以下本地请求查询 `test-user-003` 的清理进度。

```shell
curl 'http://localhost:9001/iapi/v1/users/test-user-003/cleanup'
```

其他环境（含默认 profile）由 OAuth2 Resource Server 保护 `/iapi/**`。服务客户端使用
`client_credentials` 获取 access token，Resource Server 根据 `OIDC_ISSUER_URI` 校验 JWT。
在这些环境运行内部接口的 HTTP 示例时，在私有环境文件 `http-client.private.env.json` 中设置
`iapiAccessToken`，并为请求添加 `Authorization: Bearer {{iapiAccessToken}}`。

本地调试时设置 `SPRING_PROFILES_ACTIVE=local`，或在 IDEA 的 Active profiles 中填写 `local`。
访问受保护的用户接口时通过 `X-TEST-USERID` 指定当前用户，缺失、空白或去除首尾空白后超过 255 字符时返回 HTTP `401`。
该方式只模拟用户身份，不额外授予角色。

```shell
curl 'http://localhost:8080/api/v1/leases' \
  -H 'X-TEST-USERID: test-user-003'
```

`local` 的模拟用户身份保存在当前请求的认证上下文中，异步结果分派时可恢复。

其他 profile（包括未显式指定 profile）的受保护用户接口也由 OAuth2 Resource Server 校验 Bearer JWT，
使用认证后的 `authentication.name` 作为当前用户 ID。

```shell
curl 'http://localhost:8080/api/v1/leases' \
  -H "Authorization: Bearer $ACCESS_TOKEN"
```

当前用户通过 `/api/v1/instances` 查询和管理实例，通过 `/api/v1/shares` 访问共享存储。
公开接口按当前用户从数据库读取实例、共享存储、租约和订单。刚提交的异步操作会在投影更新后反映到查询结果中。体验券列表也按当前用户查询。
通过用户接口创建实例和租约时，Controller 将 `authentication.name` 写入创建参数的顶层 `userId`，请求体可省略该字段。用户接口的资源查询和变更使用认证用户检查归属，
访问其他用户的资源沿用资源不存在的业务错误。
内部实例接口 `/iapi/v1/instances` 和租约接口 `/iapi/v1/leases` 的创建、详情和变更操作，均从必填查询参数 `userId` 取得资源所有者；两个列表的 `userId` 可选。
内部服务通过 `POST /iapi/v1/shares?userId={userId}` 创建指定用户的共享存储，使用响应中的 `shareId` 调用 `GET /iapi/v1/shares/{shareId}?userId={userId}` 查询详情。
内部查询也直接读取数据库。实例列表、详情和端口转发与对应用户接口共用数据来源和响应字段。
`GET /iapi/v1/instances` 的 `userId` 可选；省略时查询所有用户的实例，可按 `regionId`、`phase` 筛选。
`GET /iapi/v1/floating-ips` 查询全部浮动 IP 登记记录（含 `DESTROYED`），可按 `regionId`、`status` 筛选。
`GET /iapi/v1/leases` 可按 `userId`、`phase` 筛选，省略 `userId` 时查询全部用户的租约。
`GET /iapi/v1/shares` 可按 `userId`、`regionId`、`kind`、`phase` 筛选，省略条件时查询全部共享存储。
`GET /iapi/v1/trial-vouchers` 可按 `userId`、`status` 筛选，省略条件时查询全部体验券。
内部 QoS 历史和当前记录先按 `userId` 核对实例归属，再读取对应的 QoS 表。
内部服务发放体验券时从请求体读取持券人的 `userId`；体验券详情和禁用操作通过 `userId` 查询参数指定持券人。

## API 文档

应用接入 [springdoc-openapi](https://springdoc.org/)，启动后按默认端口 `9001` 访问：

- Swagger UI：<http://localhost:9001/swagger-ui.html>
- 用户接口文档：<http://localhost:9001/v3/api-docs/api>，包含 `/api/**`。
- 内部接口文档：<http://localhost:9001/v3/api-docs/iapi>，包含 `/iapi/**`。
- 全部接口文档：<http://localhost:9001/v3/api-docs>。

Swagger UI 默认选择 `api` 分组，可通过页面上的分组下拉框切换为 `iapi`。
文档页面和文档 JSON 可以直接访问。

`local` 环境的 `iapi` 分组可直接使用 **Try it out**。其他环境在 **Authorize** 中通过
`serviceBearer` 填写服务客户端的 access token。
`api` 分组在 `local` 环境使用 `testUserId` 填写测试用户 ID，其他环境使用 `bearerAuth` 填写用户 access token。
**Try it out** 会按所选接口发送相应凭据。清理接口的 `userId` 另填在路径参数中。
