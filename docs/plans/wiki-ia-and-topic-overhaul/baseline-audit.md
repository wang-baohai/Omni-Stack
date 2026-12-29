# WIKI-IA-2026 全站 Wiki 基线盘点与缺口审计报告

> **审计时间**：`2026-12-26`  
> **审计范围**：`docs/docs-manifest.yaml`（160 项）、`docs/wiki/*.md`、`docs/*.md`、`docs/design/*.md`、`docs/guides/*.md`、`docs/scripts/*.mjs`、`docs/.vitepress/locales/*.json`、`tools/omni-cli/scripts/*.mjs`、`docs/images/**`（4 语各 ~400 张 PNG）。

---

## 一、清单与站点路由量化基线

| 统计项 | 现状数值 | 说明 |
|---|---:|---|
| `docs/docs-manifest.yaml` 登记总数 | **160** | 149 篇四语全量（`full`）+ 11 篇中文豁免（`zh-CN`） |
| Wiki 实际发布页数（单语） | **157** | 120 篇归属 `wiki_section` + 37 篇未标章节（归入 `engineering`） |
| VitePress 静态生成路由数 | **628** | 157 × 4 语 + 4 语言首页 + 1 根首页 |
| 侧边栏条目数 | `zh-CN`: **157** / 其他三语: **147** | 10 篇 `language_scope: zh-CN` 在外语侧边栏隐藏但保留防 404 存根页 |
| 未发布于侧边栏的登记项 | **3** | `shared-ai-assets`（`ai/README.md`）、`curated-changelog`（`CHANGELOG.md`）、`wiki-site-interface-copy`（`docs/.vitepress/locales/*.json`） |
| 当前顶级侧边栏分组数 | **17**（含空置 `WIKI-14`） | 实际显示 16 个顶层菜单，整改后收敛为 **14 个精确排序顶层菜单** |

### 当前 `WIKI_DISPLAY_ORDER` vs 目标 14 项顺序对照

| 目标序 | 目标顶层菜单 | 目标 Section ID | 原位置 / 原归属 | 核心迁移变化 |
|---:|---|---|---|---|
| **1** | **项目介绍** | `WIKI-01` | 原 #1 (`WIKI-01`, 2 篇) + 原 #2 (`WIKI-04`, 12 篇) | 合并为唯一介绍入口（设 2 子分组：总览与快速启动 / 预设选型与组合）；`custom-preset-tutorial` 与 `preset-upgrade-guide` 迁入 `WIKI-02` |
| **2** | **全功能图文使用教程** | `WIKI-03` | 原 #3 (`WIKI-03`, 28 篇) | 迁出 11 篇 ERP 架构文回 `WIKI-14`；保留纯化 17 篇 `usage-*` + 新增 `usage-workflow`、`usage-ops-monitor` = **19 篇纯图文教程** |
| **3** | **主数据专题** | `WIKI-15` | 原 #5 (`WIKI-15`, 4 篇 221 行) | 置顶平台专题首位；新增零基础+业务流篇与四层架构篇（提炼 `partner-mdm-architecture.md` 475 行精华） |
| **4** | **认证授权专题（统一认证+控制台）** | `WIKI-05` | 原 #8 (`WIKI-05`, 7 篇) + 原 #6 (`WIKI-16`, 3 篇) | 融合 `WIKI-16` 工作台 IA；新增 `omni-base` 控制台 RBAC/菜单/XSS 治理篇与四层架构+`sys_*` 数据模型篇 |
| **5** | **多租户和数据隔离专题** | `WIKI-06` | 原 #9 (`WIKI-06`, 6 篇) | 补齐 L2 租户开通流 + L4~L6 17 业务库拦截矩阵/各域 `DataPermissionHandler` ER 与 3+ 张 Mermaid |
| **6** | **工作审批流专题** | `WIKI-07` | 原 #10 (`WIKI-07`, 7 篇) | 补齐 L4/L5 6 大业务域对接拓扑 + L6 `wf_*` vs Flowable `ACT_*` 完整数据架构 ER |
| **7** | **可靠异步消息专题** | `WIKI-12` | 原 #11 (`WIKI-12`, 6 篇仅 304 行) | 全面扩充；补齐 14 服务 Outbox 事件目录、Base 聚合边界与 `sys_mq_message`/`*_inbox` ER |
| **8** | **分布式定时任务专题** | `WIKI-13` | 原 #12 (`WIKI-13`, 7 篇) | 与 `usage-ops-monitor` 职责解耦；补齐跨服务系统任务执行器拓扑与双库数据架构 |
| **9** | **统一日志专题** | `WIKI-11` | 原 #13 (`WIKI-11`, 6 篇仅 252 行) | **重点重写扩充**；补齐三轨治理矩阵、三链应用架构、ECS/`sys_oper_log`/`sys_audit_log` 数据架构 |
| **10** | **可观测专题** | `WIKI-10` | 原 #14 (`WIKI-10`, 6 篇) | 补齐 SLO/10 看板业务守护映射、199xx 管理端口与指标/日志/链路关联数据模型 |
| **11** | **Common 能力专题** | `WIKI-08` | 原 #15 (`WIKI-08`, 10 篇 2,183 行) | 置顶新增《0. Common 能力全景：零基础入门、请求生命周期与四层架构》 |
| **12** | **Harness + AI 专题 + 工程事实** | `WIKI-02` | 原 #16 (`WIKI-02`, 8 篇) + 原 #17 (`engineering`, 37 篇) | 收编全部 37 篇工程事实与 2 篇自定义预设运维文，形成 4 子分组闭环，并补齐 Harness+AI 四层架构 |
| **13** | **ERP 专题** | `WIKI-14` | 原 #4 (`WIKI-14`, **空置 0 篇**) | 正式激活！收回原混在 `WIKI-03` 的 11 篇 ERP 篇 + 新增 **CRM / SRM / 采购 / 资产 4 篇深度机制** + 升级全域四层架构 |
| **14** | **航空货运专题** | `WIKI-17` | 原 #7 (`WIKI-17`, 8 篇) | 移至行业专题压轴；新增全域四层架构篇并同步对齐 **87 张业务表 / 91 项权限 / 运价引擎 v2** |

