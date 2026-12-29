# 为什么 CRM 客户、SRM 供应商和物料不能硬塞进一张表

本文阐述 Omni-Stack 采用 Hub-and-Spoke（中心辐射式）主数据架构的设计动因，解释为什么各业务域保留独立实体表并通过事件异步收敛至 omni-master，从而同时解决“跨系统数据割裂”与“强行合表导致权限冲突、生命周期耦合及无法按预设裁剪”的双重难题。

## 一、为什么“合并成一张大表”会撞上三堵南墙

初次查看 Omni-Stack 的数据库结构时，架构师常会提出一个直觉问题：“既然 CRM 里有 crm_customer、SRM 里有 srm_supplier、采购里有 proc_material，为什么主数据里还要再建 md_partner 和 md_sku？直接删掉前三张表、大家共用主数据表，不就彻底消除双写了吗？”

表面看确实省事，但在真实的多业务域微服务落地中，合并大表很快会在权限隔离、业务生命周期和模块化裁剪三个维度失控。因此 Omni-Stack 拒绝单库大表，而是让各业务域保留自治表与独立行级权限，通过 Outbox 与 RocketMQ 事件自动收敛到主数据中心 omni-master（维护 md_partner、md_sku 与 md_source_mapping），再供下游销售、库存、制造与财务统一按权威 ID 消费：

```mermaid
flowchart TD
    subgraph BAD["直觉陷阱：强合并单库大表"]
        ONE["强合并超级大表<br/>全业务共用一表"] --> P1["灾难 1：权限打架<br/>隔离与共享相冲突"]
        ONE --> P2["灾难 2：周期互拖<br/>潜客被迫填财务项"]
        ONE --> P3["灾难 3：裁剪失效<br/>业务域难独立运行"]
    end

    subgraph GOOD["正解：Hub-and-Spoke"]
        SPOKE["各业务域自治表<br/>保留独立行级权限"] -- "Outbox 事件收敛" --> HUB["主数据中心 Hub<br/>权威档案与来源映射"]
        HUB --> DOWN["下游域统一消费<br/>按权威 ID 联动"]
    end
```

## 二、三堵绕不开的微服务南墙

1. 行级数据权限（@ServiceDataScope）模型完全不同：CRM 客户要按 owner_user_id（销售代表本人/本部门）做严格行级隔离；SRM 供应商要按采购治理归属隔离，同时还要支撑供应商外部门户关联；而在 omni-master 中，核心客商头表 md_partner 与标准物料 md_sku 为全租户共享权威主档，BP-MDM-2026 的 SAP BP 三层视图（法人绑定 md_partner_legal_entity 与变更单 md_partner_change_request）则由 MasterDataPermissionHandler 按授权法人与行级范围严格隔离。把三种不同颗粒度的安全模型硬揉在一张业务表里，必然导致权限穿透或查询性能崩塌。
2. 业务生命周期节奏不同：销售在 CRM 里随手记一个意向客户只需要公司名和电话，此时根本没有税号、开票资料和银行账号；只有当它真正要签单、入库或入账时，才需要统一伙伴身份。
3. 脚手架模块化裁剪必须成立：Omni-Stack 支持 crm 独立预设（不带 ERP 主数据与财务）。保留 crm_customer 让轻量预设干净独立；启用 erp-full 时通过 Hub-and-Spoke 自动把各域实体收敛到 omni-master。

::: tip 一句话总结架构取舍
各业务域管好自己的“局部上下文与行级安全”，主数据中心管好跨系统的“唯一身份证与来源映射”；双写问题不靠拆表解决，靠事件驱动自动收敛解决。
:::

![统一交易伙伴主数据台账实景：展示跨 CRM/SRM 归口后的唯一客商编码、多角色标签与正交状态](../images/zh-CN/master-partner.png)

![统一客商 360 抽屉实景：在一屏内聚合基础档案、法人三层绑定视图、五类子资源与变更 Diff](../images/zh-CN/master-partner-360.png)

## 三、实景验证入口

想看主数据中心与来源映射在真实界面上的样子？阅读 [主数据与参照数据治理教程](usage-master.md)。
