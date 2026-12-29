# 采购全链路（P2P）架构、聚合权限与跨服务边界

采购执行（Procure-to-Pay，简称 P2P）是企业花钱最集中的链路：一旦请购未经按金额路由审批、询价未做比价定点、或收货与质检由同一人左手倒右手，企业就会面临预算失控、围标串通与账实不符。

本文作为 **ERP 专题（WIKI-14）** 中采购执行域的深度架构篇，按 **L1–L7** 拆解 `omni-procurement`（8106）如何承接 **SRM 供应商底座**、**Workflow 审批引擎**，并向下游 **库存（`omni-inventory`）、资产（`omni-asset`）与财务（`omni-finance`）** 干净地交接每一张单据。

---

## 一、L1–L3 概念定位、端到端 P2P 业务流与职责边界

### 1.1 采购全链路 7 个核心环节

```mermaid
flowchart LR
    M["1. 物料与品类目录<br/>proc_material / category"] --> REQ["2. 请购申请<br/>proc_requisition (requester_*)"]
    REQ -->|"按品类+金额路由"| WF["3. 审批流<br/>omni-workflow (8103)"]
    WF -->|"APPROVED 回写"| RFQ["4. 询价与比价<br/>proc_rfq + SRM 门户报价"]
    RFQ -->|"定点授标 / 或直采"| PO["5. 采购订单<br/>proc_purchase_order (owner_*)"]
    PO --> GR["6. 收货与独立质检<br/>proc_goods_receipt (SoD 回避)"]
    GR -->|"Outbox 事件"| INV["7A. 库存入库<br/>omni-inventory"]
    GR -->|"PASS + assetManaged"| AST["7B. 固定资产建卡<br/>omni-asset"]
    GR -->|"三单匹配源单"| FIN["7C. 应付暂估与结算<br/>omni-finance"]
```

### 1.2 清晰的跨服务设计取舍

| 环节 | 唯一权威服务 | 为什么不塞进 `omni-procurement`？ |
|---|---|---|
| 供应商资质与门户报价 | `omni-srm`（8105） | 供应商准入、绩效与风险评分是独立治理闭环，采购只查 `APPROVED` 供应商并同步报价快照 |
| 审批模型与运行实例 | `omni-workflow`（8103） | 严禁把 Flowable 嵌入采购库；采购按 `proc_approval_route` 路由出模型版本，经内部 API 幂等发起并消费完成事件 |
| 实物库存移动加权成本 | `omni-inventory`（8109） | 收货确认后通过事件驱动仓储入库与成本重算，采购不直接维护库存结存 |
| 固定资产实物卡片 | `omni-asset`（8107） | 仅对 `qualityStatus=PASS && assetManaged=true` 且正整数数量的收货行触发建卡，保持资产台账独立 |
| 三单匹配、发票与付款 | `omni-finance`（8110） | PO + 收货单 + 发票三单校验及财务过账归总账与往来域统一把控 |

---

## 二、L4 业务架构：聚合能力矩阵与独立质检 SoD 防线

| 聚合模块 | 核心业务能力 | 关键合规与风控特性 |
|---|---|---|
| **配置与路由（Config & Route）** | 租户默认币种、按品类 + 金额阶梯匹配审批模型 | 租户共享配置，支持不同品类/金额自动走不同审批流 |
| **物料目录（Material）** | 多级物料品类树、SKU/物料属性、`assetManaged` 资产标识 | 租户共享，与 `omni-master` 主数据参照对齐 |
| **请购申请（Requisition）** | 需求部门发起请购、明细行、关联工作流启动与重试监控 | 以 **申请人（`requester_*`）** 作为行级数据权限依据 |
| **询价与比价（RFQ）** | 邀请多家 `APPROVED` 供应商、聚合 SRM 门户报价、比价定点 | 锁定报价快照与明细，支持按行拆分或整单定点生成 PO |
| **采购订单与合同（PO & Contract）** | 正常定点下单、直采下单、框架合同、期初未结采购导入、关单与退货换货补单 | 价格与税率快照冻结，支持后续财务三单匹配核对 |
| **收货与独立质检（Goods Receipt）** | 订单收货、独立质检判定（`PASS / REJECTED`）、退货联动 | **职责分离（SoD）**：收货确认人与独立质检判定人严禁为同一账号（违者拒绝并记录 `omni_procurement_receipt_quality_denials_total` 指标） |

---

## 三、L5 应用架构：同步校验 × 异步解耦协作拓扑

```mermaid
flowchart TB
    UI["omni-frontend<br/>views/procurement/**"] --> GW["omni-gateway :8102"]
    GW -->|"/api/procurement/**"| PROC["omni-procurement :8106<br/>管理口 19906 · 执行器 9906"]

    PROC -->|"OpenFeign 身份/DataScope"| Auth["omni-auth :8100"]
    PROC -->|"OpenFeign 供应商/报价"| SRM["omni-srm :8105"]
    PROC -->|"OpenFeign 法人/物料参照"| Master["omni-master :8108"]
    PROC -->|"OpenFeign 幂等启动审批"| WF["omni-workflow :8103"]

    PROC --> DB[("omni_procurement MySQL")]
    PROC --> Outbox["sys_mq_message<br/>(mqRelayHandler 投递)"] --> MQ["RocketMQ"]

    WF -->|"workflow.process.completed.v1"| MQ
    MQ -->|"proc_event_inbox 幂等消费"| PROC
    MQ -->|"合格资产收货事件"| AST["omni-asset :8107"]
    MQ -->|"收货质检入库事件"| INV["omni-inventory :8109"]
    FIN["omni-finance :8110"] -->|"三单匹配 / 税务快照核对"| PROC
```

