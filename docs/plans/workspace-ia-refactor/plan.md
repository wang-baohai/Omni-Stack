# 个人工作台概览页信息架构重构实施方案

> **计划编号**：`WORKSPACE-IA-2026`  
> **已定方向**：把 `/workspace/overview` 从「全量应用目录 + 2 张系统统计卡」重构为「行动与业务信号优先的开工桌面」；全量应用目录下沉到独立的 `apps` 全宽视角与顶栏抽屉。  
> **交接账本目录（WP-WS-01-S01 初始化）**：`docs/plans/workspace-ia-refactor/`（含 `progress.md`、`handoff.md`、`entry-audit.md`）  
> **范围边界（D7）**：仅涉及工程代码、设计文档（`docs/design/`）与实施文档（`docs/plans/`）；**禁止修改 `docs/wiki/**` 下的任何正文**。

---

## 基线前提与交付纪律

### 已确认仓库事实（已核实）
1. 后端已有 4 个带 `@ServiceDataScope` 的概览接口：
   - `GET /api/crm/overview/summary` → `crm:overview:list`（`omni-backend/omni-crm/src/main/java/com/omni/crm/controller/OverviewController.java`）
   - `GET /api/srm/overview/summary` → `srm:overview:list`（`omni-backend/omni-srm/src/main/java/com/omni/srm/controller/OverviewController.java`）
   - `GET /api/procurement/overview/summary` → `procurement:overview:list`（`omni-backend/omni-procurement/src/main/java/com/omni/procurement/controller/OverviewController.java`）
   - `GET /api/asset/overview/summary` → `asset:overview:list`（`omni-backend/omni-asset/src/main/java/com/omni/asset/controller/AssetOverviewController.java`）
2. 其余 7 个模块（`finance` / `inventory` / `sales` / `manufacturing` / `project` / `hr` / `master`）无同类 summary 接口。
3. `/admin/dashboard` 是 `/admin` 的默认 redirect 目标（`omni-frontend/src/router/index.ts:262-272`），页面内容为技术栈版本号 +「运营指标未接入」提示（`omni-frontend/src/views/dashboard/index.vue`）；`/workspace` 是另一套默认落点（`omni-frontend/src/utils/navigation.ts:7-16`）。
4. 前端单测运行器为 `node:test` + `readFileSync` + 正则（配合 `vm.SourceTextModule` 行为测试），不依赖浏览器、Vue 运行时或 Pinia；当前 `npm run test:unit` 在 `omni-stack-tools` 实测 `2.71s` / 29 文件 / 296 用例。**本方案保留现有 `node:test` 体系，不引入新单测运行器或 DOM 测试库。**
5. 仓库不存在前端点击埋点或遥测上报代码。
6. `omni-frontend/src/views/workspace/index.vue` 实测为 **`880` 行**（末行为第 880 行 `</style>`，已修正原 871 行笔误）。
7. `omni-frontend/tests/navigation/workspace-overview.test.ts`（L76–83）硬断言 5 张卡齐备、`grid-template-columns: minmax(0, 1fr) 340px`、`aria-labelledby="ws-overview-"` 出现 5 次；`omni-frontend/tests/navigation/workspace-stats.test.ts`（L453–507）硬断言 `stores/workspace.ts` 仅导入 2 个统计 API、页面恰好 2 张 `WorkspaceStatsCard`。
8. 工作台对 `WorkspaceApprovals` / `WorkspaceJobs` 使用 `v-show`，首屏即挂载并发请求。

### 硬性交付纪律（D1–D7）
- **D1 完备验收**：每个 Step、每个 WP 与全局验收均给出可判定的验收标准与可直接复制执行的验收步骤。
- **D2 本地 Docker 唯一构建**：全部构建、Lint、单测、类型检查命令均通过 `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend|backend <命令>` 执行，禁止宿主机直接运行 `npm`/`npx`/`node`/`mvn`/`mvnw`。
- **D3 单版本原地替换（单向前向推进）**：每次交付重建 `omni-frontend:latest` 并原地替换 `omni-stack-omni-frontend-1`，验证运行镜像 ID 一致后立即删除旧镜像 ID，不留版本化目录、不留双份实例、不设计回退路径。
- **D4 WP 分包 + 代码级 Step**：每个 WP 具备独立可交付价值；每个 Step 明确文件路径、改动符号与改动内容，调研型 Step 显式标注。
- **D5 强制交接读写**：每 WP、每 Step 开始前读取前序交接；完成后向 `docs/plans/workspace-ia-refactor/handoff.md` 追加固定字段条目（`ID` / `状态(PASSED|BLOCKED)` / `结论` / `改动文件清单` / `验证结果` / `遗留问题` / `下一步前置条件`）并同步更新 `progress.md`。
- **D6 三级验收互不重叠**：
  - **Step 级（L1）**：只验本 Step 直接触及的单个测试文件、局部类型或文档完整性，不跑全量套件、不重建容器；
  - **WP 级（L2）**：验本 WP 跨 Step 集成（全量 `build` + `lint` + `test:unit` + i18n + 容器原地替换 + 本 WP 页面走查），不重复跑单文件 Step 测试；
  - **全局级（L3）**：全部 WP 完成后执行一次端到端全流程回归（含 `typecheck:e2e`、Playwright 关键路径、4 角色矩阵、Docker 单版本卫生审计与 D7 禁改 Wiki 核验）。
- **D7 禁改 Wiki**：禁止修改 `docs/wiki/**` 下的任何正文。

---

## 1. 一句话总览

共 **4 个 WP**（全程零后端改动、保留现有 `node:test` 运行器、单版本原地替换）：
- **WP-WS-01**：用现网/容器日志完成入口验真（A5）与移目录前基线留档，收口双默认落地页，拆分工作台不变量/布局测试，并在代码层落盘唯一容量上限与痛点准入门禁。
- **WP-WS-02**：执行概览纯减法重构——将全量应用目录下沉至独立全宽 `apps` 视角，将审批与个人任务面板改为首次激活懒挂载，解除统计/身份卡与菜单加载态的耦合。
- **WP-WS-03**：在 WP-WS-01 入口验真通过前提下，纵向打通首张业务信号卡（仅 CRM 1 张），配 Nginx `204` 轻量点击日志与同期 50%/50% A/B 分流（A1），完成最小闭环验证。
- **WP-WS-04**：仅当 WP-WS-03 验证达标后，按唯一容量上限 `4` 依次补齐 SRM、Procurement、Asset 其余 3 张已有后端接口的信号卡，并完成工作台定型交付。

---

## 2. WP 总表

| WP 编号 | 目标 | 是否含后端改动 | 前置 WP | 独立验收点（WP 级可交付价值） | Step 数 |
| --- | --- | --- | --- | --- | --- |
| **WP-WS-01** | 入口验真（A5）+ 双落点权限收口 + 测试拆分 + 治理门禁落地 | 否 | 无 | 产出 `entry-audit.md` 放行/终止结论；非运维业务账号访问 `/admin` 自动落至 `/workspace/overview`；原测试拆分为不变量/布局两文件且 `299+` 用例全绿；注册表容量上限 `4` 与痛点字段受单测强制校验；前端容器原地替换 | 4 |
| **WP-WS-02** | 概览纯减法：目录下沉 `apps` 全宽 + 审批/任务懒挂载 + 状态脱耦 | 否 | WP-WS-01 | `overview` 视角不含全量应用目录、不发审批/任务列表首屏请求；`apps` 视角全宽呈现业务域目录且不重复右侧轨；`#approvals`/`#my-tasks` 兼容；前端容器原地替换 | 4 |
| **WP-WS-03** | 首张业务信号卡（CRM）最小闭环 + 同期 A/B + Nginx `204` 轻量日志 | 否（仅前端 + `docker/frontend/nginx.conf`） | WP-WS-02 且 WP-WS-01-S01 判定放行 | 具 `crm:overview:list` 权限且命中实验桶用户在 `overview` 看到 CRM 信号卡并直达待跟进队列；无权限/对照组零 CRM 请求；`/_ws_beacon` 返回 `204` 并入 Loki 日志；前端容器原地替换 | 4 |
| **WP-WS-04** | 按 WP-WS-03 评估结果扩齐 SRM / Procurement / Asset（至唯一上限 4 张） | 否 | WP-WS-03 且同期实验/走查达标 | 注册表满编 `4/4` 张卡（CRM/SRM/Procurement/Asset），各卡受权限与 `@ServiceDataScope` 门控、独立容错、零超限；撤销实验分流至全量 `100%`；前端容器原地替换 | 3 |

