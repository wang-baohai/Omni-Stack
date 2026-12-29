# 1. ERP 全景地图与七服务协作边界

如果你平时接触较多的是单一业务系统，初读企业级 ERP 文档时很容易被 O2C、P2P、M2I、R2R、MRP、WIP、Hub-and-Spoke、Transactional Outbox 等概念绕晕。其实 ERP 管的是每一家实体企业最朴素的经营问题：**卖什么、买什么、怎么造、放哪里、钱有没有收回来、月底到底赚没赚钱。**

本篇先用大白话帮你建立 ERP 的基础认知与四条业财主线，再展开 Omni-Stack 七个 ERP 微服务的职责分工、三条跨服务协作边界与常见架构误区。

> 本文是「ERP 专题（WIKI-14）」的全局架构总览篇，上承 3 篇零基础入门导读，下启 11 大业务领域深度拆解（CRM / SRM / 采购 / 资产 / 销售 / 库存 / 制造 / 总账 / 往来信控 / 项目 / 人力）。各领域运行契约以对应工程事实（[CRM](../crm.md)、[SRM](../srm.md)、[采购](../procurement.md)、[资产](../asset.md)、[主数据](../master.md)、[库存](../inventory.md)、[财务](../finance.md)、[销售](../sales.md)、[制造](../manufacturing.md)、[项目](../project.md)、[人力](../hr.md)）为准；裁剪预设工程中未包含的模块不适用其能力描述。

## 零、先看懂基础知识：什么是 ERP、四流合一与业务为什么这样管

### 1. 企业为什么需要 ERP？从“手工孤岛”到“四流合一”
小作坊靠 Excel 和聊天群就能记账，但企业扩大到多法人、多仓库、数百种物料后，销售、采购、仓库、车间和财务一旦各自记账，就会出现“账上有货库里找不到”“销售向违约客户继续发货”“月底通宵对账总账和明细死活平不了”的失控局面。ERP 的核心目标就是打通**实物流（货去哪了）、单据流（书面凭据）、资金流（钱怎么进出）与信息流（共享真相）**的四流合一。

### 2. 四条核心业财主线人话速查

| 缩写 | 中文全称 | 一句话看懂在干什么 | 对应业务与财务结果 |
|---|---|---|---|
| O2C | Order to Cash（从订单到收款） | 接客户报价 → 查信控下单 → 仓库发货 → 财务开票收款 | 把客户需求变成可核销的应收账款与实收现金 |
| P2P | Procure to Pay（从采购到付款） | 采购下单 → 货到待检与质检放行 → 核对发票 → 审批付款 | 防止没验货就付钱或供应商多开票，管住采购流出 |
| M2I | Make to Inventory（从制造到入库） | 按订单与库存算 MRP 缺口 → 领料装配报工 → 独立质检 → 成品入库 | 算清缺多少料，以及每批成品耗掉的材料与人工在制成本（WIP） |
| R2R | Record to Report（从记账到报表） | 业务单据自动长出借贷凭证 → 异常队列重放 → 对平子账 → 月结锁期出表 | 告别月底手工敲凭证，保证利润表与资产负债表真实不可篡改 |

### 3. 为什么 ERP 里到处都是“强约束”？
ERP 看似繁琐的规则（例如统一客商主数据、下单先锁信控、严禁负库存、盘点差异两阶段审批、7 类受控子账凭证禁总账直冲、四维期初切账锁定、项目工时不入法定总账、薪酬三阶段三指纹交接），本质是**防止跨部门利益冲突引发坏账、成本算爆、账实撕裂与隐私越权**。同时，在架构演进上，企业级 ERP 从手工账、部门孤岛软件、笨重的单体套装 ERP，演进到今天的**独立分库微服务 + 主数据枢纽（Hub-and-Spoke）+ 同步强守卫（OpenFeign）+ 异步事务发件箱（Transactional Outbox）**，既避免了跨库分布式 XA 事务拖死核心链路，又守住了业务与总账的最终严密闭环。

> 想通过“100 台订单全链路故事”、负库存算爆成本等小学算术直觉、五代 ERP 演进脉络及能力边界做零基础系统学习？建议先阅读本分组开头的 3 篇入门导读：[1. 从零认识 ERP 与四流合一](erp-fundamentals-basics.md) · [2. ERP 核心机制：算账与翻车反推](erp-fundamentals-mechanics.md) · [3. ERP 架构演进与未来方向](erp-fundamentals-evolution.md)。

