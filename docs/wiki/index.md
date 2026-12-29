# Omni-Stack 项目文档

欢迎阅读 Omni-Stack 官方 Wiki。全站按**从入门体验到架构深挖**的自然顺序组织为 **14 个顶层菜单**：先通过唯一的「项目介绍」快速了解平台、挑选预设并容器启动，紧接着直接进入「全功能图文使用教程」看懂每一项功能解决什么痛点，随后按由底座到业务的精确顺序深入 **12 大专题**（每大专题均沿“零基础入门 → 业务流 → 设计思路 → 业务/应用/数据/技术四层架构”递进）。

[English](index.en.md) · [日本語](index.jp.md) · [한국어](index.kr.md) · [项目简介与亮点](../../README.md)

![云控制台工作台概览与业务应用目录入口](../images/zh-CN/platform-workspace.png)

## 按角色快速进入

| 阅读目标 | 推荐起步路径 |
|---|---|
| 首次体验与本地启动 | [项目简介与亮点](../../README.md) -> [预设概览与取舍](presets-overview.md) -> [Docker 部署指南](../docker-deployment.md) |
| 业务顾问与产品实操 | [平台与工作台](usage-platform.md) -> [CRM](usage-crm.md) / [SRM 门户](usage-srm.md) / [采购](usage-procurement.md) / [资产](usage-asset.md) -> [航空货运订舱（5 篇图文实操）](usage-cargo.md) -> [ERP 核心业财产（7 篇图文实操）](usage-master.md) |
| 架构师与平台研发 | [主数据专题](mdm-why-hub-and-spoke.md) -> [认证授权与控制台](authentication-principles.md) -> [多租户](tenancy-principles.md) -> [工作审批流](workflow-principles.md) -> [可靠异步消息](mq-principles.md) -> [分布式定时任务](distributed-jobs-principles.md) -> [统一日志](logging-principles.md) -> [可观测](observability-principles.md) -> [Common 能力](common-core.md) |
| AI 工程与行业深挖 | [Harness + AI + 工程事实](harness-what-and-why.md) -> [系统架构](../architecture.md) -> [ERP 专题](erp-fundamentals-basics.md) -> [航空货运专题](cargo-fundamentals-basics.md) |

> 教程中的界面截图与业务单号均采集自真实 Docker 运行环境，仅作操作示范；实际单号与界面数据以你的本地环境为准。

## 全站 14 项顶层菜单地图

