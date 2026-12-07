# 实施、验证与恢复约束

继承 [原计划](../README.md)、[修复执行规则](../repair/execution.md) 和 [AGENTS.md](../../../../AGENTS.md)。规划期只完成静态核对。这里的命令、端点操作和结果均为拟执行或预期。后续工作按照 [交接](handoff.md) 更新实际证据。

按改动范围先读 [架构](../../../architecture.md)、[API 契约](../../../api-contract.md)、[后端规范](../../../backend-patterns.md)、[前端规范](../../../frontend-patterns.md)、[部署](../../../docker-deployment.md) 和 [观测](../../../observability.md)。写操作同时核查后端授权、数据范围、权限种子与前端按钮。服务契约和事实有变化时同步对应文档。

## 本机 Docker 与临时输出

- 编译、测试、构建、打包、迁移、启动和业务验证一律在本机 Docker 容器或本机构建器内。宿主机用于静态检查、正式文件编辑和 Docker 调度。沿用标准 `omni-stack`、现有 `omni-stack-tools` 和固定端口。确认 Docker context、daemon endpoint 和 Compose 项目后再动服务，Docker 不可用时记录受阻范围。
- 临时源码副本、日志、备份、截图、工具缓存、中间件测试数据和报告只写容器文件系统或 Docker 命名卷。后端、前端 runner 只读挂载 `/source`，工作区在 `/build/workspace`。检视 runner 是否因绑定挂载写出 `target/`、`dist/`、`node_modules/` 等宿主机产物。发现路径不合规时先修隔离再执行。仓库正式计划、代码和经过许可的脱敏摘要按仓库规则维护。
- 使用正常认证与既有合规夹具，浏览器在 Docker 内运行。业务操作使用真实角色、可信身份、租户和法人范围。原始银行文件、票据、工资数据、凭据、认证状态和日志留在批准的受控存储或 Docker 卷。外部通道联调根据业务签核取得真实样例与访问授权，并只传获准字段。

