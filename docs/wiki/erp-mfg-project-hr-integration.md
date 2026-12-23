# 制造 MRP、工单成本与项目/人力跨界归集

本文解析 Omni-Stack 中**制造（`manufacturing`）、项目（`project`）与人力（`hr`）三大业务域向财务总账松耦合归集成本的真实机制与口径边界**，澄清工单凭证回写范围、项目工时管理成本口径与薪酬三阶段三指纹防篡改链路。

## 一、松耦合跨界归集全景

制造、项目与人力三域均**不建立跨库外键、不嵌入财务逻辑**，而是通过明确的同步 Feign 协议或工作流回执，在保持各自领域自治的同时向财务汇总核算：

```mermaid
flowchart LR
    MFG["制造工单（同步 Feign，零 MQ）<br/>发料/报工(分钟)/完工/报废"] --> WIP["WIP 双口径核算<br/>仅 OPERATION/SCRAP 写 voucherId"]
    PRJ["项目台账与工时（零 MQ）<br/>prj_rate_snapshot 管理成本"] --> PROFIT["项目盈利视图<br/>HMAC ProjectProfitDelegation 四层裁剪"]
    HR["人力薪酬三阶段（零 Outbox）<br/>输入封存 → 外部导入 → 计提交接"] --> PAY["财务计提凭证与薪酬付款<br/>finance:payroll-payment"]
    WIP --> GL["财务总账汇总<br/>omni-finance"]
    PROFIT --> GL
    PAY --> GL
```

## 二、三大域真实归集边界与设计巧思

### 1. 制造工单：同步调用、分钟报工、WIP 双口径与 `voucherId` 精确范围
- `omni-manufacturing` 全表使用 `manufacturing_` 前缀，**零 MQ / 零 Outbox / 零 `@OperLog`**，与库存领料/完工入库、采购在途供给、财务过账全部采用同步 OpenFeign；
- **MRP 未映射兜底**：采购在途物料缺少主数据 SKU 映射时不跳过该条供给，而是退化按 `(materialCode, unit)` 兜底匹配，并在当次响应返回非持久化告警清单 `unmappedSupplyWarnings`；
- **报工与独立质检**：工序报工工时单位为**分钟**，按当刻生效费率（`ratePerHour` + `rateApprovalRef`）计提人工/制造费，历史改率不倒算已完工单；开启 `OMNI_INDEPENDENT_MANUFACTURING_QUALITY_TENANT_ID` 的租户强制校验完工质检职责分离；
- **`voucherId` 真实适用范围**：四类成本事件中，**仅 `OPERATION`（工序报工）与 `SCRAP`（报废）由财务同步回写 `voucherId`**；`MATERIAL`（发料）与 `COMPLETION`（完工入库）的 `voucherId` 恒为 `null`（存货凭证由库存服务过账生成），且前端工单成本页的 `voucherId` 为纯文本展示。

### 2. 项目盈利：工时为管理成本，跨服务 HMAC 委托四层裁剪
- **工时不是自动总账记账**：项目成员确认工时（`confirmTimesheet`）时仅在 `prj_rate_snapshot` 固化费率快照以核算**管理口径人工成本**，不推送财务自动生成总账凭证（工时侧 `voucherId` 恒为 `null`）；
- **轻量 `projectId` + HMAC 盈利委托**：采购订单行、销售订单行与财务项目借支/报销付款关联 `projectId`；查询项目盈利时，经 `omni-common-service` 提供的 HMAC 签名委托 `ProjectProfitDelegation` 跨服务调取财务盈利聚合，后端按调用方拥有的 `read` / 明细 / `voucher:list` 四层权限裁剪返回字段与凭证列表，做到“管理成本与总账凭证口径分明、不虚构不混账”。

### 3. 人力薪酬：三阶段三 SHA-256 指纹 + `DEPT_LEADER` 直属收窄
- `hr_employee` 与 `sys_user` 通过显式 `hr_account_mapping` 解耦；服务层 `HrServiceImpl` 将非 HR 管理员（含 `DEPT_LEADER`）的员工与考勤可见范围硬收窄为**本人 + 直属下属（`manager_user_id`）**，敏感字段仅 `HR_ADMIN` / `hr:employee:sensitive` 可见，且工资三表的数据权限限定 `ALL` / `TENANT`；
- **请假专用审批**：要求 `erp-hr-leave-approval` 模型已发布（非 `DRAFT`），按 `ERP_LEAVE_MANAGER` → `ERP_LEAVE_HR` 规则分派；
- **薪酬三阶段与三指纹**：
  1. 封存计薪输入批次 `hr_payroll_input_batch`（生成 `sourceSha256`）；
  2. 导入外部算薪结果并批准 `hr_payroll_batch`（生成 `contentSha256`）；
  3. 交接财务生成计提凭证 `hr_payroll_handoff`（携带 `requestSha256`），最后在财务「薪酬付款」（`finance:payroll-payment`）完成付款审批与出账凭证。

## 三、实景验证入口

查看制造、项目与人力三大模块的真实操作截图，请阅读 [制造执行教程](usage-manufacturing.md)、[项目管理教程](usage-project.md) 与 [人力资源教程](usage-hr.md)。