---

## 3. 逐 WP 展开

### WP-WS-01：入口验真（A5）+ 双落点收口 + 测试拆分 + 治理门禁落地

- **WP 目标与可交付价值**：在不动概览核心布局之前，先用真实日志数据验证「工作台是否为真实入口」并冻结移目录前基线；消除纯业务角色误入 `/admin/dashboard` 开发者技术页的体验撕裂；将锁死 5 卡/340px 的源码正则与安全不变量拆离，并把信号卡唯一容量上限（`4`）与痛点陈述准入门禁编码进 TypeScript 与 `node:test`。
- **前置读取清单（D5）**：
  1. `omni-frontend/src/router/index.ts`（L262–317、L461–547）：核对 `/admin`、`/admin/dashboard`、`/workspace` 路由及 `assetSelfServiceOnly` 守卫位置；
  2. `omni-frontend/tests/navigation/workspace-overview.test.ts` 与 `workspace-stats.test.ts`（L452–550）：清点全部不变量断言与布局快照断言；
  3. `omni-frontend/src/stores/workspace.ts`：确认现有 5 个单测对本 store 仅导入 `getMyJobStats` / `getWorkspaceStats` 的硬绑定；
  4. `omni-frontend/src/utils/access.ts` 与 `docs/frontend-patterns.md`（L95–135）：核对管理端身份判定与路由规范。

#### WP-WS-01-S01（调研型 Step）：工作台入口地位验证（A5）与移目录前基线留档
- **目标**：用现有运行日志与审计表测量工作台真实入口占比，并产出移走目录前的基线数据，决定后续是否放行 WP-WS-03/04。
- **调研问题**：
  1. 过去 14 个自然日内，工作日平均每日进入 `/workspace/overview` 的去重用户数（`workspace_dau`，以专属接口 `GET /api/base/my-job/stats` 为准）占全系统日活（`system_dau`，`sys_audit_log` 登录成功 + 任意业务 API 去重用户）的比例 `workspace_entry_ratio` 是多少？
  2. 当前样本量是否达到定量判定门槛（`system_dau ≥ 20`）？若未达到，当前处于何种试点/演示阶段？
- **代码级/产出物实现**：
  - **新增** `docs/plans/workspace-ia-refactor/entry-audit.md`：记录数据采集口径、命令输出、计算出的 `workspace_dau`、`system_dau`、`workspace_entry_ratio`、以及明确的 `GATE_DECISION: GO | DEFER_WAIT_PILOT | STOP_SIGNALS`。
  - **新增** `docs/plans/workspace-ia-refactor/progress.md` 与 `docs/plans/workspace-ia-refactor/handoff.md`：初始化交接账本表头。
- **前置读取**：`omni-frontend/src/stores/workspace.ts`（L22–24）、`observability/alloy/config.alloy`（L1–40）。
- **Step 局部验收**：
  - **验收标准**：`entry-audit.md` 包含非空的采集时间窗口、原始查询结果行数、`workspace_dau`、`system_dau`、`workspace_entry_ratio`（或样本不足声明）以及明确的三选一 `GATE_DECISION`；`progress.md` 与 `handoff.md` 已创建。
  - **验收步骤**：
    ```powershell
    docker logs --since 336h omni-stack-omni-gateway-1 2>&1 | Select-String -SimpleMatch "/api/base/my-job/stats" | Measure-Object -Line
    docker logs --since 336h omni-stack-omni-frontend-1 2>&1 | Select-String -SimpleMatch "/workspace/overview" | Measure-Object -Line
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node -e "const fs=require('fs'); for (const p of ['/source/docs/plans/workspace-ia-refactor/entry-audit.md','/source/docs/plans/workspace-ia-refactor/progress.md','/source/docs/plans/workspace-ia-refactor/handoff.md']) { const s=fs.readFileSync(p,'utf8'); if(!s.trim()) process.exit(1); } const audit=fs.readFileSync('/source/docs/plans/workspace-ia-refactor/entry-audit.md','utf8'); if(!/GATE_DECISION:\s*(GO|DEFER_WAIT_PILOT|STOP_SIGNALS)/.test(audit)) process.exit(2); console.log('S01_OK');"
    ```
- **交接记录（写入 `docs/plans/workspace-ia-refactor/handoff.md`）**：
  - 结论：`GATE_DECISION` 判定结果与入口占比数值；
  - 改动清单：`docs/plans/workspace-ia-refactor/{entry-audit.md,progress.md,handoff.md}`；
  - 验证结果：上述命令退出码 `0` 与 `S01_OK`；
  - 遗留问题：若 `system_dau < 20`，注明 WP-WS-03 须按小样本 5 日人工走查规则执行；
  - 下一步前置条件：`entry-audit.md` 与账本已落盘。

#### WP-WS-01-S02：编写工作台 IA 规范并落盘唯一容量上限与痛点准入门禁
- **目标**：在代码与单测层落盘信号卡注册表契约、唯一容量上限 `4`（A3）与痛点一句话准入门禁（A4），同步建立 `docs/design/workspace-ia.md`。
- **代码级实现**：
  - **新增** `docs/design/workspace-ia.md`（放在 `docs/design/` 而非 `docs/wiki/`）：定义工作台受众、四视角职责边界、信号卡准入/淘汰规则与「已注册信号卡登记表」（此时为空表）。
  - **新增** `omni-frontend/src/utils/workspace-signals.ts`：
    - 常量 `export const WORKSPACE_SIGNAL_CARD_CAPACITY = 4`（唯一容量约束，A3）；
    - 类型 `export interface WorkspaceSignalCardDefinition`：强制包含 `id: WorkspaceSignalCardId`、`moduleCode: string`、`permissionCode: string`、`titleKey: string`、`icon: string`、`actionRoute: string`、`actionLabelKey: string`、`painPointStatement: string`、`painPointOwner: string`、`painPointEvidenceRef: string`、`maxMetrics: 2 | 3`、`apiModule: string`；
    - 导出初始空注册表 `export const WORKSPACE_SIGNAL_REGISTRY: readonly WorkspaceSignalCardDefinition[] = []`；
    - 导出纯函数 `validateSignalRegistry(cards: readonly WorkspaceSignalCardDefinition[]): void` 与 `isSignalCardBucketed(tenantId: number, userId: number, rolloutPercent: number): boolean`（FNV-1a 32-bit 哈希取模 100，用于 WP-WS-03 同期 A/B 分流）。
  - **新增** `omni-frontend/tests/navigation/workspace-signals-governance.test.ts`（`node:test`）：
    - 断言 `WORKSPACE_SIGNAL_CARD_CAPACITY === 4` 且 `WORKSPACE_SIGNAL_REGISTRY.length <= WORKSPACE_SIGNAL_CARD_CAPACITY`；
    - 断言 `validateSignalRegistry` 校验每张卡：`painPointStatement` 长度 12–120 字符、拦截空泛词（`提升效率|方便查看|优化体验|汇总数据|统一展示|一目了然`）、必须命中可观测动作/频次词（`每天|每周|每次|打开|切换|核对|排查|确认|超时|逾期|积压|阻塞`）、`painPointEvidenceRef` 匹配 `^(docs/plans/|ISSUE-\d+|PR-\d+)`、`actionRoute` 以 `/admin/` 开头、`maxMetrics <= 3`；
    - 反例测试：含「提升效率」的痛点字符串或第 5 张卡输入 `validateSignalRegistry` 必抛错；
    - 断言 `isSignalCardBucketed` 对相同 `(tenantId, userId)` 稳定确定，且 `rolloutPercent=0` 恒 `false`、`rolloutPercent=100` 恒 `true`。
