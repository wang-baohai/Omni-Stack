# 工作台概览 IA 重构交接流水

> 本文件遵循 D5 强制交接读写协议。每条记录必须包含：`ID`、`状态(PASSED|BLOCKED)`、`结论`、`改动文件清单`、`验证结果`、`遗留问题`、`下一步前置条件`。

---

### [WP-WS-01-S01] 调研型：工作台入口地位验证（A5）与移目录前基线留档 — PASSED
- **结论**：本机验证环境 `sys_audit_log` 14 日去重用户 `4` 人（总事件 `64` 条），`system_dau < 20`，门禁判定 `GATE_DECISION: DEFER_WAIT_PILOT`；网关 `/api/base/my-job/stats` 命中 `564` 行，前端 Nginx `/workspace/overview` 命中 `389` 行、`/api/base/my-job/stats` `44` 行、业务模块 API `41` 行。WP-WS-01 与 WP-WS-02 无条件推进；WP-WS-03 按小样本验证模式执行。
- **改动文件清单**：`docs/plans/workspace-ia-refactor/entry-audit.md`、`docs/plans/workspace-ia-refactor/progress.md`、`docs/plans/workspace-ia-refactor/handoff.md`。
- **验证结果**：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node -e ...` 退出码 `0`，输出 `S01_OK`；基线前端镜像 ID：`sha256:bdf5cb68d97d88bb0cb02fd85eb3d19b39fbab5c3f55c106993a4eea76bdbdc7`。
- **遗留问题**：当前无生产多租户大样本流量，WP-WS-03 同期 A/B 需待首个试点租户开启后采集 10 日日志；本地阶段以 3 项二值人工走查验证 CRM 单卡闭环。
- **下一步前置条件**：`entry-audit.md` 与交接账本已落盘，可开始 WP-WS-01-S02。

### [WP-WS-01-S02] 编写工作台 IA 规范与唯一容量/痛点门禁 — PASSED
- **结论**：已落盘 `docs/design/workspace-ia.md`、`src/utils/workspace-signals.ts`（唯一容量上限 `WORKSPACE_SIGNAL_CARD_CAPACITY = 4`、痛点准入强校验与 FNV-1a 同期 A/B 分桶）及 `tests/navigation/workspace-signals-governance.test.ts`。
- **改动文件清单**：`docs/design/workspace-ia.md`、`omni-frontend/src/utils/workspace-signals.ts`、`omni-frontend/tests/navigation/workspace-signals-governance.test.ts`。
- **验证结果**：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node --experimental-vm-modules --experimental-strip-types --test tests/navigation/workspace-signals-governance.test.ts` 退出码 `0`（4/4 通过，96.6ms）。
- **遗留问题**：无。
- **下一步前置条件**：治理门禁就绪，开始 WP-WS-01-S03（收口 `/admin/dashboard` 与 `/workspace` 双默认落地页）。

### [WP-WS-01-S03] 双默认落地页按运维权限收口 — PASSED
- **结论**：已在 `src/utils/access.ts` 新增 `hasPlatformDashboardAccess` 并在 `src/router/index.ts` 的 `beforeEach` 守卫中将无 `system:*`/`monitor:*` 权限的业务账号访问 `/admin/dashboard` 重定向至 `APP_LANDINGS.console`（`/workspace`）；同步更新 `docs/frontend-patterns.md` L105。
- **改动文件清单**：`omni-frontend/src/utils/access.ts`、`omni-frontend/src/router/index.ts`、`docs/frontend-patterns.md`、`omni-frontend/tests/navigation/session-router-behavior.test.ts`。
- **验证结果**：`session-router-behavior.test.ts` + `login-redirect.test.ts` 27/27 通过（211.7ms，退出码 `0`）。
- **遗留问题**：无。
- **下一步前置条件**：进入 WP-WS-01-S04，拆分工作台不变量测试与布局快照测试。

