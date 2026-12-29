# Omni-Stack 航空货运运价功能完整增强实施方案（CARGO-PRICING-2026）

本计划基于对 `D:\工作区\新承运人项目` 中运价双仓最新分支——`LMP_RATE_FUNCTION`（`origin/test` @ `0684470`）与 `LMP_RATE_FRONT`（`origin/dev` @ `dc5686c`，240+ 真实前端文件）的完整通读抽取，结合 Omni-Stack 现有 `omni-pricing`（端口 `8116`）、`omni-booking`（`8117`）、`omni-workflow`（`8103`）与 Vue 3 前端现状，给出一套**多 WP、多 Step、本地 Docker 单版本控制、逐级交接、单测 + WP 集成测 + 端到端全链路通测 + 四语 Wiki 实景采图同步**的可落地增强方案。

## 一、计划文档导航

| 文档 | 核心内容 | 查阅时机 |
|---|---|---|
| [reference-design-extraction.md](reference-design-extraction.md) | `LMP_RATE_FUNCTION` + `LMP_RATE_FRONT` 完整设计抽取、核心算法、数据模型、前端交互与已知缺陷避坑清单 | 理解参考系统原设计与取舍依据 |
| [work-packages.md](work-packages.md) | 9 个工作包（`WP-P01` ~ `WP-P09`）共 38 个 Step 的详细改造范围、单测、WP 集成测与交付证据（`EV-Pxx-Syy`） | 逐 Step 研发实施与验收 |
| [execution-and-gates.md](execution-and-gates.md) | 本地 Docker 单版本控制、就地替换规程、Liquibase/种子校验、三层测试体系、可观测性及四语 Wiki 实景采图门禁 | 每次构建、替换容器、跑测试与收口前 |
| [handoff.md](handoff.md) | 实时状态看板、镜像/迁移版本台账、跨会话恢复清单、逐 Step/WP 标准化交接记录 | 每次 Step/WP 完成或会话交接时必更 |

## 二、现状差距总览（参考仓 vs Omni-Stack 当前 `omni-pricing`）

| 能力域 | 参考仓（`LMP_RATE_*`）完整能力 | Omni-Stack 当前 `omni-pricing` 基线 | 本次增强策略 |
|---|---|---|---|
| 现有前后端契约与 CRUD | 完整 CRUD + 分页 + 权限控制 | 4 个前端页均为只读且存在 **5 处字段/结构不匹配**（Overview KPI 字段错位、Tariff 宽表 vs 行表、Policy/Product/AWB 字段错位、Quota/AWB/Cost 读取 `.records` 失败、缺少 `v-permission`） | **WP-P01 优先彻底修平并补齐 CRUD 闭环** |
| 运价主数据与计费参数 | 可复用分组（含 `EXCLUDE` 排除与引用锁）、重量等级+密度比、ULD 基重、区域精度、30 天三跳汇率、流水号 | 仅静态枚举，无分组/精度/汇率/ULD 基重 | **WP-P02 完整引入（适配 MySQL 8.4 + TenantLine）** |
| 模板与草稿→审批→发布架构 | 二级模板、3 步向导、12 种计价方式、版本 Diff、`RTM_AGREEMENT_*` 草稿经审批发布至 3 表读模型 `RTM_RATES_*` | 单表 `prc_rate_tariff` 直接在线改，无草稿/审批/版本对比 | **WP-P03 落地（审批留 `omni-workflow`，零 Flowable 硬耦合，修复参考前端 `×100` Diff Bug）** |
| TACT / 特货 / 杂费 / 调整 / 指导价 | TACT（SCR/父品名/GCR/M）、特货 N/M 倍数与最低收费、杂费与服务费（`ALL-IN`/排除）、账前/账后/额外费用调整、指导价自动分位数生成 | 均缺失 | **WP-P04 全量落地（含 XXL-JOB 指导价滚动生成）** |
| 核心算价与匹配引擎 | 6 步短路链、多航段拆分与 Add-on 绑定、9 步属性过滤、可配置优先级链（`ZDTH` 就高/`OptimalFlag`/兜底/`AA>AC>CA>CC`）、12 计价方式、零漂移尾差分配、双层缓存、算价追踪与异常队列 | 简单单段线性重量档匹配（`max(毛重, 体积重)`），无杂费/佣金/汇率/多段 Add-on/追踪日志 | **WP-P05 重构为 `RateCalculationEngine v2` + 双层缓存 + 追踪日志 + 异常队列 + 增强试算台** |
| 考核量（协议配额）管理 | 多周期拆分、三口径完成量、总量/航班动态调整、减免/延期审批、未达标违约金规则与记录 | 单表 `prc_agreement_quota` 仅记录月/日已用量，无调整/减免/延期/违约金 | **WP-P06 增强并兼容现有 `booking-domain-event` 消费** |
| Excel 批量与订舱/门户协同 | Excel 导入导出、订舱报价分摊、门户查价 | 无批量导入导出；内部接口仅返回总价与单价，无杂费/佣金/追踪明细 | **WP-P07 引入 `.xlsx` 两阶段预检导入 + 兼容升级 `omni-booking`/代理门户费用明细展示** |
| 外部航司专有耦合 | DM8 补丁、东航 ECM、EOS/ACM/DMS Kafka、旧 FTP 文本、AI 分类、FineReport、Qiankun | MySQL 8.4 + Vue 3 单应用 + 工作台 IA | **明确剔除/留白，不污染 Omni-Stack 平台架构** |

