# Omni-Stack

Omni-Stack 是一套基于 Spring Boot 4.0.6、JDK 25 与 Vue 3 构建的企业级微服务脚手架与全栈业务平台。仓库将后端服务、前端控制台、数据库迁移、模块化裁剪工具与四语 Wiki 文档统一维护在一起，既可直接启动完整业务栈体验，也能通过脚手架按预设裁剪出独立可交付的项目工程。

[English](README.en.md) · [日本語](README.jp.md) · [한국어](README.kr.md) · [进入完整 Wiki 文档首页](docs/wiki/index.md)

## 平台概貌与核心能力

打开本地首页无需登录即可浏览四语项目文档；登录后进入云控制台工作台，页面以概览、应用目录、我的审批与个人任务四个视角组织日常操作，并将业务操作台与系统运维看板清晰分流。

![官网免登录四语文档门户实景](docs/images/zh-CN/platform-site-home.png)

![云控制台个人工作台实景](docs/images/zh-CN/platform-workspace.png)

在平台底座方面，系统内置多租户数据隔离、基于角色的菜单权限与行级数据范围控制，支持验证码登录、OAuth2 与 PKCE 单点登录、设备码授权、第三方社交登录、自助注册、安全审计以及三层 XSS 防护。

<!-- omni:modules:workflow -->
审批流程由独立部署的 omni-workflow 服务承载，基于 Flowable 8.0.0 提供可视化 BPMN 建模、双版本发布、动态候选人解析与多人会签能力。
<!-- omni:modules:end -->

<!-- omni:modules:xxl-job -->
定时调度基于 XXL-JOB 3.3.1 建立系统维护任务与个人自助任务双轨机制，既满足后台运维批处理，也允许业务人员在工作台管理自己的定时任务。
<!-- omni:modules:end -->

<!-- omni:modules:crm -->
客户关系管理覆盖线索跟进、客户与联系人维护、商机阶段推进以及赢单转化，为下游销售与订舱提供客户评级与主数据来源。
<!-- omni:modules:end -->

<!-- omni:modules:srm,procurement,asset -->
供应链与资产协同打通供应商准入、独立供应商门户、绩效评估、请购审批、询报价、采购收货到固定资产建卡、领用调拨与处置的完整流程。
<!-- omni:modules:end -->

<!-- omni:modules:master,inventory,finance,sales,manufacturing,project,hr -->
全栈 ERP 业务以 omni-master 主数据中心为枢纽，串联销售履约、多仓多库位与移动加权计价、BOM/MRP 制造执行、财务总账自动过账与三单匹配、项目工时盈利核算以及人力资源与三阶段薪酬交接。跨服务协作采用同步防线与 Outbox 异步幂等收敛模式，避免跨库分布式锁带来的耦合风险。
<!-- omni:modules:end -->

航空货运订舱业务由航班运力（omni-flight，端口 8115）、产品运价（omni-pricing，端口 8116）与舱位订舱（omni-booking，端口 8117）三个微服务协同构成，并配套面向外部货代的独立代理人门户。平台完整覆盖十四天动态排班与舱位池初始化、十二步建单校验与阶梯运价实时试算、五面板吨控批复与无单号配舱分票、四策略混合改单、CBA 装机计划及 FBL/4 报文导出，以及货站拉货补班与次日收益滚动。具体操作步骤见 [航空货运订舱教程](docs/wiki/usage-cargo.md)，底层引擎与表结构设计见 [航空货运工程事实](docs/cargo-booking.md)。

![航空货运五面板批舱作业台实景](docs/images/zh-CN/booking-approve-board.png)

异步通信与运维观测基于 Transactional Outbox、RocketMQ 幂等消费与死信恢复机制保障消息不丢，并可选启用 Prometheus、Grafana、Tempo、Loki、Alloy 与 Alertmanager 组成完整的可观测性栈。脚手架裁剪与代码生成由 tools/omni-cli 负责，按六种预设输出独立交付工程。

技术基线：Spring Boot 4.0.6、JDK 25、Spring Cloud 2025.1.1、Spring Cloud Alibaba 2025.1.0.0、Nacos 3.1.1、MyBatis-Plus 3.5.16、RocketMQ 5.3.2、Flowable 8.0.0、XXL-JOB 3.3.1、Vue 3、TypeScript、Vite 8 与 Element Plus。

## 快速开始（Docker）

本地开发、应用运行与文档站均在 Docker 容器中执行，项目名固定为 omni-stack，默认端口保持固定：

