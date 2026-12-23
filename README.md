# Omni-Stack

基于 Spring Boot 4 + Vue 3 的企业级微服务脚手架与全栈 ERP 平台，内置多租户隔离、RBAC 与数据范围控制、云控制台工作台、业务协同域与模块化脚手架裁剪能力。源码、工程事实、四语图文 Wiki 与 AI 协作规范在同一仓库维护。

[English](README.en.md) · [日本語](README.jp.md) · [한국어](README.kr.md)

## 核心能力与亮点

- **官网直读 Wiki 与云控制台工作台**：免登录阅读四语项目 Wiki；个人工作台采用 4 视角信息架构（概览行动中枢、按域分组应用目录与全局抽屉、懒挂载审批与个人任务）、4 张业务信号卡上限治理，并与系统运维看板分流。
- **多租户与安全底座**：租户隔离、功能权限与行级数据范围；支持验证码登录、OAuth2/PKCE、设备码授权、GitHub/Gitee 社交登录、自助注册、安全审计与三层 XSS 防护。
<!-- omni:modules:workflow -->
- **独立工作流引擎**：基于 Flowable 8.0.0 的 `omni-workflow` 支持 BPMN 可视化建模、双版本发布、动态候选解析、审批与多人会签。
<!-- omni:modules:end -->
<!-- omni:modules:xxl-job -->
- **双轨分布式定时任务**：基于 XXL-JOB 3.3.1 统一管理系统维护任务与个人自助任务。
<!-- omni:modules:end -->
<!-- omni:modules:crm -->
- **CRM 销售管道**：覆盖线索、客户、联系人、商机推进、赢单与跟进回访。
<!-- omni:modules:end -->
<!-- omni:modules:srm,procurement,asset -->
- **SRM → 采购 → 资产协同**：涵盖供应商准入与独立门户、评估风险、请购审批、RFQ 比价、订单收货到固定资产台账、领用调拨与处置闭环。
<!-- omni:modules:end -->
<!-- omni:modules:master,inventory,finance,sales,manufacturing,project,hr -->
- **全栈 7 大 ERP 核心域与业财闭环**：由 `omni-master`（Hub-and-Spoke 主数据权威中心）串联 **销售（Sales）、仓储库存（Inventory）、制造执行（Manufacturing）、财务核算（Finance）、项目管理（Project）与人力资源（HR）**，在无跨库 XA 锁约束下以“同步强防线 + Outbox 异步幂等收敛”实现 O2C、P2P、M2I 与 R2R 闭环（移动加权计价、单据自动过账、三单匹配与期末关账）。
<!-- omni:modules:end -->
- **可靠性与可观测性**：Transactional Outbox、RocketMQ 幂等消费与死信恢复；可选 Prometheus、Grafana、Tempo、Loki、Alloy 与 Alertmanager 可观测栈。
- **模块化脚手架与 AI Harness**：`tools/omni-cli` 按 6 种预设裁剪独立交付工程并生成服务与 CRUD；`AGENTS.md`、`docs/` 与 `ai/` 沉淀精简工程事实、共享 AI 技能与容器验证闭环。

> **技术基线**：Spring Boot 4.0.6 · JDK 25 · Spring Cloud 2025.1.1 · Spring Cloud Alibaba 2025.1.0.0 · Nacos 3.1.1 · MyBatis-Plus 3.5.16 · RocketMQ 5.3.2 · Flowable 8.0.0 · XXL-JOB 3.3.1 · Vue 3 · TypeScript · Vite 8 · Element Plus。

## 快速开始（Docker）

所有本地应用、依赖中间件与文档站均在 Docker 内运行（默认项目名 `omni-stack`，端口固定）：

```bash
# 1. 准备本地环境变量（按 docs/docker-deployment.md 填写私有密钥与 Nacos 密码）
cp .env.example .env

# 2. 启动基础核心平台（轻量，仅含认证、基础平台、网关与前端）
docker compose --profile core up -d

# 或启动仓库全量栈（含工作流、CRM、供应链资产与全栈 7 大 ERP 服务，建议为 Docker 分配 16 GiB+ 内存）
docker compose --profile full up -d
```