- **前置读取**：`docs/plans/workspace-ia-refactor/handoff.md`（确认 WP-WS-01-S01 状态 `PASSED`）。
- **Step 局部验收**：
  - **验收标准**：新增治理单测（含反例测试）全部通过，退出码 `0`。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node --experimental-vm-modules --experimental-strip-types --test tests/navigation/workspace-signals-governance.test.ts
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`（含新增 3 个文件路径、单测通过数与耗时、下一步可直接引用 `WORKSPACE_SIGNAL_CARD_CAPACITY`）。

#### WP-WS-01-S03：收口双默认落地页（`/admin/dashboard` 按运维权限隔离）
- **目标**：消除纯业务角色直接访问 `/admin` 或 `/admin/dashboard` 时落入「技术栈版本 + 运营指标未接入」页面的撕裂问题，保留运维/开发者角色通过显式权限查看技术基线。
- **代码级实现**：
  - **修改** `omni-frontend/src/utils/access.ts`（L45–53）：新增导出纯函数 `hasPlatformDashboardAccess(permissions: string[]): boolean`，判定为 `permissions.some((code) => code === 'system' || code.startsWith('system:') || code === 'monitor' || code.startsWith('monitor:'))`。
  - **修改** `omni-frontend/src/router/index.ts`（L534–545）：在 `router.beforeEach` 紧接 `assetSelfServiceOnly` 守卫后增加：当 `to.path === '/admin/dashboard'` 且 `!hasPlatformDashboardAccess(permissionStore.permissions)` 时，返回 `APP_LANDINGS.console`（即 `/workspace` → `/workspace/overview`）。
  - **修改** `docs/frontend-patterns.md`（L105）：将 `/admin, /admin/dashboard` 说明更新为「管理布局与平台技术基线子页；仅对具备 `system:*` 或 `monitor:*` 权限的账号开放，其余管理端业务账号自动重定向至 `/workspace`」。
  - **修改** `omni-frontend/tests/navigation/session-router-behavior.test.ts`：新增 2 条路由守卫行为用例——(1) 仅含 `crm:overview:list` 的业务账号访问 `/admin/dashboard` 被重定向至 `/workspace`；(2) 含 `system:user` 的管理员访问 `/admin/dashboard` 放行。
- **前置读取**：`handoff.md`（S02 结论）、`omni-frontend/src/utils/access.ts`、`omni-frontend/src/router/index.ts`（L525–547）。
- **Step 局部验收**：
  - **验收标准**：`session-router-behavior.test.ts` 与 `login-redirect.test.ts` 全部通过（0 失败），且新增 2 条双落点权限守卫用例命中通过。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node --experimental-vm-modules --experimental-strip-types --test tests/navigation/session-router-behavior.test.ts tests/navigation/login-redirect.test.ts
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`（注明 `hasPlatformDashboardAccess` 契约及 `admin` 账号 E2E 不受影响）。

#### WP-WS-01-S04：拆分工作台不变量测试与布局快照测试（保留 `node:test`）
- **目标**：在不引入任何新测试框架、不删一条安全/权限断言的前提下，将耦合 5 卡/340px 的布局快照断言从不变量测试中剥离，为 WP-WS-02 减法重构扫清测试锁死障碍。
- **代码级实现**：
  - **新增** `omni-frontend/tests/navigation/workspace-overview-invariants.test.ts`：无损迁入原 `workspace-overview.test.ts`（L85–219）全部安全、权限、身份、同源派生、防死链、存储隔离、四语完备与防溢出不变量断言（共 8 个 `test()`，一条不删）。
  - **新增** `omni-frontend/tests/navigation/workspace-overview-layout.test.ts`：迁入原 `workspace-overview.test.ts`（L76–83）的 5 卡 / `340px` / `aria-labelledby="ws-overview-"` 计数断言，以及原 `workspace-stats.test.ts`（L506）的 `aria-labelledby` 等于 5 断言，文件头标注 `@lifecycle disposable-layout-snapshot`。
  - **删除** `omni-frontend/tests/navigation/workspace-overview.test.ts`。
  - **修改** `omni-frontend/tests/navigation/workspace-stats.test.ts`（L497–507）：仅移除第 506 行重复的 `aria-labelledby="ws-overview-"` 计数断言，保留其余全部断言。
- **前置读取**：`handoff.md`（S03 结论）、`workspace-overview.test.ts`、`workspace-stats.test.ts`（L450–550）。
- **Step 局部验收**：
  - **验收标准**：拆分后用例数不减少（原 9 条完整覆盖为 `invariants` 8 条 + `layout` 1 条），3 个测试文件全部通过。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node --experimental-vm-modules --experimental-strip-types --test tests/navigation/workspace-overview-invariants.test.ts tests/navigation/workspace-overview-layout.test.ts tests/navigation/workspace-stats.test.ts
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`（确认 WP-WS-02 可安全删除 `workspace-overview-layout.test.ts` 而不触碰不变量）。

#### WP-WS-01 总体验收
- **验什么**：WP 跨 Step 集成——全量构建、Lint、全量 `test:unit`、i18n 校验、`omni-frontend` 原地镜像重建替换与旧镜像清理、双落点浏览器人工走查。
- **不验什么**：不重复单独执行各 Step 局部单文件命令；不验 WP-WS-02 的概览减法与懒挂载。
- **验收标准**：
  1. `build`、`lint`、`test:unit`、`ui:i18n:parity`、`ui:i18n:check` 全部退出码 `0`，且 `test:unit` 总用例数 ≥ 299、耗时 `< 5s`；
  2. `omni-stack-omni-frontend-1` 运行镜像 ID 与 `omni-frontend:latest` 严格一致，旧镜像 ID 已删除；
  3. 浏览器实测：纯业务角色（无 `system:*`/`monitor:*`）访问 `http://localhost:3000/admin` 自动跳转 `http://localhost:3000/workspace/overview`；`admin` 访问 `http://localhost:3000/admin/dashboard` 正常显示技术基线页且 Console 0 报错。
- **验收步骤**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run build
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run lint
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run test:unit
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run ui:i18n:parity
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run ui:i18n:check
  $oldId = docker image inspect omni-frontend:latest --format "{{.Id}}"
  docker compose -p omni-stack --profile full build omni-frontend
  docker compose -p omni-stack --profile full up -d --no-deps --force-recreate --no-build omni-frontend
  $newId = docker image inspect omni-frontend:latest --format "{{.Id}}"
  $runningId = docker inspect omni-stack-omni-frontend-1 --format "{{.Image}}"
  if ($newId -ne $runningId) { throw "IMAGE_MISMATCH" }
  if ($oldId -and $oldId -ne $newId) { docker image rm $oldId }
  ```

---

### WP-WS-02：概览纯减法重构（移走全量目录至 `apps` + 审批/任务懒挂载 + 概览脱耦菜单加载）

- **WP 目标与可交付价值**：将 `/workspace/overview` 收敛为「行动与状态优先」的开工桌面——把 16 模块全量应用目录完整抽离并下沉到独立全宽 `apps` 视角（不再在 `overview` 平铺）；将 `WorkspaceApprovals` 与 `WorkspaceJobs` 改为首次激活才挂载的懒加载模式，消除首屏无效并发请求；切断账户/统计卡与菜单加载态的耦合。
- **前置读取清单（D5）**：
  1. `docs/plans/workspace-ia-refactor/handoff.md` 中 WP-WS-01 总验收结论与当前镜像摘要；
  2. `omni-frontend/src/views/workspace/index.vue`（全文件 880 行）；
  3. `omni-frontend/tests/navigation/workspace-overview-invariants.test.ts`；
  4. `omni-frontend/tests/navigation/workspace-regression.test.ts`（L814–850）。

#### WP-WS-02-S01：抽出独立全宽应用目录组件 `WorkspaceAppCatalog.vue`
- **目标**：将原内联在 `views/workspace/index.vue` L103–129 与 L263–385 的应用目录逻辑与模板独立封装为组件，供 `apps` 全宽视角独占挂载。
- **代码级实现**：
  - **新增** `omni-frontend/src/components/workspace/WorkspaceAppCatalog.vue`：
    - Props：`entries: AppCatalogEntry[]`、`isLoading: boolean`、`isFailed: boolean`、`favoriteIds: string[]`；
    - Emits：`retry`、`toggle-favorite`；
    - 内部承载 `catalogMode`（`domain | all | favorites`）、`selectedDomain`、`catalogKeyword`、`allDomainGroups`、`filteredAppEntries`、`visibleDomainGroups`（复用 `workspace-domains.ts` 与 `WorkspaceEntryList.vue`）；
    - 当 `entries.length <= 5`（如 `preset-core`）时默认以平铺网格展示，隐藏多余的业务域筛选胶囊条；当 `entries.length > 5` 时展示业务域分组，且将 `platform-gov` 归于末组并带视觉分隔标签。
  - **修改** `omni-frontend/src/views/workspace/index.vue`：
    - 移除原 L39–45、L103–129、L263–385 的目录内联逻辑与模板；
    - 仅在 `activeView === 'apps'` 时通过 `<WorkspaceAppCatalog v-if="activeView === 'apps'" ... />` 渲染；
    - 修改 L234：`ws-overview--focused` 扩展为 `activeView === 'apps' || activeView === 'approvals' || activeView === 'jobs'`；
    - 修改 L413：右侧轨 `.ws-side` 收窄为 `v-show="activeView === 'overview'"`。
- **前置读取**：`handoff.md`（WP-WS-01 结论）、`workspace-domains.ts`、`WorkspaceEntryList.vue`。
- **Step 局部验收**：
  - **验收标准**：`vue-tsc` 0 错误；`workspace-overview-invariants.test.ts` 与 `workspace-domains.test.ts` 全部通过。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npx vue-tsc -b --noEmit
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node --experimental-vm-modules --experimental-strip-types --test tests/navigation/workspace-overview-invariants.test.ts tests/navigation/workspace-domains.test.ts
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`（记录 `WorkspaceAppCatalog.vue` 接口与 `index.vue` 行数缩减量）。