## 三、9 个工作包（WP）总览与依赖关系

```mermaid
flowchart LR
    P01["WP-P01<br/>契约修复与现有 CRUD 闭环<br/>(4 Steps)"] --> P02["WP-P02<br/>运价主数据与计费参数底座<br/>(4 Steps)"]
    P02 --> P03["WP-P03<br/>模板、协议审批与发布读模型<br/>(5 Steps)"]
    P02 --> P04["WP-P04<br/>TACT/特货/杂费/调整/指导价<br/>(5 Steps)"]
    P03 --> P05["WP-P05<br/>算价引擎 v2、双层缓存与追踪<br/>(5 Steps)"]
    P04 --> P05
    P02 --> P06["WP-P06<br/>考核量增强、减免延期与违约金<br/>(4 Steps)"]
    P05 --> P07["WP-P07<br/>Excel 预检导入与订舱/门户协同<br/>(4 Steps)"]
    P06 --> P07
    P07 --> P08["WP-P08<br/>Docker 单版本替换与全流程通测<br/>(3 Steps)"]
    P08 --> P09["WP-P09<br/>四语 Wiki 升级与真实数据采图<br/>(3 Steps)"]
```

| WP 编号 | 名称 | Step 数 | 前置依赖 | 核心交付物 | 关键验收门 |
|---|---|---|---|---|---|
| `WP-P01` | 地基修复与现有 4 页 CRUD 闭环 | 4 | 无 | 统一分页与 DTO 契约、修平 5 处前后端错位、4 页写操作与 `v-permission` | 后端单测 + 前端构建/Lint + Docker 实测 4 页读写正常 |
| `WP-P02` | 运价主数据与计费参数底座 | 4 | `WP-P01` | 迁移 `0003`、分组（含排除与引用锁）/重量等级/ULD 基重/精度/30 天三跳汇率/流水号 + 前端配置页 | MySQL 迁移与种子断言 + 汇率/精度单测 + WP 集成测 |
| `WP-P03` | 模板、协议审批与发布读模型 | 5 | `WP-P02` | 迁移 `0004`、二级模板、草稿→`omni-workflow` 审批→3 表发布读模型、3 步向导、动态计价矩阵与精确 Diff | 审批发布事务 IT + 矩阵编辑器/Diff 前端测试 |
| `WP-P04` | TACT、特货、杂费、调整与指导价 | 5 | `WP-P02` | 迁移 `0005`、TACT/特货系数/杂费与服务费/账前账后调整/指导价与 `guideGenerateJobHandler` + 规则配置页 | XXL-JOB 指导价生成 IT + 杂费/调整 CRUD 与审批 IT |
| `WP-P05` | 核心算价引擎 v2、票面开关、缓存与追踪 | 6 | `WP-P03`, `WP-P04` | 迁移 `0006`、6 步短路链、多段 Add-on、9 步过滤、`AddUpUtil`、动态优先级、全计价器、国内票面动态开关、双层缓存、6 页签诊断器与异常队列 | 覆盖全部计价公式/TACT 期次与佣金/票面开关/汇率/杂费的黄金用例单测 + MySQL/Redis 集成测 |
| `WP-P06` | 考核量增强、减免延期与违约金 | 4 | `WP-P02` | 迁移 `0007`、多周期拆分、三口径完成追踪、动态航班/总量调整、减免延期审批、违约金引擎与 2 个 XXL-JOB | 订舱事件扣减→调整→违约金结算闭环 IT |
| `WP-P07` | Excel 预检导入与订舱/门户协同 | 4 | `WP-P05`, `WP-P06` | EasyExcel `.xlsx` 两阶段预检导入、`InternalPricingController` 兼容扩展、`omni-booking` 费用回写/5 面板收益/代理门户明细试算 | 跨服务 Feign 契约测试 + 批量导入行级报错 IT |
| `WP-P08` | Docker 单版本替换与整体业务通测 | 3 | `WP-P07` | `omni-db-migrator` → `omni-pricing` → `omni-booking` → `omni-frontend` 单版本替换、全流程 Playwright + API 端到端通测、安全/租户/可观测验收 | 全业务流 0 失败 + 镜像 ID 校验 + Prometheus/Loki 验证 |
| `WP-P09` | 四语 Wiki 同步与真实业务截图 | 3 | `WP-P08` | 真实 Docker 4 语 `1440×900` 业务截图、易读入门/实操/引擎/工程事实四语更新、5 维审校证据、全站门禁与前端镜像刷新 | `docs` 单测 + `docs:screenshots:check` + `docs:quality` + `test:quality-gates` + VitePress 构建与浏览器巡检 |

