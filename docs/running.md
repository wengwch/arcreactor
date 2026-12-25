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

## 数据库迁移

Flyway 统一管理项目根目录 [db/migration](../db/migration) 中的版本化 SQL。
`local` 和 CLI 都从工作目录读取 `filesystem:db/migration`。在 IntelliJ IDEA 中运行时，
将 **Working directory** 设为项目根目录（`$PROJECT_DIR$`），无需手动复制 SQL。
Maven 将迁移脚本打包到 JAR 的 `BOOT-INF/classes/db/migration/`。测试容器只部署 JAR，
`test` 继承 [默认配置](../src/main/resources/application.yaml) 的 `classpath:db/migration`，无需挂载源码目录。
如需在项目目录外以 `local` 运行打包后的 JAR，
设置 `SPRING_FLYWAY_LOCATIONS=classpath:db/migration` 使用包内脚本。
V1 至 V9 在空库中创建 32 张表，包含 Pekko 事件日志、快照、投影进度和业务表。
[V10](../db/migration/V10__rename_hardware_type_id_columns.sql) 将 `hypervisor_host`、`flavor`、`image_category` 和 `instance_view` 中的硬件类型引用列改为以 `_id` 或 `_ids` 结尾，保留原有数据。
[V11](../db/migration/V11__add_instance_snapshot_names.sql) 为 `instance_view` 增加区域、机型、规格、内存类型和磁盘类型名称列。已有实例的五个新字段均为 `NULL`。
[V12](../db/migration/V12__allow_null_region_cluster_id.sql) 允许 `region.cluster_id` 为 `NULL`。未绑定集群的区域始终视为停用，内部管理接口仍可查看和编辑。
[V13](../db/migration/V13__add_instance_initial_qos.sql) 为 `instance_view` 增加父子端口初始速率和突发额度，已有记录不回填。QoS 到期时使用 Actor 保存的创建规格恢复带宽。
[V14](../db/migration/V14__drop_floating_ip_port_mask.sql) 直接删除 `floating_ip.port_mask`。端口占用由浮动 IP Actor 维护，不转换历史事件或快照。
升级到 V14 前，停止所有旧版节点和投影，备份业务表、事件日志、快照和投影进度，再按顺序执行未应用的迁移并启动新版服务。
新旧节点不能混用。创建和列表响应移除了 `portMask`，需要位图的客户端改用端口占用接口，并按公网端口号直接取位。
Flyway 单独维护 `flyway_schema_history`，后续迁移只执行尚未应用的版本。

| Spring profile | 启动时迁移 | 使用方式 |
| --- | --- | --- |
| `local` | 开启 | Spring Boot 复用 JDBC 数据源，迁移成功后才创建 Pekko ActorSystem |
| `test` | 开启 | 启动时执行 JAR 内的迁移脚本 |
| 未指定或其他环境（含 `prod`） | 关闭 | 先用 Flyway CLI 迁移，再部署应用 |

可用 `SPRING_FLYWAY_ENABLED` 覆盖启动开关。测试容器若曾设置 `SPRING_FLYWAY_LOCATIONS=filesystem:db/migration`，
需移除该覆盖，以使用 JAR 内的脚本。

### 首次初始化

