# WIKI-IA-2026：Omni-Stack 全站四语 Wiki 信息架构重构与 12 专题 7 层深度整改总方案

> **计划编号**：`WIKI-IA-2026`  
> **状态**：`READY_FOR_APPROVAL`（全量调研已完成，待确认后按 `WP-W01` → `WP-W10` 顺序严格交付）  
> **配套文档**：[全站基线盘点与缺口审计](baseline-audit.md) · [工作包与 Step 清单](work-packages.md) · [执行规范、7 层模板与质量门禁](execution-and-gates.md) · [实时交接账本](handoff.md)

---

## 一、全站 Wiki 现状调研与核心痛点诊断

基于对仓库 `docs/docs-manifest.yaml`（160 条登记项 / 157 篇发布页 / 628 个四语路由）、`docs/scripts/prepare-site.mjs`、`docs/.vitepress/locales/*.json`、`docs/scripts/*.test.mjs`、`tools/omni-cli/scripts/docs-quality.mjs` 与 400 张/语截图资产的逐篇盘点，当前 Wiki 存在 **5 类结构性问题**：

1. **入口菜单臃肿，教程被推后**：`WIKI-01（项目介绍，2 篇）` 与 `WIKI-03（全功能图文使用教程）` 中间横亘着 **`WIKI-04（预设选型与容器部署，12 篇）`**，新读者打开 Wiki 无法在看完项目介绍后直接进入系统功能图文演示。
2. **使用教程与深度架构混杂（阅读门槛高）**：
   - 当前 `WIKI-03` 登记的 28 篇文章中，**只有 17 篇是真正的 `usage-*.md` 图文教程**，另外 **11 篇是 ERP 深度架构与原理篇**（`erp-fundamentals-*` 3 篇 + `erp-architecture-panorama` + 7 篇 `erp-*` 机制深挖），强行塞在教程区导致 `WIKI-14` 空置；
   - 部分 `usage-*.md` 残留技术黑话（如 `usage-sales.md` 标题写 `HTTP 409`、`usage-finance.md` 标题写 `finance:gl` / `HTTP 423`、`usage-hr.md` 开篇直接讲 `hr_account_mapping`/`Flowable`/`HR_ADMIN`、`usage-master.md` 讲 `md_sync_inbox`/`RocketMQ`）；
   - 工作流建模/审批/统计（已有 28 张 4 语截图）和日常定时任务/消息死信/监控看板（已有 39 张 4 语截图）在教程区缺失独立实操篇。
3. **专题顺序与归属失衡**：
   - 领域专题（`WIKI-15` 主数据、`WIKI-16` 工作台 IA、`WIKI-17` 航空货运）与平台底座专题顺序错位；
   - `WIKI-16（云控制台工作台 IA）` 孤立漂浮，未与 `WIKI-05（认证与授权）` 融合，且缺失 **`omni-base` 控制台 RBAC/组织/菜单/动态路由/XSS 架构**；
   - `engineering（工程事实，37 篇）` 与 `WIKI-02（Harness 与二次开发）` 分离，未统一收口；
   - `WIKI-14（ERP 专题）` 缺失 **CRM、SRM（门户 Saga）、采购执行、固定资产** 4 大业务域深度机制篇。
4. **12 大专题缺少统一的“7 层递进深度”**（尤其是 **L4 业务架构 / L5 应用架构 / L6 数据架构 / L7 技术架构**）：
   - 全站最薄专题：**统一日志（252 行）**、**主数据（Wiki 仅 221 行，核心设计沉在 `partner-mdm-architecture.md` 未提炼）**、**可靠异步消息（304 行）**；
   - **Common 能力（2,183 行）** 只有 10 篇单库参考手册，完全缺失 L1 零基础入门、请求生命周期串讲与四层架构总览；
   - **L6 数据架构** 在认证控制台、工作流、定时任务、统一日志、可观测专题中系统性空白。
5. **截图 4 语对称小缺口**：`zh-CN/` 399 张 vs 其余三语 400 张（`scheduling-system-jobs.png` / `scheduling-ui-system-jobs.png` 缺 `zh-CN`，`scheduling-ui-cron-origin-proof.png` 缺三语；`/admin/dashboard` 缺图）。

---

## 二、目标信息架构蓝图（14 个顶级菜单，精确对齐目标顺序）

侧边栏由原 17 个散乱顶级分组精简重组为 **14 个清晰、零歧义的顶级菜单**（默认仅第 1 菜单展开，其余折叠；`WIKI-04` 与 `WIKI-16` 合并归位后自然隐退）：