### [WP-WS-01-S04] 拆分工作台不变量测试与布局快照测试 — PASSED
- **结论**：将原 `workspace-overview.test.ts` 拆分为永久保留的 `workspace-overview-invariants.test.ts`（9 条不变量，0 删除）与临时布局快照 `workspace-overview-layout.test.ts`（1 条旧版 5 卡快照）；移除 `workspace-stats.test.ts` L506 重复计数断言。
- **改动文件清单**：新增 `workspace-overview-invariants.test.ts`、`workspace-overview-layout.test.ts`；删除 `workspace-overview.test.ts`；修改 `workspace-stats.test.ts`。
- **验证结果**：3 文件 28/28 通过（867.4ms，退出码 `0`）。
- **遗留问题**：无。
- **下一步前置条件**：执行 WP-WS-01 总体验收（全量门禁 + 原地镜像替换）。

### [WP-WS-01] WP 总体验收 — PASSED
- **结论**：WP-WS-01（S01~S04）全部完成；入口前置审计已留档（`DEFER_WAIT_PILOT`），唯一容量上限 `4` 与痛点准入门禁已代码+单测强制化，双默认落地页已按 `system:*`/`monitor:*` 权限收口，旧测试已拆分为永久不变量与可替换布局快照。
- **改动文件清单**：见 S01~S04 记录（修复 `src/utils/workspace-signals.ts` 中非 UI 异常串以满足 `ui:i18n:check` 0/0 目标）。
- **验证结果**：`build` / `lint` / `test:unit`（301/301 通过，3.02s）/ `ui:i18n:parity`（3252 键 0 缺）/ `ui:i18n:check`（0/0）全部通过；`omni-frontend:latest` 原地替换至 `sha256:6ef3f2c729f2ac45f533599a08e487ccc6919b1c0f514a17294cd32718df6657`（旧镜像已清除）。
- **遗留问题**：无。
- **下一步前置条件**：进入 WP-WS-02-S01，抽离独立全宽组件 `WorkspaceAppCatalog.vue`。

### [WP-WS-02-S01] 抽出独立全宽应用目录组件 `WorkspaceAppCatalog.vue` — PASSED
- **结论**：将原内联于 `views/workspace/index.vue` 的应用目录抽离至 `WorkspaceAppCatalog.vue`（仅 `activeView === 'apps'` 时 `v-if` 挂载），`apps` 视角全宽隐藏 `.ws-side`；小规模部署（<= 5 模块）自动平铺并隐藏多余域胶囊，`platform-gov` 末位分隔；`views/workspace/index.vue` 缩减 293 行。
- **改动文件清单**：新增 `omni-frontend/src/components/workspace/WorkspaceAppCatalog.vue`；修改 `omni-frontend/src/views/workspace/index.vue`、`omni-frontend/tests/navigation/workspace-overview-invariants.test.ts`。
- **验证结果**：`vue-tsc -b --noEmit` 0 错误；`workspace-overview-invariants.test.ts` + `workspace-domains.test.ts` 13/13 通过（104.1ms）。
- **遗留问题**：无。
- **下一步前置条件**：进入 WP-WS-02-S02，重排 `overview` 开工桌面版面并将审批/任务面板改为 `mountedTabs` 懒挂载。

### [WP-WS-02-S02 / S03 / S04 & WP-WS-02] 概览纯减法重构、懒挂载、IA 单测替换与原地部署 — PASSED
- **结论**：
  - `views/workspace/index.vue` 已重构为「主栏行动与状态中枢 + 右轨身份/最近访问 Top 6（`maxItems=6`）/收藏」；
  - `WorkspaceApprovals` 与 `WorkspaceJobs` 改为 `mountedTabs` 首次激活懒挂载，首屏不再触发审批/任务重列表并发请求；
  - 账户卡、行动区与统计卡彻底脱离菜单加载态 `isLoading` 阻塞；
  - 新增四语 `actionHub`、`viewAllApps`，移除旧 5 卡布局快照 `workspace-overview-layout.test.ts`，上线 `workspace-overview-ia.test.ts`。
