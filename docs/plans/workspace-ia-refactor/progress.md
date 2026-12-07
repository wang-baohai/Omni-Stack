# 工作台概览 IA 重构进度总表

> **计划编号**：`WORKSPACE-IA-2026`  
> **完整计划**：[plan.md](plan.md)  
> **交接流水**：[handoff.md](handoff.md)  
> **入口审计**：[entry-audit.md](entry-audit.md)

| WP / Step | 名称 | 状态 | 备注 |
| --- | --- | --- | --- |
| **WP-WS-01** | **入口验真 + 双落点收口 + 测试拆分 + 治理门禁** | `PASSED` | 301/301 全绿，镜像 `6ef3f2c729f2` 原地替换完成 |
| WP-WS-01-S01 | 调研型：工作台入口地位验证（A5）与基线留档 | `PASSED` | `GATE_DECISION: DEFER_WAIT_PILOT`（`S01_OK`） |
| WP-WS-01-S02 | 编写 `docs/design/workspace-ia.md` 与容量/痛点门禁 | `PASSED` | 治理单测 4/4 通过（96.6ms） |
| WP-WS-01-S03 | 双默认落地页按运维权限收口 | `PASSED` | 路由守卫单测 27/27 通过（211.7ms） |
| WP-WS-01-S04 | 拆分不变量测试与布局快照测试 | `PASSED` | 拆分后 28/28 通过（867.4ms） |
| **WP-WS-02** | **概览纯减法：目录下沉 `apps` + 懒挂载 + 脱耦** | `PASSED` | 303/303 全绿，镜像 `271f29c98d70` 原地替换完成 |
| WP-WS-02-S01 | 抽出独立全宽组件 `WorkspaceAppCatalog.vue` | `PASSED` | `vue-tsc` 0 错 + 13/13 通过，`index.vue` -293 行 |
| WP-WS-02-S02 | 重构 `overview` 版面 + 审批/任务首次激活懒挂载 | `PASSED` | `mountedTabs` 懒挂载 + 主栏行动中枢就绪 |
| WP-WS-02-S03 | 四语词条补齐与 `workspace-overview-ia.test.ts` 替换 | `PASSED` | 3254 键齐平 + 旧布局快照已移除 |
| WP-WS-02-S04 | 原地构建替换运行容器并实测首屏网络请求削减 | `PASSED` | 镜像 `271f29c98d70` 原地替换完成 |
| **WP-WS-03** | **首张业务信号卡（CRM）+ 同期 A/B + 轻量日志** | `PASSED` | 310/310 全绿，镜像 `b7adb63c4068` 原地替换完成 |
| WP-WS-03-S01 | Nginx `204` 轻量信标与 `workspace-telemetry.ts` | `PASSED` | 单测 3/3 通过 + `nginx -t` 通过 |
| WP-WS-03-S02 | `stores/workspaceSignals.ts` 与 CRM 卡注册（1/4） | `PASSED` | 独立 Store 行为测试全绿 |
| WP-WS-03-S03 | `WorkspaceSignalCard.vue` 挂载与对照点击埋点 | `PASSED` | 3259 键齐平 + 0 硬编码 |
| WP-WS-03-S04 | 原地交付 + CRM 数据权限/信标实测 + 门禁评估 | `PASSED` | `EXPAND_WP04: GO`，镜像 `b7adb63c4068` |
| **WP-WS-04** | **扩齐 SRM / Procurement / Asset（4/4）与定型** | `PASSED` | 312/312 全绿，镜像 `6b4a80cf438e` 原地替换完成 |
| WP-WS-04-S01 | 注册 SRM / Procurement / Asset（4/4） | `PASSED` | 满编 4/4 + 默认放量 100% |
| WP-WS-04-S02 | 补齐四语词条与第 5 卡超限反例测试 | `PASSED` | 3271 键齐平 + 0 硬编码 + 超限拦截 |
| WP-WS-04-S03 | 原地替换交付与多角色 4 卡并发隔离核验 | `PASSED` | 唯一镜像 `6b4a80cf438e`，0 残留工具容器 |
| **GLOBAL** | **全局端到端总验收** | `PASSED` | 6 项门禁全绿 + 浏览器 5/5 实景走查通过（0 Console 报错）+ 单版本镜像 `6b4a80cf438e` |