#### WP-WS-02-S02：重构 `overview` 开工桌面版面 + 审批/任务首次激活懒挂载
- **目标**：把 `overview` 视角重排为「行动与信号主栏 + 紧凑个人侧轨」，并将审批和个人任务面板由首屏 `v-show` 改为按需首次激活懒挂载，同时切断统计卡与菜单加载状态的耦合。
- **代码级实现**：
  - **修改** `omni-frontend/src/views/workspace/index.vue`：
    - 新增 `const mountedTabs = ref<Set<WorkspaceViewTab>>(new Set(['overview']))`；在 `handleViewChange(tab)` 与 `scrollToPanel()` 中切入 `approvals` 或 `jobs` 时写入 `mountedTabs`；
    - 审批面板外层改为 `v-if="showWorkflow && mountedTabs.has('approvals')"` + `v-show="activeView === 'approvals'"`；任务面板外层改为 `v-if="mountedTabs.has('jobs')"` + `v-show="activeView === 'jobs'"`（消除首屏并发，保留切换后的筛选/分页状态，兼容 `#approvals`/`#my-tasks`）；
    - 重排 `overview` 两栏内容：
      - **左主栏（`.ws-main`）**：(1)「今日行动与状态」区——承接 `WorkspaceStatsCard(workflow)`、`WorkspaceStatsCard(jobs)` 与待办快捷入口（原 L440–473 迁至主栏首位）；(2) 预留「业务信号区」容器挂槽（空时不占空间，WP-WS-03 接入）；
      - **右信息轨（`.ws-side`，340px）**：(1) 账户身份卡（不依赖 `isLoading`）；(2) 最近访问（最多展示前 `6` 条 `recentEntries.slice(0, 6)`，头部右侧提供「查看全部应用」按钮点击 `handleViewChange('apps')`）；(3) 我的收藏；
    - 确保 `isLoading`（`menuLoadState`）仅控制最近访问、收藏与 `apps` 目录，不阻塞账户卡、待办区与统计卡。
- **前置读取**：`handoff.md`（S01 结论）、`omni-frontend/src/views/workspace/index.vue`。
- **Step 局部验收**：
  - **验收标准**：`vue-tsc` 0 错误；`workspace-stats.test.ts` 与 `workspace-regression.test.ts` 全部通过；源码确认 `WorkspaceApprovals` 与 `WorkspaceJobs` 均受 `mountedTabs.has(...)` 门控。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npx vue-tsc -b --noEmit
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node --experimental-vm-modules --experimental-strip-types --test tests/navigation/workspace-stats.test.ts tests/navigation/workspace-regression.test.ts
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`（记录 `mountedTabs` 懒挂载语义、`overview` 主栏/侧轨区块顺序及 `index.vue` 最终行数）。

#### WP-WS-02-S03：四语词条补齐与新版 IA 结构单测替换
- **目标**：补齐新增文案四语词条，删除已过期的 5 卡旧布局快照文件，新建面向新 IA 的行为/结构门禁单测。
- **代码级实现**：
  - **修改** `omni-frontend/src/locales/{zh-CN,en-US,ja-JP,ko-KR}.ts`：在 `workspace.overview` 下新增 `viewAllApps`、`actionHub` 2 个键（不新增顶层键，不波及 `modules.yaml`）。
  - **删除** `omni-frontend/tests/navigation/workspace-overview-layout.test.ts`。
  - **新增** `omni-frontend/tests/navigation/workspace-overview-ia.test.ts`（`node:test`）：
    - 断言 `WorkspaceAppCatalog` 仅受 `v-if="activeView === 'apps'"` 挂载，不在 `overview` 渲染全量目录；
    - 断言 `apps` 视角命中 `ws-overview--focused` 且 `.ws-side` 仅在 `activeView === 'overview'` 可见；
    - 断言 `WorkspaceApprovals` 与 `WorkspaceJobs` 均受 `mountedTabs.has(...)` 懒挂载保护，禁止退回无条件 `v-show`；
    - 断言四语新词条齐备且无英文回退占位。
- **前置读取**：`handoff.md`（S02 结论）、四语 locale 文件中 `workspace.overview` 区块。
- **Step 局部验收**：
  - **验收标准**：`workspace-overview-ia.test.ts`、`workspace-overview-invariants.test.ts`、`ui:i18n:parity`、`ui:i18n:check` 全部通过（0 缺失键、0 未翻译项）。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node --experimental-vm-modules --experimental-strip-types --test tests/navigation/workspace-overview-ia.test.ts tests/navigation/workspace-overview-invariants.test.ts
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run ui:i18n:parity
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run ui:i18n:check
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`（记录新增四语键名及单测通过数）。

#### WP-WS-02-S04：原地构建替换运行容器并实测首屏网络请求削减
- **目标**：在 `omni-stack` 中以单版本原地替换方式交付 WP-WS-02，实测验证首屏零审批/任务列表请求与四视角交互正常。
- **代码级实现**：无业务源码改动；执行 Docker 原地构建、容器替换与旧镜像清理，记录新镜像 ID 至 `handoff.md`。
- **前置读取**：`handoff.md`（S03 结论与 WP-WS-01 留存镜像 ID）。
- **Step 局部验收**：
  - **验收标准**：
    1. `omni-stack-omni-frontend-1` 运行镜像 ID 严格等于 `omni-frontend:latest`，旧镜像已删除；
    2. 浏览器无痕打开 `http://localhost:3000/workspace/overview`，DevTools Network 面板中**不出现** `/api/workflow/tasks/todo`、`/api/base/my-job/list` 请求（仅允许 `/api/auth/menu/tree`、`/api/base/my-job/stats`、`/api/workflow/workspace/stats`）；
    3. 点击顶部 `待办审批` 后才首次触发审批列表请求，切回 `概览` 再切回 `待办审批` 不重复重建；点击 `应用目录` 呈全宽无右侧轨。
  - **验收步骤**：
    ```powershell
    $oldId = docker image inspect omni-frontend:latest --format "{{.Id}}"
    docker compose -p omni-stack --profile full build omni-frontend
    docker compose -p omni-stack --profile full up -d --no-deps --force-recreate --no-build omni-frontend
    $newId = docker image inspect omni-frontend:latest --format "{{.Id}}"
    $runningId = docker inspect omni-stack-omni-frontend-1 --format "{{.Image}}"
    if ($newId -ne $runningId) { throw "IMAGE_MISMATCH" }
    if ($oldId -and $oldId -ne $newId) { docker image rm $oldId }
    ```
    随后在浏览器执行上述 Network 与 4 视角人工走查，将结论写入 `handoff.md`。
- **交接记录**：写入 `handoff.md` 与 `progress.md`（含新镜像 ID、首屏请求列表对比、浏览器走查结果）。

