# 实例租赁：冻结与结算

用户租约接口位于 `/api/v1/leases`，内部租约接口位于 `/iapi/v1/leases`。LeaseActor 编排订单创建、实例交付、租期、续租、暂停计费、恢复与退租。
OrderActor 按持久化的支付方式调用 `FundWalletService` 冻结、结算资金，或调用本地 `TrialVoucherService` 锁定、核销体验券。
实例操作复用现有 InstanceWorkflowActor 的创建、查询和删除接口。

## 资金接口

- 创建订单：先持久化订单，再调用 `lock(userId, amount, orderId, "GPU_RENTAL", null)`。
- 结算订单：先持久化消费金额，再调用 `deduct(userId, orderId, deductAmount, null)`。
- Lease、Order、事件和查询金额统一使用 `BigDecimal`，单位为元；订单输入金额按 HALF_UP 四舍五入保留两位小数后比较、持久化，直接传给钱包接口。
- 结算传明确消费金额，包括全额和零额；`expireAt`、`refundAmount` 均传 null，鉴权沿用 FundWalletService。
- 非空响应的 `!response.isSuccess()` 表示余额不足；异常、超时和空响应保留原操作继续重试。
- 重试复用订单 ID 和持久化金额，依赖钱包按订单 ID 幂等；结算金额受理后不可修改。

钱包调用是同步 HTTP，请求在现有阻塞任务线程池中执行，通过异步消息返回 Actor。
连接、读取超时由 RestClient 执行，OrderActor 等调用返回或抛出异常后才释放当前请求标记，避免仅 Future 超时就重复发起请求。
服务没有按订单查询钱包结果的接口，因此 OrderActor 重试原幂等操作；LeaseActor 轮询 OrderActor 的状态。
HTTP 超时或恢复时，资金端可能仍在处理旧请求；钱包需保留已结算订单的幂等结果，避免迟到冻结重开订单。
本版不处理剩余冻结款的自动释放。

## OrderActor

OrderState 保存订单 ID、用户 ID、租约 ID、订单金额、阶段、结算金额、错误和 `trialVoucher`。
`trialVoucher=null` 表示钱包支付；非空时保存 `voucherId`、`gpuType`、`hours`，订单与消费金额均为零元。

```text
NEW → LOCKING → LOCKED → DEDUCTING → SETTLED
LOCKING / DEDUCTING → INSUFFICIENT_FUNDS
LOCKING / DEDUCTING → REJECTED（体验券业务拒绝，error 保存原因）
```

`deductAmount=null` 表示尚未请求结算，`0` 是有效的零消费结算。
`SettleOrder` 在订单冻结成功后受理，钱包原金额必须大于零，体验券原金额和消费金额必须均为零；原金额与支付方式必须和订单一致。未创建或仍在冻结中的订单拒绝结算。

| OrderActor 命令 | 作用 |
| --- | --- |
| `CreateOrder` | 创建订单并冻结资金或锁定整张券；相同绑定重试返回原订单，保留首次保存的金额与支付方式 |
| `SettleOrder` | 冻结成功后保存消费金额并推进扣款或整券核销；重复请求返回原状态，消费金额与券绑定不可变更 |
| `GetOrderState` | 返回订单状态 |
| `RetryWalletOperation` | 延迟重试未确认的钱包操作或券操作 |
| `WalletOperationCompleted` | 接收当前钱包或券请求的结果 |

创建订单或受理结算后立即执行对应资金操作；异常、HTTP 超时、空响应或任务提交失败后，先保存错误，再安排一次延迟重试。
相同错误不重复写事件，但仍继续重试；等待钱包响应期间不启动重试定时器，重复创建或结算命令只返回原状态。
冻结成功后进入 LOCKED，等待结算命令；结算成功、余额不足或券业务拒绝后不再执行支付请求。
恢复时仅重试 LOCKING / DEDUCTING，使用新的请求 token；旧回调不会修改状态、清除新请求标记或启动重试。

订单事件分别为 `OrderCreated`、`OrderLocked`、
`OrderDeductionRequested`、`OrderDeducted`、`OrderInsufficientFunds`、`OrderRejected`、`OrderOperationFailed`。

## 体验券

体验券保存在本服务的 `trial_voucher` 表，包含 `id`、`name`、`description`、`gpuType`、`hours`、`createdAt`、`expiresAt`、`status`、`userId`。
发券时，省略 `gpuType`、传 `null` 或传 `[]` 都表示适用于所有 GPU 类型，查询时统一返回 `[]`。要限定类型，传入 GPU 类型 ID 数组，例如 `["gpu-a","gpu-b"]`。服务逐个校验类型存在，去重后以逗号分隔写入 `gpu_type`。单个 ID 不能包含逗号。
ID 与创建时间由服务生成，发券时校验券面 GPU 小时数为正整数、过期时间在未来。`expiresAt` 使用 ISO 8601 格式的 UTC 字符串，例如 `2027-12-31T15:59:59.000Z`，前端可使用 `Date.toISOString()` 生成。状态包括 AVAILABLE、LOCKED、USED、DISABLED、EXPIRED，过期的未使用券在查询时显示 EXPIRED。

创建租约必须传顶层参数 `unit` 指定正常租赁周期，普通方案的 `quantity` 由服务端固定为 1。选择体验券时只需额外传入 `trialVoucherId`，不再提供 `hours`。服务端校验体验券后读取券面的完整 GPU 小时额度，首期实际运行小时数等于券面 `hours` 除以实例规格中的 GPU 数量，结果向上取整。支付快照中的 `trialVoucher.hours` 和券的 `lockedHours` 保存服务端读取的完整额度。
后续续租或暂停后恢复使用正常方案，按钱包价格冻结和结算。未选择体验券时，首期也使用正常方案。支付所用的 GPU 类型由服务端从实例规格和宿主机类型解析并核对。
必须是持券用户且券可用、未过期。券指定了 GPU 类型时，实例的 GPU 类型必须在该集合中。创建租约时校验并读取券面额度，生成支付快照。首次锁券在事务中核对券归属、GPU 类型、可用状态和有效期，再绑定订单并记录快照中的额度。重复锁券和核销均须匹配首次绑定的订单和 `lockedGpuType`，沿用原支付快照与整券核销规则。