## 一、七个 ERP 服务各自拥有独立数据与边界

| 服务 | HTTP 端口 / 独立库 | 表前缀与权限边界 | MQ 与同步协作模式 | 同章节延伸阅读 |
|---|---|---|---|---|
| omni-master | 8108 / omni_master | `md_*`；启用 MasterDataPermissionHandler（法人绑定与变更单三层隔离） | 4 独立消费组收敛上游事件，Outbox 广播 master-domain-event | [主数据治理（WIKI-15）](mdm-why-hub-and-spoke.md) |
| omni-sales | 8111 / omni_sales | `sal_*`；无行级拦截，靠法人权限与四重业务守卫 | 零 Outbox 发送；仅消费 3 类投影，跨服务写与校验全部走同步 Feign | [2. 销售履约、四重防线与信控](erp-sales-o2c-credit.md) |
| omni-inventory | 8109 / omni_inventory | `inv_*`；无行级拦截，靠不可变流水与行锁禁负库存 | Outbox 发 inventory-stock-movement-event 与 inventory-supplier-return-event；销售与制造出入库走同步 Feign | [3. 库存流水与移动加权计价](erp-inventory-valuation.md) |
| omni-manufacturing | 8112 / omni_manufacturing | `manufacturing_*`；零 @OperLog | 零 MQ 与零 Outbox；领料、入库、在途供给与工序报废过账全部走同步 Feign | [4. 制造 MRP、工单与 WIP 成本](erp-manufacturing-mrp-wip.md) |
| omni-finance | 8110 / omni_finance | `fin_*`；启用 FinanceDataPermissionHandler（信控、账期与客商汇率 6 表隔离） | 消费库存与采购事件自动过账，同步拉取销售履约单开应收，发布税务配置 | [5. 总账自动过账与月结](erp-auto-posting-closing.md) · [6. 往来、信控与银税](erp-finance-apar-treasury.md) |
| omni-project | 8113 / omni_project | `prj_*`；启用 ProjectDataPermissionHandler（项目成员过滤）；零 @OperLog | 零 MQ 与零 Outbox；工时为管理成本，盈利经 HMAC ProjectProfitDelegation 调财务 | [7. 项目 WBS、工时与盈利裁剪](erp-project-profitability.md) |
| omni-hr | 8114 / omni_hr | `hr_*`；启用 @HrAnyDataScope 与 DEPT_LEADER 直属收窄；零 @OperLog | 仅消费 workflow-domain-event（请假回调），薪酬交接财务走同步三阶段 | [8. 人力隐私隔离与三阶段薪酬](erp-hr-privacy-payroll.md) |

包括上述 7 个 ERP 服务在内的全栈 19 个数据库（17 个业务库以及 Nacos、XXL-JOB 两个基础设施库，其中 14 个业务服务各自维护独立 Outbox 发件箱），全部登记在 MigrationTargetCatalog 中并由 Liquibase 统一管理增量迁移：

![全栈 19 库统一迁移目录与 Outbox 业务库边界实证](../images/zh-CN/evidence-erp-outbox-topology.png)

在云控制台工作台「应用目录」中，全部 ERP 应用按业务域聚合呈现，一线业务角色无需感知底层分库与服务边界：

![工作台应用目录全景：ERP 七大微服务按财务与税务、供应链与产销、制造与项目、人力与组织、平台与治理分域呈现](../images/zh-CN/platform-workspace-apps.png)

## 二、三条核心跨服务协作路径

```mermaid
flowchart LR
    CRM["CRM / SRM / 采购"] -- "Outbox 收敛" --> MDM["omni-master (8108)<br/>法人 / SKU / 统一客商"]
    MDM -- "master-domain-event" --> DOWN["下游只读投影"]
    SAL["omni-sales (8111)<br/>报价与销售订单"] -- "同步 Feign 四重防线" --> MDM
    SAL -- "同步 Feign 冻结/解冻" --> FIN["omni-finance (8110)<br/>总账 / 往来 / 信控 / 关账"]
    SAL -- "同步 Feign 预留/出库/销退" --> INV["omni-inventory (8109)<br/>三物理桶 + 移动加权"]
    MFG["omni-manufacturing (8112)<br/>MRP / 工单 / WIP"] -- "同步 Feign 发料/完工" --> INV
    MFG -- "同步 Feign 报工/报废" --> FIN
    INV -- "Outbox: stock-movement" --> FIN
    FIN -- "同步拉单开票" --> SAL
    PRJ["omni-project (8113)"] -. "HMAC ProjectProfitDelegation" .-> FIN
    HR["omni-hr (8114)"] -- "三阶段三指纹交接" --> FIN
```