```mermaid
flowchart LR
    M1["1. 项目介绍<br/>(WIKI-01 唯一入口菜单)<br/>总览 + 预设选型 + 快速部署"] --> M2["2. 全功能图文使用教程<br/>(WIKI-03 · 19 篇纯图文)<br/>零基础概念 + 实景截图<br/>为什么有 / 干什么 / 解什么痛点"]
    M2 --> T1["3~10. 平台核心 8 专题<br/>主数据 → 认证与控制台 → 多租户<br/>→ 工作流 → 可靠消息 → 定时任务<br/>→ 统一日志 → 可观测"]
    T1 --> T2["11~12. 底座与工程 2 专题<br/>Common 能力 → Harness+AI+工程事实"]
    T2 --> T3["13~14. 核心业务域 2 专题<br/>ERP 专题（11 服务全栈）<br/>→ 航空货运专题（3+1 服务 87 表）"]
```

### 2.1 全部 14 项顶层菜单精确映射表

| 顶层序号 | 顶层菜单名（zh-CN） | Section ID | 内部二级子分组结构 | 目标定位与内容边界 |
|---:|---|---|---|---|
| **1** | **项目介绍** | `WIKI-01` | ① 项目总览与快速启动（`README`、`wiki/index`、`docker-deployment`）<br/>② 预设选型与组合（`presets-overview`、`preset-quick-selection`、`preset-dependency-matrix` + 6 篇 `preset-*`） | **唯一介绍入口菜单**：5 分钟看懂 Omni-Stack 是什么、怎么选预设、怎么一键 Docker 跑起来 |
| **2** | **全功能图文使用教程** | `WIKI-03` | ① 平台底座与运维监控（`usage-platform`、**新 `usage-workflow`**、**新 `usage-ops-monitor`**）<br/>② 客户与供应链资产（`usage-crm`、`usage-srm`、`usage-procurement`、`usage-asset`）<br/>③ 航空货运订舱（`usage-cargo` 等 5 篇）<br/>④ ERP 核心业财产（`usage-master`、`usage-sales`、`usage-inventory`、`usage-manufacturing`、`usage-finance`）<br/>⑤ 项目与人力协同（`usage-project`、`usage-hr`） | **紧跟项目介绍直接进入！** 全部 19 篇均为纯粹 `article_kind: usage`：只讲零基础概念 + 真实界面截图 + 为什么有/干什么/解决什么问题，零架构代码堆砌，篇尾给“背后原理传送门” |
| **3** | **主数据专题** | `WIKI-15` | ① 零基础入门与业务流 ② 设计思路与四层架构 ③ 枢纽辐射、权限边界与降级防线 | 从 221 行补强至 7 层完备，提炼 `partner-mdm-architecture` 核心设计 |
| **4** | **认证授权专题（统一认证+控制台）** | `WIKI-05` | ① 统一认证中心（原理→设计→架构→协议与登录） ② 云控制台与 RBAC（工作台 4 视角 IA + `omni-base` RBAC/菜单/XSS） ③ 四层架构与数据模型 | 融合原 `WIKI-16`，补齐控制台 RBAC 与 `sys_*` 数据架构 |
| **5** | **多租户和数据隔离专题** | `WIKI-06` | 平铺或 2 子组（入门与四层架构 / 拦截链路、行级权限与后台租户） | 补齐 17 库拦截排除矩阵、各域 `DataPermissionHandler` 与子表继承 ER |
| **6** | **工作审批流专题** | `WIKI-07` | 平铺或 2 子组（入门与四层架构 / 建模、候选人、会签与回写） | 补齐 6 大业务域对接全景、`wf_*` vs Flowable `ACT_*` 数据架构 |
| **7** | **可靠异步消息专题** | `WIKI-12` | 平铺（入门 → 业务流与四层架构 → Outbox → 中继幂等 → 死信恢复 → 新业务接入） | 全面扩充（304L→深度完备），补齐 14 服务事件目录与 `sys_mq_message`/`*_inbox` ER |
| **8** | **分布式定时任务专题** | `WIKI-13` | 平铺（入门 → 业务流与四层架构 → XXL-JOB 内核 → 双轨架构 → 调度与恢复扩展） | 与 `usage-ops-monitor` 职责解耦，补齐系统任务拓扑与双库数据架构 |
| **9** | **统一日志专题** | `WIKI-11` | 平铺（入门 → 业务流与四层架构 → 运行日志链 → 操作/审计日志与脱敏 → 排查与扩展） | 全面重写扩充（252L→深度完备），补齐三轨矩阵、ECS/`sys_oper_log`/`sys_audit_log` 数据架构 |
| **10** | **可观测专题** | `WIKI-10` | 平铺（入门 → 业务流与四层架构 → 指标源码 → W3C 链路 → 告警与 SLO → 接入自检） | 补齐 10 看板业务映射、199xx 管理端口与指标/日志/链路数据模型 |
| **11** | **Common 能力专题** | `WIKI-08` | ① 全景入门与四层架构（**新增总览篇**） ② 10 个公共库深度剖析（`common-core` ~ `common-workflow`） | 解决“有细节无全景”，补齐为何拆 10 库、请求生命周期与 Servlet/WebFlux 红线 |
| **12** | **Harness + AI 专题 + 工程事实** | `WIKI-02` | ① Harness 与 AI 工程方法（含四层架构总览与 `ai/` 体系）<br/>② 脚手架与预设扩展（`guide-scaffold-development`、`custom-preset-tutorial`、`preset-upgrade-guide`、`preset-maintenance`）<br/>③ 平台核心工程事实（`architecture`/`api-contract`/`core-flows`/`backend-patterns`/`frontend-patterns`/ADR 等）<br/>④ 业务域工程事实与设计基线（CRM/SRM/采购/资产/ERP 7 服务/货运/MDM/工作台） | 收编原底部 `engineering` 全部 37 篇工程事实，方法论、脚手架与工程真源一站闭环 |
| **13** | **ERP 专题** | `WIKI-14` | ① 零基础入门与演进（3 篇）<br/>② ERP 全域四层架构（业务/应用/数据/技术架构全景）<br/>③ 客户与供应链资产深度机制（**新增 CRM / SRM / 采购 / 资产 4 篇**）<br/>④ 核心业财与产销人项深度机制（既有 7 篇升级补齐四层视图） | 正式独立激活 `WIKI-14`，覆盖全部 11 个 ERP 与供应链资产服务 |
| **14** | **航空货运专题** | `WIKI-17` | ① 零基础入门与演进（3 篇）<br/>② 航空货运全域四层架构（新增：5 能力域/3+1 服务/87 表 ER/高并发技术栈）<br/>③ 核心引擎深度拆解（三服务与 87 表 / 12 步校验与算价引擎 v2 / 5 面板批复与 120% 分票 / CBA FBL/4 与拉货 / 代理门户与开关） | 对齐 `CARGO-PRICING-2026` 终态（87 表、91 权限、v2 算价与 6 页签诊断） |