```text
创建租约，根据 unit 生成正常方案，保存 trialVoucher 和首期 trialOrderId
→ 首期 CreateOrder(amount=0, trialVoucher非空) → 事务锁券 AVAILABLE → LOCKED
→ PurchaseLocked → 创建实例并确认 ACTIVE → 首期运行 ceil(券面 hours / gpuCount) 小时
→ 首期到期：
  autoRenew=true：SettleOrder(amount=0, deductAmount=0) → 整券 USED → 按正常方案钱包续租
  autoRenew=false：进入 TERMINATING，整券核销与实例删除独立推进
```

例如用 2 张 GPU 的实例选择券面额度为 4 个 GPU 小时的体验券，服务端使用完整额度，首期运行 2 小时。若正常方案为 DAY × 1 且 `autoRenew=true`，下一期按 1 天的钱包报价购买。

仅首期券订单跳过取价、钱包冻结和钱包扣款，零金额不代表免费钱包订单。券在锁定后永久绑定订单 ID，不能改绑或释放给其他订单；单张券只能支付一个订单。
提前退租、故障暂停和尚未交付实例时的零金额结算也核销整张券，剩余时长不返还。
已成功锁定的同一订单重试，即使券已过期也返回原结果；核销同样幂等，核销后迟到的同订单锁券重试不会重新打开券。
数据库异常保留原操作重试。明确的券归属、GPU 类型、状态或绑定错误使订单进入 REJECTED，租约终止并推进资源清理；拒绝原因可从订单查询，触发租约终止时由终止业务事件保存相应原因。

`autoRenew` 沿用普通租约规则：开启时首期结束后自动按正常方案钱包续租，关闭时当前或已受理购买形成的租期到期自动删除实例。选券不限制修改续租方案、配置自动续租、renew 或 resume，各命令沿用普通租约的受理规则。
故障进入 SUSPENDED 后仍结算核销原券；实例修复且结算完成后，显式 resume 按正常方案创建新的钱包订单，不再次使用该券。即使首期尚未交付、`periodSeq=0`，恢复购买也走钱包。
租约响应的顶层 `trialVoucherId` 仅返回初始选择的体验券 ID，未选券时为 `null`，`trialOrderId` 永久标识唯一券订单；后续钱包订单响应的 `trialVoucherId=null`。不能仅根据租约仍有 `trialVoucherId` 或期号判断当前订单的支付方式。

用户通过 `GET /api/v1/trial-vouchers` 和 `GET /api/v1/trial-vouchers/{id}` 查询自己的体验券。
公开列表支持可选参数 `available` 和 `gpuType`，两个条件同时传入时取交集。
`available=true` 仅返回状态为 `AVAILABLE` 且未过期的券；`available=false` 返回不可用的券，包括已过期、锁定、已使用和禁用的券；省略时返回全部状态。
`gpuType` 为单个 GPU 类型 ID，返回支持该类型的券和适用于所有 GPU 类型的通用券；省略或空白时不按类型筛选。列表按创建时间降序、ID 升序排列。
内部服务通过 `POST /iapi/v1/trial-vouchers` 发券，在请求体中填写持券人的 `userId`。
内部列表 `GET /iapi/v1/trial-vouchers` 的 `userId` 可选，可按 `status` 筛选；省略时查询所有用户的券。详情 `GET /iapi/v1/trial-vouchers/{id}` 和禁用 `POST /iapi/v1/trial-vouchers/{id}/disable` 仍须传入查询参数 `userId`。
仅未使用且仍有效的券允许禁用；已锁定、已核销的券不能通过管理接口释放或重新启用。请求示例见 [http/trial-vouchers.http](../http/trial-vouchers.http)。

## LeaseActor

LeaseState 的阶段为 `NEW / WAITING_LOCK / PROVISIONING / ACTIVE / RENEWING / SUSPENDED / TERMINATING / TERMINATED`。
`currentPeriod` 保存订单、方案、金额和起止时间；`lastPeriodEndsAt` 保存最近租期的结束时间，
清空 currentPeriod 后仍保留，作为普通续租起点；暂停后的恢复不使用该时间。

- `pendingRenewal`：首期、普通续租或恢复后的待购买租期，保存订单 ID、期号、方案、方案版本、报价金额和 startsAt，不再保存独立阶段。
- `pendingRenewal.plan` 独立保存本次购买方案。首期选券时，其单位为 HOUR，数量为 `ceil(券面 hours / gpuCount)`，券面额度来自服务端生成的支付快照。后续续租或恢复在 `PurchaseRequested` 时保存当时的 `renewalPlan` 和 `planRevision`，后续方案修改不会改变该购买快照。
- `pendingRenewal.startsAt`：普通续租固定为上一期结束时间；首期和恢复时为空，冻结成功并确认实例 ACTIVE 后才确定新一期起点。
- 钱包购买的 amount=0 表示尚未保存报价；体验券购买始终为零并直接创建订单，不请求报价。
- `pendingSettlement`：待结算订单，保存订单 ID、已确认的原金额和固定消费金额。
- `totalAmount`：累计已锁定的订单金额减去已确认的结算退款，单位为元，保留两位小数，初始为 `0.00`。LeaseActor 生成 `PurchaseLocked` 时，将当前总计加上 `pendingRenewal.amount`，保存为该事件的 `totalAmount`；确认订单 `SETTLED` 后，生成成功的 `SettlementCompleted` 时，将当前总计减去 `pendingSettlement.amount - pendingSettlement.deductAmount`，保存为该事件的 `totalAmount`。全额消费不减少总计，全额退款减去整笔金额；金额为零的体验券订单不影响总计。
- `SettlementCompleted` 表示结算待办结束，成功与明确失败均生成该事件。失败事件的 `totalAmount` 沿用当前总计；应用事件时清除待办但不减少金额，仍按原流程终止租约或继续已有收尾。其他状态迁移保留总计。
- `PurchaseLocked.totalAmount` 和 `SettlementCompleted.totalAmount` 均为该事件发生后的累计金额。LeaseState 和投影直接采用事件中的值，事件重放不重新计算金额。
- `trialVoucher` 保存初始选券信息，`trialOrderId` 永久绑定首期券订单；暂停、结算和后续购买均不清除或改绑它。
- `terminatedAt` 保存业务终止时间；关闭自动续租后的到期终止使用本期结束时间。终止时保留 currentPeriod 表示还需生成结算待办，生成后清空。