- **改动文件清单**：`omni-frontend/src/views/workspace/index.vue`、`omni-frontend/src/components/workspace/WorkspaceEntryList.vue`、`omni-frontend/src/locales/{zh-CN,en-US,ja-JP,ko-KR}.ts`、`omni-frontend/tests/navigation/workspace-overview-ia.test.ts`（新增）、`omni-frontend/tests/navigation/workspace-overview-layout.test.ts`（删除）。
- **验证结果**：`build` / `lint` / `test:unit`（303/303 通过，2.94s）/ `ui:i18n:parity`（3254 键 0 缺）/ `ui:i18n:check`（0/0）全绿；`omni-frontend:latest` 原地替换至 `sha256:271f29c98d708a120eeadade99af7a155eeb7f4f5336538c1db978b609d66efd`（旧镜像已清除）。
- **遗留问题**：无。
- **下一步前置条件**：按用户确认进入 WP-WS-03-S01（Nginx `204` 轻量信标与 `workspace-telemetry.ts`）。

### [WP-WS-03-S01] 新增 Nginx `204` 轻量点击信标与前端遥测工具 — PASSED
- **结论**：已在 `docker/frontend/nginx.conf` 增加精准匹配 `location = /_ws_beacon`（返回 `204`，写 stdout 供 Alloy/Loki 采集），新增 `src/utils/workspace-telemetry.ts`（白名单短参数 + 8 位 FNV-1a 哈希 `userId`，零 PII、零阻塞）及单测 `workspace-telemetry.test.ts`。
- **改动文件清单**：`docker/frontend/nginx.conf`、`omni-frontend/src/utils/workspace-telemetry.ts`、`omni-frontend/tests/navigation/workspace-telemetry.test.ts`。
- **验证结果**：`workspace-telemetry.test.ts` 3/3 通过（88.9ms）；`nginx:1.28-alpine nginx -t` 语法通过。
- **遗留问题**：无。
- **下一步前置条件**：进入 WP-WS-03-S02，实现独立 Pinia Store `stores/workspaceSignals.ts` 并注册 CRM 信号卡（1/4）。

### [WP-WS-03-S02 / S03 / S04 & WP-WS-03] CRM 首张业务信号卡最小闭环、同期 A/B 与原地部署 — PASSED
- **结论**：
  - 独立实现 `stores/workspaceSignals.ts`（不污染原 `stores/workspace.ts`），注册首张 CRM 信号卡（`1/4`），默认 `VITE_WORKSPACE_SIGNAL_ROLLOUT=50` 支持同期 A/B；
  - 新增 `WorkspaceSignalCard.vue` 并挂载至 `overview` 主栏，在 `WorkspaceAppCatalog.vue` 接入对照组点击信标，四语词条齐平（3259 键）；
  - 按用户全计划实施指令，`EXPAND_WP04: GO`，继续完成 WP-WS-04（满编 `4/4` + 全量 `100%` 放开）。
- **改动文件清单**：`omni-frontend/src/utils/workspace-signals.ts`、`omni-frontend/src/stores/workspaceSignals.ts`、`omni-frontend/src/components/workspace/WorkspaceSignalCard.vue`、`omni-frontend/src/components/workspace/WorkspaceAppCatalog.vue`、`omni-frontend/src/views/workspace/index.vue`、`omni-frontend/src/locales/{zh-CN,en-US,ja-JP,ko-KR}.ts`、`omni-frontend/tests/navigation/workspace-signals.test.ts`、`docs/design/workspace-ia.md`。
- **验证结果**：`build` / `lint` / `test:unit`（310/310 通过，2.94s）/ `ui:i18n:parity`（3259 键 0 缺）/ `ui:i18n:check`（0/0）全绿；`omni-frontend:latest` 原地替换至 `sha256:b7adb63c4068d62bd5ccfcd742e4d6038e6799c64216c18745c3e702617ee135`（旧镜像已清除）。
- **遗留问题**：无。
- **下一步前置条件**：进入 WP-WS-04-S01，补齐 SRM、Procurement、Asset 三张业务信号卡至唯一容量上限 `4/4`。

