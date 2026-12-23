# 制造执行服务（omni-manufacturing）工程事实

## 1. 模块边界与运行属性

| 属性 | 当前值 |
|---|---|
| 服务标识 / 端口 | `omni-manufacturing` / HTTP `8112`（内部治理 `19912`） |
| Java 包 / API 前缀 | `com.omni.manufacturing` / `/api/manufacturing` |
| 数据库 / 租户表前缀 | `omni_manufacturing` / **`manufacturing_`**（全部 17 张业务表均使用 `manufacturing_` 前缀，非 `mfg_`） |
| 必选依赖 / 可选模块 | `platform`, `auth`, `base`, `master`, `inventory`, `procurement` / 可选 `finance`, `sales` |
| 跨服务与 MQ 边界 | **零 MQ / 零 `sys_mq_message` / 零 Outbox**；全部跨服务协作（读取主数据 SKU 映射、拉取采购在途供给 `InternalOpenSupplyController`、调用库存领料/完工入库及调用财务 WIP 工序/报废过账）均为**同步 OpenFeign** |
| 审计与安全 | 写端点声明 `@PreAuthorize`；接入 `XssConfigProvider` SPI；启用 `TenantLine`（`manufacturing_*`），**`omni.service.data-scope.enabled=false`**；**当前未引入 `omni-common-operlog`（零 `@OperLog`）** |

## 2. 核心领域能力与治理契约

- **基础工程数据（前后端边界）**：维护多版本物料清单（BOM）、工艺路线与工作中心人工/制造费率（`manufacturing_work_center_rate`）；其中 **BOM 维护与工单退料当前仅提供后端 API**，前端界面聚焦制造概览、生产计划、生产工单、工单成本与工作中心费率。
- **MRP 物料需求计划与未映射兜底告警**：按销售需求、现存可用库存与采购在途供给计算净需求并生成计划单。当采购在途物料尚未在 `omni-master` 建立 SKU 映射时，系统**不会跳过该条在途供给**，而是退化按 `(materialCode, unit)` 兜底匹配，同时 `ManufacturingPlanServiceImpl` 输出 `log.warn` 并在 `PlanView.unmappedSupplyWarnings` 返回告警清单（注意：告警横幅仅随当次响应返回，不落库，页面刷新即消失）。
- **工单执行、报工单位与独立质检**：
  - 覆盖发料/领料、工序报工（**工时录入单位为分钟**）、质检完工入库、报废登记；
  - 支持独立制造质检试点开关 `OMNI_INDEPENDENT_MANUFACTURING_QUALITY_TENANT_ID`，开启租户强制校验完工质检操作人与工单操作人职责分离（`same_actor` / `actor_unverified` 拒绝并计入 `omni_manufacturing_quality_decisions_total`）。
- **WIP 双口径归集与 `voucherId` 适用范围**：
  - 成本事件分 4 类：`MATERIAL`（发料）、`OPERATION`（工序报工人工/制造费）、`SCRAP`（报废）与 `COMPLETION`（完工入库），按 WIP 双口径归集，工序/报废财务过账失败时阻塞并留痕待恢复；
  - **仅 `OPERATION` 与 `SCRAP` 事件回写财务凭证号 `voucherId`**，`MATERIAL` 与 `COMPLETION` 的 `voucherId` 恒为 `null`（相关存货凭证由库存服务过账生成），且前端工单成本页中 `voucherId` 为纯文本展示，不提供点击直链跳转。

## 3. 权限与前端入口

- 权限根：`manufacturing`。
- 前端独立路由页：`manufacturing:overview`（制造执行）、`manufacturing:plan`（生产计划）、`manufacturing:work-order`（生产工单）、`manufacturing:cost`（工单成本与追溯）、`manufacturing:rate`（工作中心费率）。

## 4. 关联文档

- 业财协同机制见 [制造、项目与人力业财协同](wiki/erp-mfg-project-hr-integration.md)；日常界面操作见 [生产制造使用教程](wiki/usage-manufacturing.md)；库存与财务衔接见 [库存服务](inventory.md) 与 [财务服务](finance.md)。
