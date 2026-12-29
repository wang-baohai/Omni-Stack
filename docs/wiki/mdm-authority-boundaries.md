# 三层权威边界：主数据、字典编码与领域参照数据

本文阐明 Omni-Stack 在 MDM-GOV-2026 中确立的基础资料三层权威边界模型（核心主数据、受控枚举字典、领域参照数据），帮助研发与架构团队快速判定任意新建配置表的正确归属，彻底消除菜单重叠、无界面治理的幽灵表以及自由文本导致的统计口径失真。

## 一、为什么必须划清基础资料的三层边界

在实际开发中，团队最常争论的问题之一就是：“我新加了一张配置表，它到底应该放进 omni-master、放进 omni-base 字典，还是留在自己的业务微服务里？”

如果没有清晰的分层口诀，很快就会出现名称重叠（比如历史上 base 叫“基础数据”却只有一个字典菜单，master 叫“主数据”却被塞进“人力与主数据”域），或者一批参照表只有数据库表却没有前端治理页面。为此，Omni-Stack 将全站基础资料严格划分为自上而下的三层权威边界：

```mermaid
flowchart TB
    L1["第一层：核心主数据<br/>跨多域共享权威实体"]
    L2["第二层：受控枚举字典<br/>全站统一编码与下拉"]
    L3["第三层：领域参照数据<br/>单域专属规则与配置"]
    L1 --- L2 --- L3
```

## 二、用一张判定表确定数据归属

| 判定维度 | 放进主数据中心（omni-master） | 放进字典与编码（omni-base） | 留在领域微服务（独立菜单） |
|---|---|---|---|
| 被多少个微服务消费 | 3 个及以上业务域跨界共享核心实体 | 全站任意表单下拉枚举 | 强绑定 1 个核心领域的核算/作业规则 |
| 数据结构形态 | 有复杂属性、多角色、版本号与跨系统映射 | 轻量 code + label + sort + i18n 键值 | 带领域专属字段（如账簿 ID、税率生效窗口、库位层级） |
| 典型实例 | 法人 md_legal_entity、标准 md_sku（含单位换算）、统一客商 md_partner 及法人绑定/变更单/治理策略/关联群组、来源映射 | 单位 proc_material_unit、SKU 品类 md_sku_category、资产品类 asset_category、供应商分类 srm_supplier_category | 仓库与库位 inv_warehouse/inv_location、会计科目 fin_account、汇率与客商汇率 fin_exchange_rate/fin_partner_fx_rate、账期与信控资金池 fin_partner_settlement_rule/`fin_credit_*`、税务配置 fin_tax_configuration、工作中心费率 manufacturing_work_center_rate、SRM 风险指标 |
| 入口位置 | 平台与治理 → 主数据管理 | 平台与治理 → 字典与编码 | 对应业务模块侧边栏独立菜单 |

::: warning 为什么 asset_category 和 md_sku_category 要收敛到受控字典？
历史上资产台账的品类和 SKU 的单位、品类都曾是自由文本 `<el-input>`，导致同一个“台式机”被填成 PC、pc、台式机、DESKTOP 四种写法，汇总报表完全失效。收敛为受控 `<el-select>` 配合后端大写正则校验后，前端既保证输入规范，又对存量历史非标值保留只读回显，平滑过渡且不破坏既有数据。
:::

![第一层核心主数据实景：标准 SKU 表单通过第二层受控字典下拉约束计量单位与品类编码](../images/zh-CN/master-sku-dict-select.png)

![第三层领域参照数据实景：财务会计科目表在所属业务模块内独立维护启停](../images/zh-CN/finance-account.png)

## 三、实景验证入口

查看「字典与编码」、主数据中心以及 4 个新增领域参照数据治理页面的实操截图，请阅读 [主数据与参照数据治理教程](usage-master.md)。
