# erp-full 预设：全栈 7 大 ERP 业务域与平台完整能力

> 一句话看懂本文：erp-full 是 Omni-Stack 面向全栈企业级 ERP 场景的完整组合，在 full 预设（核心平台、工作流、CRM、SRM、采购、资产、主数据）的基础上，一次性拉起库存（Inventory）、财务核算（Finance）、销售管理（Sales）、生产制造（Manufacturing）、项目管理（Project）与人力资源（HR），打通“主数据治理 → 采销产供链 → 财务总账与月结”全链路闭环。

## 它适合谁

- 需要端到端运行 O2C（从销售报价到收款）、P2P（从请购采购到付款）、M2I（从生产排程到完工入库） 与 R2R（自动凭证与期末关账） 完整闭环的企业或团队。
- 需要在一套环境内验证跨领域主数据（物料、往来单位、仓库、科目、法人主体）同步与多租户数据权限隔离的架构师与实施顾问。
- 需要完整体验 5 大业务域、16 个应用、以及个人工作台 4 视角云控制台的开发者。

::: warning 什么时候不应该选 erp-full？
如果宿主机可用内存不足 16 GiB，或者你只想先跑通登录、RBAC 和工作流，请优先选择 [core 预设](preset-core.md) 或 [workflow 预设](preset-workflow.md)；如果只需要供应链（SRM/采购/资产）而不需要制造、财务与人力，[supply-chain 预设](preset-supply-chain.md) 或 [full 预设](preset-full.md) 更轻量。
:::

## 从 15 个显式模块到 21 个闭包模块

scaffold/presets/erp-full.yaml 声明了 15 个显式模块：

```text
crm, asset, master, inventory, finance, sales, manufacturing, project, hr, gateway, mysql, redis, nacos, rocketmq, xxl-job
```

经 scaffold/catalog/modules.yaml 依赖解析后，实际闭包包含 21 个模块：

```text
platform, auth, base, workflow, crm, srm, master, procurement, asset, nacos, xxl-job, gateway, mysql, redis, rocketmq, inventory, finance, sales, manufacturing, project, hr
```

依赖拓扑一目了然：

```mermaid
flowchart LR
    CORE["基础底座<br/>auth · base · gateway"] --> MDM["master (8108)<br/>主数据枢纽"]
    CORE --> WF["workflow (8103)<br/>审批引擎"]
    CORE --> CRM["crm (8104)<br/>客户与商机"]
    MDM --> SALES["sales (8111)"]
    CRM --> SALES
    MDM --> INV["inventory (8109)"]
    SALES --> INV
    MDM --> PROC["srm / procurement / asset<br/>(8105–8107)"]
    MDM --> MFG["manufacturing (8112)"]
    PROC --> MFG
    INV --> MFG
    MDM --> FIN["finance (8110)"]
    WF --> HR["hr (8114)"]
    CORE --> PROJ["project (8113)"]
    SALES --> FIN
    INV --> FIN
    PROC --> FIN
```

## 实际服务与端口一览

21 个闭包模块对应 23 个 Compose 服务（15 个后端微服务、1 个前端、1 个一次性迁移器 omni-db-migrator 及 6 个基础设施容器），后端容器内部监听端口为 8080，宿主机默认映射端口如下（浏览器统一通过前端 `http://localhost:3000` 经 omni-gateway 访问）：

| 服务 | 来源模块 | 宿主机默认端口 | 核心职责 |
| --- | --- | --- | --- |
| omni-db-migrator | platform | —（一次性退出） | 16 个数据库目标的 Liquibase 结构迁移与种子初始化 |
| omni-frontend | platform | 3000 | Vue 3 云控制台工作台与全模块界面 |
| omni-auth / omni-base / omni-gateway | auth / base / gateway | 8100 / 8101 / 8102 | 认证鉴权、RBAC、字典、统一网关 |
| omni-workflow | workflow | 8103 | Flowable BPMN 审批运行时 |
| omni-crm / omni-srm | crm / srm | 8104 / 8105 | 客户销售管道与供应商门户 |
| omni-procurement / omni-asset | procurement / asset | 8106 / 8107 | 采购全链路与固定资产台账 |
| omni-master | master | 8108 | 主数据治理（法人、物料、往来单位、仓库、科目、币种税率） |
| omni-inventory | inventory | 8109 | 多仓多库位库存、出入库单据、移动加权计价与盘点 |
| omni-finance | finance | 8110 | 凭证总账、应收应付、银行对账、自动过账与期末关账 |
| omni-sales | sales | 8111 | 销售报价、销售订单、发货出库与应收联动 |
| omni-manufacturing | manufacturing | 8112 | BOM、工作中心、MRP 运算与车间生产工单 |
| omni-project | project | 8113 | 项目立项、WBS 任务拆解、工时填报与预算控制 |
| omni-hr | hr | 8114 | 员工档案、组织岗位、考勤排班与薪酬计算 |
| 基础设施栈 | mysql / redis / nacos / rocketmq / xxl-job | 3306 / 6379 / 8848 / 19876 / 18080 | 数据存储、缓存、注册配置、可靠消息（namesrv+broker）与分布式调度 |

各业务服务按独立数据库隔离部署，由 MigrationTargetCatalog 统一管理全部数据库目标与 Transactional Outbox 接入拓扑：

![MigrationTargetCatalog 中的数据库目标与 Outbox 服务拓扑](../images/zh-CN/evidence-erp-outbox-topology.png)

## 收益与资源预算

- 资源提示：根据 scaffold/catalog/modules.yaml 的 resourceHints 算术汇总，erp-full 的最低内存提示为 10880 MB、建议内存为 17152 MB（见 [预设依赖矩阵](../preset-dependency-matrix.md)）。实际运行建议为 Docker Desktop 分配至少 16–20 GiB 内存。
- 核心收益：全栈 7 大 ERP 服务共用同一套租户隔离、数据权限、Transactional Outbox 可靠消息与主数据同步枢纽，开箱即可演练端到端企业级业财闭环。

## 在 Docker 中启动与验证

所有服务与工具均通过容器启动，不在宿主机直接运行后端或前端开发服务器：

```bash
# 1. 启动全栈 7 大 ERP 服务（确保 .env 已按 docs/docker-deployment.md 配置私有密码与密钥）
docker compose --profile erp-full up -d

# 2. 或通过仓库 CLI 按 erp-full 预设启动源码子集
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- dev up --preset erp-full --project-name omni-stack

# 3. 检查全部服务健康状态
docker compose ps
```

容器全部就绪后，docker compose ps 中全栈应用与基础设施容器均显示为健康状态，如下图所示：

![全栈 Docker Compose 服务健康检查输出](../images/zh-CN/evidence-docker-compose-ps.png)

::: tip 下一步阅读
- 想边看截图边把 7 大 ERP 模块从头到尾跑一遍？直接进入 [主数据治理使用教程](usage-master.md) → [销售管理](usage-sales.md) → [库存管理](usage-inventory.md) → [生产制造](usage-manufacturing.md) → [财务核算](usage-finance.md) → [项目管理](usage-project.md) → [人力资源](usage-hr.md)。
- 想深入理解背后的业财集成架构？阅读 [全栈 ERP 业财一体化架构全景](erp-architecture-panorama.md)。
:::
