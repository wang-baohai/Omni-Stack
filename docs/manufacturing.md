# 制造执行服务（omni-manufacturing）工程事实

## 1. 模块边界与运行属性

| 属性 | 当前值 |
|---|---|
| 服务标识 / 端口 | `omni-manufacturing` / HTTP `8112`（内部治理 `19912`） |
| Java 包 / API 前缀 | `com.omni.manufacturing` / `/api/manufacturing` |
| 数据库 / 租户表前缀 | `omni_manufacturing` / `mfg_`（`sys_mq_message` 不受租户拦截） |
| 必选依赖 | `platform`, `auth`, `base`, `master`, `inventory`, `procurement`, `sales`, `finance` |
| 跨服务交互 | 读取主数据 SKU 映射、销售需求与采购在途供给；通过事件与库存领料/完工入库及财务 WIP 成本结转联动 |
| 审计与安全 | 写端点声明 `@PreAuthorize` + `@OperLog`；接入 `XssConfigProvider` SPI；租户隔离 |

## 2. 核心领域能力与治理契约

- **基础工程数据**：维护多版本物料清单（BOM）、工艺路线与工作中心人工/制造费率（`mfg_work_center_rate`）。
- **MRP 物料需求计划与未映射显式告警**：按销售订单需求、现存可用库存与采购在途供给计算净需求并生成计划单；当某采购物料尚未在 `omni-master` 建立 SKU 映射时，系统不阻塞整个计划运行，但 `ManufacturingPlanServiceImpl` 显式输出 `@Slf4j` `log.warn` 并在 `PlanView.unmappedSupplyWarnings` 中返回清单，前端生产计划页以可关闭 `<el-alert type="warning">` 呈现并直链 `/admin/master/source-mapping`。
- **工单执行与成本归集**：支持从计划下达生产工单，覆盖发料/领料、工序报工、质检完工入库、报废登记，以及工单实际材料/人工/制造费用归集与在制品（WIP）结转财务总账。

## 3. 权限与前端入口

- 权限根：`manufacturing`。
- 前端独立路由页：`manufacturing:overview`（制造概览）、`manufacturing:plan`（生产计划）、`manufacturing:work-order`（生产工单）、`manufacturing:cost`（工单成本与追溯）、`manufacturing:rate`（工作中心费率）。

## 4. 关联文档

- 主数据映射治理见 [主数据治理规范](design/mdm-governance.md)；库存与财务衔接见 [库存服务](inventory.md) 与 [财务服务](finance.md)。