#### WP-WS-02 总体验收
- **验什么**：全量前端构建 + ESLint + 全量 `test:unit`（跨模块无回归）+ 浅/暗双主题与 768px/1440px 响应断点人工核验。
- **不验什么**：不重复 S04 的容器重建与首屏 Network 抓包；不验尚未接入的 CRM 业务信号卡。
- **验收标准**：`build`、`lint`、`test:unit` 全绿（0 warning、0 fail）；浅/暗主题下 `overview` 与 `apps` 无横向滚动条、无 Console 报错。
- **验收步骤**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run build
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run lint
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run test:unit
  ```

---

### WP-WS-03：首张业务信号卡（CRM 最小验证）+ 同期 A/B + 轻量点击日志

> **进入门禁（强制）**：开始本 WP 前必须读取 `docs/plans/workspace-ia-refactor/entry-audit.md`。若 `GATE_DECISION` 为 `STOP_SIGNALS`，**本 WP 与 WP-WS-04 立即终止不执行**；若为 `DEFER_WAIT_PILOT`，需先完成试点租户 10 日入口采样或产品负责人书面签字按小样本 5 日走查模式启动。

- **WP 目标与可交付价值**：仅接入 1 张高行动密度的 CRM 业务信号卡（零后端改动，复用 `GET /api/crm/overview/summary` + `crm:overview:list` + `@ServiceDataScope`），独立建立 `stores/workspaceSignals.ts` 不污染原有 `stores/workspace.ts`；同时上线 Nginx `204` 轻量点击日志与同期 50%/50% A/B 分流，用真实行为数据证明业务信号卡相比纯模块入口的净价值。
- **前置读取清单（D5）**：
  1. `docs/plans/workspace-ia-refactor/entry-audit.md`（核对 `GATE_DECISION`）与 `handoff.md`（WP-WS-02 结论）；
  2. `omni-frontend/src/api/crm-overview.ts`；
  3. `omni-frontend/src/utils/workspace-signals.ts`；
  4. `docker/frontend/nginx.conf`。

#### WP-WS-03-S01：新增 Nginx `204` 轻量点击信标与前端遥测工具
- **目标**：在不新增任何 Java 后端接口和数据库表的前提下，为同期 A/B 实验提供零阻塞、零 PII、受 Loki 自动采集的点击事件采集能力。
- **代码级实现**：
  - **修改** `docker/frontend/nginx.conf`（L60–75）：在 `/wiki/` 与 `/` 之间新增精准匹配块：
    ```nginx
    location = /_ws_beacon {
        access_log /dev/stdout;
        return 204;
    }
    ```
  - **新增** `omni-frontend/src/utils/workspace-telemetry.ts`：
    - 导出 `export type WorkspaceTelemetrySurface = 'signal_card' | 'app_catalog' | 'app_drawer' | 'recent_entry'`；
    - 导出 `export function emitWorkspaceClick(payload: { surface: WorkspaceTelemetrySurface; moduleCode: string; cardId?: string; bucket: 'treatment' | 'control'; tenantId: number; userId: number }): void`；
    - 内部对 `userId` 做单向 8 位 FNV-1a 十六进制哈希（绝不上报明文用户名、令牌、URL 参数或业务单号），调用 `navigator.sendBeacon('/_ws_beacon?v=1&...')`，无 `navigator.sendBeacon` 时静默跳过。
  - **新增** `omni-frontend/tests/navigation/workspace-telemetry.test.ts`（`node:test`）：断言信标 URL 仅含白名单短参数（`v/s/m/c/b/t/u`），不含明文 `userId`/用户名/`Bearer`/路径 query；无浏览器全局对象时不抛异常。
- **前置读取**：`handoff.md`（WP-WS-02 结论）、`docker/frontend/nginx.conf`。
- **Step 局部验收**：
  - **验收标准**：`workspace-telemetry.test.ts` 全绿；Nginx 配置语法检查通过。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node --experimental-vm-modules --experimental-strip-types --test tests/navigation/workspace-telemetry.test.ts
    docker run --rm -v "${PWD}/docker/frontend/nginx.conf:/etc/nginx/conf.d/default.conf:ro" nginx:1.27-alpine nginx -t
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`（记录 `/_ws_beacon` 参数协议与零 PII 校验结果）。

#### WP-WS-03-S02：实现业务信号状态库 `workspaceSignals.ts` 并注册 CRM 信号卡（1/4）
- **目标**：创建独立于 `stores/workspace.ts` 的业务信号状态机，注册 CRM 为第 1 张卡片，严格满足痛点准入字段、权限门控、并发去重、单卡容错与同期 A/B 分桶。
- **代码级实现**：
  - **修改** `omni-frontend/src/utils/workspace-signals.ts`：
    - 向 `WORKSPACE_SIGNAL_REGISTRY` 注册第 1 项 `crm`：
      - `id: 'crm'`、`moduleCode: 'crm'`、`permissionCode: 'crm:overview:list'`、`actionRoute: '/admin/crm/overview'`、`maxMetrics: 3`；
      - `painPointStatement: '销售每天登录系统后需反复打开 CRM 模块确认是否存在逾期与今日待跟进客户'`；
      - `painPointOwner: 'workspace-ia-owner'`、`painPointEvidenceRef: 'docs/plans/workspace-ia-refactor/entry-audit.md'`；
    - 同步更新 `docs/design/workspace-ia.md`「已注册信号卡登记表」登记 `crm` 卡。
  - **新增** `omni-frontend/src/stores/workspaceSignals.ts`：
    - 独立 Pinia store `useWorkspaceSignalsStore`（不改动 `stores/workspace.ts`，保持原 5 个 store 测试 0 破坏）；
    - 按注册表逐卡校验 `permissionStore.permissions.includes(def.permissionCode)` + 部署模块开关 + 同期 A/B 分桶 `resolveRolloutPercent()`（读取 `import.meta.env.VITE_WORKSPACE_SIGNAL_ROLLOUT`，默认 `50`）；
    - 复用 `getCrmOverviewSummary()`，仅映射 3 个行动指标：`overdueFollowupCount`（逾期待跟进）、`todayFollowupCount`（今日待跟进）、`openOpportunityCount`（进行中商机）；
    - 沿用 6 态状态机（`idle | unavailable | loading | loaded | empty | failed`）、`inFlight` 并发去重、字段缺失渲染 `null`、失败使用 `describeError(error)` 归一化。
  - **新增** `omni-frontend/tests/navigation/workspace-signals.test.ts`（`node:test` + `vm.SourceTextModule` 真实执行 `stores/workspaceSignals.ts`）：
    - 无 `crm:overview:list` 权限时状态落 `unavailable` 且 `getCrmOverviewSummary` 调用次数严格为 `0`；
    - 命中对照组桶（`bucket === 'control'`）时状态落 `unavailable` 且调用次数严格为 `0`；
    - 命中实验组桶且有权限时并发合并为 1 次请求、失败态返回归一化描述符不透传原文、字段缺失返回 `null`。
- **前置读取**：`handoff.md`（S01 结论）、`omni-frontend/src/api/crm-overview.ts`、`omni-frontend/src/stores/workspace.ts`（L114–250）。
- **Step 局部验收**：
  - **验收标准**：`workspace-signals-governance.test.ts`、`workspace-signals.test.ts`、原 `workspace-stats.test.ts` 全绿。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node --experimental-vm-modules --experimental-strip-types --test tests/navigation/workspace-signals-governance.test.ts tests/navigation/workspace-signals.test.ts tests/navigation/workspace-stats.test.ts
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`（记录 `useWorkspaceSignalsStore` API 签名与 `VITE_WORKSPACE_SIGNAL_ROLLOUT=50` 默认值）。

#### WP-WS-03-S03：开发 `WorkspaceSignalCard.vue` 并挂载至工作台主栏 + 接入点击埋点
- **目标**：实现带行动深链的业务信号卡 UI，挂载到 `overview` 主栏，并在信号卡与 `WorkspaceAppCatalog` / `ApplicationDrawer` 的入口点击处接入对等对照组埋点。
- **代码级实现**：
  - **新增** `omni-frontend/src/components/workspace/WorkspaceSignalCard.vue`：
    - 展示卡片标题、1–3 个等宽数字指标行（异常指标如 `overdueFollowupCount > 0` 使用警告语义高亮）、底部「前往处理」新标签同源 `href`（由 `router.resolve(def.actionRoute)` 派生，不可解析时降级禁用）；
    - 点击行动入口时调用 `emitWorkspaceClick({ surface: 'signal_card', moduleCode: def.moduleCode, cardId: def.id, bucket: 'treatment', ... })`；
    - 独立承载 `loading / empty / failed(带单卡重试)`，不影响其他卡片。
  - **修改** `omni-frontend/src/views/workspace/index.vue`：
    - 在 `overview` 主栏挂载 `WorkspaceSignalCard` 列表（仅渲染 `workspaceSignalsStore.visibleCards`，权限不足或对照组时整块不渲染、不留空框）；
    - `refreshAllStats()` 同步调用 `workspaceSignalsStore.refreshVisible()`。
  - **修改** `omni-frontend/src/components/workspace/WorkspaceAppCatalog.vue` 与 `omni-frontend/src/components/ApplicationDrawer.vue`：在模块入口点击事件调用 `emitWorkspaceClick({ surface: 'app_catalog' | 'app_drawer', ... })`（不发业务请求，不改变 `href` 导航行为）。
  - **修改** `omni-frontend/src/locales/{zh-CN,en-US,ja-JP,ko-KR}.ts`：在 `workspace.signals` 下新增 CRM 信号卡标题、3 个指标词条与「前往处理」词条。
- **前置读取**：`handoff.md`（S02 结论）、`omni-frontend/src/components/workspace/WorkspaceStatsCard.vue`。
- **Step 局部验收**：
  - **验收标准**：`vue-tsc` 0 错误；`workspace-overview-invariants.test.ts`、`workspace-overview-ia.test.ts`、`application-drawer.test.ts`、`ui:i18n:parity`、`ui:i18n:check` 全部通过。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npx vue-tsc -b --noEmit
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node --experimental-vm-modules --experimental-strip-types --test tests/navigation/workspace-overview-invariants.test.ts tests/navigation/workspace-overview-ia.test.ts tests/navigation/application-drawer.test.ts
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run ui:i18n:parity
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run ui:i18n:check
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`（记录新增组件、四语键名及抽屉不变量测试通过证据）。