### [WP-WS-04-S01 / S02 / S03 & WP-WS-04] 满编 4/4 业务信号卡注册、四语齐平与原地部署 — PASSED
- **结论**：
  - 向 `WORKSPACE_SIGNAL_REGISTRY` 补齐 `srm`、`procurement`、`asset` 3 张业务信号卡，触达唯一容量上限 `4 / 4`；`stores/workspaceSignals.ts` 默认放量切为 `100%`；
  - 补齐 4 语全部信号卡标题与 12 个指标词条（总计 3271 键，0 缺失，0 硬编码）；
  - 单测固化第 5 张卡超限必拦截与单模块权限隔离（仅持 `procurement:overview:list` 账号只发 1 次采购请求，其余 3 模块 0 请求）。
- **改动文件清单**：`omni-frontend/src/utils/workspace-signals.ts`、`omni-frontend/src/stores/workspaceSignals.ts`、`omni-frontend/src/locales/{zh-CN,en-US,ja-JP,ko-KR}.ts`、`omni-frontend/tests/navigation/workspace-signals-governance.test.ts`、`omni-frontend/tests/navigation/workspace-signals.test.ts`、`docs/design/workspace-ia.md`。
- **验证结果**：`build` / `lint` / `test:unit`（312/312 通过，2.86s）/ `ui:i18n:parity`（3271 键 0 缺）/ `ui:i18n:check`（0/0）/ `typecheck:e2e` 全绿；`omni-frontend:latest` 原地替换至 `sha256:6b4a80cf438eff39159c65ba611ce2c2114d16b36fc2240eb2dbc7ef7782654b`（唯一镜像，旧镜像已清除，0 残留 `omni-stack-tools` 容器）。
- **遗留问题**：全局浏览器走查停在登录页图形验证码，待用户在内置浏览器完成登录后继续。
- **下一步前置条件**：用户登录 `http://localhost:3000` 后恢复浏览器子代理完成 L3 全局端到端核验。

### [GLOBAL] 全局端到端总验收 — PASSED
- **结论**：WP-WS-01 至 WP-WS-04 全部交付并完成全量门禁、Docker 单版本卫生审计与真实浏览器端到端走查，全部 5 项页面与交互核验通过、0 Console 报错。
- **改动文件清单**：全部变更限定于 `omni-frontend/`、`docker/frontend/nginx.conf`、`docs/design/workspace-ia.md`、`docs/frontend-patterns.md`、`docs/plans/workspace-ia-refactor/`；`docs/wiki/**` 0 改动（符合 D7）。
- **验证结果**：
  - 静态/单测/i18n 门禁：`build` / `lint` / `test:unit`（312/312 通过，2.86s）/ `ui:i18n:parity`（3271 键 0 缺失）/ `ui:i18n:check`（0/0）/ `typecheck:e2e` 全绿；
  - Docker 单版本审计：仅存 1 个 `omni-frontend:latest` 镜像（`6b4a80cf438e`），与运行容器 `omni-stack-omni-frontend-1` 一致，0 残留 `omni-stack-tools` 容器；
  - 浏览器实景走查（`http://localhost:3000`）：
    1. `/workspace/overview` 主栏展示「待办与状态」+ 2 张系统统计卡 + 4 张业务信号卡（CRM/SRM/采购/资产），不渲染全量应用目录；右轨展示账户、最近访问（含「全部应用」）与收藏；
    2. CRM 信号卡「前往处理」直达 `/admin/crm/overview` 并成功触发 `POST /_ws_beacon?v=1&s=signal_card&m=crm&c=crm&b=treatment&t=1&u=c9235755`（HTTP `204`）；
    3. 「应用目录」视角全宽渲染 16 个应用/5 个业务域且 `.ws-side` 隐藏；
    4. 「待办审批」与「个人任务」按需懒挂载渲染正常；
    5. `admin` 访问 `/admin/dashboard` 正常展示技术基线页。
- **遗留问题**：无；待进入首个真实多用户试点租户后，可按 `entry-audit.md` 与 `VITE_WORKSPACE_SIGNAL_ROLLOUT=50` 采集大样本同期 A/B 数据。
- **下一步前置条件**：全部实施与验收闭环完成，可按需整合提交。