两个待办互斥。RENEWING 保存已受理的续租意图，期间先检查实例、结算旧单，确认结算完成并再次检查实例后才创建 pendingRenewal。
RENEWING 即使两个待办都为空也有工作要继续，不依赖 autoRenew 决定是否恢复。
WAITING_LOCK 内查询原订单、按需取价创建及等待冻结；确认 LOCKED 后进入 PROVISIONING，等待实例可用，金额保持不变。
SUSPENDED 表示实例 FAILED 后已停止计费，保留实例；只推进已有结算，不自动恢复购买。

业务命令为 `CreateLease`、`GetLeaseState`、`ChangeRenewalPlan`、`ConfigureAutoRenew`、`RenewLease`、`ResumeLease` 和 `TerminateLease`。
外部扫描发送 `ReconcileLease` 触发无待办租约的到期实例检查、续租或终止；内部 `PollLeaseProgress` 推进已有订单及实例待办，
订单请求通过 `OrderOperationCompleted` 返回，实例查询和创建/删除分别通过 `InstanceQueryCompleted`、
`InstanceOperationCompleted` 返回，恢复前的实例检查通过 `ResumeInstanceChecked` 返回，报价通过 `PriceQuoteCompleted` 返回。

事件为 `LeaseCreated`、`RenewalPlanChanged`、`AutoRenewConfigured`、`RenewalStarted`、`PurchaseRequested`、`PurchasePriced`、`PurchaseLocked`、
`SettlementRequested`、`SettlementCompleted`、`PeriodStarted`、`PeriodEnded`、`InstanceCreationRequested`、
`LeaseSuspended`、`LeaseTerminationStarted`、`LeaseTerminationPrepared` 和 `LeaseTerminated`。
两个 Actor 均直接持久化具体事件，由各自 eventHandler 更新状态。
LeaseActor 的订单调用及结果校验、报价、实例查询和操作中的重试错误仅记录日志，不更新持久化租约 `error`。订单结算完成、暂停和终止仍保存相应业务事件；暂停、终止等业务事件继续保存其业务原因。

## 创建与连续续租

钱包首次购买流程（体验券流程见上节）：

```text
保存 pendingRenewal，租约进入 WAITING_LOCK → 查询原订单 → 不存在时异步取价
→ 报价返回 LeaseActor，校验当前 pollId
→ 保存 PurchasePriced，更新 pendingRenewal.amount → CreateOrder、lock
→ Lease 查询到 LOCKED，保存 PurchaseLocked，租约进入 PROVISIONING
→ 创建实例 → 查询到 ACTIVE → 开始首期
```

首次租期从实例交付确认时开始。每次重试先查询原订单，已存在则复用；不存在时，有已保存报价就直接创建，否则异步取价。
报价结果通过内部命令回到 LeaseActor；只处理当前轮次的结果，
先持久化 PurchasePriced，再使用保存的金额创建订单。退租或 Actor 恢复使旧轮次失效，旧报价回调直接丢弃。
报价保存后，重试和恢复均复用同一金额；报价尚未保存时可以重新取价，不增加租约阶段。
`OrderCreated` 保存订单金额，Lease 查询订单时核对金额一致；`PurchaseLocked` 保存冻结确认并推进租约阶段。

到期续租流程：

```text
RenewalStarted → RENEWING，保留当前租期 → 查询实例
→ 确认 ACTIVE，保存旧单全额 pendingSettlement、PeriodEnded，保持 RENEWING
→ SettleOrder、deduct → 确认旧单 SETTLED → SettlementCompleted，清空 pendingSettlement
→ 再查询实例，确认 ACTIVE → PurchaseRequested，创建 pendingRenewal，进入 WAITING_LOCK
→ 查询新订单，不存在时取价并保存 PurchasePriced，再 CreateOrder、lock
→ 确认 LOCKED，进入 PROVISIONING → 实例仍为 ACTIVE 才开始下一期，清空 pendingRenewal
```

首期使用体验券时，旧单通过整券核销完成结算；确认 SETTLED 后，新一期按正常 `renewalPlan` 取价和冻结钱包余额，新订单不携带体验券。

续租过程中检查到 FAILED 时进入 SUSPENDED，停止计费并保留实例，不生成新租期；DELETE_FAILED、删除中或 DELETED 仍终止租约。
尚未提交结算的当前租期按异常时间与本次暂停或终止时间的较小值结算。
重启、重建等过渡状态等待后重查；查询异常或超时保留待办重试，不视为实例故障。
恢复 RENEWING 时，已有 pendingSettlement 就继续结算；没有待办时查询实例，按 currentPeriod 是否存在决定结算旧单或开始购买新一期。
手动续租可以接入已有旧单结算，只记录续租意图并沿用该结算，完成后再检查实例。重复续租返回当前状态。
旧单结果未知时，不创建 pendingRenewal 或新订单。旧单扣款或新单冻结明确余额不足时，终止租约并删除实例；
其他错误保留实例运行、保留同一待办并重试。
关闭自动续租后，当前租期到期且没有已受理续租时，自动进入 TERMINATING，结算当前订单并删除实例；`terminatedAt` 固定为本期 `endsAt`。
到期检查或跨越到期时间返回的实例查询优先推进终止，实例 FAILED 或处于过渡状态不会取消已开始的到期清理。
已受理的 RENEWING 或 pendingRenewal 继续推进，该次购买形成的租期到期后再自动终止。到期终止一旦开始，不能再通过续租或开启自动续租保留实例。
到期处理由外部扫描触发，实际删除还需等待实例管理操作完成并执行删除工作流，不保证恰在到期时刻完成。
终止流程固定结算金额后，资金结算和实例删除独立推进，结算失败不会阻止资源清理。

普通续租的下一期始终从上一期结束时间开始，购买待办保存该 startsAt。例如上一期 10:00 到期，新单 10:20 才冻结成功，
一小时的新租期仍为 10:00–11:00。开启自动续租时，已过期的续租周期由后续到期检查逐期结算、续接。
手动续租一次只发起一期，也沿用这个边界；关闭自动续租时，必须在到期终止开始前受理，进入 TERMINATING 后返回 LEASE_NOT_RENEWABLE。

本版只结算订单覆盖的使用金额，未覆盖的运行时间不另建欠费或补偿账单。

## 暂停计费与恢复

正常 ACTIVE 租约的 `nextActionAt` 固定为 `currentPeriod.endsAt`，仅在租期到期时由外部扫描触发实例检查和后续业务。
周期内不安排实例状态检查，因此实例故障或删除可能直到到期处理或用户主动退租时才被租约发现；查询到更早的 `failedAt` 时，仍按既有规则确定结算截止时间。
尚未触发到期终止时，查询到实例 FAILED 会同批保存 LeaseSuspended 和按需生成的 SettlementRequested：