1. 在首次迁移前，用具有建库权限的账号连接目标 MySQL 服务器，手动执行[建库脚本](../db/create-database.sql)。
   新库 `arc_reactor` 使用 `utf8mb4` 和 `utf8mb4_zh_0900_as_cs`。已有同名库时，脚本保留原配置和数据，
   并显示实际字符集和排序规则。脚本不改变客户端连接的排序规则。数据库版本和 UTC 连接要求见[数据库时间](#数据库时间)。
2. Spring JDBC 使用 `DATABASE_URL`，Pekko R2DBC 使用 `DB_HOST`、`DB_PORT`、`DB_NAME`。
   两者共用 `DATABASE_USER` 和 `DATABASE_PASSWORD`。更换库时要同时调整两套连接，确保指向同一个库。
3. 本地开发时设置 `SPRING_PROFILES_ACTIVE=local` 后启动应用即可建表。可以先配置区域，启用前再绑定 OpenStack 集群。
   从 enqcloud 迁移时，可用[统一迁移脚本](rental-history.md)先以 `--stage base` 处理区域、硬件、规格、镜像分类和镜像，再以 `--stage history` 处理历史租赁、实例镜像分类回填和体验券。
   如只需创建区域，可使用内部管理接口 `POST /iapi/v1/regions`。启用前应核对区域 ID 与 OpenStack 服务目录一致，再按实际环境配置镜像和网络。

创建或用 `PUT /iapi/v1/regions/{id}` 更新区域时，省略 `clusterId`、传 `null` 或空白字符串都会清空绑定，并保存为 `enabled=false`。保留绑定时需传入已有集群 ID。未绑定区域不出现在公开区域接口中，批量同步会跳过这些区域。

默认情况下，如果库中已有表但没有 Flyway 历史记录，自动迁移会停止，即使所有表都没有数据。
当前[测试配置](../src/main/resources/application-test.yaml)临时开启了 V9 自动基线。
空库仍从 V1 开始执行。接管已有表且没有 Flyway 历史的测试库时，启动前须确认其结构与 V1 至 V9 的结果一致，
否则 Flyway 会跳过本应执行的建表脚本。确认接管成功后，移除 `baseline-on-migrate` 和 `baseline-version` 两项临时配置。

开发时建议先保留原库，另建空库初始化。
确需保留已有库时，先备份并核对全部表、索引、约束、UTC 时间值和 Pekko 数据兼容性。
**仅当库已等价于 V1 至 V9 的结果时**，才可使用下文的 CLI 配置执行一次
`flyway -baselineVersion=9 baseline`，再执行 `flyway migrate`。标记版本只登记历史，不会补建缺失对象或转换数据。
空库直接执行迁移，不能先标记版本。

### 独立执行迁移

在与待发布应用相同的 Git 版本下，从仓库根目录使用 Flyway CLI。CLI 读取 [flyway.toml](../flyway.toml)，
与 Spring Boot 使用相同的脚本。准备与项目依赖版本匹配的 CLI 和 MySQL Connector/J，
通过环境变量注入 `FLYWAY_URL`、`FLYWAY_USER` 和 `FLYWAY_PASSWORD`。URL 使用目标库的 JDBC 地址和 UTC 参数。
迁移账号需要脚本涉及的建表、改表及数据读写权限，应用运行账号可以单独授权。

```shell
flyway info
# 确认目标库和待执行版本后继续
flyway migrate && flyway validate
```

校验通过后再部署应用。
`validate` 校验脚本与历史记录的一致性，无法发现绕过 Flyway 直接修改的表结构。
MySQL 的 DDL 会隐式提交，迁移中断时应先检查实际表结构和历史记录，
处理部分执行的语句后再决定如何恢复。`repair` 只修复历史记录，不能撤销 DDL。

### 新增变更

在迁移目录追加唯一且递增的版本，例如 `V13__add_instance_tags.sql`。版本和描述之间用两个下划线。
已在共享环境执行的文件保持原名和内容，修正时新增迁移。
滚动发布时先增加兼容字段，在旧节点退出后再移除旧字段。必须停写的变更要同时停止
Actor 定时任务、扫描、投影和其他写入者，确认事件日志、快照、投影进度和业务数据可从同一备份点恢复。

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

`InstanceWorkflowState` 和 `HypervisorState` 使用 `stateVersion` 记录 Actor 当前状态版本。
`ReconcileInstanceForwardings`、`UpdateInstanceQos` 和 QoS 事件中的 `InstanceQosUpdate` 也使用 `stateVersion`。
投影异步消费事件，读模型的 `projectionVersion` 可能滞后。需要校验 Actor 当前状态的命令应使用查询 Actor 得到的 `stateVersion`。
开发阶段只读写 `stateVersion`，不兼容使用旧版本字段名的命令、事件和快照。

各处理器通过 `AsyncJdbcProjectionHandler` 执行 MyBatis 写入：同一事件涉及的业务字段和版本在同一个
JDBC 事务中先提交，处理器成功完成后，R2DBC 投影再独立保存 offset。两次提交不属于同一事务。
进程在业务提交后、offset 保存前退出时，事件会再次投递；保留的读模型行通过版本字段跳过已应用的事件，
防止重复计数或覆盖较新状态。用户资源删除按版本条件执行，重复删除已不存在的记录不产生额外变化。
投影只维护数据库读模型，不调用 Actor、OpenStack 或钱包接口。

六类投影共用 [V1 Pekko 持久化迁移](../db/migration/V1__create_pekko_persistence.sql) 定义的
`pekko_projection_timestamp_offset_store` 和 `pekko_projection_management`，按投影名称及分片范围区分进度。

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
内部实例列表、详情和端口转发也直接读取数据库，与对应用户接口共用数据来源和响应字段。
`GET /iapi/v1/instances` 的 `userId` 可选；省略时查询所有用户的实例，可按 `regionId`、`phase` 筛选。
`GET /iapi/v1/floating-ips` 查询全部浮动 IP 登记记录（含 `DESTROYED`），可按 `regionId`、`status` 筛选。
`GET /iapi/v1/floating-ips/{id}/port-usage` 按内部 ID 查询单个 Actor，返回端口总数、占用数、空闲数和 Base64 位图。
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