#### WP-WS-03-S04：原地交付 + CRM 单卡数据权限/信标实测 + 同期 A/B 评估门禁
- **目标**：原地替换 `omni-frontend` 容器，实测验证 CRM 单卡数据权限隔离与 `/_ws_beacon` `204` 日志落盘，并按 A1 规则启动同期 A/B（或小样本 5 日走查）产出是否推进 WP-WS-04 的书面判定。
- **代码级实现**：无源码改动；在 `docs/plans/workspace-ia-refactor/handoff.md` 追加 WP-WS-03 实验观察与放行结论（`EXPAND_WP04: GO | STOP`）。
- **前置读取**：`handoff.md`（S03 结论）、`entry-audit.md`（确认走定量 A/B 还是小样本 5 日走查）。
- **Step 局部验收**：
  - **验收标准**：
    1. `omni-frontend` 原地替换成功、旧镜像已删；
    2. 浏览器分别用 CRM 销售代表（`SELF` 范围）与销售主管（`DEPT_AND_BELOW` 范围）登录，确认 CRM 信号卡数字按 `@ServiceDataScope` 返回各自范围，无 `crm:overview:list` 权限账号 Network 中**零次**请求 `/api/crm/overview/summary`；
    3. 点击 CRM 信号卡「前往处理」后，容器日志中出现 `POST /_ws_beacon?v=1&s=signal_card&m=crm&c=crm&b=treatment... 204` 记录；
    4. 同期 A/B（活跃 CRM 用户 ≥ 30 人，连续 28 天）或小样本 5 日人工走查（活跃 CRM 用户 < 30 人，3 项二值标准全过）结论落盘至 `handoff.md`。
  - **验收步骤**：
    ```powershell
    $oldId = docker image inspect omni-frontend:latest --format "{{.Id}}"
    docker compose -p omni-stack --profile full build omni-frontend
    docker compose -p omni-stack --profile full up -d --no-deps --force-recreate --no-build omni-frontend
    $newId = docker image inspect omni-frontend:latest --format "{{.Id}}"
    $runningId = docker inspect omni-stack-omni-frontend-1 --format "{{.Image}}"
    if ($newId -ne $runningId) { throw "IMAGE_MISMATCH" }
    if ($oldId -and $oldId -ne $newId) { docker image rm $oldId }
    docker logs --tail 50 omni-stack-omni-frontend-1 2>&1 | Select-String -SimpleMatch "/_ws_beacon"
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`（记录 `EXPAND_WP04: GO | STOP` 实证依据）。

#### WP-WS-03 总体验收
- **验什么**：全量前端构建 + ESLint + 全量 `test:unit` + 同期实验开关在 `0/50/100` 三档下行为一致性集成验证。
- **不验什么**：不重复 S04 的单卡容器日志抓包；不验尚未接入的 SRM/Procurement/Asset 卡片。
- **验收标准**：`build`、`lint`、`test:unit` 全绿；`omni-frontend` 单版本运行；CRM 卡片模拟 500 故障时仅本卡报错并可独立重试，不影响审批/任务统计卡与菜单。
- **验收步骤**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run build
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run lint
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run test:unit
  ```

---

### WP-WS-04：按门禁结果扩齐 SRM / Procurement / Asset（满编 4/4）与全量定型

> **进入门禁（强制）**：仅当 `handoff.md` 中 WP-WS-03-S04 结论为 `EXPAND_WP04: GO` 时启动；若为 `STOP`，跳过本 WP，保留 WP-WS-02/03 成果并直接进入第 4 节全局总验收。

- **WP 目标与可交付价值**：将另外 3 个后端已有 `@ServiceDataScope` 概览接口的模块（SRM、Procurement、Asset）按治理契约接入 `WORKSPACE_SIGNAL_REGISTRY`（总计 `4/4`，触达唯一容量上限 `WORKSPACE_SIGNAL_CARD_CAPACITY = 4`），将实验分流切至全量 `100%`，完成工作台行动与信号中枢的最终交付。
- **前置读取清单（D5）**：
  1. `docs/plans/workspace-ia-refactor/handoff.md`（WP-WS-03 结论 `EXPAND_WP04: GO`）；
  2. `omni-frontend/src/api/srm-overview.ts`；
  3. `omni-frontend/src/api/procurement-overview.ts`；
  4. `omni-frontend/src/api/asset-overview.ts`。

#### WP-WS-04-S01：注册 SRM、Procurement、Asset 三张信号卡至唯一容量上限 `4/4`
- **目标**：在 `workspace-signals.ts` 与 `stores/workspaceSignals.ts` 中补齐 3 张卡的定义、痛点声明、指标映射与独立容错取数（每卡只调 1 个 `/overview/summary` 接口）。
- **代码级实现**：
  - **修改** `omni-frontend/src/utils/workspace-signals.ts`：追加 `srm`、`procurement`、`asset` 3 项（每项须带对应业务负责人确认的非空 `painPointStatement`、`painPointOwner`、`painPointEvidenceRef`、`actionRoute`、`permissionCode`）：
    - `srm`：`srm:overview:list` → `/admin/srm/overview` → 指标：`pendingReviewCount`（待审供应商）、`suspendedCount`（暂停合作）、`totalSuppliers`（在册供应商）；
    - `procurement`：`procurement:overview:list` → `/admin/procurement/overview` → 指标：`pendingApprovalRequisitionCount`（待审请购）、`waitingQuotationRfqCount`（待报价询价单）、`draftGoodsReceiptCount`（草稿收货单）；
    - `asset`：`asset:overview:list` → `/admin/asset/overview` → 指标：`disposalPendingCount`（待处置资产）、`transferCount`（调拨中资产）、`inStockCount`（在库可用资产）。
  - **修改** `omni-frontend/src/stores/workspaceSignals.ts`：
    - 接入 `getSrmOverviewSummary`、`getProcurementOverviewSummary`、`getAssetOverviewSummary`；
    - 将默认 `VITE_WORKSPACE_SIGNAL_ROLLOUT` 切为 `100`（全量放开）。
  - **修改** `docs/design/workspace-ia.md`：在「已注册信号卡登记表」补齐 3 张卡并标注容量状态 `4 / 4（已满，新增任何卡片须替换既有卡片）`。
- **前置读取**：`handoff.md`（WP-WS-03 结论）、上述 3 个 `*-overview.ts` 文件。
- **Step 局部验收**：
  - **验收标准**：`workspace-signals-governance.test.ts` 验证 4 卡痛点格式、证据路径与 `length === 4 <= WORKSPACE_SIGNAL_CARD_CAPACITY` 全过；`workspace-signals.test.ts` 新增 3 卡独立权限门控/失败隔离用例全绿。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node --experimental-vm-modules --experimental-strip-types --test tests/navigation/workspace-signals-governance.test.ts tests/navigation/workspace-signals.test.ts
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`（确认 4 卡满编及各卡 API 一对一映射）。

#### WP-WS-04-S02：补齐 3 张卡四语词条并补充第 5 卡超限拦截反例测试
- **目标**：补全四语词条，并在治理单测中固化「第 5 张卡注册必失败」的回归防线。
- **代码级实现**：
  - **修改** `omni-frontend/src/locales/{zh-CN,en-US,ja-JP,ko-KR}.ts`：在 `workspace.signals` 下补齐 `srm`、`procurement`、`asset` 标题及 9 个指标词条。
  - **修改** `omni-frontend/tests/navigation/workspace-signals-governance.test.ts`：新增 4 卡所有 `titleKey`/`labelKey` 四语完备性检查，以及对 `validateSignalRegistry([...WORKSPACE_SIGNAL_REGISTRY, fake5thCard])` 必然抛错的断言。