| 序号 | 顶层菜单 | 入口直达 | 核心内容定位 |
|---:|---|---|---|
| 1 | 项目介绍 | [项目简介](../../README.md) · [预设概览](presets-overview.md) · [Docker 部署](../docker-deployment.md) | 唯一介绍入口：平台定位、六大预设选型与一键本地容器启动 |
| 2 | 全功能图文使用教程 | [平台与工作台](usage-platform.md) · [航空货运](usage-cargo.md) · [主数据与 ERP](usage-master.md) | 紧跟项目介绍直接进入：零基础概念 + 真实界面截图，讲清为什么有、干什么、解决什么问题 |
| 3 | 专题 1：主数据专题 | [主数据枢纽辐射架构](mdm-why-hub-and-spoke.md) | 客商/SKU/法人/参照数据治理、三层权威边界、Outbox+Inbox 收敛与防漂移 |
| 4 | 专题 2：认证授权专题（统一认证+控制台） | [认证与授权入门](authentication-principles.md) · [工作台 4 视角 IA](workspace-ia-evolution.md) | OAuth2/PKCE/SSO/社交/门户认证体系 + 云控制台工作台 IA 与 RBAC 治理 |
| 5 | 专题 3：多租户和数据隔离专题 | [多租户入门与隔离](tenancy-principles.md) | 共享库多租户、`TenantLine` 拦截、行级数据范围控制与异步/任务租户边界 |
| 6 | 专题 4：工作审批流专题 | [审批工作流入门](workflow-principles.md) | Flowable 引擎原理、双版本发布、候选人解析、多人会签与异步结果回写 |
| 7 | 专题 5：可靠异步消息专题 | [可靠异步消息入门](mq-principles.md) | Transactional Outbox 模式、RocketMQ 投递中继、指数退避、幂等消费与死信恢复 |
| 8 | 专题 6：分布式定时任务专题 | [分布式调度入门](distributed-jobs-principles.md) | XXL-JOB 内核原理、系统任务与个人任务双轨架构、失败恢复与任务扩展 |
| 9 | 专题 7：统一日志专题 | [三类日志区分](logging-principles.md) | 运行日志/操作日志/安全审计三轨治理、ECS 采集链路、差异脱敏与故障排查 |
| 10 | 专题 8：可观测专题 | [可观测性入门](observability-principles.md) | 指标/链路/日志三支柱栈、W3C 链路关联、10 看板体系、告警规则与 SLO 目标 |
| 11 | 专题 9：Common 能力专题 | [common-core 契约与 SPI](common-core.md) | 10 个公共支撑库职责分层、Servlet vs WebFlux 边界与自动装配扩展 |
| 12 | 专题 10：Harness + AI 专题 + 工程事实 | [Harness 工程方法](harness-what-and-why.md) · [系统架构](../architecture.md) · [API 契约](../api-contract.md) | Harness 与 AI 协作、脚手架预设扩展，以及全部平台与业务域权威工程事实查表 |
| 13 | 专题 11：ERP 专题 | [ERP 零基础入门](erp-fundamentals-basics.md) · [ERP 全景架构](erp-architecture-panorama.md) | 从四流合一入门到全栈业财闭环、销售/库存/制造/总账/往来/项目/人力深度机制 |
| 14 | 专题 12：航空货运专题 | [航空货运零基础入门](cargo-fundamentals-basics.md) · [三服务与算价引擎](cargo-architecture-three-services.md) | 运力排班、12 步校验与算价引擎 v2、5 面板批复与 120% 分票、CBA FBL/4 与拉货补班 |

## 仓库目录职责

| 目录 | 职责范围 | 查阅时机 |
|---|---|---|
| omni-backend/ | Spring Boot 微服务与十个共享公共库 | 查看后端实现、鉴权、多租户、工作流与全栈业务域 |
| omni-frontend/ | Vue 3 单应用（官网文档门户、云控制台工作台与各类业务界面） | 查看页面组件、路由权限、工作台信息架构与前端测试 |
| scaffold/ | 模块依赖目录与六种预设的单一事实源 | 选择或裁剪预设、核对模块依赖关系 |
| database/ | Liquibase 增量迁移与种子校验断言清单 | 核对数据库表结构、正式种子和迁移状态 |
| docker/ 与 compose*.yaml | 应用、构建工具和文档镜像的构建与本地编排 | 本地启动、容器构建或部署排障 |
| docs/ | 工程事实文档、设计基线、四语 Wiki 与文档质量门 | 查阅契约、阅读教程、核对多语言发布状态 |
| ai/ | 共享 AI 资产规范源与工具适配器 | 使用或维护技能、提示词与知识工作流 |
| tools/ | omni-cli 裁剪工具、预设生成与文档质量校验脚本 | 生成独立预设工程、执行质量门禁或文档检查 |
| observability/ | 指标、链路追踪、日志采集与告警规则配置 | 配置与调试本地可观测性组件 |
| scripts/ | 正式 SQL 种子、受控采图夹具与运维脚本 | 初始化演示数据或运行验证夹具 |

## 仓库关系与维护基准

- 单一事实源：代码以 [GitHub](https://github.com/wang-baohai/Omni-Stack) 为主远端，[Gitee](https://gitee.com/wang-baohai/Omni-Stack) 保持同步。Wiki 页面内容直接来源于仓库 docs/ 目录，不额外维护副本。
- 四语同步口径：中文为权威基准版本，英、日、韩三语的审校与同步状态统一登记在 [文档清单](../docs-manifest.yaml) 中。
- 精确契约核对：排查系统边界、接口字段或请求链路时，请直接参考 [系统架构](../architecture.md)、[核心流程](../core-flows.md) 与 [API 契约](../api-contract.md)。