> **顶部导航栏（5 频道保持 `browser-check.mjs >= 5` 契约）**：`项目介绍` → `使用教程` → `平台专题`（直达主数据专题） → `工程与 AI`（直达 Harness + AI + 工程事实） → `行业专题`（直达 ERP 专题 / 航空货运专题）。

---

## 三、12 大专题统一 7 层递进内容标准

每一个专题都必须让读者能够 **自顶向下、逐层递进** 阅读，不跳步、不断层：

| 层级 | 核心回答的问题 | 必含可视化/表达要求 |
|---|---|---|
| **L1 零基础入门** | 它是什么？现实生活/企业里类比什么？核心术语大白话怎么讲？ | 至少 1 个生活化/业务类比 + 高频术语人话速查表 |
| **L2 业务流说明** | 一次完整业务怎么从头跑到尾？涉及哪些角色和状态流转？ | Mermaid `flowchart` / `sequenceDiagram` / `stateDiagram-v2` + 真实单据样例 |
| **L3 设计思路** | 传统做法为什么会翻车？有哪些备选方案？为什么 Omni-Stack 选了现在这条路？ | 翻车场景反推 + 方案取舍对比表 |
| **L4 业务架构** | 业务能力全景怎么划分？领域边界（Bounded Context）与角色职责矩阵是什么？ | 业务能力地图 Mermaid + 领域边界/角色权限表 |
| **L5 应用架构** | 拆了哪些微服务/模块？同步调用、异步事件、定时任务、前端工作台怎么协同？ | 服务间通信拓扑 Mermaid + 同步/异步/接口契约表 |
| **L6 数据架构** | 核心表与实体关系（ER）是什么？主外键/租户列/索引/状态机/数据血缘怎么设计？ | Mermaid `erDiagram` 或表归属矩阵 + 不可变/幂等/隔离不变量 |
| **L7 技术架构** | 运行时框架、并发锁、缓存/熔断、安全防线、性能与排障怎么落地？ | 关键执行链路/类协作图 + 真实配置/排障自检清单（注：非 `usage` 篇可按规范引用受检源码） |

---

## 四、10 个 Work Package 总路线图（39 Steps）

