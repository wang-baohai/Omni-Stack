# Wiki 整体整改实施进度账本（ERP-WIKI-POLISH-2026）

> **计划文档**：[plan.md](plan.md)  
> **交接记录**：[handoff.md](handoff.md)  
> **开发分支**：`feat-erp-wiki-enhancement`  
> **已锁定决策**：决策点 1 = 选项 A（P0 51 组 + SRM/采购/资产 6 组入口 = 57 组 / 228 PNG）；决策点 2 = 选项 A（预设/common/usage 顶部免责声明折叠移至文末 `<details>`）

| ID | 名称 | 状态 | 更新时间 | 简要结论 |
| --- | --- | --- | --- | --- |
| WP-POLISH-01 | 账本建立、全局 Mermaid 渲染修复与自动化防截断门禁 | PASSED | 2026-12-08 | `DiagramLayout.vue`/`custom.css` 防裁切 + `browser-check.mjs` 溢出断言，单测 23/23 PASS |
| WP-POLISH-01-S01 | 建立 `erp-wiki-polish` 账本并锁定决策 | PASSED | 2026-12-08 | 锁定决策 1=A、决策 2=A |
| WP-POLISH-01-S02 | 修复 `DiagramLayout.vue` 与 `custom.css` 全局 Mermaid 防裁切 | PASSED | 2026-12-08 | 隔离 `.vp-doc p` 边距并统一测算宿主字号行高 |
| WP-POLISH-01-S03 | 在 `browser-check.mjs` 增加 Mermaid 文字防截断硬断言 | PASSED | 2026-12-08 | 增加 `<foreignObject>` 溢出与字面 `\n` 拦截 |
| WP-POLISH-02 | 全量 Mermaid 图表规范化与已发布正文事实漂移修复 | PASSED | 2026-12-08 | 全部 27 处 Mermaid 块消除 `\n` 并收紧节点宽度；修正 5 域/抽屉边界/任务视角/预设矛盾 |
| WP-POLISH-02-S01 | 规范化全部 11 处 `\n` 与 16 处过宽/3 行 Mermaid 块 | PASSED | 2026-12-08 | 零字面 `\n`、全 ≤ 2 行紧凑标签 |
| WP-POLISH-02-S02 | 修复 `workspace-navigation-and-perf.md` 5 业务域与抽屉边界事实错误 | PASSED | 2026-12-08 | 严格对齐 `workspace-domains.ts` 与 `ConsoleHeader.vue` |
| WP-POLISH-02-S03 | 修复 `distributed-jobs-usage.md` 旧驾驶舱描述与预设章节矛盾 | PASSED | 2026-12-08 | 对齐 4 视角工作台与 6 预设闭包 |
| WP-POLISH-02-S04 | 验证 `source-excerpts.test.mjs` 与 `docs:links:check` | PASSED | 2026-12-08 | `documentation` 23/23 PASS + `docs:links:check` PASS |
| WP-POLISH-03 | 全功能图文教程与原理专栏开篇叙事重构 | PASSED | 2026-12-08 | 全部 12 篇 WIKI-03 + WIKI-14/15/09 先讲模块定位与能力再给图；预设/common 免责折叠至文末 |
| WP-POLISH-03-S01 | 重构平台、CRM、SRM、资产教程开篇与入口路径 | PASSED | 2026-12-08 | 4 篇核心教程开篇与首页/CRM 入口全部更新 |
| WP-POLISH-03-S02 | 重构新增 7 篇 ERP 教程开篇（模块定位与能力前置） | PASSED | 2026-12-08 | 7 篇 ERP 教程统一先讲定位/角色/入口再给图 |
| WP-POLISH-03-S03 | 重构 `WIKI-14` / `WIKI-15` / `WIKI-09` 开篇叙事结构 | PASSED | 2026-12-08 | 9 篇原理/二开文档消除 L5 突兀放图 |
| WP-POLISH-03-S04 | 将预设与 `common*.md` 顶部免责声明折叠移至文末 `<details>` | PASSED | 2026-12-08 | 14 篇预设与 common 文档折叠边界，23/23 单测与链接全绿 |
| WP-POLISH-04 | Docker Playwright 四语重采修复（56 组 + 首页留至 WP-06） | PASSED | 2026-12-08 | 56 组 × 4 语 = 224 PNG 零报错采集、抽检通过、入库 244 条清单记录，`screenshots` + `sensitive` 全绿 |
| WP-POLISH-04-S01 | 修复工作台 3 误落图 + 任务弹窗 + 资产审批/台账（7 组 = 28 PNG） | PASSED | 2026-12-08 | 显式 DOM 断言与目视核验确认全部命中目标视角 |
| WP-POLISH-04-S02 | 重采 CRM 15 组 + 日志/MQ 2 组浅色新壳（17 组 = 68 PNG） | PASSED | 2026-12-08 | 彻底替换全部旧深色旧顶栏图片 |
| WP-POLISH-04-S03 | 重采平台核心 26 组 + SRM/采购/资产入口 6 组（32 组 = 128 PNG） | PASSED | 2026-12-08 | 统一至靛蓝云控制台浅色壳与居中搜索/圆形头像 |
| WP-POLISH-04-S04 | 视觉目视审校、入库登记与截图门验收 | PASSED | 2026-12-08 | `docs:screenshots:check` PASS + `docs:sensitive:check` PASS |
| WP-POLISH-05 | 全量四语正文同步、ADR-0005 审校与 CLI 质量门归零 | PASSED | 2026-12-08 | 44 篇（132 份译文）四语同步与 ADR-0005 审校完成，待复核 0 / 已完成 435，全量质量门 + 23/23 全绿 |
| WP-POLISH-05-S01 | 并行同步全部改动文档至 `.en.md` / `.jp.md` / `.kr.md` | PASSED | 2026-12-08 | 6 批并行完成 132 份译文更新 |
| WP-POLISH-05-S02 | 按 `ADR-0005` 完成 5 维审校并刷新 manifest 与复核队列 | PASSED | 2026-12-08 | 44 份 `*-2026-12-08.json` 审校证据入库，待复核 0 |
| WP-POLISH-05-S03 | 全量 CLI 质量门与 `documentation` 单测零警告通关 | PASSED | 2026-12-08 | `test:quality-gates` + `docs:i18n:content:check` + 23/23 全绿 |
| WP-POLISH-06 | 首次构建 → 实采终版首页图 → 终版单版本替换与 L3 验收 | PASSED | 2026-12-08 | 终版首页 4 语实采入库 + 单版本替换 + 448 页/876 图/11364 锚点/全站 Mermaid 防截断爬虫全绿 |
| WP-POLISH-06-S01 | 重建前端 → 实采终版四语 `platform-site-home.png` 并入库过检 | PASSED | 2026-12-08 | 浅色统一单顶栏 + 17 组侧边栏终版首页图目视核验并通过 `docs:screenshots:check` |
| WP-POLISH-06-S02 | 终版单版本原位替换 `omni-frontend:latest` 并回收旧镜像 | PASSED | 2026-12-08 | `omni-frontend:latest` 单一镜像原位上线，`0` 悬空镜像 |
| WP-POLISH-06-S03 | 运行增强版 `browser-check.mjs`（448 页 + Mermaid 防截断 L3 验收） | PASSED | 2026-12-08 | 448 页 200、876 图全加载、11364 锚点、140 条 404、全站 Mermaid 零裁切零 `\n` |
| WP-POLISH-06-S04 | Docker 单版本卫生终检与账本归档 | PASSED | 2026-12-08 | 单版本镜像/容器卫生零残留，6/6 WP 与 22/22 Step 全部 PASSED |