---

## 二、既有 17 篇 `usage-*.md` 逐篇可读性与黑话审计

| 文档 | 行数 | 截图 | 零基础/痛点质量 | 检出的技术黑话/结构问题 | 整改动作 |
|---|---:|---:|---|---|---|
| `usage-platform.md` | 363 | 33 | 良 | 混入 `Outbox`、`MqMessageAggregationServiceImpl`、`proc_*`、`OAuth2`、`PKCE`；缺工作流设计器/审批实操与监控看板 | 清理技术术语；将工作流与运维监控拆出独立篇，保留平台/系统/工作台核心实操 |
| `usage-crm.md` | 240 | 15 | **标杆** | 无 | 保持；篇尾补充跳转 ERP 专题 CRM 深度篇传送门 |
| `usage-srm.md` | 210 | 17 | **标杆** | 无 | 保持；篇尾补充跳转 ERP 专题 SRM 深度篇传送门 |
| `usage-procurement.md` | 212 | 16 | 优 | 轻度出现 `Outbox`、`Inbox`、`RocketMQ`、`API` | 替换为业务语言；补齐传送门 |
| `usage-asset.md` | 153 | 15 | **标杆** | 无 | 保持；补齐传送门 |
| `usage-master.md` | 170 | 15 | 良 | 标题与正文含 `Inbox`、`RocketMQ`、`md_sync_inbox`、`proc_*`、`master:partner-review` | 清理权限码与表名，机制细节移入主数据专题 |
| `usage-sales.md` | 105 | 8 | 偏薄 | **重度黑话**：H1/H2/H3 直接写 `HTTP 409`，正文含 `Outbox`/`Feign`/`API` | 改为“客户映射缺失拦截与一键补齐”，扩充业务场景 walkthrough |
| `usage-inventory.md` | 92 | 8 | 偏薄 | 无黑话，内容较简 | 扩充出入库、盘点与移动加权成本直观样例 |
| `usage-manufacturing.md` | 97 | 9 | 偏薄 | 轻度出现 `Feign`/`API` | 去技术词并扩充 BOM→MRP→工单领料完工场景 |
| `usage-finance.md` | 156 | 18 | 良 | **重度黑话**：标题与正文含 `finance:gl`/`finance:ap-ar` 等 5 个权限码、`HTTP 423`、`Flowable` | 全部转为“总账”“往来核算”“关账锁定期”等业务表达 |
| `usage-project.md` | 78 | 7 | **最薄** | 含 `HMAC`、`prj_*`、`API` | 去黑话并扩充立项→WBS→工时→盈利核算实操 |
| `usage-hr.md` | 91 | 8 | **开篇门槛高** | 开篇直抛 `hr_account_mapping`、`Flowable`、`HR_ADMIN`、`hr:employee:sensitive`、`manager_user_id`、`ALL/TENANT` | 全面重写开篇为零基础人事与薪酬痛点故事，彻底清理代码标识符 |
| `usage-cargo.md` | 98 | 1 | 优 | 轻度出现 `Outbox`、`blnUld` | `blnUld` 改为“结算板箱结构（ULD）” |
| `usage-cargo-capacity-pricing.md` | 154 | 14 | 优 | 轻度出现 `Outbox` | 替换为“自动同步至下游舱位池” |
| `usage-cargo-booking-approve.md` | 122 | 9 | 优 | H3 含字段名 `blnUld` | 替换为业务字段名“板箱结构（ULD）” |
| `usage-cargo-change-cba-pull.md` | 101 | 9 | **标杆** | 无 | 保持 |
| `usage-cargo-portal-rules.md` | 81 | 5 | 优 | 轻度出现 `Flowable`/`API` | 替换为“外部审批流/系统接口” |

---

## 三、12 大专题 × 7 层递进深度缺口矩阵