1. 主数据收敛与广播路径：上游 CRM、SRM、采购写入本地 Outbox，经 md_sync_inbox (tenant_id, event_id) 唯一键去重后调用 importSources 归并或送入 PENDING 人工复核队列；MasterDomainEventPublisher 广播 v2 信封事件至下游。
2. 同步强一致业务守卫路径：销售创建报价的 409 映射校验、确认下单的四重防线与信控冻结、库存预留/出库/销退、制造工单领料/完工入库以及 HR 薪酬计提交接，全部采用同步 OpenFeign 实时裁决，避免异步窗口导致超卖、透支授信或负库存。
3. 异步可靠过账与异常重放路径：库存移动与供应商退货经 sys_mq_message 事务发件箱投递给 omni-finance，自动生成不可变总账凭证；遇缺科目、缺汇率或期间已锁时落入 fin_posting_exception 队列，补齐配置后按原幂等键重放。

![财务管理概览实景：各上游业务域单据在此汇聚为总账凭证、过账异常与往来结算入口](../images/zh-CN/finance-overview.png)

## 三、架构师最常踩的四个认知误区

| 常见误区 | 真实工程口径 |
|---|---|
| 所有跨域写入都走 MQ Outbox | 并非如此。omni-sales、omni-manufacturing、omni-project 均不发业务 Outbox；需要即时扣减库存、冻结信控或防超卖的动作全部走同步 OpenFeign + 明确补偿机制 |
| 销售出库通过 Outbox 自动给财务推应收 | 销售出库由 omni-inventory 发 Outbox 驱动财务生成存货成本凭证；销售应收发票与红字应收由 omni-finance 主动同步拉取销售履约单生成 |
| 所有 JSON 数值字段一律是字符串 | 仅财务与资产等金额/单价/高精度数量字段按契约采用十进制字符串，不可一概推广到所有普通计数或整数字段 |
| sourceActionId 是跨所有服务的万能幂等键 | 各域各自维护本地唯一索引与 Inbox 约束，重放行为与并发隔离边界需按具体服务源码核对 |

## 四、L4–L7 四层架构总览：11 服务能力地图、跨库数据血缘与技术红线

### 4.1 L4 业务架构：从 4 大采销前哨到 7 大核心业财（11 服务全景）

在 Omni-Stack 中，完整企业 ERP 版图由 **4 个客户与供应链资产前置服务**（`omni-crm`、`omni-srm`、`omni-procurement`、`omni-asset`）与 **7 个核心业财服务**（`omni-master`、`omni-sales`、`omni-inventory`、`omni-manufacturing`、`omni-finance`、`omni-project`、`omni-hr`）组成，共 11 个独立数据库微服务：

| 业财链路 | 串联微服务 | 业务结果与权威边界 |
|---|---|---|
| **L2C / O2C（线索→销售→收款）** | `crm → master → sales → inventory → finance` | 线索转商机赢单 → 主数据客商归并 → 销售四重防线与信控冻结 → 库存出库 → 财务拉单开票收款 |
| **S2P / P2P（寻源→采购→资产/库存→付款）** | `srm → procurement → inventory / asset → finance` | 供应商门户准入 → 请购审批与比价下单 → 独立质检收货 → 资产自动建卡或库存入库 → 财务三单零容差匹配与审批付款 |
| **M2I（计划→制造→入库→成本）** | `sales / inventory → manufacturing → inventory → finance` | 按订单与安全库存算 MRP 净缺口 → 领料/报工/独立质检 → 成品入库与 WIP 结转 → 工序与废品成本过账 |
| **R2R & 组织经营（总账/项目/人力）** | `master + project + hr → finance` | 四维期初切账与月结锁期；项目 WBS 工时管理口径 + HMAC 四层盈利裁剪；HR 隐私收窄 + 三阶段三指纹薪酬交接 |

### 4.2 L6 数据架构：跨库单据 → 三物理桶 → 不可变总账血缘（ER）