- **访问入口**：`http://localhost:3000`（首页免登录直读四语 Wiki，登录后进入个人工作台）。
- **独立文档站**：`docker compose -f compose.docs.yaml up -d`，访问 `http://localhost:4173`。
- 详细部署参数、健康检查与预设选型见 [Docker 部署指南](docs/docker-deployment.md) 与 [预设概览与取舍](docs/wiki/presets-overview.md)。

## 项目结构

| 路径 | 职责与入口 |
|---|---|
| `omni-backend/` | Maven 多模块后端，`omni-backend/pom.xml` 汇总全部微服务与 10 个 `omni-common-*` 共享底座模块。 |
| `omni-frontend/` | Vue 3 + TypeScript 单应用，承载官网 Wiki 门户、云控制台工作台、供应商门户与业务管理界面。 |
| `database/` · `scripts/sql/seed/` | Liquibase 增量迁移位于 `database/changelog/`，正式种子与校验断言由 `database/seed/manifest.yaml` 登记。 |
| `scaffold/` · `tools/omni-cli/` | `scaffold/catalog/modules.yaml` 定义模块依赖，`scaffold/presets/` 定义 6 种预设，CLI 负责生成独立工程、服务与 CRUD。 |
| `docker/` · `compose*.yaml` | 镜像构建文件位于 `docker/`；`compose.yaml` 组合 `infra` / `apps` / `observability`，`compose.docs.yaml` 运行文档站，`compose.tools.yaml` 提供容器构建与验证工具。 |
| `observability/` | 可选的指标、链路、日志采集、仪表盘与告警规则配置。 |
| `docs/` | 工程事实、设计规范、四语 VitePress Wiki 与 [源码入口索引](docs/reference/source-map.md)。 |
| `AGENTS.md` · `ai/` | 项目执行约定与共享 AI 资产规范源（Skill / Prompt / Knowledge 及工具适配器，详见 [AI 工具说明](ai/README.md)）。 |
| `.github/workflows/` | GitHub Actions 质量门 `quality.yml`（容器任务：后端、前端、CLI 契约、文档质量与站点构建）。工作流文件存在不代表已在 GitHub 上执行或通过。 |

### 后端服务与模块

- **平台底座**：`omni-gateway`（统一入口与路由）、`omni-auth`（认证授权与安全审计）、`omni-base`（字典、任务、日志、工作台聚合）、`omni-db-migrator`（统一迁移与种子初始化）及 10 个 `omni-common-*` 共享库。
<!-- omni:modules:workflow -->
- **流程引擎**：`omni-workflow`（BPMN 建模、发布、候选解析、审批与会签）。
<!-- omni:modules:end -->
<!-- omni:modules:crm -->
- **客户与销售管道**：`omni-crm`（线索、客户、联系人、商机与跟进活动）。
<!-- omni:modules:end -->
<!-- omni:modules:srm,procurement,asset -->
- **供应链与资产**：`omni-srm`（供应商与独立门户）、`omni-procurement`（采购全链路）、`omni-asset`（固定资产台账与处置）。
<!-- omni:modules:end -->
<!-- omni:modules:master,inventory,finance,sales,manufacturing,project,hr -->
- **全栈 ERP 核心域**：`omni-master`（主数据枢纽）、`omni-sales`（销售报价与履约）、`omni-inventory`（多仓多库位与移动加权计价）、`omni-manufacturing`（BOM/MRP 与工单成本）、`omni-finance`（总账凭证、三单匹配、银税与月结）、`omni-project`（立项、工时与盈利核算）、`omni-hr`（人事档案、考勤与薪酬交接）。
<!-- omni:modules:end -->

### 预设组合与完整 Wiki

> `core`（最小核心平台）· `workflow`（核心 + 审批）· `crm`（核心 + 销售管道）· `supply-chain`（核心 + 审批 + 主数据/SRM/采购/资产）· `full`（核心 + 工作流 + CRM + 供应链资产与主数据）· `erp-full`（全栈 7 大 ERP 业务域完整组合，支持通过 `tools/omni-cli` 裁剪生成独立工程）。

<!-- omni:preset-table:start -->
`core` · `crm` · `erp-full` · `full` · `supply-chain` · `workflow`

[完整 Wiki：项目介绍、图文使用、启动与开发](docs/wiki/index.md)
<!-- omni:preset-table:end -->

[Apache License 2.0](LICENSE) · © Wang Baohai