以下宿主机命令是对本机 Docker 的调度。`<模块>`、`<服务>`、`<测试类>` 先解析为实际参数，复用 [修复规则的命令与夹具](../repair/execution.md#常用命令和输出)。

```powershell
docker context show
docker version --format '{{.Server.Version}}'
docker compose -p omni-stack --profile full config --services
docker compose -p omni-stack --profile full ps -a
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl <模块> -am test
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw clean install
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm ci
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run build
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run lint
docker compose -p omni-stack --profile full run --rm -e DB_MIGRATOR_COMMAND=status omni-db-migrator
docker compose -p omni-stack --profile full run --rm omni-db-migrator
docker compose -p omni-stack --profile full build <服务>
docker compose -p omni-stack --profile full up -d --no-deps --force-recreate --no-build <服务>
docker compose -p omni-stack --profile full --profile observability up -d prometheus grafana otel-collector tempo loki alloy alertmanager
```

后端 JDK 25 和 `JAVA_HOME` 由 runner 提供。现有 MySQL 定向入口为 `pwsh -NoProfile -File scripts/fixtures/run-erp-repair-mysql.ps1 -Target <目标> -TestClass <测试类>`，在 Docker 内运行。核对脚本允许的目标、测试类、连接和卷。该脚本输出路径沿用原修复索引，若为本轮产生新脚本或新版本输出，须先扩展可配置的隔离路径并保持原证据可读。历史修复夹具的来源 ID、既有验收目录与 9 月 CLOSED 状态作为历史记录。新业务验收以本轮批次和状态检查点运行。

## 现有业务验收入口

下表是本轮静态核实的入口，供各 Step 在 Docker 内准备和对照数据。业务写操作通过标准网关或现有授权内部客户端执行。计划新增动作在该 Step 确定版本和权限后填入实际记录。

| WP | Maven 模块与现有业务入口 |
| --- | --- |
| B02、B04 | `omni-procurement`、`omni-sales`、`omni-finance`。`POST /api/finance/supplier-invoice`、`GET /api/finance/supplier-invoice/exceptions`、`POST /api/finance/ar/invoice`、`POST /api/finance/tax/receipts/{id}/post`、`POST /api/procurement/purchase-return`、`POST /api/procurement/purchase-order/{id}/close`。正向税务过账和采购红字分别使用 `./scripts/fixtures/run-erp-repair-pilot.ps1 -TaxPosting` 和 `-PurchaseReturnCredit`。正向票据可追加 `-TaxPostingEvidenceOnly` 只读复核已有批次。采购红字可追加 `-PaidCredit`，沿原已确认付款验证待退款和待抵扣的登记及待收对账。 [正向过账](../../../evidence/erp/business/WP-B02/S03.md) · [红字贷项](../../../evidence/erp/business/WP-B04/S03.md) |
| B03 | `omni-procurement`、`omni-manufacturing`、`omni-inventory`。`POST /api/procurement/goods-receipt/{id}/confirm`、`POST /api/procurement/goods-receipt/{id}/quality-result`、`POST /api/manufacturing/work-orders/{id}/qc-results`。 |
| B05 | `omni-inventory`、`omni-finance`、`omni-workflow`。`InventoryOperationsServiceImpl` 的归零出库和授权内部 `POST /api/internal/inventory/stocktakes`，`GET /api/finance/report/reconciliation` 核对截止控制科目。 |
| B06、B07 | `omni-finance`、`omni-workflow`。`POST /api/finance/payment` 与 `POST /api/finance/payment/{id}/confirm`，`POST /api/finance/bank/import`、`POST /api/finance/bank/lines/{id}/match`。 |
| B08 | `omni-manufacturing`、`omni-inventory`、`omni-finance`。`POST /api/manufacturing/work-center-rates`，工单 `POST /api/manufacturing/work-orders/{id}/operations/{operationId}/confirm`、`POST /api/manufacturing/work-orders/{id}/completions`，以及 C-11/C-20。 |
| B09 | `omni-project`、`omni-sales`、`omni-procurement`、`omni-finance`。原销售/采购工作台及 C-17，`GET /api/finance/project-profit` 从有权账号读盈利、明细及来源。按凭证归集在原隔离账用 `./scripts/fixtures/run-erp-repair-pilot.ps1 -ProjectProfit` 验证。 [项目盈利](../../../evidence/erp/business/WP-B09/S02.md) |
| B10 | `omni-hr`、`omni-workflow`、`omni-finance`。`POST /api/hr/leaves`、`GET /api/hr/leave-balances`、`GET /api/hr/payroll-inputs/preview`、`POST /api/hr/payroll-inputs`。`POST /api/hr/payroll-batches` 可关联已封存摘要，再经 `/{id}/approve`、`/{id}/handoff` 按 C-19 交付。 |
| B11、B12 | `omni-asset`、受影响域与前端。资产盘点使用 `GET /api/asset/stocktake/list`、`POST /api/asset/stocktake/{id}/approve`、`POST /api/asset/stocktake/{id}/confirm`。财务使用 `POST /api/finance/opening/import`、`GET /api/finance/report/trial-balance`、`POST /api/finance/closing`、`GET /api/finance/report/drill`。在同一涉税隔离账复用原现金凭证验证商贸链路时，执行 `./scripts/fixtures/run-erp-repair-pilot.ps1 -TradeLedger`，按原批次键接续。 [商贸主账](../../../evidence/erp/business/WP-B12/S01.md) |

采购红字已付款样例完成待收登记后，可用 `./scripts/fixtures/run-erp-repair-pilot.ps1 -PurchaseReturnCredit -PaidCredit -SettlePaidCredit` 在同一隔离卷接续。用到账回单及同供应商的目标应付验收分次退款与抵扣、动作重放、银行复匹配、待收和应付对账。相同 Step 已有迁移证据时，正式迁移脚本用 `-BusinessStep 'WP-B04/S03' -WindowKey 'credit-settlement'` 开启独立空库和升级窗口，证据随窗口键保存。 [红字贷项](../../../evidence/erp/business/WP-B04/S03.md)

本机 Docker `./scripts/fixtures/run-erp-repair-pilot.ps1 -TaxReconciliation` 使用同一票据隔离卷验证 B02-S04 批次对账。授权账号在财务工作台的外部票据中上传核准的标准化清单，核对差异、原入账凭证及外部交接汇总，下载该批次结果。 [批次输入契约](../contracts.md#14-wp-b02-s04-外部票据批次对账)

本机 Docker `./scripts/fixtures/run-erp-repair-pilot.ps1 -ManufacturingCloseReview` 在 B08-S01 的隔离卷读取 S03 已过账的同账簿样例。脚本记录实际业务日与证据水位，验证 C-11/C-20 和凭证下钻，期末未到时保留未来截止的对账状态。获批输入及实际账期条件齐备后，按 B08-S04 用授权入口执行正式关账。 [制造月结](WP-B08.md#wp-b08-s04-制造-2026-11-月结与业务确认)

本机 Docker `./scripts/fixtures/run-erp-repair-pilot.ps1 -ClosingRecovery` 复用 B05-S03 已有盘点阻塞隔离卷。先确认原未处置项及原关账批次。期末未结束时核对按钮停用、最早日期和提前提交拒绝，已结束后沿原键验证检查与阻断。两种情况下期间均保持 `OPEN`，同时验证刷新恢复和无授权岗位的请求拒绝。 [关账与恢复契约](../contracts.md#16-wp-b08-s04-关账查询与断点恢复)

本机 Docker `./scripts/fixtures/run-erp-repair-pilot.ps1 -FinancialStatements` 复用 R10 的九月已关账隔离卷。验证财务工作台两张报表的金额、分页来源和原凭证，以及原期间和已过账数据指纹。复核后恢复原业务卷。 [财务报表契约](../contracts.md#15-wp-b12-s03-内部财务报表与下钻)

本机 Docker `./scripts/fixtures/run-erp-repair-pilot.ps1 -ClosingSnapshot` 使用独立九月技术账，走总账与库存期初的业务入口。核对关账前控制额，关账后用原批次回读快照，再从财务工作台切换至实时复核。保存浏览器截图、实际业务流量和跨域 Trace，结束后切回原业务卷。 [关账契约](../contracts.md#16-wp-b08-s04-关账查询与断点恢复)

本机 Docker 发布演练使用当前标准标签分批在原位启动全量应用，复用 R10 的九月已关账隔离卷。复核原期初、库存、单据来源、往来、财务报告、可用工作台入口、Grafana 本次启动后的流量，以及同一对账请求的跨服务 Trace。B12-S03 演练传入已登记的 `-ReleaseCandidate`，由脚本在切换数据卷前比对候选 `images.tsv` 与全部标准标签。迁移检查和应用启动后核对容器实际镜像。`business/release-candidate-<批次>.tsv` 保存候选名、镜像清单与构建输入清单 SHA-256，和同批迁移、容器及原卷恢复记录一起供签核引用。候选目录位于 `omni-stack_erp-business-evidence` 的 `/evidence/v1.0/WP-B12/S03/`。 [交付步骤](WP-B12.md#wp-b12-s03-最终迁移独立替换和运行交付)

```powershell
$releaseCandidate = '<已登记的候选目录名>'
./scripts/fixtures/run-erp-repair-pilot.ps1 -ReleaseRehearsal -ReleaseCandidate $releaseCandidate
```

身份夹具复用后端工具卷中 Auth 的 `LocalChallengeFixtureTest` 报告和测试类。其他后端构建会重置工具卷工作区。若报告缺失或其源码版本已变化，在切换隔离卷前执行下列 Docker 命令，确认测试通过后接续演练。

```powershell
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm -T backend ./mvnw -B -pl omni-auth -am -Dtest=LocalChallengeFixtureTest -Dsurefire.failIfNoSpecifiedTests=false test
```

候选版的逻辑备份恢复沿用同一项目。在原标准项目仅运行 MySQL 且 R10 九月隔离卷已完成候选版迁移时，执行下列命令。备份写入 Docker 私有命名卷，恢复目标使用新 MySQL、Redis 和 RocketMQ 命名卷。核对归档摘要、空库导入、Schema 清单和数据摘要后重放正式迁移器，再读取恢复后的原账和观测数据。恢复联验期间 XXL-JOB Admin 保持停止，结束后切回原三卷和运行集合。Redis 会话和旧 Broker 队列按正式恢复范围另验。

```powershell
./scripts/fixtures/run-erp-repair-pilot.ps1 -ReleaseRehearsal -RestorePilotBackup -ReleaseCandidate $releaseCandidate
```

库存期初先用 `./scripts/fixtures/run-erp-repair-migration.ps1 -Phase Pilot -BusinessStep 'WP-B11/S02' -WindowKey 'opening'` 准备隔离卷，接着执行 `./scripts/fixtures/run-erp-repair-pilot.ps1 -InventoryOpening`。用正常期初 API 核对总账、库存源行、批次重放、金额和映射拒绝、事务恢复及权限。复用已通过的原键，历史资产盘点和制造样例保留各自卷。 [库存期初契约](../contracts.md#17-wp-203-s01-库存期初导入与控制核对)

往来期初沿同一个 `opening` 隔离窗口执行 `./scripts/fixtures/run-erp-repair-migration.ps1 -Phase Pilot,Upgrade -Resume -BusinessStep 'WP-B11/S02' -WindowKey 'opening'`，随后用 `./scripts/fixtures/run-erp-repair-pilot.ps1 -SubledgerOpening` 核对原期初、应收应付核销及观测。恢复前以原 `batchKey` 读取未清回执，再复用原收款请求 ID、付款申请和审批动作。 [往来期初契约](../contracts.md#18-wp-203-s01-未清往来导入)

库存和往来期初通过后，继续在 `opening` 卷应用订单迁移并执行 `./scripts/fixtures/run-erp-repair-pilot.ps1 -OrderOpening`。先对照两域回执与原订单行，再验证正常收货、质检放行、部分预留出库、收货后匹配、应收账单及总账控制额。同一付款、收货或交付故障按原已产生的单据和动作接续。 [未结订单契约](../contracts.md#19-wp-203-s01-未结采购与销售订单)

固定资产在同一 `opening` 卷运行 `./scripts/fixtures/run-erp-repair-migration.ps1 -Phase Fresh,Pilot,Upgrade -Resume -BusinessStep 'WP-B11/S02' -WindowKey 'opening'`，再执行 `./scripts/fixtures/run-erp-repair-pilot.ps1 -AssetOpening`。按原实物卡和 `1601`、`1602` 控制凭证检查来源、接续折旧、重放和权限。11 月折旧在隔离账演练，正式月结使用实际账期及获批凭证。 [固定资产期初契约](../contracts.md#20-wp-203-s01-固定资产期初及接续折旧)

整体切换演练先执行 `./scripts/fixtures/run-erp-repair-migration.ps1 -Phase Fresh,Upgrade -BusinessStep 'WP-B11/S02' -WindowKey 'cutover'`，再运行 `./scripts/fixtures/run-erp-repair-pilot.ps1 -OpeningCutover`。此窗口从空的隔离账登记冻结，按正常业务入口导入同一试点的总账和各域回执。复核缺项、差额、错录凭证的同日反向更正，以及全部核对后启用与首笔普通凭证。失败恢复从 `GET /api/finance/opening/cutover/{cutoverKey}` 和现有各域回执接续。 [切换契约](../contracts.md#21-wp-203-s01-账簿期初切换控制)

## MySQL、迁移和隔离数据

1. 业务持久化只用标准 Compose 内 Docker MySQL（3306）。真实 SQL、锁、并发和迁移验证使用 Docker MySQL。Redis 与 RocketMQ 继续承担缓存和消息。纯规则逻辑可用现有单测，SQL 结论须来自实际 MySQL。
2. 每个持久化服务独占业务 Schema 与运行账号。核对账号本 Schema DML 成功，其他业务 Schema 读写拒绝。正式迁移身份独立于业务运行身份。跨域使用版本化 API、事件或本服务读模型，禁止跨 Schema 直读写、JOIN、外键和共享事务。
3. 使用正式 Liquibase，按目标在 `database/changelog/<target>/` 增加前向 changeSet，更新目标根索引。权限、种子更新 `scripts/sql/seed/`、`database/seed/manifest.yaml` 的 SHA-256 与断言。已发布 changeSet 只通过前向变更演进。新字段先兼容存量和在途消息，再启用新语义。按风险选择空库、既有库升级、重放与历史数据验证。
4. 定向 SQL 可用同实例隔离测试 Schema 和测试账号。正式固定 Schema 迁移、跨服务 E2E 或写入真实前缀时，采用 [修复同项目隔离窗口](../repair/execution.md#同项目固定-schema-验收窗口)。同一 Compose 项目串行切换 Docker 管理的 MySQL、Redis、RocketMQ 独立数据卷并核实实际挂载。冻结并记录原业务卷、已关账指纹、服务集和当前镜像。长期保留业务卷及有效证据。用新批次、租户和来源动作前缀 `ERP-BIZ-<Step>` 识别本次副作用。新调度器按已确认使用方式实施，宿主机临时目录数应为零。
5. 商贸 9 月技术样本、旧验证窗口及原业务历史保持只读对照。用获批准的开放会计期间和本轮隔离数据补验差异。先确认实际 Schema、期初、已完成动作和截止日，再决定接续或前向更正。制造截止日依签核账期实际结束后执行。

## 单版本替换与失败恢复

1. 记录当前容器、镜像 ID、标准标签、源工作树和迁移状态。先在本机 Docker 构建目标，再以标准 Compose 名和标签替换目标服务。当前容器在构建失败时保持服务。过渡时旧镜像只保留现运行容器的必要引用。验证完成时同一服务只保留当前容器和镜像版本。
2. 按迁移、兼容消费者、生产者与前端顺序推进。独立构建服务，按兼容计划分别原位替换。核对 `docker inspect --format '{{.Image}}' <容器>` 与 `docker image inspect --format '{{.Id}}' <标准标签>`。清理本轮产生且不可再被引用的旧镜像、旧容器及一次性验证容器，逐个确认引用与项目归属。共享资源与业务卷保留。
3. 部分失败先读取已提交状态、Schema、Inbox/Outbox、对外回执、凭证与容器实际情况。复用原业务键重试或前向修正。必要时在 Docker 卷内以已验收源码重构兼容镜像，确认已迁移 Schema 及在途消息相容后原位替换。可能影响现存业务数据的恢复先按原执行授权规则处理。

## 共享资源

| 资源 | 开发边界 | 执行次序 |
| --- | --- | --- |
| Procurement PO/收货与 C-01…C-14 | B03-S01 质检，B04 退换货，B09-S01 行字段 | 先 B03-S01 的收货事实，再 B04-S02 的数量与来源，最后 B09-S01 的项目传播字段合入同一 Mapper/DTO。 |
| Inventory 估值、批次与 C-04 | B05 估值和 ADJUST，B08 复用生产移动 | 同一移动原子写逻辑和 changelog 单一写者，B05 先交固定精度、异常语义。生产改调现有接口。 |
| Finance 规则、过账键和期末 | B02 票据规则，B04 贷项，B05 调整，B06 支付，B08 成本，B09 项目，B10 薪资 | 先 B01-S02 的 v1，后各专项签核。各自会计动作分开，涉及相同根迁移、期间锁和过账路径串行合入。票据/退货先向 B09 交付权威过账引用。关账布置在功能状态齐备后汇总。 |
| Auth 种子、Workflow 模型和权限 | 各域登记最小权限和拒绝用例 | B06-S01 付款和 B10-S01 休假专用版本独立。Auth 和种子 manifest 更新统一排队，按域部署兼容消费者后再启用流程。 |
| 镜像、构建卷、验证数据 | 标准 Compose 单版本与同项目窗口 | 同服务标准标签、runner 共享工作区、迁移状态、数据卷切换和同账写入串行。并行开发可等同一可核对快照验收。 |

## 最小充分验证和留证

- **Step** 检验具体新增规则或回归。**WP** 验证交付场景、契约、权限、监控以及仓库适用的全量构建门。后端改动按 AGENTS 跑 Docker Maven clean install。前端改动跑 Docker build 与 lint，相关合并快照一致时复用仍有效的结果。**阶段** 用同批次证明业务闭环，避免重复执行无影响的独立用例。
- 新服务和模块的功能、监控在同一 WP 完成。复用业务流量确认 Actuator/Micrometer、Prometheus target 正常、Grafana 目标 service/operation 有非空实际数据。需要处置的业务异常沿 Loki 和 Trace 下钻，适用时校验 Alertmanager。用固定集合的操作和结果标签，身份和单号只留在受控日志或 Trace 关联中。新增告警提供阈值依据、接收对象和排查入口。
- 例子中的金额为隔离用例预期，实际科目、税率、费率、外部票据和支付以批准输入为据。人工签核、历史技术通过、实际技术通过、实际业务通过、失败、跳过和待执行单独记录。技术未跑或证据失效时保留真实状态。只有原范围及已确认的新业务选择的实际验收通过才能结束。
- Step 证据 ID 为 `EV-Bxx-Syy`。拟在命名卷 `omni-stack_erp-business-evidence` 的 `/evidence/v1.0/WP-Bxx/Syy/<run-id>/` 保存原始/脱敏运行证据，建立后记录挂载和读法。正式脱敏证据索引写 [交接](handoff.md)，必要的持久摘要存于 `docs/evidence/erp/business/<WP>/<Step>.md`，实际路径按执行记录。完整记录命令、基线与输入版本、HTTP/业务状态、数量/金额、容器及镜像 ID、适用迁移状态和监控入口。