---

## 四、L6 数据架构：核心单据链 ER 模型与聚合级权限列映射

```mermaid
erDiagram
    proc_material_category ||--o{ proc_material : "categorizes"
    proc_approval_route ||--o{ proc_requisition : "routes_model"
    proc_requisition ||--o{ proc_requisition_line : "has_lines"
    proc_requisition ||--o{ proc_rfq : "triggers_rfq"
    proc_rfq ||--o{ proc_rfq_line : "rfq_lines"
    proc_rfq ||--o{ proc_rfq_supplier : "invites_vendors"
    proc_rfq ||--o| proc_purchase_order : "awards_po"
    proc_purchase_order ||--o{ proc_purchase_order_line : "po_lines"
    proc_purchase_order ||--o{ proc_goods_receipt : "receives"
    proc_goods_receipt ||--o{ proc_goods_receipt_line : "gr_lines"

    proc_requisition {
        bigint id PK
        bigint tenant_id
        varchar req_no UK
        bigint requester_user_id "SELF 范围列"
        bigint requester_unit_id "DEPT 范围列"
        varchar status
        int version
    }
    proc_purchase_order {
        bigint id PK
        bigint tenant_id
        varchar po_no UK
        bigint supplier_id
        bigint owner_user_id "SELF 范围列"
        bigint owner_unit_id "DEPT 范围列"
        decimal total_amount
        varchar status
        int version
    }
    proc_goods_receipt_line {
        bigint id PK
        bigint tenant_id
        bigint gr_id FK
        bigint po_line_id FK
        varchar quality_status "PENDING/PASS/REJECTED"
        tinyint asset_managed "1=触发资产建卡"
        decimal received_qty
    }
```

### 聚合特定的行级 DataScope 映射（核心特色）

不同于 CRM 全表一律使用 `owner_*`，采购域内不同单据的“业务归属语义”完全不同，因此 `ProcurementDataPermissionHandler` 采用 **聚合差异化列映射**：

| 表 / 聚合 | 行级数据权限列映射 | 说明 |
|---|---|---|
| `proc_requisition`（请购单） | **`requester_user_id` / `requester_unit_id`** | 需求部门普通员工看到的是“自己提的请购” |
| `proc_rfq`、`proc_purchase_order`、`proc_goods_receipt` | **`owner_user_id` / `owner_unit_id`** | 采购执行员看到的是“自己负责采购/跟单的询价、订单与收货” |
| 各单据明细行（`*_line` / `proc_rfq_supplier`） | **经主聚合根继承** | 不在明细表冗余 owner 列，确保主子表可见性 100% 一致 |
| 物料、品类、审批路由、租户配置 | **仅 `TenantLine`（租户共享）** | 全公司共用统一物料与审批规则目录 |
| `sys_mq_message` | **排除 `TenantLine` 与 `DataPermission`** | 保障跨租户 Outbox 异步中继正常投递 |

---

## 五、L7 技术架构：零 Flowable 守卫、事件补偿与可观测指标

1. **零 Flowable 依赖红线**：`omni-procurement/pom.xml` 严禁引入 `omni-common-workflow` 或 Flowable 依赖；流程启动失败时由受控重试机制记录指标 `omni_procurement_workflow_start_retries_total`。
2. **双路兜底保证资产不漏卡**：收货质检通过后，主路径通过 Outbox 发布可靠事件通知 `omni-asset` 建卡；同时保留受控内部候选接口供 `omni-asset` 在极端历史场景下执行幂等对账补齐，由 `omni-asset` 双重唯一键保证绝不重复建卡。
3. **内置 ERP 专项可观测指标**：采购服务原生暴露以下低基数 Prometheus 指标并直连 Grafana `Service RED` 面板：
   - `omni_procurement_receipt_quality_lines_total{status}`（质检 `pending / released / rejected` 行计数）
   - `omni_procurement_receipt_quality_denials_total{result}`（独立质检 SoD 拦截 `same_actor / actor_unverified`）
   - `omni_procurement_purchase_returns_total{result}`（退货与换货补单流转计数）
4. **金额精度契约**：向下游资产与财务输出的收货单价/金额统一以 **十进制字符串** 传输，彻底消除 JSON 浮点舍入误差。

---

## 延伸阅读

- [采购全链路图文使用教程](./usage-procurement.md)
- [固定资产全生命周期与原子占位架构](./erp-asset-lifecycle-and-occupancy.md)
- [SRM 供应商全生命周期与门户 Saga](./erp-srm-lifecycle-and-portal-saga.md)
- [采购执行工程事实文档](../procurement.md)
