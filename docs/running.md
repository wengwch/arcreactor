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

## R2DBC 投影与升级

六类事件投影统一使用 `R2dbcProjection.atLeastOnceAsync`，通过公共 `projection-query` 配置读取 R2DBC
`eventsBySlices`。该配置继承共享查询设置并关闭 `publish-events`，从数据库轮询及回溯读取事件，
避免从头重放时实时发布的新事件先于历史扫描推进消费进度；查询结果的可见延迟受轮询间隔影响。
R2DBC 投影管理 timestamp offset、每个 persistence ID 的序号及回溯事件。

| 投影 | 原 JDBC 投影名称 | 当前投影名称 | 读模型版本字段 |
| --- | --- | --- | --- |
| 宿主机资源 | `hypervisor-resource` | `hypervisor-resource-r2dbc-v1` | `resource_version` |
| 实例 | `instance-view` | `instance-view-r2dbc-v1` | `workflow_version` |
| 用户资源 | `user-resources` | `user-resources-r2dbc-v1` | `resource_version` |
| 浮动 IP 与端口转发 | `floating-ip` | `floating-ip-r2dbc-v1` | `resource_version` |
| 租约 | `lease-rental-columns-v1` | `lease-rental-r2dbc-v1` | `workflow_version` |
| 订单 | `order-rental-columns-v1` | `order-rental-r2dbc-v1` | `workflow_version` |

各处理器通过 `AsyncJdbcProjectionHandler` 执行 MyBatis 写入：同一事件涉及的业务字段和版本在同一个
JDBC 事务中先提交，处理器成功完成后，R2DBC 投影再独立保存 offset。两次提交不属于同一事务。
进程在业务提交后、offset 保存前退出时，事件会再次投递；保留的读模型行通过版本字段跳过已应用的事件，
防止重复计数或覆盖较新状态。用户资源删除按版本条件执行，重复删除已不存在的记录不产生额外变化。
投影只维护数据库读模型，不调用 Actor、OpenStack 或钱包接口。

六类投影共用 [sql/persistence.sql](../sql/persistence.sql) 定义的
`pekko_projection_timestamp_offset_store` 和 `pekko_projection_management`，按投影名称及分片范围区分进度。
原 `pekko_projection_offset_store` 保留，但新版本不再使用或迁移其中的 JDBC offset。

从旧 JDBC 投影升级时按以下顺序操作：

1. 暂停业务入口，停止所有运行旧投影的进程，避免新旧投影并行写入读模型。
2. 核对恢复所需的完整事件日志，以及 `hypervisor_host`、`floating_ip` 的基础登记行。宿主机已被物理删除但仍保留日志时，重放会因找不到主机而失败；须先查明并处理登记数据与历史日志的对应关系，不能直接跳过事件。浮动 IP 投影不创建登记元数据，缺失登记行也不能靠事件重放补齐。
3. 执行[投影 timestamp offset 迁移](../sql/migrations/add-projection-timestamp-offset.sql)。脚本只新增进度表；保留现有读模型、事件日志、Actor 快照和旧 JDBC offset，不清表、不重置业务版本。新库执行 `sql/persistence.sql` 初始化。
4. 启动新版本并保持业务入口暂停。尚无 R2DBC 进度的新投影名称从保留的事件日志开始重放，已有读模型按版本去重；已经运行过上述 R2DBC 投影的名称继续使用自己的已有进度。
5. 检查各分片投影追平、没有持续处理失败，并确认相关读模型状态后，再开放业务入口。

用户资源采用物理删除，不保存删除墓碑。首次从头重放时，早期创建事件可能暂时重新插入已删除的项目、网络、
路由或 Share；消费到对应删除事件后才恢复最终状态，因此不能在重放未追平时开放业务入口。
已有较高 `workflow_version` 或 `resource_version` 的行会跳过更早事件，切换投影不会自动修复过去漏事件
造成的历史资源计数或字段缺失；这类数据须结合完整日志另行核对、回填或有计划地重建。
只保留 Actor 快照不足以重建这些事件投影。

升级时保留现有读模型，也保留其中由其他投影或接口维护的字段，例如订单的租期、实例的预计维护时间和备注。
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

## 接口时区

`API_TIME_ZONE` 指定接口使用的时区，默认值为 `Asia/Shanghai`。例如，在东京部署时，设置环境变量 `API_TIME_ZONE=Asia/Tokyo` 并重启服务。
请求体和查询参数中的 `yyyy-MM-dd HH:mm:ss` 时间按此时区解析，响应中使用该格式的时间也按此时区展示。
例如，东京部署收到的体验券到期时间 `2027-01-01 09:00:00` 对应 `2027-01-01T00:00:00Z`。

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
内部实例接口 `/iapi/v1/instances` 和租约接口 `/iapi/v1/leases` 在创建、查询和变更时均从必填查询参数 `userId` 取得资源所有者。
内部服务通过 `POST /iapi/v1/shares?userId={userId}` 创建指定用户的共享存储，使用响应中的 `shareId` 调用 `GET /iapi/v1/shares/{shareId}?userId={userId}` 查询详情。
内部查询也直接读取数据库。实例列表、详情和端口转发与对应用户接口共用数据来源和响应字段。
内部 QoS 历史和当前记录先按 `userId` 核对实例归属，再读取对应的 QoS 表。
内部服务发放体验券时从请求体读取持券人的 `userId`，查询或禁用体验券时通过 `userId` 查询参数指定持券人。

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