- 清空 currentPeriod 和 pendingRenewal，租约进入 SUSPENDED；不调用删除接口、不写 terminatedAt，保留 autoRenew 配置。
- 若当前租期已开始，按 `min(instance.failedAt, 本次查询时间)` 计算消费；没有 failedAt 时使用本次查询时间。
- 若新单已 LOCKED，但尚未开始租期，则按零消费结算；若旧单已结算且新单尚未创建，则无需生成结算。
- 消费金额固定在 pendingSettlement 中，结算失败继续重试，恢复重放不会重复生成待办。

暂停期间即使实例恢复 ACTIVE 或 autoRenew=true，也不会自动恢复计费。调用 `ResumeLease` 显式恢复：

```text
SUSPENDED，pendingSettlement 为空 → 查询原实例，确认 ACTIVE
→ PurchaseRequested(startsAt=null)，进入 WAITING_LOCK，返回受理结果
→ 取价、创建新订单、冻结 → PROVISIONING → 再次确认实例 ACTIVE
→ PeriodStarted，从本次可用确认时间开始新一期，进入 ACTIVE
```

不处于 SUSPENDED 返回 LEASE_NOT_SUSPENDED，旧结算未完成返回 ORDER_PENDING；已有恢复检查在途返回 LEASE_BUSY。
实例未恢复 ACTIVE 返回 INSTANCE_NOT_ACTIVE；查询失败返回错误，均保持 SUSPENDED，不创建订单，调用方可重试。
确认可用并持久化购买待办后才返回受理；此后 Actor 被重新激活并完成恢复时，会继续同一笔购买，仍在暂停状态的租约不会因 Actor 恢复自行购买。
退租可以中断尚未受理的恢复检查，旧回调返回 RESUME_SUPERSEDED，不得创建订单或干扰新的轮询。
恢复购买受理后仍不能退租；可以修改后续续租方案，但不改变已受理的恢复购买快照。重复 resume 返回 LEASE_NOT_SUSPENDED，可查询已有待办进度。
冻结后实例再次 FAILED 会重新暂停并按零消费结算该新单；余额不足仍按原策略终止租约并删除实例。
首期选择过体验券的租约也使用该恢复流程；原券订单先整券核销，新购买按正常 `renewalPlan` 钱包支付。判断原券订单使用永久保存的 `trialOrderId`，不依赖 `periodSeq`，因此首期交付前失败也不会在恢复时再次锁券。

例如旧期 10:00–11:00，10:20 实例失败，到期续租检查发现 FAILED 且 `failedAt=10:20` 后暂停并按故障时间结算；12:00 恢复后的订单已冻结且确认实例可用，新一期为 12:00–13:00。
故障至恢复之间不计费，普通续租仍沿用上一期结束时间；周期、报价和整分钟结算规则不变。
SUSPENDED 下可修改后续续租方案，也可在结算完成后退租。调用 renew 返回 LEASE_SUSPENDED，不能绕过恢复流程。
ResumeLease 只确认原实例可用，不执行实例修复；实例恢复仍通过现有管理流程或运维完成，不修改 InstanceWorkflowActor。
现有重启/重建接口可重试相应管理操作的失败；创建阶段 FAILED 没有通用恢复入口，需先按现有能力修复或退租。

## 退租

用户发起退租时，租约不能处于 RENEWING，且 pendingRenewal 和 pendingSettlement 必须均为空；否则返回 HTTP 409、`error=ORDER_PENDING`，不进入退租流程。
这包含续租前的实例检查、首期或续租的取价、冻结、等待实例交付，以及尚未完成的结算。正常使用中的当前租期可以退租。
已经受理退租的重复请求返回原状态，继续已有收尾。关闭自动续租后的到期终止、余额不足或删除相关异常触发的自动终止不受上述入口限制；到期终止仍须排除已受理的续租。

手动退租先持久化 LeaseTerminationStarted，固定 `terminatedAt`、关闭自动续租并进入 TERMINATING；保留当前租期等待实例查询。
关闭自动续租后的到期终止复用同一收尾流程，终止时间使用本期结束时间；实例正常时结算本期全额，若查询到更早的 failedAt 则按该时间折算。
查询成功后，仅在 currentPeriod 非空时生成当前租期的结算：局部计算 `cutoff = min(instance.failedAt, terminatedAt)`，failedAt 为空时取 terminatedAt。
LeaseTerminationPrepared 保存终止时间和原因，清空当前租期及购买待办。同批持久化的 SettlementRequested 保存固定的消费金额和已起租订单的实际结束时间。该时间取上述截止时间，限制在当期起止范围内，保留金额按整分钟计算前的精度。
之后才提交订单结算和实例删除；券订单整券核销，钱包订单按固定消费金额扣款。当前租期已经清空，恢复和重试直接复用 pendingSettlement.deductAmount，不再计算截止时间或金额。
退租时若当前租期和待办均为空，则无需生成结算，直接推进实例删除。
删除相关异常或余额不足触发自动终止时，可以直接保存 LeaseTerminationPrepared；实例异常使用本次查询到的 failedAt 计算当前租期的消费。
没有失败时间时使用终止时间，不把删除完成时间当作故障时间；等待查询、重复退租或恢复均不改变已保存的 terminatedAt。
钱包租期按 `订单金额 × 已使用整分钟数 ÷ 租期总分钟数` 计算消费，不足一分钟的部分舍弃；首期券订单始终以零金额结算并核销整张券。
全程使用 BigDecimal 计算，最终消费金额使用 HALF_UP 四舍五入保留两位小数。
金额单位为元，截止时间限制在租期起止范围内，消费在零到订单金额之间。
沿用现有 deductAt 的首尾 5 分钟处理规则：开始不足 5 分钟按零消费，结束前不足 5 分钟按全额消费。

- 当前租期已开始：按实际使用金额结算当前订单。
- 新单冻结明确余额不足：终止待购买租期，无需再结算该失败订单。
- 旧单扣款明确余额不足：结束该结算待办并终止租约，不再创建下期订单。
- 冻结成功后、尚未生成 PeriodStarted 时实例 FAILED 或进入删除流程：首期、普通续租和恢复购买均按零消费结算；FAILED 保留实例，删除流程继续终止租约。