## 四、核心架构红线（贯穿所有 WP）

1. **零 Flowable 侵入 `omni-pricing`**：所有协议/调整/减免审批运行时保留在 `omni-workflow`（8103），`omni-pricing` 仅通过 Outbox 与 `workflow-domain-event` 异步回调执行发布/驳回。
2. **多租户与安全隔离**：`PricingTenantTablePolicy` 严格覆盖所有新增 `prc_*` 表并排除 `sys_mq_message`；外部写端点全量声明 `@PreAuthorize` + `@OperLog` + `XssConfigProvider`；内部 `/api/internal/pricing/**` 继续受 Gateway 404 屏蔽与 `X-Internal-Token` + `X-Tenant-Id` 双重守卫。
3. **高精度金额与字符串契约**：数据库金额/单价/重量统一 `DECIMAL`，JSON 金额/单价/高精度重量沿用十进制字符串（`Jackson2/3DecimalStringDeserializer`）并由 `prc_area_precision` 控制修约精度。
4. **本地 Docker 单版本控制**：所有编译、单测、迁移、运行时验证、Playwright 采图与 Wiki 构建一律在本地 Docker（`omni-stack` / `omni-stack-tools`）完成，禁止在宿主机启动 Spring Boot 或 Vite。
5. **每步必交接、每层必验证**：每个 Step 必须通过单元测试并登记交接账本；每个 WP 必须通过真实 MySQL/Redis/跨服务集成测试并产出 `EV-Pxx-Syy` 证据；全部 WP 完成后必须执行端到端整体业务流程通测，最后再采集真实业务数据截图同步四语 Wiki。