- **前置读取**：`handoff.md`（S01 结论）、四语 locale 文件。
- **Step 局部验收**：
  - **验收标准**：治理单测与四语齐平/UI i18n 审计 0 错误。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node --experimental-vm-modules --experimental-strip-types --test tests/navigation/workspace-signals-governance.test.ts
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run ui:i18n:parity
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run ui:i18n:check
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`（确认 4 卡四语键数完全齐平）。

#### WP-WS-04-S03：原地替换交付并核验多角色 4 卡并发与局部失败隔离
- **目标**：在 `omni-stack` 原地构建替换 `omni-frontend`，实测全权限账号 4 卡并行渲染与单模块权限隔离。
- **代码级实现**：无业务源码改动；更新 `progress.md` 与 `handoff.md` 标记 WP-WS-04 完成。
- **前置读取**：`handoff.md`（S02 结论与 WP-WS-03 留存镜像 ID）。
- **Step 局部验收**：
  - **验收标准**：
    1. `omni-frontend` 原地替换完成且旧镜像已清除；
    2. 全权限账号（`admin`）打开 `/workspace/overview`，主栏展示 4 张业务信号卡 + 2 张系统状态卡，0 张应用目录卡；
    3. 仅持 `procurement:overview:list` 账号打开 `/workspace/overview`，Network 仅发 1 次 `/api/procurement/overview/summary`，对 CRM/SRM/Asset 发起 `0` 次请求。
  - **验收步骤**：
    ```powershell
    $oldId = docker image inspect omni-frontend:latest --format "{{.Id}}"
    docker compose -p omni-stack --profile full build omni-frontend
    docker compose -p omni-stack --profile full up -d --no-deps --force-recreate --no-build omni-frontend
    $newId = docker image inspect omni-frontend:latest --format "{{.Id}}"
    $runningId = docker inspect omni-stack-omni-frontend-1 --format "{{.Image}}"
    if ($newId -ne $runningId) { throw "IMAGE_MISMATCH" }
    if ($oldId -and $oldId -ne $newId) { docker image rm $oldId }
    ```
    随后在浏览器执行上述全权限与单模块权限账号走查，记录结果至 `handoff.md`。
- **交接记录**：写入 `handoff.md` 与 `progress.md`（记录最终运行镜像 ID 及 4 卡权限隔离实测结果）。

#### WP-WS-04 总体验收
- **验什么**：4 卡满编后的全量前端构建、ESLint、全量 `test:unit` 与四语/双主题/响应式核验。
- **不验什么**：不重复 S03 的容器替换步骤；不跑全局跨模块 E2E（留待第 4 节全局总验收一次性执行）。
- **验收标准**：`build`、`lint`、`test:unit` 全绿（`test:unit` 耗时 `< 5s`），主栏 4 卡在 1440px 下呈 2×2 网格、768px 下收为 1 列无横向溢出。
- **验收步骤**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run build
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run lint
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run test:unit
  ```

---

## 4. 全局总验收

- **验什么**：全部 WP 完成后执行唯一一次端到端全流程回归——全量工具链门禁（含 E2E 类型检查）、Playwright 关键路径 E2E 回归、多角色全链路走查、Docker 单版本卫生审计、以及 `docs/wiki/**` 零改动核验（D7）。
- **不验什么**：不重复各 Step 局部单文件测试与 WP 级重复镜像构建。
- **验收标准**：
  1. `build`、`lint`、`test:unit`、`ui:i18n:parity`、`ui:i18n:check`、`typecheck:e2e` 全部退出码 `0`；
  2. Playwright 关键路径回归通过（含官网首页 → 登录 → `/workspace/overview` 4 视角 → `apps` 目录与顶栏抽屉 → 业务模块跳转 → `admin` 访问 `/admin/dashboard`）；
  3. 4 角色矩阵人工端到端走查全通过：(a) `admin` 见 4 信号卡 + 可访问 `/admin/dashboard`；(b) 纯 CRM 业务员访问 `/admin` 自动落 `/workspace/overview` 且仅见 CRM 信号卡；(c) 仅 `USER` 基础账号（无 4 模块权限）首屏零业务 summary 请求且不展示空信号框；(d) `SUPPLIER` 门户账号仍被拦截在 `/supplier-portal`；
  4. Docker 卫生审计：`omni-frontend` 仅存 1 个镜像、0 个残留退出容器、无版本化目录；
  5. `docs/wiki/**` 修改文件数严格等于 `0`；`docs/plans/workspace-ia-refactor/progress.md` 中所有已执行 WP/Step 均为 `PASSED`。
- **验收步骤**：
  ```powershell
  # 1. 全量前端门禁（Docker 工具容器）
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run build
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run lint
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run test:unit
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run ui:i18n:parity
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run ui:i18n:check
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run typecheck:e2e

  # 2. Playwright 关键路径 E2E（在 Docker 前端工具容器对本机运行中的 omni-stack 执行）
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm --add-host=host.docker.internal:host-gateway -e BASE_URL=http://host.docker.internal:3000 frontend npx playwright test e2e/functional.spec.ts

  # 3. Docker 单版本卫生审计
  docker images omni-frontend --format "{{.Repository}}:{{.Tag}} {{.ID}}"
  docker ps -a --filter "label=com.docker.compose.project=omni-stack" --filter "status=exited"
  docker ps -a --filter "label=com.docker.compose.project=omni-stack-tools"
  ```

---

## 5. A1~A5 逐条回应

### A1 实验基线的时机
- **如何满足**：放弃「移走目录之后再采前后对比基线」的做法，采用**同期 50%/50% A/B 分流**（WP-WS-03-S02 `isSignalCardBucketed` 按 `(tenantId, userId)` 确定性哈希分桶），同时在 WP-WS-01-S01（移走目录之前）留存历史入口基线作背景参考。
- **为何不存在「新习惯竞争」偏差**：实验组与对照组处于**完全相同的时间窗口**与**完全相同的后 WP-WS-02 新版界面（均已移走全量目录）**下，两组同时适应新导航，唯一自变量是 `overview` 主栏是否渲染 CRM 信号卡。
- **定量胜出阈值声明**：**需实测，建议测量方法为**：在同期实验前 14 天测出对照组经 `apps`/抽屉进入 CRM 的基线会话点击率 `P_c` 与方差，按单侧显著性水平 `α = 0.05`、检验效能 `1 - β = 0.80` 计算所需最小样本量并观测 28 天；若活跃 CRM 用户 `< 30` 人，则停止定量检验，切换为连续 5 个工作日的 3 项二值人工走查。

### A2 岗位差异化的真实代价
- **本方案裁决**：**本阶段明确跳过「按权限码拆分实现同模块内岗位差异化」**，不纳入任何 WP（列入第 7 节「不做的事」），接受「同权限码下仅靠 `@ServiceDataScope` 区分行级数据范围、指标项保持一致」的已知妥协。
- **为何跳过（完整改动清单与代价核算）**：若采用 `crm:signal:action` / `crm:signal:management` 拆分，**绝非零后端改动**，实际涉及：
  1. **后端 `@ServiceDataScope` 与控制器改造**：`ServiceDataScope.java`（L22）与 `ServiceDataScopeAspect.java`（L37–53）只接受**单一 `permissionCode` 字符串**并强校验 `permissionCode.equals(scope.getPermissionCode())`。拆分必须：(a) 在 `omni-crm`/`omni-srm`/`omni-procurement`/`omni-asset` 四个控制器各新增 2 个端点（共 8 个端点 + 8 套安全单测）；或 (b) 改造 `ServiceDataScope`、`ServiceDataScopeAspect`、`DataScopeResolver` 及 `omni-auth` 内部解析接口，波及跨 5 个 Maven 模块重建与回归。
  2. **权限种子与数据库迁移**：新增 Liquibase changeSet（`database/changelog/auth/` 新增 8 个 `ACTION` 权限码及角色绑定）、更新 `scripts/sql/seed/auth.sql`、刷新 `database/seed/manifest.yaml` SHA-256 与种子断言并执行 `omni-db-migrator`。
  3. **前端权限判定改造**：`workspace-signals.ts`、`stores/workspaceSignals.ts` 与 `WorkspaceSignalCard.vue` 须从「单卡单权限」改为「单指标独立权限 + 多接口拼装」。
  4. **每租户配置成本与错配后果**：每个租户的系统管理员（Tenant Admin）须在「角色功能权限」与「数据权限规则（`sys_role_data_scope`）」两处为每个岗位额外配置（4 模块 × 平均 2 岗位 = **每租户 8~16 次额外配置**）。错配后果：(a) 漏配 `sys_role_data_scope` → `ServiceDataScopeAspect` 返回 `403`，卡片永久报错；(b) 误配为 `ALL` → 一线业务员越权看到全公司金额。

