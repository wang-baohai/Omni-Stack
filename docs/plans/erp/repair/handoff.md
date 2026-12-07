# ERP 修复进度与交接

计划版本 v1.0 · 基线 `7cfd152e4e94d5cad4802fd7504d8043a925488a` 加未提交工作树。2026-11-20 的 WP-R01 至 WP-R10 适用技术验收实际通过。九月商贸试点已关账，六域真实浏览器点击、八个服务的观测和原环境恢复已核对。原 ERP 业务签核按原 Q 保留 BLOCKED。 [需求与证据索引](requirements.md#实际技术验收索引) · [最终联验](../../../evidence/erp/repair/WP-R10/S02.md)

## 状态

| 状态 | 使用条件 |
| --- | --- |
| 未执行 | 已规划，待接手或待依赖 |
| 进行中 | 已开始，记录当前代码、迁移和检查点 |
| 实际通过 | 在注明的工作树、镜像和数据上实际操作并满足本步验收 |
| 历史通过 | 旧工作树、镜像或场景的证据，记录仍适用的范围 |
| 失败 | 已执行但违反验收，记录实际输出和可复现入口 |
| 阻塞 | 记明具体缺失前置、责任人、影响的 Step 和恢复条件。业务决策沿用 BLOCKED |
| 跳过 | 本场景已有有效证据或确实不适用，记录依据、适用范围和判定者 |

| WP | 实际技术验收 | 证据入口 |
| --- | --- | --- |
| R01 | 标准项目、隔离资源及原位替换核对通过 | [S03](../../../evidence/erp/repair/WP-R01/S03.md)、[R10-S02](../../../evidence/erp/repair/WP-R10/S02.md) |
| R02 | 仓库历史估值的总明细、截止和标准 C-11 核对 | [S01](../../../evidence/erp/repair/WP-R02/S01.md)、[S02](../../../evidence/erp/repair/WP-R02/S02.md) |
| R03 | 期间准入、跨期余额和实际关账、重放与锁期 | [S01](../../../evidence/erp/repair/WP-R03/S01.md)、[S02](../../../evidence/erp/repair/WP-R03/S02.md) |
| R04 | 库存事件、Finance 路由、异常及源域投影，实际 Broker 重放确认唯一凭证 | [S01](../../../evidence/erp/repair/WP-R04/S01.md)、[S02](../../../evidence/erp/repair/WP-R04/S02.md)、[S03](../../../evidence/erp/repair/WP-R04/S03.md) |
| R05 | 实际领料、退料、分摊、完工入账、谱系和监控 | [S01](../../../evidence/erp/repair/WP-R05/S01.md)、[S02](../../../evidence/erp/repair/WP-R05/S02.md) |
| R06 | 项目成员与字段授权，标准 C-18 和精确 19 位原始来源 | [S01](../../../evidence/erp/repair/WP-R06/S01.md)、[S02](../../../evidence/erp/repair/WP-R06/S02.md) |
| R07 | 锁期、失败留痕、同键恢复及实际 HR 与 Finance 唯一凭证 | [S01](../../../evidence/erp/repair/WP-R07/S01.md)、[S02](../../../evidence/erp/repair/WP-R07/S02.md) |
| R08 | C-20 法人与截止、待计阻断和实际关账快照 | [S01](../../../evidence/erp/repair/WP-R08/S01.md)、[S02](../../../evidence/erp/repair/WP-R08/S02.md) |
| R09 | 44 项种子断言、14 个账号隔离、空库初始化、已有库前向升级与重放 | [S01](../../../evidence/erp/repair/WP-R09/S01.md)、[S02](../../../evidence/erp/repair/WP-R09/S02.md)、[S03](../../../evidence/erp/repair/WP-R09/S03.md) |
| R10 | 六域真实点击、八服务观测、同一试点月结、最终单版本及原卷恢复 | [S01](../../../evidence/erp/repair/WP-R10/S01.md)、[S02](../../../evidence/erp/repair/WP-R10/S02.md) |

## 每步填写

```markdown
### WP-Rxx-Syy · 日期时间 · 执行状态

- 计划版本、需求 ID、前置产物链接、当前 Step。
- 工作树基线（Git HEAD/分支、相关未提交文件及其指纹、仅本步改动列表）。
- 当前 Compose 项目/服务、实际容器和镜像 ID、涉及的 Schema 与 changeSet 和卷映射。
- 实际命令、场景、测试账号的类型、来源动作/批次、预期与实际结果。
- 证据编号和容器或命名卷路径、脱敏索引路径、Grafana 面板/查询及必要 Trace。
- 失败点与已完成写入、剩余事项、待决 Q 和受影响的验收。
- 由谁接续、下一条具体操作、应从哪个文件或执行节点恢复。
```

接手时先读 [总览](README.md) 和目标 WP 的最小阅读清单。核对工作树、前置产物、Schema、镜像和证据有效性，从依赖已满足的第一个未验收 Step 继续。若工作中断，先核实 Docker 的实际状态和已写入副作用，再决定继续或恢复。常规实现调整记录在原 Step。改变业务范围、账务口径或契约语义时，记录依据、最小调整、验证影响和待决点，保留已分配 ID。与本修复无关的缺陷留作候选，开发时按 [范围约束](execution.md) 完成已确认交付。

## 执行记录

### WP-R01-S01 · 2026-11-19 · 实际通过

- FIX-01。核对 Git HEAD/未提交输入、标准 Docker Compose、实际容器与标签、MySQL 卷、迁移台账和试点账期。三个目标容器健康且均使用了与当前标签不同的镜像。
- [EV-R01-S01](../../../evidence/erp/repair/WP-R01/S01.md) 留存实际命令、输入 SHA-256、容器及镜像 ID 和数据库只读结果。历史构建、种子与观测证据仍按原运行版本记录。
- 下一条操作是 `docker compose -p omni-stack --profile full build omni-manufacturing omni-project omni-hr`。构建和恢复输入确认后逐项原位替换。写入型验证另按 S03 建立隔离路径。

### WP-R01-S02 · 2026-11-19 · 实际通过

- FIX-01。三个标准镜像构建退出 0，逐个原位替换后只有一个容器且 ID 与各自标签一致。
- [EV-R01-S02](../../../evidence/erp/repair/WP-R01/S02.md) 记录可重建的源码归档、完整新 ID 及实际只读检查。保持同一个 MySQL 容器和业务卷。
- 下一条操作是在 S03 的 `erp_fix_inventory` 验证 schema、Liquibase 目标 changelog 与测试账号读写边界。

### WP-R01-S03 · 2026-11-19 · 实际通过

- FIX-01。Docker Maven 实际在 `erp_fix_inventory` 准备已有目标 changelog，验证隔离迁移和本 Schema 读写、跨 Schema 及 DDL 拒绝。对应受控测试通过。
- [EV-R01-S03](../../../evidence/erp/repair/WP-R01/S03.md) 记录 Docker 命令、测试结果与默认/隔离卷投影。正式迁移和业务闭环的完整三卷切换在 R09/R10 验收。
- 下一条操作是 R02-S01。依据 Inventory 实际库存移动路径实现 C-11 同时点明细和汇总，在 `erp_fix_inventory` 中执行真实 MySQL 回归。

### WP-R02-S01 · 2026-11-19 · 实际通过

- FIX-02。历史仓库和 SKU 明细由同一有效截止库存流水求和。新增批次放行流水与缺资料状态。Docker MySQL 隔离数据证明 D1 4/30.00、D2 3/20.00，待检均为 1，较晚动作未改变历史。批次放行重复未二次写入。
- [EV-R02-S01](../../../evidence/erp/repair/WP-R02/S01.md) 记录实际命令、夹具、失败重试和通过结果。本步代码尚未进行线上替换。
- 下一条操作是 R02-S02。用 Docker Maven 校验 Finance DTO 和有效截止保护，通过 Compose 构建和替换 Inventory/Finance，获取 C-11 与观测证据。

### WP-R02-S02 · 2026-11-19 · 实际通过

- FIX-02。Docker 后端 `clean install` 和 R02 镜像构建通过。原位替换 Inventory 和 Finance。C-11 三个请求的顶层数量、待检和金额均等于逐 SKU 明细合计。原历史样本的缺资料状态已显式返回并由 Finance 拒绝用于对账。
- [EV-R02-S02](../../../evidence/erp/repair/WP-R02/S02.md) 记录两个新镜像、标准业务卷、现场结果和 Prometheus/Grafana/Loki 证据。
- 下一条操作是 R03-S01。完成共用期间锁、关账批次恢复及 Finance 隔离 MySQL 的真实并发回归。新 migration 先走隔离 Schema。

### WP-R03-S01 · 2026-11-19 · 实际通过

- FIX-03。Finance 常规过账和关账通过同一期间行锁控制准入。关账批次冻结后使用凭证水位，独立核对，结转和 CLOSED 同事务。已验真 MySQL 的两事务竞争、同键复用及阻断恢复。
- [EV-R03-S01](../../../evidence/erp/repair/WP-R03/S01.md) 记录两条新增 changeSet、测试命令和实际结果。标准业务卷和运行中 Finance 仍为 R02 验收版本。R03 的正式部署须先应用同版本 migration。
- 下一条操作是 R03-S02。从真实 Finance 应收、收款分配、应付、付款核销和已过账凭证重建一致的期末范围。用隔离 `erp_fix_finance` 复验两期及期初缺来源负例。

### WP-R03-S02 · 2026-11-19 · 隔离技术验收实际通过

- FIX-04、FIX-02。相同账簿和本位币的 2026-09/10 对账结果分别为应收 120.00／90.00、应付 90.00／50.00。较晚冲销按实际期间计入，缺未清明细的期初返回具体批次并阻断关账。C-11 追加法人范围检查。
- [EV-R03-S02](../../../evidence/erp/repair/WP-R03/S02.md) 记录 Finance、Inventory 两套隔离测试和全量 Docker 后端质量门。R03 标准 HTTP 与观测待隔离窗口，按 Inventory 估值契约、Finance 0014、Finance 镜像顺序替换。
- 下一条操作是 R04-S01。核对 Inventory 当前移动作者和原供应商退货动作，按租户解析 Master 法人与 SKU，保留已发负载并从实际确认流水生成新 C-04。

### WP-R04-S01 · 2026-11-19 · 实际通过

- FIX-05。Master 提供显式租户内的法人、SKU 与本位币解析。Inventory 0009 在 `erp_fix_inventory` 实际执行。真实库存事务和 Outbox 验证采购放行 112.50 EUR、退货冲回 37.50 EUR、整笔回滚及同键重放。C-04 `REVERSAL` 与 C-14 引用相同移动，C-14 承担该退货过账。
- [EV-R04-S01](../../../evidence/erp/repair/WP-R04/S01.md) 记录已提交的实际事件、全量 Docker 后端质量门、Master 单版本替换、接口与 Grafana 证据。标准 Inventory 和 Finance 尚为 R02 镜像，业务 Schema 未应用 Inventory 0009 或 Finance 0014。
- 下一条操作为 R04-S02。在 Finance 收件和过账异常入口接收上述新旧 C-04/C-14。按已核实租户、法人和币种解析账簿，复用 R03 期间准入，先在隔离 MySQL 证明成功与业务失败的事务边界，再进入兼容部署和真实 broker 验收。

### WP-R04-S02 · 2026-11-19 · 隔离技术验收实际通过

- FIX-05、FIX-06、FIX-07。Finance 0015 两条变更在 `erp_fix_finance` 已实际执行。旧、新 C-04 分别正确进入 CNY、EUR 账簿。无匹配和歧义有持久失败回执。恢复原动作只产生一张凭证，锁期不写，事件冲突保留原成功。
- C-14 退货仅一次过账。新增采购行 ID 在 Docker MySQL 实际 Outbox 中保留 19 位字符串。已开票与证据不足的旧消息写待处理异常。正式签核保持原状态。
- [EV-R04-S02](../../../evidence/erp/repair/WP-R04/S02.md) 记录实际命令、迁移、凭证、回执及全量后端质量门。标准 Finance、Inventory 尚为 R02，业务 Finance 0015 未应用。
- 下一条操作为 R04-S03。按 [来源动作关系](../contracts.md) 在 Sales 和 Procurement 各自 Schema 实现既有源单查询的 C-04/C-05 投影。共用标准项目隔离窗口先迁移、再部署 Finance 与来源端兼容消费者，最后启用 Inventory 发布端，联验 RocketMQ、错误恢复及观测。C-11 在该过渡期按 R03 保持范围阻断，Inventory 就绪后再核对。

### WP-R04-S03 · 2026-11-19 · 隔离技术验收实际通过

- FIX-07。Sales 来源测试验证早到回执、旧负载重放和晚到失败。Procurement 在固定 Schema 的隔离卷上应用正式 `0003` 与 `0007`，通过收货、放行、退货、源单归属与租户范围的真实 MySQL 检查。别名夹具触发历史库名约束，改用固定库名后通过。新增夹具已证明会在业务卷上拒绝写入。
- [EV-R04-S03](../../../evidence/erp/repair/WP-R04/S03.md) 记录固定 Schema、Docker 构建、前端 lint、CLI 编译、实际容器和数据库恢复。标准 MySQL 已恢复至原业务卷，Finance 已关账记录计数和指纹匹配，App 与平台恢复到窗口前的运行服务集合。
- 三卷窗口的下一条操作是按 [执行约束](execution.md) 保存原服务与卷状态，在同一 `omni-stack` 项目准备正式迁移镜像 `docker compose -p omni-stack --profile full build omni-db-migrator`。联验按 Finance 与 Sales/Procurement 消费者、Inventory 发布者的次序。随后用正常采购收货和销售出库确认来源权限、C-04/C-05 重放、MQ 和 Grafana。窗口之前可接续 R05-S01 的独立代码和单服务隔离验证。

### WP-R05-S01 · 2026-11-19 · 隔离技术验收实际通过

- FIX-08。按批次原入库时间 FIFO 领料 5 件，A 扣 3、B 扣 2，B 余 2。两个并发调用和一次重放复用相同移动及分摊。显式批次、批次不足和到期拦截均通过。无批次记录标为 `UNBATCHED`，旧流水缺分摊返回空值。128 字符来源键通过移动 ID 生成可入队的运维键，C-04 正文保留完整原值。
- [EV-R05-S01](../../../evidence/erp/repair/WP-R05/S01.md) 记录首次 Outbox 失败、修复复跑、两条 Inventory 0010 迁移和实值。标准 HTTP 部分在 S02 联验。下一条操作是让退料使用原分摊及已退数量，并向完工谱系交付对应引用。

### WP-R05-S02 · 2026-11-19 · 隔离技术验收实际通过

- FIX-08。B 批退 1 后从 2 回到 3，同键重放复用原移动。超批次可退量进入回滚。完工两件 30.00，隔离库存 Outbox 写一条 `FG_RECEIPT`。制造回执与谱系保存 A/B 实际来源、B 原分摊及退料动作。分批完工之间退料时两次成品上 B 的耗用为 1 和 0。
- [EV-R05-S02](../../../evidence/erp/repair/WP-R05/S02.md) 记录隔离迁移台账、现有业务容器和镜像、两套 MySQL 结果、全量 Maven 及前端 build/lint。业务库 Inventory 0010 与 Manufacturing 0006 等待正式部署。验收窗口按 R04 兼容部署顺序替换 Inventory，再替换 Manufacturing 与前端，从原领料、退料、完工 C-04 和成品谱系核对真实证据。
- R06-S01 接收 R01-S03 隔离夹具和既有 Project 成员策略。标准跨域验收保留在共享窗口，原业务签核沿用各 Q 的状态。

### WP-R06-S01 · 2026-11-19 · 隔离技术验收实际通过

- FIX-09。两条盈利入口经 Auth 核对实际权限并复用 Project 成员范围。内部入口绑定用户、租户、项目、期间及接收服务。用 `erp_fix_project`、`erp_fix_finance` 验证允许与拒绝，Finance 验证在无权时不会查工时。
- [EV-R06-S01](../../../evidence/erp/repair/WP-R06/S01.md) 记录实际命令、容器与测试边界。标准窗口先部署兼容 Project 范围入口，再替换 Finance，复验实际身份与故障返回。

### WP-R06-S02 · 2026-11-19 · 隔离技术验收实际通过

- FIX-09、FIX-10。Finance 以真实 Feign 解码 Project C-17 回执，两条 19 位工时 ID 在 `TS:` 来源逐位相同，工时成本为 1,200.00。明细裁剪和汇总限制符合字段权限。
- [EV-R06-S02](../../../evidence/erp/repair/WP-R06/S02.md) 记录 Auth 隔离 changeSet、30 条权限与角色摘要、原业务卷恢复以及 Maven、前端 build/lint。共享窗口先用正式 migrator 交付 Auth 0025 和 Project 范围契约，再替换 Finance 与前端，复验 Gateway、两个工作台、Grafana 和 Trace。Q-16 保持 BLOCKED。
- 下一条操作是开始 [R07-S01](WP-R07.md#wp-r07-s01-在-finance-先按同一批次及动作查已成功结果)，核对 `PayrollInternalController#post`、`PayrollHandoffServiceImpl#post` 的原来源键和 R03 期间准入，再建立 Finance 的 C-19 动作受理。

### WP-R07-S01 · 2026-11-19 · 隔离技术验收实际通过

- FIX-11、FIX-03。两次并发和关账后同动作重放共用凭证 `2123372205015756802`，借贷各 3,000.00。锁期新批次业务码 423，进入原动作异常。动作和金额冲突被拒绝。可修复科目失败按原快照恢复一次。保留历史来源键，缺原动作的遗留凭证回到原回执核对。
- [EV-R07-S01](../../../evidence/erp/repair/WP-R07/S01.md) 记录 Finance 0016、实际容器、凭证、场景、接口及证据边界。标准窗口先迁移和替换 Finance，再交给 HR。

### WP-R07-S02 · 2026-11-19 · 隔离技术验收实际通过

- FIX-11。真实 HR 控制器可在 Finance 不可用夹具返回业务码 503 后保留 PENDING、原动作、摘要和脱敏说明。用同动作恢复，交接及批次关联同一凭证，历史回执可重放。前端 build/lint 通过。
- [EV-R07-S02](../../../evidence/erp/repair/WP-R07/S02.md) 记录 HR 0002、容器、同键恢复、重试交互及 11-20 合并全量 Maven。真实两服务权限、同一凭证及监控待标准窗口。
- 下一条操作是 [R08-S01](WP-R08.md#wp-r08-s01-为在制摘要提供可核对法人与截止口径)。以实际工单法人和业务日期验证 C-20 归集、分配、截止和来源缺口，并交给 R08-S02 Finance 账簿对账。

### WP-R08-S01 · 2026-11-20 · 隔离技术验收实际通过

- FIX-12。真实 Manufacturing 接口对 A/B 法人分别返回在制 40.00 和 20.00，待计分别 0 和 1，旧租户汇总为 60.00。材料归集与原动作去重，月中截止及无法核实的历史日期有独立结果和事实水位。
- [EV-R08-S01](../../../evidence/erp/repair/WP-R08/S01.md) 记录 Manufacturing 0007、实际命令、C-20 数据和 R05 回归。S02 以 Finance 的账簿法人和 R03 已确定的截止调用新 C-20，复核已登记过账和水位，再关闭期间。

### WP-R08-S02 · 2026-11-20 · 隔离技术验收实际通过

- FIX-12。GL 40.00 和制造同范围 40.00 能对账。待计、缺来源、已登记的待过账或水位变化阻断且保持期间 OPEN。复用同批次后，实际 CLOSED 并保存 Finance 0017 在制快照。
- [EV-R08-S02](../../../evidence/erp/repair/WP-R08/S02.md) 记录实际命令、Finance 5 项用例和现场证据范围。真实 C-20 联验和 Grafana 待标准窗口，原制造会计签核照旧。
- 下一条操作是 [R09-S01](WP-R09.md#wp-r09-s01-补全四份种子摘要与角色授予断言)。按 Auth 0021–0024 和 R06 0025 以 Docker 计算权限资源摘要，建立默认角色授予投影，并核对目录和现有新租户初始化。

### WP-R09-S01/S02 · 2026-11-20 · 开发与构建完成

- FIX-13、FIX-14、FIX-09。四份源文件规范 SHA 已在 Docker 计算并登记 `1.0.3-erp-repair`。默认授予投影覆盖制造执行、项目、项目费控、HR 及 R06 的摘要/明细。正式种子检验保留已过账期间的状态。运行账号先补字面 Schema 的 SELECT、INSERT、UPDATE、DELETE，再撤掉同目标旧式过宽权限，意外角色或跨库授权按账号停下核对。
- 09:01:40 容器 `omni-stack-tools-backend-run-0080b3b417f1` 全量 Maven `BUILD SUCCESS`。模块清单、种子清单与模板初始化回归已纳入。归档的 v0.1 标准迁移器 JAR 核对 Auth 0024、Finance 0013、Inventory 0008 与 HR/Project 资源，SHA-256 为 `811838c88e2c580639c97659ebc61ba538549b161f4d86e5c0717180bd76aae7`。
- 已构建新 `omni-db-migrator:latest`，ID `sha256:ed3c5e9e8268b273f60817163a7ff248ce2425c70a9e9ba72270445d4cc29848`。实际执行 `pwsh -NoProfile -File scripts/fixtures/run-erp-repair-migration.ps1`。切换前与恢复记录、日志和台账写到 `omni-stack_erp-repair-evidence:/evidence/v1.0/WP-R09/window/`。恢复时先核对实际 MySQL 挂载及正在执行的原位迁移器。

### WP-R09-S01/S02/S03 · 2026-11-20 · 隔离升级、种子重放和权限实际通过

- 初次空库执行已从零业务表完成 162 项结构台账，Master SKU 断言退出 1。校正正式 SQL 交付的三个 SKU 投影后，在镜像 `sha256:ac1553ff270062b9d01e6b1516f1dfe331936f0ce3503b3aa3830b51737ced43` 接续。空库卷的正式 migrate、status、verify-seed 和复跑均退出 0。新镜像从零表一次通过的验证与 R10 试点初始化合并。主数据和期间的种子规则及退出证据见 [EV-R09-S01](../../../evidence/erp/repair/WP-R09/S01.md)。
- 旧迁移器的 SKU 与期间断言失败已留档。`-Phase Upgrade -Resume` 接续在独立卷证明原有 145 行台账及合成历史凭证保留，新版仅新增 17 项前向 changeSet，复跑不变。44 项种子断言均通过，覆盖为 0。14 个业务账号各自实际 DML 通过，跨库读写和 DDL 均被拒绝。部署后的服务正常启动、DML、后台任务和 Workflow 审批由 R10 复验。 [账号证据](../../../evidence/erp/repair/WP-R09/S02.md) · [正式迁移证据](../../../evidence/erp/repair/WP-R09/S03.md)
- 处理过 PowerShell 函数别名冲突和临时环境变量恢复。最后升级验收退出 0。原业务卷 `omni-stack_omni-mysql-data` 已恢复，MySQL `ef30359483a30787466c32139775f13ce8ebf688428bf78e2e57aca471d04833`，关账指纹 `1 / 1657335433` 一致，恢复平台 2、后端 15、前端 1。
- 下一条操作是核对当前 [R10](WP-R10.md) 标准 Docker 构建退出与标签，建立 MySQL、Redis、RocketMQ 三卷隔离窗口。用正式迁移器从零表初始化试点卷，原位启动受影响服务，接续同一试点账和六域页面、观测验收。构建日志及镜像快照在命名卷 `omni-stack_erp-repair-evidence:/evidence/v1.0/WP-R10/quality/`。

### WP-R10-S01/S02 · 2026-11-20 · 受影响镜像构建和原卷状态预览实际通过

- `docker compose --progress plain -p omni-stack --profile full build omni-auth omni-procurement omni-inventory omni-finance omni-sales omni-manufacturing omni-project omni-hr omni-frontend` 退出 0。构建前的容器与镜像、BuildKit 日志、新标准标签和镜像 ID 分别在 Docker 卷 `omni-stack_erp-repair-evidence:/evidence/v1.0/WP-R10/quality/` 的 `prebuild-20261120-093634.txt`、`compose-build-20261120-093634.log`、`built-images-20261120-093634.tsv`。前端 Docker 构建含 VitePress 已知分块大小提示及 Nginx 配置验证。
- 原业务三卷仍健康并挂载 `omni-stack_omni-mysql-data`、`omni-stack_omni-redis-data`、`omni-stack_omni-rocketmq-data`。09:43 正式 `status` 退出 0，原业务卷待迁移 17 项，按目标分布与已验证的历史升级一致。日志 `original-volume-status-20261120-094340.log`。当前正式迁移标签与 `5df2e70763f87b675e5af272dd0fdd0045db9edd269f491563fc2db645aae21b` 的实际镜像相同，两个此前迁移器镜像已查无引用和本机镜像记录。
- 09:46 最终正式迁移器已在独立试点卷 `omni-stack_erp-repair-pilot-omni-mysql-data` 从零业务表一次通过。实际空库出口为 162 条台账、44 项断言、0 覆盖及全目标 pending=0。随后原 MySQL 卷和服务集已恢复，实际容器 `36c758c1c4386f303fc61638a4952940cec41ef7b6d10e4b3be24d509883d4ec`，闭账指纹一致，脚本退出 0。正式镜像和本次验收命令见 [EV-R09-S03](../../../evidence/erp/repair/WP-R09/S03.md)。
- 下一条操作是在 [三卷隔离窗口](execution.md#同项目固定-schema-验收窗口) 复用该试点 MySQL 卷和隔离 Redis/RocketMQ 卷。先记录并保留三个原卷与服务集。沿用已初始化的试点卷，以正式 status 核对实际挂载和台账，再在同一项目按契约兼容顺序原位启动新标签，核对镜像和健康。独立试点落账和页面、告警、日志及 Trace 待运行。

### WP-R10-S02 · 2026-11-20 · 原库前向迁移和标准新镜像启动实际通过

- 原库停写后完成容器卷逻辑备份、完整标记和 SHA-256 检查。正式迁移 17 项，最终 44 个种子断言通过，覆盖为 0。原库和试点库待迁移均为 0，已关账指纹一致。16 个标准应用在隔离三卷中健康，镜像与现标签对应。随后原三卷恢复，应用仍为当前标准镜像。 [EV-R10-S02](../../../evidence/erp/repair/WP-R10/S02.md)
- 首次受控 API 流程因签发夹具工作目录而退出，试点尚未写入。已修正工作目录，并在 Docker 生成通过测试的身份 classpath。从相同试点卷续跑 `pwsh -NoProfile -File scripts/fixtures/run-erp-repair-pilot.ps1`。原库已升级，复用实际迁移和健康记录。使用 `/evidence/v1.0/WP-R10/S02/pilot-state.json` 核对已完成写入，从第一个未确认动作接续。

### WP-R03-S01 / WP-R10-S02 · 2026-11-20 · 标准运行发现锁查询回归，已修正并通过隔离复验

- 受控身份已签发成功。期初请求在启用 Finance TenantLine 的标准容器中触发 SQL 语法错误。实际 SQL 将 `FOR UPDATE` 放在 `ORDER BY/LIMIT` 之前，Trace `be37364b89e51f298bc904d968567129`。原业务三卷已恢复。八个 Prometheus 目标健康，Grafana 查询可访问，Tempo 与 Loki 找到三服务的实际故障链路。 [试点记录](../../../evidence/erp/repair/WP-R10/S02.md) · [观测记录](../../../evidence/erp/repair/WP-R10/S01.md)
- Finance 过账日锁保留显式租户、账簿、日期和逻辑删除过滤。其余从唯一键锁定的过账及关账查询采用 `FOR UPDATE`。现有 Docker MySQL `ClosingPeriodMySqlTest` 加入实际租户拦截器和 Finance 表策略后，5 项通过。全量 Maven 和标准 Finance 镜像构建需相同源门通过后接续真实网关。
- 下一条操作是核对当前 Finance 构建和 Maven 实际退出。然后运行 `pwsh -NoProfile -File scripts/fixtures/run-erp-repair-pilot.ps1`，使用试点原卷、相同批次和 `opening` 检查点。核对无已提交写入后经标准网关完成原计划的同一账套验收。

### WP-R10-S02 · 2026-11-20 · 同一试点正式入账期初

- Finance 启用租户拦截器的 5 项 MySQL 用例、全量 Maven、标准 Finance 构建实际通过。独立试点的真实期初导入返回 200，期初 ID `2123604975156011010`、凭证 `2123604974992433153`，借贷各 1,000.00。当前标准 Finance 标签为 `sha256:d52f0bd5f51448ba84ed2802786a0df4626d02e83db4f4d9ec6428b0ec730a17`。
- 物料命令的品类约束实际拒绝根节点。夹具已改用启用的末级品类。读取 `pilot-state.json` 后复用已有期初，按同一 SKU 核对未确认物料并接续采购。原业务卷恢复时的记录为 `restored-20261120-102703.tsv`。 [EV-R10-S02](../../../evidence/erp/repair/WP-R10/S02.md)

### WP-R10-S01/S02 · 2026-11-20 · 实际通过采购到付款、销售到回款和银行核对

- WP-302 试点预算经正式 API 建立，沿同一个 PO `PO-1-1` 复用已发送结果。收货 6 件、暂估和供应商付款各 600.00，8 件账单留差异且无凭证。销售交付 4 件、成本 400.00、回款 600.00。期末实存 2 件/200.00，PO 待交 4 件，两条银行回单匹配，应收应付均为零。原有三卷恢复记录是 `restored-20261120-133706.tsv`。 [EV-R10-S02](../../../evidence/erp/repair/WP-R10/S02.md)
- Grafana 已在 Docker 浏览器实际点击采购图例且有非空样本。Tempo 与 Loki 实际关联直采和预算拒绝的跨域链路。Finance 服务健康规则有历史 firing 样本。六个应用工作台的浏览器操作待验。 [EV-R10-S01](../../../evidence/erp/repair/WP-R10/S01.md)
- 12 月预关账实际阻断。C-11 的有效日期为当天，早于 12 月末。C-20 在标准环境中无 Token 为 401，配置一致的有效 Token 为 403，已核对到真实 Spring Security stateless 链从请求属性加载上下文。过滤器切换为保存已认证内部角色的请求作用域上下文，覆盖同一角色校验的 C-18、C-19 和 C-20。先核对同一工作树的 Maven、Manufacturing/Project/Finance 镜像，接着运行 `pwsh -NoProfile -File scripts/fixtures/run-erp-repair-pilot.ps1` 从新的 2026-09 隔离账期端到端复验。原 12 月测试证据保留。

### WP-R10-S02 / WP-R08-S02 · 2026-11-20 · 同一九月试点实际关账

- 内部角色传递回归和 Docker 后端全量构建通过。Finance、Manufacturing、Project 三个当前标准镜像构建成功。隔离三卷正式迁移器退出 0，44 项断言通过，待迁移为 0。
- 同账套从期初到采购付款、销售收款及银行匹配实际通过，期末库存 2 件 / 200.00，银行 1,000.00，应收应付为零，毛利 200.00。C-11、C-20 等五项对账均为 OK。9 月关账批次 `2123659023320363009` CLOSED，结转凭证 `2123659024377327618`。重复返回原凭证，新过账请求因锁期被拒绝。实际 Tempo、Loki、Prometheus 和告警恢复样本已保存。 [试点证据](../../../evidence/erp/repair/WP-R10/S02.md) · [运行观测](../../../evidence/erp/repair/WP-R10/S01.md)
- 原业务三卷已恢复且 16 个标准应用健康，关账指纹一致。恢复文件为 `/evidence/v1.0/WP-R10/S02/2026-09/restored-20261120-140002.tsv`。接续使用本轮镜像和独立三卷，先补 C-18、C-19、C-15/C-16 的标准链路及六域真实浏览器点击，再核对残留镜像、FIX 索引和原计划技术/签核状态。

### WP-R04 / WP-R05 / WP-R06 / WP-R07 · 2026-11-20 · 标准链路联验

- `pwsh -NoProfile -File scripts/fixtures/run-erp-repair-pilot.ps1 -Linked` 使用九月试点独立三卷。C-19 实际过账 3,000.00，同键重放返回 Finance 凭证 `2123666553572995074`。C-18 实际返回 1,200.00 与两条精确 19 位 `TS:` 来源，夹具已修正前缀的断言。 [C-19 证据](../../../evidence/erp/repair/WP-R07/S02.md)
- 标准 C-15 制造领料调用 Inventory 实际 HTTP 500。Inventory TenantLine 在批次锁 SQL 中把 `FOR UPDATE` 改到 `ORDER BY` 之前，工单保留原 FAILED 动作且无库存回执。现已使用显式租户、法人、仓库和 SKU 条件按批次主键顺序锁定。在实际租户拦截器的 MySQL 验收中，C-14 对收货行的累计退货锁定也发现同一语法错误，已移除该累加查询的排序。原业务三卷记录 `restored-20261120-143156.tsv`。
- 下一条操作是核对 Inventory Docker 全量构建和隔离 MySQL 用例，沿原工单失败动作执行 `pwsh -NoProfile -File scripts/fixtures/run-erp-repair-pilot.ps1 -Linked -Browser`。浏览器使用同一环境的正常登录，真实验证码由用户输入。

### WP-R05 / WP-R06 / WP-R10-S01 · 2026-11-20 · 真实链路与浏览器续跑

- Inventory 租户拦截器的 6 项隔离 MySQL 用例通过，全量后端 `clean install` 退出 0。标准镜像 `sha256:77bf8ce31cd337bf210b37c050a7bd5603aa5c6eff802e1a4c8ca0095b048ddd` 已替换应用。C-18 实际工时汇总 1,200.00，两个 `TS:` 源 ID 逐位一致。C-19 同键复用凭证。 [C-18](../../../evidence/erp/repair/WP-R06/S02.md) · [C-19](../../../evidence/erp/repair/WP-R07/S02.md)
- 制造在同一失败动作恢复领料，真实领退料、完工、谱系及重放检查通过。省略日期的三条事件被 Finance 实际记录为 `MISSING_BUSINESS_DATE`。领料和完工页补齐已支持的字段。续跑以独立仓库和新工单验证带实际业务时间的 C-04，保存原失败记录。 [领退料](../../../evidence/erp/repair/WP-R05/S01.md)
- 上一个浏览器窗口等验证码超时，原业务卷再次恢复，记录 `restored-20261120-145444.tsv`。用户已同意本次用工具自动录入实际页面验证码。浏览器仍使用隔离试点账号和正常登录，验证码预览容器已关闭。接续在前端 Docker 构建和 lint 通过后执行 `pwsh -NoProfile -File scripts/fixtures/run-erp-repair-pilot.ps1 -Linked -Browser`。

### WP-R05-S02 / WP-R10-S01 · 2026-11-20 · 制造入账与菜单回归

- 前端在 Docker 的 `npm ci`、`npm run build`、`npm run lint` 均退出 0，标准前端镜像为 `sha256:af167d53f99ec1e5d092ee115b6603eef128289e223590baceebab765cac0cfb`。具实际日期的同一工单验证批次领退、成品 2 件/30.00、真实 RocketMQ 和 Finance 凭证 `2123679361990860801`。项目和薪资证据仍适用。 [制造证据](../../../evidence/erp/repair/WP-R05/S02.md)
- 已自动录入验证码并在正常登录入口通过。完整权限的登录会话访问 Auth 菜单受默认请求头限制，实际 HTTP 400。配置改用已支持的 `SERVER_MAXHTTPREQUESTHEADERSIZE`，保留 32 KiB 的原设置意图。Auth 镜像构建退出 0，当前标签 `sha256:883e9e015c0c97b8e94e9ab7a6c8ba00451d8d38a668615449e8e80d041be78a`。上一轮原业务卷已恢复，记录 `restored-20261120-152242.tsv`。接续用 `pwsh -NoProfile -File scripts/fixtures/run-erp-repair-pilot.ps1 -Browser` 复用已验收的跨域联验与九月账套。 [观测和点击证据](../../../evidence/erp/repair/WP-R10/S01.md)

### WP-R10 · 2026-11-20 · 修复技术验收实际完成

- 完整菜单经正常登录实际通过。采购、销售、制造、HR 复用首轮四页证据。明确授权项目成员后，财务和项目的续验退出 0，覆盖真实阻断、1,200.00 元工时和原样的 19 位 ID。Grafana 有八个服务的正值业务时序，原环境的八个 Prometheus 目标均 up。 [六域与观测](../../../evidence/erp/repair/WP-R10/S01.md)
- 已过账收货事件在真实 RocketMQ 重放一次，Finance 消费水位 8 到 9，保留原凭证及同一来源投影。9 月试点正例五项对账 OK，关账批次 `2123659023320363009` 和结转凭证 `2123659024377327618` 可定位。后续独立制造样本的未决过账在负例中阻断，两个场景各有状态快照。 [消息重放](../../../evidence/erp/repair/WP-R04/S03.md) · [试点关账](../../../evidence/erp/repair/WP-R10/S02.md)
- 原业务三卷恢复，16 个标准应用运行当前标签镜像，17 个已替换镜像 ID 均不在本机。正式迁移及 44 个种子断言通过，关账历史指纹一致。最终清单 `/evidence/v1.0/WP-R10/S02/2026-09/single-version-20261120-160402.tsv`。
- 修复计划的下一检查点为原 ERP 业务签核。接手先读 [原计划交接 §19](../handoff.md#19-修复计划技术验收2026-11-20) 并核对待决 Q。满足相应业务决策后，仅接续依赖该决策的原 WP。
