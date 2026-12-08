# ERP Wiki 完善与可读性升级实施进度账本（ERP-WIKI-2026）

> **计划文档**：[plan.md](plan.md)  
> **交接记录**：[handoff.md](handoff.md)  
> **开发分支**：`feat-erp-wiki-enhancement`（基线 `main` `2426027`）  
> **状态取值**：`PENDING` / `IN_PROGRESS` / `PASSED` / `BLOCKED`

| ID | 名称 | 状态 | 更新时间 | 简要结论 |
| --- | --- | --- | --- | --- |
| WP-WIKI-01 | 治理基线、ADR-0005 授权、17 组站点骨架与 ERP 工程事实补齐 | PASSED | 2026-12-07 | ADR-0005、17 组骨架、7 份 ERP 事实文档与 6 预设全部过检 |
| WP-WIKI-01-S01 | 建立实施账本与 `ADR-0005` 并列 AI 审校授权 | PASSED | 2026-12-07 | ADR-0005 落盘并登记 manifest，2/2 审校单测全绿 |
| WP-WIKI-01-S02 | 升级站点骨架至 17 组阅读顺序（纳入 `WIKI-14 / 15 / 16`） | PASSED | 2026-12-07 | `prepare-site.test.mjs` 13/13 全绿，登记 `WIKI-14..16` 四语标题 |
| WP-WIKI-01-S03 | 升级 7 个 ERP 模块工程事实文档并同步 6 预设衍生文档 | PASSED | 2026-12-07 | 7 份真实事实文档 + 6 预设矩阵，CLI 15/15 + links + sensitive 全绿 |
| WP-WIKI-02 | 真实测试数据闭环实跑与四语分步截图采集（上） | PASSED | 2026-12-07 | 实测修复仓库/科目数组契约 Bug 并单版本替换前端；112 张四语截图过检 |
| WP-WIKI-02-S01 | 编写并实跑统一业务剧本数据脚本 `erp-wiki-story-seed.mjs` | PASSED | 2026-12-07 | 7 域真实数据跑通，修复仓库/科目列表解析 Bug |
| WP-WIKI-02-S02 | 采集工作台新 IA 与主数据/参照数据四语截图 | PASSED | 2026-12-07 | 16 场景 × 4 语 = 64 PNG 零报错 |
| WP-WIKI-02-S03 | 采集销售、库存与制造全流程四语截图 | PASSED | 2026-12-07 | 12 场景 × 4 语 = 48 PNG 零报错 |
| WP-WIKI-02-S04 | 第一批视觉抽检、资产入库与清单登记 | PASSED | 2026-12-07 | 视觉核验通过，纳入 `erp-wiki-part1.json` |
| WP-WIKI-03 | 真实测试数据四语分步截图采集（下） | PASSED | 2026-12-07 | 88 张财务/项目/人力/资产四语截图入库，`docs:screenshots:check` 全绿 |
| WP-WIKI-03-S01 | 采集财务三大分组四语截图 | PASSED | 2026-12-07 | 12 场景 × 4 语 = 48 PNG 零报错 |
| WP-WIKI-03-S02 | 采集项目与人力资源四语截图 | PASSED | 2026-12-07 | 9 场景 × 4 语 = 36 PNG 零报错 |
| WP-WIKI-03-S03 | 补采采购与资产 ERP 扩展场景四语截图 | PASSED | 2026-12-07 | 资产受控字典/盘点 4 PNG 零报错 |
| WP-WIKI-03-S04 | 第二批视觉审校、资产入库与全量截图清单验收 | PASSED | 2026-12-07 | 200 张四语截图登记 `screenshot-manifest.yaml`，`docs:screenshots:check` PASS |
| WP-WIKI-04 | 全功能图文使用教程（WIKI-03）新增 7 篇与翻新 3 篇 | PASSED | 2026-12-07 | 7 篇 ERP 教程 + 3 篇翻新全部落地，配真实截图与 Mermaid，`usage-articles` 3/3 PASS |
| WP-WIKI-04-S01 | 翻新 `usage-platform.md` | PASSED | 2026-12-07 | 对齐 4 视角/4 信号卡/5 域 16 模块/字典与编码 |
| WP-WIKI-04-S02 | 新增 `usage-master.md` 与 `usage-sales.md` | PASSED | 2026-12-07 | 主数据 + 4 参照表 + 销售 409 恢复闭环 |
| WP-WIKI-04-S03 | 新增 `usage-inventory.md` 与 `usage-manufacturing.md` | PASSED | 2026-12-07 | 仓储加权平均/盘点 + 制造 MRP 告警/工单成本 |
| WP-WIKI-04-S04 | 新增 `usage-finance.md`、`usage-project.md` 与 `usage-hr.md` | PASSED | 2026-12-07 | 财务三分组 12 图 + 项目盈利 + HR 审批/薪酬交接 |
| WP-WIKI-04-S05 | 增量更新 `usage-procurement.md` 与 `usage-asset.md` 并登记清单 | PASSED | 2026-12-07 | 补齐 ERP 衔接与受控字典，`usage-articles` 3/3 PASS |
| WP-WIKI-05 | 深入浅出的三大技术原理专栏（WIKI-14/15/16）与预设章节升级 | PASSED | 2026-12-07 | 11 篇原理专栏 + `preset-erp-full` + 17 行首页索引全量落地，摘录与链接检查全绿 |
| WP-WIKI-05-S01 | 编写 WIKI-14《ERP 跨模块业财闭环架构》（4 篇） | PASSED | 2026-12-07 | 4 篇业财闭环与成本/过账/制造-项目-人力集成架构文章 |
| WP-WIKI-05-S02 | 编写 WIKI-15《主数据治理与 Hub-and-Spoke 异步收敛》（4 篇） | PASSED | 2026-12-07 | 4 篇 MDM 枢纽架构、主权边界、Outbox+Inbox 与容灾护栏文章（含真实源码摘录） |
| WP-WIKI-05-S03 | 编写 WIKI-16《云控制台工作台 IA 与信号卡治理》（3 篇） | PASSED | 2026-12-07 | 3 篇工作台 IA 演进、5 域 16 应用导航与 4 卡治理/零 PII 信标遥测文章 |
| WP-WIKI-05-S04 | 升级 `WIKI-04` 预设章节并更新 `docs/wiki/index.md` | PASSED | 2026-12-07 | 新增 `preset-erp-full.md`，更新 `presets-overview`/`preset-full`/`preset-supply-chain`/`index.md`（17 组） |
| WP-WIKI-06 | 既有核心 Wiki 全文通读与可读性系统优化 | PASSED | 2026-12-07 | WIKI-02/11/12/13/CRM/SRM 补齐 Mermaid 与 ERP 衔接，修复 workflow-assignment 摘录漂移，documentation 23/23 全绿 |
| WP-WIKI-06-S01 | 优化 `WIKI-02`、`WIKI-08` 与 `WIKI-09` | PASSED | 2026-12-07 | Harness 5 部分闭环与 6 预设提示图解落地 |
| WP-WIKI-06-S02 | 优化 `WIKI-11`、`WIKI-12` 与 `WIKI-13` | PASSED | 2026-12-07 | 日志、MQ Outbox+Inbox、XXL-JOB 双轨三章补齐 Mermaid 与呼应 |
| WP-WIKI-06-S03 | 优化 `WIKI-05/06/07/10` 及 `usage-crm.md` / `usage-srm.md` | PASSED | 2026-12-07 | CRM/SRM 补图与 ERP 衔接，修复 `workflow-assignment` 四语源码摘录漂移 |
| WP-WIKI-07 | 全量四语同步、ADR-0005 逐篇审校与质量门归零 | PASSED | 2026-12-07 | 148 事实源 / 435 译文待复核 0，全量 7 项 CLI 质量门 + documentation 23/23 全绿 |
| WP-WIKI-07-S01 | 刷新中文源摘要并完成全部 `.en.md` | PASSED | 2026-12-07 | 47 篇新增/改动文档英文译文全量同步 |
| WP-WIKI-07-S02 | 完成全部 `.jp.md` 与 `.kr.md` | PASSED | 2026-12-07 | 47 篇新增/改动文档日文与韩文译文全量同步 |
| WP-WIKI-07-S03 | 按 `ADR-0005` 逐篇 5 维审校并刷新清单与复核队列 | PASSED | 2026-12-07 | 登记 22 篇新文档，生成 47 份 ADR-0005 5 维审校证据 JSON，待复核归零 |
| WP-WIKI-07-S04 | 全量 CLI 文档质量门零警告通关 | PASSED | 2026-12-07 | `test:quality-gates` + `docs:i18n:content:check` + `documentation` 23/23 全部 PASS |
| WP-WIKI-08 | Docker 单版本站点构建替换与全站端到端总验收（L3） | PASSED | 2026-12-07 | 448 页 / 876 图 / 11180 锚点 / 4 语导航检索移动端 Playwright 全绿，单版本原地替换完成 |
| WP-WIKI-08-S01 | 独立文档站构建与官方 Playwright 四语全站爬虫验收 | PASSED | 2026-12-07 | VitePress 448 页零死链构建；Playwright `browser-check.mjs` 448 页/876 图/11180 锚点/140 条 404/4 语移动端全绿 |
| WP-WIKI-08-S02 | 单版本原地替换 `omni-frontend:latest` 与内嵌 `/wiki/` 实机走查 | PASSED | 2026-12-07 | `omni-frontend:latest` 原位重建并替换运行，实机 `/wiki/` 四语全站通过 `browser-check.mjs` 验收 |
| WP-WIKI-08-S03 | Docker 单版本卫生终检、D8 范围复核与账本归档 | PASSED | 2026-12-07 | 单版本镜像/容器卫生零残留，8/8 WP 与 30/30 Step 全部 PASSED |