### A3 容量约束必须唯一
- **如何满足**：合并为唯一常量与单测断言——`WORKSPACE_SIGNAL_CARD_CAPACITY = 4`（位于 `omni-frontend/src/utils/workspace-signals.ts`），**注册表总容量即运行时最大渲染容量**，不存在第二套默认启用上限。
- **新增第 5 张卡时的规则**：`workspace-signals-governance.test.ts` 硬断言 `WORKSPACE_SIGNAL_REGISTRY.length <= WORKSPACE_SIGNAL_CARD_CAPACITY`；新增第 5 张卡时单测红灯，**必须先移除一张旧卡（替换），严禁并存**。
- **僵尸卡问题**：注册表上限等于首屏渲染上限（4），不存在隐藏态二级池，**物理上不会产生僵尸卡**。

### A4 准入必须有价值约束
- **书面准入要求**：新增卡片前，提出者必须用一句话描述当前可观测的具体痛点（含岗位 + 可观测动作/频次 + 痛点对象）。
- **谁记录、记在哪**：PR 提交者记录于代码注册表必填字段 `painPointStatement`、`painPointOwner`、`painPointEvidenceRef`（`omni-frontend/src/utils/workspace-signals.ts`）以及 `docs/design/workspace-ia.md`「已注册信号卡登记表」。
- **代码与流程强制机制**：
  1. TypeScript 非可选必填字段编译门禁；
  2. `tests/navigation/workspace-signals-governance.test.ts` 在 `npm run test:unit` 校验长度 12–120、拦截空泛词正则、要求命中具体动作/频次词、要求 `painPointEvidenceRef` 符合 `^(docs/plans/|ISSUE-\d+|PR-\d+)`；
  3. 无法描述时单测拦截合入 + PR 强制打回，该模块继续只走 `apps` 目录与应用抽屉。

### A5 投入前的前置验证
- **执行位置**：WP-WS-01-S01（移走目录之前、接入首张信号卡之前）。
- **数据源与字段**：
  1. `omni-gateway` 容器日志（Loki）中的 `GET /api/base/my-job/stats`（全前端仅 `/workspace/overview` 调用），辅以 `omni-frontend` Nginx 日志 `GET /workspace/overview`——字段：`timestamp`、`request_uri`、`status(200)`、`userId`/`tenantId`；
  2. `omni-auth` `sys_audit_log`（`event_type='LOGIN_SUCCESS'`、`tenant_id`、`user_id`、`created_at`）及 `omni-gateway` 业务 API 访问日志——计算 `system_dau`。
- **判定阈值与后续分支**：
  - **多用户真实环境（`system_dau ≥ 20`）**：
    - `workspace_entry_ratio < 15%` 或 `workspace_dau < 5` → `GATE_DECISION: STOP_SIGNALS`：**继续执行 WP-WS-01 与 WP-WS-02**（修复双落点与首屏冗余请求），**终止 WP-WS-03 与 WP-WS-04**，转向排查入口绕行链路；
    - `workspace_entry_ratio ≥ 15%` 且 `workspace_dau ≥ 5` → `GATE_DECISION: GO`，放行 WP-WS-03。
  - **早期/本地低流量环境（`system_dau < 20`）**：
    - `GATE_DECISION: DEFER_WAIT_PILOT`——**需实测，建议测量方法为**：先交付 WP-WS-01 与 WP-WS-02 至首个试点租户采集 10 个工作日日志再判定；若确需内部演示先行，须产品负责人书面签字放行 WP-WS-03（仅 CRM 1 卡 + 5 日人工走查），在获得真实试点数据前严禁启动 WP-WS-04。

---

## 6. 风险清单

| 风险 | 触发条件 | 缓解措施（仅前向修复：修改代码 → Docker 重建 → 原地替换） |
| --- | --- | --- |
| **R1 路由守卫误拦需要看技术基线的内部账号** | WP-WS-01-S03 上线后，某只含 `base:*` 不含 `system:*`/`monitor:*` 的运维子账号访问 `/admin/dashboard` 被跳回 `/workspace` | 修改 `src/utils/access.ts` 中 `hasPlatformDashboardAccess` 的权限前缀白名单，补 1 条单测，在 `omni-stack-tools` 验过测试与构建后，通过 `omni-stack` 重建并原地替换 `omni-frontend` 容器、删除旧镜像。 |
| **R2 `WorkspaceAppCatalog` 抽离破坏既有正则单测** | WP-WS-02-S01 迁走 `views/workspace/index.vue` 的目录模板后，`workspace-regression.test.ts` 或 `workspace-overview-invariants.test.ts` 局部正则未命中 | 在对应测试文件将源码读取对象扩展为 `index.vue` 与 `WorkspaceAppCatalog.vue` 的对应模块，保持原安全语义断言不弱化；通过 Docker `test:unit` 后重建原地替换 `omni-frontend`。 |
| **R3 懒挂载导致 `#approvals` / `#my-tasks` 冷启动锚点滚动落空** | 用户从外部书签直达 `/workspace/overview#approvals` 时，异步组件 `WorkspaceApprovals` 尚未解析完成导致 `scrollIntoView` 时机偏早 | 在 `views/workspace/index.vue` 的 `scrollToPanel()` 中改为监听异步组件挂载完成或 `requestAnimationFrame` 重试定位（上限 5 帧），经 Docker 构建与浏览器实测后原地替换 `omni-frontend`。 |
| **R4 某业务微服务短时异常拖慢或污染工作台首屏** | WP-WS-03/04 上线后，CRM/SRM/Procurement/Asset 任一服务超时或返回 500 | 信号卡各自独立并发请求、无阻塞渲染、带 10s 超时与单卡 `failed` 归一化提示 + 独立重试；若某模块接口自身性能劣化，前向修复该模块 `/overview/summary` SQL 索引或调整前端超时，重新 Docker 构建并原地替换对应镜像。 |
| **R5 Nginx `/_ws_beacon` 日志量增大导致容器 stdout 噪音** | 高频点击场景下 `/_ws_beacon` 在 `omni-frontend` 容器日志中刷屏 | 在 `docker/frontend/nginx.conf` 中调整 `/_ws_beacon` 日志策略（或实验结束后于 WP-WS-04 前向移除 `/_ws_beacon` 块与 `emitWorkspaceClick` 调用），在 Docker 重建并原地替换 `omni-frontend` 镜像、清理旧镜像。 |

---

## 7. 不做的事

1. **禁止修改 `docs/wiki/**` 任何正文（D7）**：本阶段设计规范写入 `docs/design/workspace-ia.md`，实施与交接账本写入 `docs/plans/workspace-ia-refactor/`，路由约束更新 `docs/frontend-patterns.md`；`docs/wiki/**` 留待后续独立 Wiki 阶段统一同步。
2. **不做 7 个新 ERP 模块的后端 `/overview/summary` 接口**：`finance` / `inventory` / `sales` / `manufacturing` / `project` / `hr` / `master` 均不新增后端聚合接口，也不在工作台前端并发拼装它们的分页列表接口。
3. **不做同模块内岗位差异化的权限码拆分（A2 裁决）**：不拆分 `crm:signal:action` / `crm:signal:management`，不改动 `@ServiceDataScope` 与后端权限种子；深度岗位分析留在各模块 `/admin/<module>/overview` 自身。
4. **不做后端 BFF 聚合接口**：不新增跨服务的 `/api/workspace/aggregate` 接口。
5. **不引入新的前端单测运行器或 DOM 测试库**：不安装 `vitest`、`@vue/test-utils`、`happy-dom`、`jsdom`，严格保留现有 `node:test` + `vm.SourceTextModule` 体系。
6. **不做用户自定义拖拽排版或卡片市场**：工作台首屏严格受唯一容量上限 `4` 管控，不提供自由拖拽栅格与隐藏态二级卡片池。
7. **不设计任何多版本并存或回退机制（D3）**：不建 `dist-v2/`、不做蓝绿双实例、不保留旧镜像 tag。