统一通过 `SettleOrder` 提交已确认的订单原金额和固定消费金额，不使用零原金额占位或补查金额。
订单不存在时拒绝结算并保留待办重试，SettleOrder 不补建或冻结新订单。
冻结结果未知期间保留原 pendingRenewal，待明确结果后再处理；不直接清除在途订单。
已经提交的结算金额不可更改；若结算后才获知更早的异常时间，差额退款需要独立处理，本版不自动补偿。

退租时停止新增续租，实例删除与已保存的结算待办独立推进。
尚未发起实例创建时直接完成资源收尾；已经创建的实例等待工作流进入 ACTIVE/FAILED/DELETE_FAILED 且无在途管理操作后，
调用既有删除接口，DELETE_FAILED 会触发删除重试。退租流程不再补发实例创建请求。
`TERMINATED` 表示资源清理完成，资金待办仍可继续重试；`settled` 表示租约处于 TERMINATING 或 TERMINATED，且当前租期和两个待办均为空。
余额不足通过订单阶段展示；若它触发租约终止，终止业务事件还会保存相应原因。settled 不等同于扣款成功。
SUSPENDED 不属于终止状态，settled=false；待结算完成后退租不会再次结算已清空的租期，直接删除实例。

## 方案、价格与配置

创建租约及修改续租方案均直接提交顶层参数 `unit`，可选 HOUR、DAY、WEEK、MONTH，不再嵌套 `plan` 对象。请求不提供 `quantity`，服务端将普通方案的数量固定为 1。
创建时根据 `unit` 生成正常租赁方案，保存为 `renewalPlan`。体验券的首期时长由券面的完整 GPU 小时额度和实例 GPU 数量共同决定。
修改续租方案提交 `{"unit":"DAY"}`，更新 `renewalPlan`，不改变 `currentPeriod` 或已存在的 `pendingRenewal`。首期使用体验券时也可修改正常方案，不改变首期券购买的时长或绑定。
除 NEW、TERMINATING、TERMINATED 返回 `LEASE_NOT_RENEWABLE` 外，其余阶段均允许修改，包括 RENEWING、购买和结算过程中。
方案以 `PurchaseRequested` 生成购买快照为生效边界：已受理但尚未生成快照的续租使用生成快照时的最新方案；已有快照的购买继续使用原方案、版本及对应报价，修改只影响后续尚未生成快照的购买。
`planRevision` 仅作为内部方案版本保留，不作为租约响应字段返回。每次不同方案修改后递增；相同方案返回成功，不递增版本。多个修改请求按 Actor 处理顺序生效，不再校验客户端期号或版本，迟到的旧请求也可能覆盖当前方案。
关闭自动续租后，已受理的续租继续执行，当前或已受理购买形成的租期到期后自动终止并删除实例。内部服务可在续租、购买和结算完成后为用户提前退租。

普通方案每次购买一个周期：HOUR=1 小时、DAY=24 小时、WEEK=7 天、MONTH=30 天。
内部 `RentalPlan.quantity` 仍保留，用于体验券首期的 `ceil(券面 hours / gpuCount)` 以及已有购买快照和计费；内部时长按周期乘以数量计算，不因请求参数收紧而改变既有快照。
RentalPriceService 通过现有 HypervisorTypeRepo / MyBatis 查询 hypervisor_type，
按周期优先使用 `discount_*_pay_price`，未设置时取对应 `original_*_pay_price`。
GPU 实例的报价为单卡周期价 × 租约创建时保存的显卡数量 × `RentalPlan.quantity`。纯 CPU 实例按单实例周期价 × `RentalPlan.quantity` 计费。
总额使用 `HALF_UP` 保留两位小数。新提交的普通方案 `quantity` 固定为 1，钱包租期按已保存的报价计费。

- `cloud.ask-timeout`：Actor 请求、取价的等待时间，以及钱包 HTTP 连接和读取的超时时间。
- `cloud.rental.retry-interval`：订单钱包重试及租约待办轮询间隔，默认 `5s`。
- `rental.scan-interval`：租约扫描间隔，仅用于触发无待办租约的到期业务；在 `application.yaml` 中配置，默认 `1m`，可通过 `RENTAL_SCAN_INTERVAL` 覆盖。
- `cloud.projection.enabled`：启用查询投影和外部租约扫描。
- `fund-service.base-url`：FundWalletService 的资金服务地址，按其现有 Spring 配置读取。