> 标注：`✅ 完备` ｜ `🟡 零散/偏薄` ｜ `❌ 空白`

| # | 专题名称 | 现状行量（Wiki 正文） | L1 零基础 | L2 业务流 | L3 设计思路 | L4 业务架构 | L5 应用架构 | L6 数据架构 | L7 技术架构 |
|---:|---|---:|:---:|:---:|:---:|:---:|:---:|:---:|:---:|
| 1 | 主数据专题 | 221 L（极薄） | ❌ | 🟡 | ✅ | 🟡 | 🟡 | 🟡 | 🟡 |
| 2 | 认证授权专题（统一认证+控制台） | 773 L + 297 L（分裂） | ✅ | ✅ | ✅ | 🟡 | 🟡 | ❌ | ✅ |
| 3 | 多租户和数据隔离专题 | 621 L（仅 1 图） | ✅ | 🟡 | ✅ | 🟡 | 🟡 | 🟡 | ✅ |
| 4 | 工作审批流专题 | 817 L | ✅ | ✅ | ✅ | 🟡 | 🟡 | ❌ | ✅ |
| 5 | 可靠异步消息专题 | 304 L（偏薄） | ✅ | 🟡 | 🟡 | ❌ | 🟡 | 🟡 | 🟡 |
| 6 | 分布式定时任务专题 | 461 L（仅 1 图） | ✅ | 🟡 | ✅ | 🟡 | 🟡 | ❌ | 🟡 |
| 7 | 统一日志专题 | **252 L（最薄）** | 🟡 | 🟡 | 🟡 | ❌ | 🟡 | ❌ | 🟡 |
| 8 | 可观测专题 | 539 L | ✅ | 🟡 | ✅ | 🟡 | 🟡 | ❌ | ✅ |
| 9 | Common 能力专题 | 2,183 L（缺全景） | ❌ | ❌ | 🟡 | ❌ | 🟡 | ❌ | ✅ |
| 10 | Harness + AI 专题 + 工程事实 | 683 L + 工程事实 37 篇 | ✅ | ✅ | ✅ | 🟡 | 🟡 | 🟡 | ✅ |
| 11 | ERP 专题 | 762 L（缺 4 域，误放教程） | ✅ | ✅ | ✅ | 🟡 | 🟡 | 🟡 | 🟡 |
| 12 | 航空货运专题 | 589 L（需对齐 87 表/v2） | ✅ | ✅ | ✅ | 🟡 | ✅ | 🟡 | 🟡 |

---

## 四、截图 4 语对称性与自动化测试硬约束清单

### 4.1 截图资产现状与缺口
- 当前总量：`zh-CN/` **399 张**、`en-US/` **400 张**、`ja-JP/` **400 张**、`ko-KR/` **400 张**、`shared/` **7 张**。
- 可直接复用的高质量闲置截图：工作流 `workflow-*.png` **28 张**、监控/日志 `monitor-*.png` **15 张**、调度与 MQ `scheduling-*.png` + `mq-*.png` **24 张**。
- 待补齐项（在 `WP-W02-S01` 一次收清）：
  1. `zh-CN/` 补齐 `scheduling-system-jobs.png`、`scheduling-ui-system-jobs.png`；
  2. `en-US`/`ja-JP`/`ko-KR` 补齐 `scheduling-ui-cron-origin-proof.png`；
  3. 4 语补采 `/admin/dashboard`（1 场景 × 4 语 = 4 张）。

### 4.2 必须同步改造的脚本与测试文件清单
1. `docs/scripts/prepare-site.mjs`：`WIKI_DISPLAY_ORDER`、`USAGE_SUBGROUPS`、`CARGO_ARCH_SUBGROUPS`、`ENGINEERING_SUBGROUPS`、`NAV_CHANNELS` 及新增子分组定义。
2. `docs/.vitepress/locales/{zh-CN,en-US,ja-JP,ko-KR}.json`：受 `docs-manifest.yaml` 中 `wiki-site-interface-copy` 强校验（须同步四语 SHA-256 与 5 维度 `AI_REVIEW` 证据）。
3. `docs/scripts/prepare-site.test.mjs`：包含硬编码数组索引断言（`groups[3]`、`groups[6]`、`groups[15]`）和旧“五频道”顺序断言，必须在 `WP-W01` 同步更新。
4. `docs/scripts/usage-articles.test.mjs`：硬校验 `WIKI-03` 文章数 >= 12 且全部声明 `article_kind: usage`、零非 Mermaid 代码块、零源码标记/链接。
5. `docs/scripts/browser-check.mjs`：硬校验顶栏链接数 >= 5、侧边栏严格匹配 `WIKI_DISPLAY_ORDER`、4 语零死链/零溢出/零截断 Mermaid。
6. `docs/scripts/architecture-facts.test.mjs`：强校验 `partner-mdm-architecture`、`mdm-governance`、`workspace-ia` 保持 `wiki_published: true` 与 `language_scope: zh-CN`（迁入 `WIKI-02` 业务域工程事实子分组时保留该属性即可无缝通过）。
