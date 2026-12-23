# Omni-Stack 项目文档

欢迎阅读 Omni-Stack 官方 Wiki。文档按 **5 大频道** 组织：**快速开始**（定位、预设与 Docker 部署）→ **使用教程**（12 篇全栈图文实操）→ **架构与专题**（ERP 业财闭环、主数据 MDM、工作台 IA 与平台底层原理）→ **二次开发**（Harness 方法与脚手架扩展）→ **工程事实**（系统边界、契约与领域规范）。

[English](index.en.md) · [日本語](index.jp.md) · [한국어](index.kr.md) · [项目简介与亮点](../../README.md)

## 按角色快速进入

| 你的目标 | 推荐起步路径 |
|---|---|
| **第一次体验 / 本地启动** | [项目简介与亮点](../../README.md) → [预设概览与取舍](presets-overview.md) → [预设快速选择](../preset-quick-selection.md) → [Docker 部署指南](../docker-deployment.md) |
| **业务顾问 / 产品体验** | [平台与工作台](usage-platform.md) → [CRM](usage-crm.md) / [SRM 门户](usage-srm.md) / [采购](usage-procurement.md) / [资产](usage-asset.md) → [主数据](usage-master.md) → [销售](usage-sales.md) → [库存](usage-inventory.md) → [制造](usage-manufacturing.md) → [财务月结](usage-finance.md) → [项目管理](usage-project.md) / [人力资源](usage-hr.md) |
| **架构师 / 技术深度评估** | [ERP 业财全景](erp-architecture-panorama.md) → [主数据治理 MDM](mdm-why-hub-and-spoke.md) → [云控制台工作台 IA](workspace-ia-evolution.md) → [认证授权](authentication-principles.md) / [多租户](tenancy-principles.md) / [工作流](workflow-principles.md) |
| **开发者 / AI 协作二次开发** | [Harness 是什么与为什么](harness-what-and-why.md) → [二次开发完整走法](harness-secondary-development.md) → [脚手架预设与扩展](../guides/scaffold-development.md) → [系统架构](../architecture.md) & [API 契约](../api-contract.md) |

> 教程中的截图与业务单号均来自真实容器实测，仅作示范；实际运行结果以你的本地环境返回为准。

## 五大频道与章节地图

| 频道 | 章节入口 | 核心内容 |
|---|---|---|
| **1. 快速开始** | [项目简介](../../README.md) · [预设选型与容器部署](presets-overview.md) | 定位与技术基线、6 大预设（`core`~`erp-full`）对比、[依赖矩阵](../preset-dependency-matrix.md)与 [Docker 部署](../docker-deployment.md) |
| **2. 使用教程** | [全功能图文使用教程](usage-platform.md) | 分 4 个业务域子组（平台与工作台 / 客户与供应链 / ERP 核心业财产 / 项目与人力）串联全部 12 篇真实截图实操 |
| **3. 架构与专题（业务）** | [ERP 业财闭环](erp-architecture-panorama.md) · [主数据 MDM](mdm-why-hub-and-spoke.md) · [工作台 IA](workspace-ia-evolution.md) | 无跨库 XA 的业财全景、移动加权计价、自动过账与关账、Hub-and-Spoke 主数据同步、4 视角工作台与 4 卡治理 |
| **3. 架构与专题（底座）** | [认证授权](authentication-principles.md) · [多租户](tenancy-principles.md) · [工作流](workflow-principles.md) · [MQ](mq-principles.md) · [定时任务](distributed-jobs-principles.md) · [日志](logging-principles.md) · [可观测](observability-principles.md) · [Common 库](common-core.md) | 从零原理到框架源码与排障实践，系统讲透安全、隔离、审批、Outbox、XXL-JOB、日志采集、观测告警与 10 个共享库 |
| **4. 二次开发** | [Harness 与二次开发](harness-what-and-why.md) | Harness 思想与实践、完整二次开发小任务演练、[脚手架服务/CRUD 生成](../guides/scaffold-development.md)与 AI 协作规范 |
| **5. 工程事实** | [平台核心事实](../architecture.md) · [业务域事实](../crm.md) | 查表式权威参考：系统边界、API 契约、前后端模式、可观测基线，以及 CRM/SRM/采购/资产与 7 大 ERP 服务事实 |

## 仓库目录职责

| 目录 | 负责什么 | 什么时候进入 |
|---|---|---|
| `omni-backend/` | Spring Boot 微服务与 10 个 `omni-common-*` 共享库 | 看后端实现、鉴权、租户、工作流和全栈 ERP 业务域 |
| `omni-frontend/` | Vue 3 单应用（官网 Wiki、云控制台工作台、业务后台、供应商门户） | 看界面、路由、权限、工作台 IA 与前端测试 |
| `scaffold/` | 模块目录与六种预设的单一事实源 | 选择或裁剪预设、确认模块依赖关系 |
| `database/` | Liquibase 增量迁移与种子断言清单 | 核对表结构、正式种子和迁移状态 |
| `docker/` · `compose*.yaml` | 应用、工具和文档镜像构建与本地编排 | 本地启动、容器构建或部署排障 |
| `docs/` | 事实文档、设计基线、四语 Wiki 与文档质量门 | 查契约、读教程、核对多语言发布状态 |
| `ai/` | 共享 AI 资产的规范源与工具适配器 | 使用或维护 Skill / Prompt / Knowledge 工作流 |
| `tools/` | `omni-cli`、预设生成、文档与质量脚本 | 生成独立预设工程、执行质量门禁或文档检查 |
| `observability/` | 指标、链路、日志和告警配置 | 配置与调试本地可观测栈 |
| `scripts/` | 正式 SQL 种子、受控 fixture 与运维脚本 | 初始化数据或运行受控验证夹具 |

## 仓库关系与工程参考

- **双远端与单一事实源**：源码以 [GitHub](https://github.com/wang-baohai/Omni-Stack) 为 `origin`，[Gitee](https://gitee.com/wang-baohai/Omni-Stack) 为 `gitee` 同步远端。Wiki 正文直接来自本仓库 `docs/`，不维护第二份正文。
- **四语复核基准**：中文是内容基准，其他语言的审校与同步状态以 [文档清单](../docs-manifest.yaml) 为准；站点能够构建不代表译文已完成复核。
- **精确契约查阅**：核对系统边界、请求流转或接口规范时，请直接查阅 [系统架构](../architecture.md)、[核心流程](../core-flows.md) 与 [API 契约](../api-contract.md)。