| WP | 主题 | Steps | 核心交付物与退出门 |
|---|---|---:|---|
| `WP-W01` | 信息架构重组、菜单收敛与自动化测试对齐 | 4 | 14 项顶层菜单生效、`WIKI-03` 剥离 11 篇 ERP 架构文、4 语 `locales/*.json` + `index` + 测试更新、Docker `omni-frontend` 单版本替换实测 |
| `WP-W02` | 全功能图文使用教程纯化、缺失实操补齐与截图对称修复 | 4 | 17 篇 `usage-*` 去黑话 + 新增 `usage-workflow` / `usage-ops-monitor` + 补齐 4 语截图缺口与 `/admin/dashboard`、4 语同步 + 门禁 + Docker 替换 |
| `WP-W03` | 专题 1（主数据）+ 专题 2（认证授权与控制台）7 层补齐 | 4 | 主数据 7 层重构 + 认证控制台 RBAC & `sys_*` 数据架构补齐、4 语同步 + 门禁 + Docker 替换 |
| `WP-W04` | 专题 3（多租户与数据隔离）+ 专题 4（工作审批流）7 层补齐 | 4 | 17 库拦截矩阵/DataScope ER + 6 域工作流拓扑/`wf_*` vs `ACT_*` 数据架构、4 语同步 + 门禁 + Docker 替换 |
| `WP-W05` | 专题 5（可靠异步消息）+ 专题 6（分布式定时任务）7 层补齐 | 4 | 14 服务 Outbox 目录与表架构 + 全平台 XXL-JOB 执行器拓扑与双库数据架构、4 语同步 + 门禁 + Docker 替换 |
| `WP-W06` | 专题 7（统一日志）+ 专题 8（可观测）7 层补齐 | 4 | 统一日志三轨矩阵与 ECS/审计表架构重写 + 可观测 10 看板/199xx 端口/三支柱数据模型、4 语同步 + 门禁 + Docker 替换 |
| `WP-W07` | 专题 9（Common 能力）+ 专题 10（Harness + AI + 工程事实）补齐 | 3 | Common 能力全景入门与四层架构总览 + Harness/AI 四层架构与 37 篇工程事实收编整合、4 语同步 + 门禁 + Docker 替换 |
| `WP-W08` | 专题 11（ERP 专题）全域四层架构 + 11 业务域深度补齐 | 5 | ERP 全域四层架构 + 新增 CRM/SRM/采购/资产 4 篇深度机制 + 7 篇业财域扩充四层视图、4 语同步 + 门禁 + Docker 替换 |
| `WP-W09` | 专题 12（航空货运专题）四层架构补齐与 87 表运价 v2 对齐 | 4 | 航空货运全域四层架构（87 表 ER/91 权限/v2 算价/6 页签诊断）+ 5 篇引擎文升级对齐、4 语同步 + 门禁 + Docker 替换 |
| `WP-W10` | 全站 4 语终态质量门禁、Playwright 浏览器巡检与单版本收官 | 3 | `docs` + `cli` 全套测试、`browser-check.mjs` 四语 0 错误巡检、`omni-frontend` 单版本替换与 `localhost:3000` 终验 |

---

## 五、高风险约束与防坑清单

1. **`usage-articles.test.mjs` 硬约束**：`WIKI-03` 内所有文档必须全部声明 `article_kind: usage`，且在 4 种语言中禁止出现非 `mermaid` 代码块、`<!-- omni:source -->` 标记或 `/blob/` 源码链接；新迁回 `WIKI-14` 的 ERP 架构篇须调整其 `article_kind`（取消 `usage` 或仅保留在入门篇）以免误伤架构代码片段。
2. **`wiki-site-interface-copy` 审校链硬约束**：修改 `docs/.vitepress/locales/{zh-CN,en-US,ja-JP,ko-KR}.json` 中任意标题/子分组名，必须同步刷新 `docs/docs-manifest.yaml` 中 `wiki-site-interface-copy` 的 SHA-256、5 维度审校证据 JSON 与 `docs/i18n-review-queue.md`。
3. **测试文件同步改造**：`docs/scripts/prepare-site.test.mjs` 存在硬编码数组下标断言（`groups[3]`、`groups[6]`、`groups[15]`）和固定顺序断言，必须在 `WP-W01` 与 `prepare-site.mjs` 同一步同步演进，严禁跳过或注释测试。
4. **源文/译文一致性与四语质量**：严禁在 `en-US` / `ko-KR` 译文中泄露汉字，严禁在 `ja-JP` 中直接复用简体中文词句；所有新增或重写的文章一律走“中文权威源 → 三路并发翻译 → 自动化生成 5 维度审校证据 → `docs:i18n:check` 零漂移校验”闭环。
5. **本地 Docker 单版本铁律**：所有测试、构建、Playwright 巡检与站点运行一律在本地 Docker 中执行，严禁宿主机启动 Vite；每个 WP 完成后单版本就地替换 `omni-frontend:latest`，校验容器运行 Image ID 与最新镜像 ID 严格一致并清理悬空镜像。