其余 Actor 配置继续通过 PekkoRuntime.Config getter 读取，资金服务配置沿用 FundWalletService。
`RentalDueScanner.scan()` 直接叠加 Spring `@Scheduled` 和 `@SchedulerLock`，按固定延迟执行，任务生命周期由 Spring 管理。
扫描使用 ShedLock Redis 共享锁 `RentalDueScanner.scan`，竞争失败时跳过；连接与参数见[定时扫描锁](running.md#定时扫描锁)。锁只覆盖同步扫描与消息派发，不等待 Actor 业务完成。
租约扫描通过 `@Scheduled` 的 `${rental.scan-interval:1m}` 占位符读取间隔。正常 ACTIVE 租约按本期结束时间安排 `nextActionAt`，不使用扫描间隔生成周期内检查事件。
`nextActionAt` 仅用于内部调度，不作为租约响应字段返回。在业务事件应用时由租约状态直接派生：无待办且有当前租期的 ACTIVE 使用 `currentPeriod.endsAt`，其他状态均为 `null`。
购买、续租、结算和终止等未完成流程因此自动清空原到期时间，新租期开始后自动使用新的结束时间；这些变化随业务事件更新，无需独立调度事件。
扫描 SQL 只按 `next_action_at` 的时间范围读取租约 ID；未完成流程的 `nextActionAt` 为 `null`，自然排除。RENEWING 即使两个订单待办均为空，仍属于未完成流程，不参与扫描。
获取锁后在方法内检查应用就绪状态和投影开关，未就绪或投影禁用时提前返回，仍遵守 `lockAtLeastFor`。
每轮取当前时间为 `endTime`，首次从 `endTime` 前一天开始，此后从上次成功派发窗口的结束时间前 5 秒继续，完整读取 `[startTime, endTime)` 内的租约 ID，不分页或用 `LIMIT` 截断。
全部 `tell` 正常返回后才将下轮 `startTime` 更新为本轮 `endTime` 减 5 秒；查询或同步派发异常时保留原起点，下一轮重新取当前时间作为 `endTime` 重试。
时间进度只保存在本节点内存，重启后重新从一天前开始。每轮回看 5 秒，可补扫此范围内的晚到或回填投影，超过回看范围的历史投影不会补扫。
两个 Actor 被重新激活并完成 RecoveryCompleted 时，清除内存请求标记，按持久化中间状态继续已有待办。
未完成流程保留 Actor 内部 timer，默认轮询间隔为 `5s`。服务重启或 Actor 空闲回收后，租约待办依赖后续公开详情 `getWithInstance` 访问或其他发送到 Actor 的业务消息重新激活；没有后续访问时，流程可能保持未完成，外部扫描不会代为唤醒。
LeaseActor 每轮依次推进订单和实例请求，等待响应期间不启动下一轮定时器；本轮完成或失败后，仍有进行中的续租、订单或资源清理才安排一次延迟轮询。
RENEWING 期间等待旧单结算确认后再检查实例；TERMINATING 期间即使结算尚未完成或失败，仍推进实例检查和删除。
实例创建、删除被拒绝时记录日志，下一轮先查询实例状态，再决定是否重试操作。
LeaseActor 只在内存中保存当前 `pollId`；
退租和 Actor 恢复使旧轮次失效，旧回调不会改变状态或调度下一轮。ResumeLease 的检查也使用 pollId，不能与其他实例请求并发推进。
购买订单的结果仅在 WAITING_LOCK 阶段受理；确认锁定后即使 PROVISIONING 仍保留购买快照，同轮重复的 LOCKED 回调也直接忽略，不重复增加 `totalAmount`。成功结算事件清除结算待办后，重复结算确认不会再次扣减总计。
手动续租沿用进行中的实例查询或旧单结算，完成后按 RENEWING 继续推进。
OrderActor 对异常、HTTP 超时、空响应或任务提交失败安排延迟重试。
到期实例检查、续租和自动终止由外部扫描触发；SUSPENDED 已清空当前租期，只重试已有结算，不按原租期安排实例删除或自动恢复。

## 投影与查询

租约和订单投影消费具体事件，通过 MyBatis Mapper 更新 lease_view / order_view 的具体列。
lease_view 保存当前租期、续租/结算待办、total_amount、terminated_at 和 next_action_at；order_view 保存订单金额、资金阶段、消费金额和该订单对应租期的 `period_starts_at`、`period_ends_at`。
`lease_view.total_amount` 初始为 `0.00`，消费 `PurchaseLocked` 或 `SettlementCompleted` 时直接写入事件的 `totalAmount`，与 LeaseState 采用同一份持久化金额。加减计算由 LeaseActor 在生成事件时完成，SQL 只赋值，重放不重新计算。金额赋值与 `workflow_version` 推进在同一 JDBC 事务内提交，已应用或更旧的事件按版本跳过，防止重复处理和旧事件覆盖较新的总计。
租约投影应用事件时，同步按阶段、当前租期和待办字段派生 `next_action_at`，规则与 LeaseState 一致。
租期起止时间由租约投影消费 `PeriodStarted` 时按订单 ID 写入，与租约当前租期在同一 JDBC 事务提交。
首期和暂停恢复后的起点以实例交付确认为准，普通续租接续上一期结束时间；结束时间为该期约定的到期时间。
每笔订单保留自己的租期，后续续租、暂停或终止不清除原订单的起止时间；从未起租的订单两项均为空。
结算请求确定后，租约投影将实际结束时间写入该笔订单的 `period_actual_ends_at`。正常到期取约定到期时间，提前退租取受理时间，已知更早故障时取故障时间。故障暂停也按当期停止使用的时间记录。仍在使用或从未起租的订单该字段为空。
订单投影尚未建立对应记录时，租约投影回滚并重试该事件，等待订单记录入库；租期字段写入不推进订单的 `workflow_version` 或改变资金阶段。
RenewalStarted 写入 RENEWING，PeriodEnded 保留已受理的续租阶段；PurchaseRequested 写入 WAITING_LOCK，PurchaseLocked 写入 PROVISIONING。
PurchasePriced 更新待购买金额；查询直接使用租约 phase，不另存购买子阶段。订单投影从 OrderCreated 开始建立。
投影单独保存待购买期的订单 ID、金额、起点、方案和方案版本，首期券的小时方案可以与后续续租方案不同。
结算完成只清空结算待办，保留 RENEWING；即使两个订单待办均为空，RENEWING 仍由内部轮询继续购买下一期，不参与到期扫描。
LeaseSuspended 写入 SUSPENDED，清空当前租期和购买字段，保留结算及自动续租配置；结算完成后仍为 SUSPENDED。
LeaseTerminationStarted 保留当前租期；LeaseTerminationPrepared 清空当前租期和购买待办，SettlementRequested 写入结算金额。查询按当前租期及两个待办是否为空计算 settled。

租约和订单使用 `R2dbcProjection.atLeastOnceAsync`，直接接入 R2DBC `eventsBySlices` source，由 R2DBC 投影管理时间戳、每个 persistence ID 的序号及回溯事件。投影名称分别为 `lease-rental-r2dbc-v1` 和 `order-rental-r2dbc-v1`。
两者与其他四类投影共用 `projection-query` 配置，继承共享 R2DBC 查询设置但关闭 `publish-events`。事件通过数据库轮询及回溯读取，避免从头重放时实时发布的新事件先于历史扫描推进消费进度；可见延迟受查询轮询间隔影响。
`AsyncJdbcProjectionHandler` 将 MyBatis 字段更新和 `workflow_version` 在同一 JDBC 事务中先提交，异步处理器成功完成后，R2DBC 投影再独立保存 timestamp offset；两次提交不属于同一事务。进程在字段提交后、offset 保存前退出时，事件会再次投递，处理器通过 `workflow_version` 跳过已应用的事件，避免重复更新。
处理器仍检查事件序号连续性，缺少前序事件时抛错并重试，不跳过事件。投影只更新读模型，不调用 Actor、钱包冻结或扣款接口。
公开租约列表和详情按登录用户查询 `lease_view`，内部租约列表的 `userId` 可选，省略时查询全部用户；详情仍按指定的 `userId` 查询同一张表。
公开详情 `getWithInstance` 在投影查询完成存在性及归属校验后，额外向 LeaseActor 发送 `GetLeaseState`，回复交给 `ignoreRef` 丢弃；HTTP 仍同步返回投影数据，不等待 Actor 状态或待办完成。该消息可以重新激活已停止的 Actor，由 RecoveryCompleted 继续待办；已存活 Actor 的 `onGetState` 仅回复状态。
租约列表、内部详情和订单查询仍只读取投影，不增加 Actor 唤醒。
租约的 `createdAt` 来自 `LeaseCreated` 事件，保存在 `lease_view.created_at`。续租、结算和退租时均保留首次创建时间。
租约列表和详情从 `lease_view.total_amount` 返回 `totalAmount`；创建及变更命令的直接响应从 Actor 状态返回同名字段。两者均为单位元的金额，投影查询反映已完成的事件进度。
公开列表中的每条租约和公开详情都保留租约的顶层字段，并在 `instance` 子对象中返回当前用户在 `instance_view` 中与租约 ID 相同的实例。实例投影尚未写入时，仍返回租约，`instance` 为 `null`。实例视图中的连接凭据 `sshPasswd` 和 `jupyterToken` 从租约查询结果中省略。
关联实例的 `instance.vram` 返回创建时保存的总显存（GB），已包含 GPU 数量；无 GPU 时为 `0`，快照规则见[实例查询说明](instances.md#查询用户实例)。
公开订单详情按登录用户和订单 ID 查询 `order_view`，同一条记录提供资金状态和租期。订单详情及租约订单列表均以字符串字段 `trialVoucherId` 返回该订单绑定的体验券 ID，钱包订单为 `null`，不返回 `trialVoucher` 对象。租约和订单查询都反映已完成的投影进度。
订单详情和租约订单列表均返回 `createdAt`（订单创建时间），使用 ISO 8601 UTC 格式，例如 `2026-12-11T08:00:00Z`。
该值取自 `OrderCreated` 事件信封的持久化时间，首次投影时写入 `order_view.created_at`；后续冻结、结算、重试和租期更新不修改它，重放时仍使用原事件时间。
`GET /api/v1/orders/{orderId}` 返回 `periodStartsAt`（起租时间）、`periodEndsAt`（约定到期时间）和 `periodActualEndsAt`（实际结束时间）。各字段在对应租约事件完成投影后可见。
`GET /api/v1/leases/{leaseId}/orders` 返回当前用户指定租约的全部订单，每项与订单详情结构一致，按 `order_view.created_at` 降序、`order_id` 升序排列。租约不存在、尚未投影或属于其他用户时返回业务 `code = 404`；租约存在但尚无订单投影时返回空列表。
详情记录尚未投影或属于其他用户时返回业务 `code = 404`。

建表使用 [sql/rentals.sql](../sql/rentals.sql)，金额列统一为 `DECIMAL(19,2)`，单位为元。
租约、订单和体验券的日期时间列统一为 `DATETIME(6)`，保存 UTC 时间；连接配置和已有库切换步骤见[数据库时间](running.md#数据库时间)。
`total_amount` 在建表脚本中定义为 `DECIMAL(19,2) NOT NULL DEFAULT 0.00`，新租约的总计为 `0.00`。`PurchaseLocked` 和 `SettlementCompleted` 均携带 `totalAmount`，投影直接使用事件保存的总计，不对缺失字段补值或回填旧金额。
六类投影共用 [sql/persistence.sql](../sql/persistence.sql) 定义的时间戳进度表 `pekko_projection_timestamp_offset_store` 和管理状态表 `pekko_projection_management`。

初始化与重建流程见[统一投影说明](running.md#r2dbc-投影与重建)，重放追平后再开放业务入口。
没有历史 R2DBC 进度的新投影名称会从保留的事件日志开始重放；已有读模型行通过 `workflow_version` 去重，缺失的订单行由 `OrderCreated` 重建。租约投影若正等待该订单的 `PeriodStarted`，在订单行补齐后继续处理。

重建缺失订单要求保留该订单的 `OrderCreated` 及后续完整事件日志；只有 Actor 快照不足以重建订单投影。重放过程不调用钱包，不重新冻结或扣款。保留已有订单行也保留了由租约事件写入的历史租期。
新投影不会自动补齐任意丢失的历史租期：如果 `lease_view.workflow_version` 已达到或高于对应 `PeriodStarted` 的序号，旧事件会被跳过。此类缺失需要结合完整租约日志另行回填或有计划地重建租约读模型，仅重放订单或更换投影名称不足以恢复。
排查订单缺失时，应结合该订单的事件日志、投影进度及失败日志确认原因；`lease_view` 停留在 `PROVISIONING` 或 `Order projection has not caught up` 只能说明租约投影暂时找不到匹配的订单行。

租约创建时间直接取自 `LeaseCreated.createdAt`；Actor 响应直接使用状态中的 `createdAt`。投影不再通过事件信封时间或重复创建事件补齐历史数据，服务层也不再查询读模型补齐旧状态。新建或重建读模型时使用 [sql/read-model.sql](../sql/read-model.sql) 中的完整表结构。
订单租期由租约事件投影写入，重建时需要重放相应租约事件；仅重放订单投影无法恢复租期。
体验券表使用 [sql/trial-vouchers.sql](../sql/trial-vouchers.sql) 初始化，直接采用 GPU 类型集合及锁定类型的当前结构。
已有券表含 `chk_trial_voucher_locked_hours` 约束时，升级需执行[移除锁券小时数校验的迁移](../sql/migrations/drop-trial-voucher-locked-hours-check.sql)。
租约和订单事件及投影均保存 `trialVoucher` 的绑定字段，租约额外保存永久的 `trialOrderId`。租约响应的 `trialVoucherId` 表示初始选券 ID，当前支付方式须根据订单绑定判断；后续钱包订单响应的 `trialVoucherId=null`。租约列表与详情均返回 `trialVoucherId` 和续租周期 `renewalUnit`，未选券时 `trialVoucherId` 为 `null`。钱包订单的事件中 `trialVoucher` 为 `null`。
当前为开发阶段，不提供旧分单位数据及历史事件的兼容转换。

## HTTP 接口

用户接口使用当前登录身份。内部租约的创建、详情和变更请求须通过查询参数 `userId` 指定租约所有者，例如 `POST /iapi/v1/leases/{leaseId}/renew?userId={userId}`。列表的 `userId` 可选，可按 `phase` 筛选。

| 用途 | 用户接口 | 内部接口 |
| --- | --- | --- |
| 创建租约，返回 lease 和首次创建凭据 | `POST /api/v1/leases` | `POST /iapi/v1/leases` |
| 查询租约详情 | `GET /api/v1/leases/{leaseId}` | `GET /iapi/v1/leases/{leaseId}` |
| 查询租约列表 | `GET /api/v1/leases` | `GET /iapi/v1/leases[?userId={userId}]` |
| 查询租约订单列表 | `GET /api/v1/leases/{leaseId}/orders` | — |
| 查询冻结、扣款、错误状态和订单租期起止时间 | `GET /api/v1/orders/{orderId}` | — |
| 修改后续续租方案 | `PUT /api/v1/leases/{leaseId}/renewal-plan` | `PUT /iapi/v1/leases/{leaseId}/renewal-plan` |
| 配置后续自动续租 | `PUT /api/v1/leases/{leaseId}/auto-renew` | `PUT /iapi/v1/leases/{leaseId}/auto-renew` |
| 到期后手动续租 | — | `POST /iapi/v1/leases/{leaseId}/renew` |
| 暂停结算完成且实例 ACTIVE 后，受理恢复购买 | — | `POST /iapi/v1/leases/{leaseId}/resume` |
| 无进行中的续租和订单待办时退租并结算 | — | `POST /iapi/v1/leases/{leaseId}/terminate` |

创建租约时，服务端填充 `CreateLeaseParam.userId`。用户接口取 `authentication.name`，内部接口取查询参数 `userId`。租约和实例使用同一用户 ID，请求体可省略该字段。
用户接口按当前认证用户查询租约和体验券列表。查询或变更单个租约、查询订单和体验券详情时也会核对资源归属。认证方式见 [接口认证](running.md#接口认证)。

`GET /api/v1/leases` 可传 `startTime`、`endTime`，统一使用带 UTC 标记 `Z` 的 ISO 8601 时间，例如 `2026-11-01T00:00:00Z` 或 `2026-11-01T00:00:00.000Z`，前端可使用 `Date.toISOString()` 生成。接口仍兼容带时区偏移量的 ISO 8601 时间，例如 `2026-11-01T08:00:00+08:00`；在查询字符串中，偏移量的 `+` 应编码为 `%2B`。列表按 `lease_view.updated_at` 筛选，范围为 `[startTime, endTime)`。省略 `endTime` 时取当前时间。将结束时间按 UTC 往前推一个日历年，即为最早允许的开始时间，也是 `startTime` 的默认值。开始时间早于这一下限时，返回业务码 `12201`，提示“租约查询区间不能超过一年”。开始时间大于或等于结束时间时，返回 `BAD_REQUEST`。结果按 `createdAt` 降序排列。

租约、订单和体验券响应中的时间字段统一返回 ISO 8601 格式的 UTC 字符串，例如 `2026-12-11T08:00:00Z`，小数秒可有可无。前端按展示时区转换，示例见[接口时间](running.md#接口时间)。

可选参数 `terminated` 为布尔值：`?terminated=true` 仅返回当前阶段为 `TERMINATED` 的已终止租约；`?terminated=false` 返回当前阶段不为 `TERMINATED` 的租约，包括 `TERMINATING`。省略 `terminated` 时返回区间内所有状态的租约。响应中的 `phase` 仍返回租约的具体阶段。

创建参数沿用 [实例接口](instances.md) 的 instance 对象，加 requestId、必填的顶层周期参数 unit 和 autoRenew。普通方案 quantity 由服务端固定为 1，请求不提供 plan 对象或 quantity。首期可选用 trialVoucherId 指定体验券，由服务端校验并使用券面完整 GPU 小时额度，请求不提供 hours。后续按正常方案钱包购买，autoRenew 决定到期自动续租还是终止删除。
`instance.flavorId` 用于解析实例规格，`instance.hypervisorType` 用于取价。`instance.imageCategoryId` 指定镜像分类，服务端按实例区域选择可用镜像，并在租约受理时保存选定的镜像。付款后的实例创建和同一请求的重试都使用该选择。
同一用户和 requestId 标识同一次创建，重复请求返回原租约，保留已有规格和配置；创建新租约需使用新的 requestId。
控制器通过 LeaseService 直接提交业务命令，由 LeaseActor 串行判断是否受理，不根据列表投影预判。
RENEWING 即使两个待办都为空，退租仍返回 ORDER_PENDING；重复续租返回当前状态。修改方案允许在续租或购买过程中受理，已有购买快照保持不变。
关闭 autoRenew 会在当前或已受理购买形成的租期到期后自动终止，不取消已受理的续租。方案修改请求体仅包含顶层参数 `unit`，其生效范围见“方案、价格与配置”。

响应数据在 `result` 中。创建成功返回 HTTP 202，result 包含 lease、username、password 和 jupyterToken，受理不代表实例已交付。
修改方案、配置自动续租、续租、恢复和退租受理时返回 HTTP 202，拒绝时返回 HTTP 409；result 包含 accepted、error 和 lease。
上述受理/拒绝响应的 code 均为 200，应根据 HTTP 状态和 result.accepted 判断是否受理。
公开和内部租约列表、详情及创建/变更响应中的 `lease` 均返回 `totalAmount`，例如 `"totalAmount":12.34`。该值初始为 `0.00`，订单锁定后增加原金额，成功结算后扣除退款部分，失败不改变金额。
租约视图通过 `phase` 和 `settled` 表示进度，`lastPeriodEndsAt` 表示最近租期的结束时间。使用体验券时，可用 `trialOrderId` 查询首期券订单。
公开和内部接口的租约响应均以顶层 `renewalUnit` 返回续租周期，值为 HOUR、DAY、WEEK、MONTH，例如 `"renewalUnit":"DAY"`，不再返回嵌套的 `renewalPlan` 对象。该字段同样适用于创建和变更响应中的 `lease`；Actor 内部的 `LeaseState.renewalPlan`、购买快照及持久化模型保持不变。
公开和内部租约列表、详情以及创建和变更响应中的 `lease` 均以字符串字段 `trialVoucherId` 返回体验券 ID，例如 `"trialVoucherId":"voucher-001"`，未选券时为 `null`，不再返回 `trialVoucher` 对象。订单详情和租约订单列表中的订单同样只返回 `trialVoucherId`，钱包订单为 `null`。内部 `LeaseState.trialVoucher`、`OrderState.trialVoucher` 和事件支付快照保持不变。

请求示例见 [http/rentals.http](../http/rentals.http)。