```bash
# 1. 准备本地环境变量（按 docs/docker-deployment.md 填写私有密钥与 Nacos 密码）
cp .env.example .env

# 2. 启动基础核心平台（仅含认证、基础平台、网关与前端）
docker compose --profile core up -d

# 或启动全量业务栈（含工作流、CRM、供应链资产、ERP 与航空货运服务，建议为 Docker 分配 16 GiB 以上内存）
docker compose --profile full up -d
```

全量栈启动后，25 个基础中间件与微服务容器在本地 Docker 中健康运行状态如下：

![本地 Docker 全栈容器运行状态实证](docs/images/zh-CN/evidence-docker-compose-ps.png)

- 控制台与内置文档入口：`http://localhost:3000`（免登录即可阅读四语文档，登录后进入工作台）。
- 独立静态文档站：运行 docker compose -f compose.docs.yaml up -d 后访问 `http://localhost:4173`。
- 更多环境变量、健康检查与预设对比请查阅 [Docker 部署指南](docs/docker-deployment.md) 与 [预设概览与取舍](docs/wiki/presets-overview.md)。

## 项目目录结构

| 目录 | 职责说明 |
|---|---|
| omni-backend/ | Maven 多模块后端工程，包含 18 个业务微服务、统一迁移器与 10 个共享公共库。 |
| omni-frontend/ | Vue 3 与 TypeScript 单应用，承载官网文档门户、云控制台工作台、供应商门户与代理门户。 |
| database/ 与 scripts/sql/seed/ | Liquibase 增量数据库迁移脚本、正式种子数据以及完整性校验断言。 |
| scaffold/ 与 tools/omni-cli/ | 模块依赖目录、六种预设定义以及工程裁剪与代码生成命令行工具。 |
| docker/ 与 compose*.yaml | 各类应用、构建工具与文档站的容器镜像定义与本地编排文件。 |
| observability/ | 可选的指标采集、分布式链路追踪、日志聚合与告警规则配置。 |
| docs/ | 工程事实文档、设计基线、四语 VitePress Wiki 与 [源码入口索引](docs/reference/source-map.md)。 |
| AGENTS.md 与 ai/ | 项目协作规范与共享 AI 技能、提示词及工具适配器，详见 [AI 工具说明](ai/README.md)。 |
| .github/workflows/ | 持续集成质量门定义文件，按容器化方式校验后端、前端、脚手架与文档站。 |

### 后端微服务划分

- 平台底座：omni-gateway 负责统一路由与安全边界，omni-auth 负责认证授权与审计，omni-base 负责字典、定时任务、日志与工作台聚合，omni-db-migrator 负责统一迁移与初始化，配套 10 个公共支撑库。
<!-- omni:modules:workflow -->
- 流程引擎：omni-workflow 提供 BPMN 可视化建模、双版本发布、动态候选解析与多人会签。
<!-- omni:modules:end -->
<!-- omni:modules:crm -->
- 客户与销售管道：omni-crm 承载线索、客户、联系人、商机与跟进活动。
<!-- omni:modules:end -->
<!-- omni:modules:srm,procurement,asset -->
- 供应链与资产：omni-srm 负责供应商管理与门户，omni-procurement 负责采购全链路，omni-asset 负责固定资产台账与处置。
<!-- omni:modules:end -->
<!-- omni:modules:master,inventory,finance,sales,manufacturing,project,hr -->
- 全栈 ERP 核心域：由 omni-master 主数据枢纽协同 omni-sales、omni-inventory、omni-manufacturing、omni-finance、omni-project 与 omni-hr 六大业务服务。
<!-- omni:modules:end -->
- 航空货运订舱域：由 omni-flight（端口 8115，机场航线与动态排班）、omni-pricing（端口 8116，产品政策、阶梯运价与票证号段）和 omni-booking（端口 8117，舱位池、订舱校验、批舱分票、改单、CBA 报文、拉货补班与代理门户）协同构成。

### 预设组合与完整文档

仓库内置六种预设组合：core 仅保留核心底座，workflow 增加审批流程，crm 增加销售管道，supply-chain 覆盖主数据与供应链资产，full 组合平台主要协同域，erp-full 启用全部七大 ERP 业务域，均可通过 tools/omni-cli 裁剪生成独立工程。

<!-- omni:preset-table:start -->
`core` · `crm` · `erp-full` · `full` · `supply-chain` · `workflow`

[完整 Wiki：项目介绍、图文使用、启动与开发](docs/wiki/index.md)
<!-- omni:preset-table:end -->

[Apache License 2.0](LICENSE) · © Wang Baohai