```mermaid
erDiagram
    MD_PARTNER_AND_SKU ||--o{ SALES_AND_PROC_DOCS : "referenced_by_id"
    SALES_AND_PROC_DOCS ||--o{ INV_LEDGER_AND_BUCKETS : "mutates_physical_stock"
    INV_LEDGER_AND_BUCKETS ||--o{ FIN_POSTING_INBOX : "outbox_stock_movement"
    FIN_POSTING_INBOX ||--|| FIN_GL_VOUCHER : "posts_immutable_gl"
    FIN_POSTING_INBOX ||--o| FIN_POSTING_EXCEPTION : "queues_on_missing_rule"
    FIN_GL_VOUCHER ||--o{ FIN_SUBLEDGER_AR_AP : "reconciles_subledger"

    MD_PARTNER_AND_SKU {
        bigint tenant_id
        bigint legal_entity_id
        varchar unified_code UK
    }
    INV_LEDGER_AND_BUCKETS {
        bigint tenant_id
        decimal on_hand_qty "现存桶"
        decimal reserved_qty "预留桶"
        decimal in_transit_qty "在途桶"
        decimal moving_avg_cost "移动加权单位成本"
    }
    FIN_GL_VOUCHER {
        bigint id PK
        bigint tenant_id
        varchar period_key "yyyy-MM 月结锁期"
        varchar source_action_id UK "幂等来源键"
        tinyint immutable "已过账严禁物理修改，仅允许红字冲销"
    }
```

### 4.3 L7 技术架构：业财一体化的五条硬守卫

1. **禁止跨库 XA 分布式事务**：高并发防超卖/防透支/防负库存用同步 OpenFeign + 行锁 + 乐观锁；财务入账、资产建卡与主数据同步用 Transactional Outbox + 下游 Inbox 唯一键幂等收敛。
2. **已过账凭证不可变 + 红字冲销**：7 类受控子账凭证严禁在总账模块手工直接冲销或删除，必须由源业务模块发起逆向红字单据驱动冲销，保证总账与明细账永久对平。
3. **四维期初切账锁（Cutover Lock）**：库存期初、往来期初、固定资产期初与未结订单导入全部校验试算平衡后执行 `/cutover/{key}/activate` 锁定水位，锁后禁止回改期初。
4. **货币字段十进制字符串契约**：财务、资产与采购收货来源单价/金额跨服务 JSON 传输强制使用十进制字符串，禁止 JSON 浮点数。
5. **异常队列可重放**：财务自动过账遇缺科目、缺汇率或期间未开时绝不丢单，落入 `fin_posting_exception` 后按原幂等键一键重放。

## 五、同专题 11 篇业财深度架构指南

### 客户关系、供应链与固定资产
1. [CRM 销售管道、六层安全防线与四层架构](erp-crm-pipeline-and-security.md)（配对实操：[CRM 销售管道教程](usage-crm.md)）
2. [SRM 供应商全生命周期、门户 Saga 与四层架构](erp-srm-lifecycle-and-portal-saga.md)（配对实操：[SRM 与供应商门户教程](usage-srm.md)）
3. [采购全链路（P2P）架构、聚合权限与跨服务边界](erp-procurement-p2p-boundaries.md)（配对实操：[采购全链路教程](usage-procurement.md)）
4. [固定资产全生命周期、原子占位与四层架构](erp-asset-lifecycle-and-occupancy.md)（配对实操：[固定资产管理教程](usage-asset.md)）

### 七大核心业财机制
5. [2. 销售履约（O2C）、下单四重防线与客商信控联动](erp-sales-o2c-credit.md)（配对实操：[销售管理图文教程](usage-sales.md)）
6. [3. 库存流水账本、三物理桶与移动加权计价](erp-inventory-valuation.md)（配对实操：[仓储与库存管理图文教程](usage-inventory.md)）
7. [4. 制造执行：MRP 净缺口、工单流转与 WIP 成本](erp-manufacturing-mrp-wip.md)（配对实操：[制造执行图文教程](usage-manufacturing.md)）
8. [5. 财务总账：自动过账、不可变凭证、期初切账与月结锁期](erp-auto-posting-closing.md)（配对实操：[财务与月结图文教程](usage-finance.md)）
9. [6. 往来结算、三单零容差匹配、信控资金池与银税对账](erp-finance-apar-treasury.md)（配对实操：[财务与月结图文教程](usage-finance.md)）
10. [7. 项目核算：WBS、管理口径工时与 HMAC 四层盈利裁剪](erp-project-profitability.md)（配对实操：[项目管理图文教程](usage-project.md)）
11. [8. 人力资源：账号解耦、隐私收窄与三阶段三指纹薪酬](erp-hr-privacy-payroll.md)（配对实操：[人力资源图文教程](usage-hr.md)）
