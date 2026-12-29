# 8. 审批工作流四层架构、跨服务解耦与核心数据模型

前面 7 篇从审批直觉讲到 Flowable 源码机制、双版本模型发布、候选人解析与多人会签。本文作为 **工作审批流专题（WIKI-07）** 的全景收口篇，将审批平台拆解为 **L4 业务架构 → L5 应用架构 → L6 数据架构 → L7 技术架构** 四层蓝图，完整呈现 `omni-workflow` 如何以“零引擎侵入”的方式支撑 7 大业务域、12 个内置受控审批模型的高可靠闭环。

---

## 一、L4 业务架构：7 大业务域与 12 个受控审批模型全景

在 Omni-Stack 中，**只有 `omni-workflow`（8103）运行 Flowable 8.0.0 引擎**；所有业务域均不引入 Flowable 依赖，也不维护各自零散的审批状态表，而是通过统一协议接入审批中心。

### 1.1 跨业务域审批能力矩阵

| 业务域 | 发起服务 | 内置模型 Key（`model_key`） | 核心审批特征与合规守卫 |
|---|---|---|---|
| **供应商准入** | `omni-srm` | `supplier-onboarding` | 强制 `category == businessType`；审批通过后触发 SRM 激活与门户 Saga |
| **采购立项/下单** | `omni-procurement` | `procurement-approval` | 请购/采购订单审批路由；回写单据审批状态并驱动下游 RFQ/PO |
| **固定资产变动** | `omni-asset` | `asset-transfer`、`asset-disposal` | 审批前锁定 `ast_asset` 原子占位；驳回/取消同事务恢复原状态并释放占位 |
| **主数据客商治理** | `omni-master` | `partner_onboarding_two_stage`、`partner_change_approval` | 两阶段（主数据初审 → 财务复核）；强制申请人回避（SoD）与法人授权实时复核 |
| **财务付款与授信** | `omni-finance` | `erp-payment-approval`、`erp-stocktake-resolution`、`credit_temp_limit_approval` | 冻结金额/法人/账簿/币种快照 `intentHash`；禁止附加变量（400）与加减签委托（409）；复核 `omni-master` 法人权限 |
| **人力资源休假** | `omni-hr` | `erp-hr-leave-approval` | 按雇佣组织 `ABSOLUTE_UNIT` 解析直属主管 `ERP_LEAVE_MANAGER`，缺位/回避自动回退 `ERP_LEAVE_HR` |
| **航空货运运价** | `omni-pricing` | `PRICING_AGREEMENT`、`PRICING_AGREEMENT_DELETE` | 协议运价发布与已发布协议删除审批；通过后经 `prc_event_inbox` + `publishTime != null` 双重幂等发布 3 表读模型并触发双层缓存失效 |

> [!TIP]
> **为什么把 10+ 个受控专用模型拆出“受控守卫分支”？**
> 通用行政流程（如日常报销、用印）允许审批人动态加签、委托或修改表单变量；但财务付款、盘点差异处置、客商准入、临时授信、HR 休假等高合规流程一旦允许审批人在通过时顺手注入隐藏变量或把单子转签给无法人授权的人，就会击穿内控防线。因此 `WorkflowApprovalServiceImpl` 对受控专用流程强制锁死变量篡改（400）、禁用动态加减签与委托（409），并在 `complete()` 前实时复核岗位与法人权限（403）。

---

## 二、L5 应用架构：零 Flowable 侵入的“同步发起 + 异步回写”拓扑

业务服务与 `omni-workflow` 之间的协作遵循 **“同步请求幂等预留 + 异步 Outbox 门闩回写”** 的双通道架构：

```mermaid
flowchart TB
    subgraph Biz["业务微服务群（零 Flowable 依赖）"]
        B1["omni-srm / omni-procurement / omni-asset"]
        B2["omni-master / omni-finance / omni-hr"]
        B3["omni-pricing (航空货运运价)"]
    end

    subgraph WF["审批引擎中心 (omni-workflow :8103)"]
        API["InternalWorkflowController<br/>/api/internal/workflow/** (X-Internal-Token)"]
        Model["WorkflowModelServiceImpl<br/>BpmnXmlValidator + SELECT FOR UPDATE"]
        Start["WorkflowProcessStartRequestServiceImpl<br/>幂等预留 + intentHash 摘要校验"]
        Engine["Flowable 8.0.0 Runtime / Task / History<br/>ScopedRoleAssignmentListener"]
        Approve["WorkflowApprovalServiceImpl<br/>通用审批 / 受控专用 SoD 守卫"]
        Latch["WorkflowCompletionEventServiceImpl<br/>completion_event_id 原子门闩"]
        Outbox["sys_mq_message (Transactional Outbox)"]
    end

    subgraph AuthMaster["身份与法人权威源"]
        Auth["omni-auth (8100)<br/>角色 / 组织树 / 候选人查询"]
        Master["omni-master (8108)<br/>启用法人与用户法人授权复核"]
    end

    MQ["RocketMQ<br/>workflow.process.completed.v1"]

    Biz -->|"1. 同步内部 API 发起审批<br/>(requestId + businessKey + snapshot)"| API
    API --> Start --> Engine
    Model --> Engine
    Engine -->|"2. 任务启动动态解析候选人"| Auth
    Approve -->|"3. 受控流程完成前实时复核"| Auth
    Approve -->|"3. 财务/客商/授信复核法人授权"| Master
    Approve --> Engine
    Engine -->|"4. 实例结束/终止触发门闩"| Latch --> Outbox
    Outbox -->|"5. mqRelayHandler 异步投递"| MQ
    MQ -->|"6. 业务消费者 Inbox 幂等回写单据状态"| Biz
```

### 同步与异步的清晰职责切分

1. **同步内部 API（8 个受控端点）**：涵盖模型版本查询、批量版本解析、流程图预览、幂等发起审批、审批资格预检与流程终止。使用 `X-Internal-Token` + `X-Tenant-Id` 校验，绝不把内部共享令牌混作终端用户 JWT。
2. **异步完成回写（`workflow.process.completed.v1`）**：实例终结或发起人撤回时，在本地事务内通过 `wf_process_instance_ext.completion_event_id` 原子更新门闩写入 `sys_mq_message`（`workflow-domain-out-0`），再由 `mqRelayHandler` 至少一次投递给业务消费者；业务侧通过各自 `*_event_inbox` 幂等落账。

---

## 三、L6 数据架构：双版本业务扩展表 × Flowable 引擎表 ER 模型

`omni_workflow` 数据库严格划分为 **三块区域**：项目自建的 `wf_*` 业务治理与投影表、Flowable 8.0.0 原生 `ACT_*` 引擎表，以及共享可靠消息表 `sys_mq_message`。

```mermaid
erDiagram
    wf_process_model ||--o{ wf_process_model_version : "versions"
    wf_process_model_version ||--o{ wf_process_start_request : "pinned_by"
    wf_process_start_request ||--|| wf_process_instance_ext : "starts"
    wf_process_instance_ext ||--o{ wf_todo_task : "projects_todos"
    wf_process_instance_ext ||--o{ wf_cc_record : "records_cc"
    wf_process_instance_ext ||--o| sys_mq_message : "completion_event_id"

    wf_process_model {
        bigint id PK
        bigint tenant_id UK
        varchar model_key UK "match BPMN process id"
        varchar category
        bigint draft_version_id
        bigint published_version_id
        tinyint status
    }
    wf_process_model_version {
        bigint id PK
        bigint model_id FK
        int version "0=DRAFT, >=1=PUBLISHED/ARCHIVED"
        varchar status "DRAFT/PUBLISHED/ARCHIVED/FAILED"
        mediumtext designer_json
        mediumtext bpmn_xml
        varchar xml_sha256
        varchar flowable_deployment_id
        varchar flowable_proc_def_id
    }
    wf_process_start_request {
        bigint id PK
        bigint tenant_id UK
        varchar request_id UK
        varchar business_type UK
        varchar business_key UK
        bigint model_version_id FK
        varchar intent_hash "SHA-256 of frozen snapshot"
        varchar status "PENDING/STARTED/FAILED"
        varchar process_instance_id
    }
    wf_process_instance_ext {
        bigint id PK
        bigint tenant_id
        varchar process_instance_id UK
        varchar business_type
        varchar business_key
        bigint start_user_id
        tinyint status "1=RUNNING,2=COMPLETED,0=CANCELLED"
        varchar completion_event_id "idempotent_latch"
    }
    wf_todo_task {
        bigint id PK
        bigint tenant_id
        varchar task_id UK
        varchar process_instance_id FK
        bigint assignee_id
    }
    wf_cc_record {
        bigint id PK
        bigint tenant_id
        varchar process_instance_id FK
        bigint recipient_user_id
    }
    sys_mq_message {
        bigint id PK
        bigint tenant_id
        varchar binding_name "workflow-domain-out-0"
        varchar status "PENDING/SENT/FAILED/DEAD_LETTER"
    }
```

### 三大表分区的设计边界

| 表族 | 管理方式与租户拦截 | 核心职责与限制 |
|---|---|---|
| **`wf_*`（8 张业务表）** | Liquibase `database/changelog/workflow/`；受 `MybatisPlusConfig` 租户拦截器保护 | 解决 Flowable 原生模型缺少“草稿/发布双指针”、缺少跨服务启动幂等表、缺少按处理人轻量查询的待办投影与抄送台账的问题 |
| **`ACT_RE_* / ACT_RU_* / ACT_HI_*`** | Flowable 8.0.0 专用迁移（`database-schema-update: false`）；**严禁纳入 `wf_` 租户插件** | 存储 BPMN 部署定义、运行态 Token/任务/多实例执行树与 `history-level: audit` 审批审计历史 |
| **`sys_mq_message`** | 公共迁移 `database/changelog/common/0001-mq-schema.yaml`；**严禁纳入租户插件** | 与实例终结状态同事务落盘 `workflow.process.completed.v1`，保证“审批结果落地”与“通知业务系统”原子一致 |

---

## 四、L7 技术架构：悲观发布锁、幂等重放与会签 `MI_END` 陷阱

### 4.1 模型发布悲观锁与安全 XML 校验

`WorkflowModelServiceImpl.publishModel()` 严格遵守 **“先锁行 → 再校验 → 后部署 → 原子切指针”** 四步铁律：
1. **原始 JDBC 悲观锁**：执行 `SELECT ... FROM wf_process_model WHERE id = ? FOR UPDATE`，防止两位管理员同时发布同一模型产生并发版本号冲突。
2. **加固 XML 校验（`BpmnXmlValidator`）**：禁用 `DOCTYPE`、外部实体（防 XXE 攻击）与外部 DTD；强制校验 `<process id>` 等于 `wf_process_model.model_key`、存在合法起止节点、每个 `UserTask` 具备 `omni:assignment` 扩展、排他网关配置默认连线。
3. **版本切换**：部署到 Flowable 后，将旧 `PUBLISHED` 版本改为 `ARCHIVED`，新版本晋升为 `PUBLISHED`，更新主表 `published_version_id`。绝不允许绕过 `BpmnXmlValidator` 直接向 Flowable 写入未经审核的 BPMN。

### 4.2 内部启动双唯一键与 `intentHash` 防漂移

业务服务发起审批时可能因网络超时重试，`wf_process_start_request` 同时通过两组唯一索引守住并发幂等：
- `uk_tenant_request_id (tenant_id, request_id)`：同一请求重试直接命中历史记录；若已 `STARTED`，原样返回 `processInstanceId` 且标记 `replayed = true`；若仍在处理中，返回业务码 `409`。
- `uk_tenant_business (tenant_id, business_type, business_key)`：防止同一张业务单据被换一个 `requestId` 并发启动两条审批流。
- **快照防漂移（`intentHash`）**：对付款、休假、盘点处置、客商与授信等受控流程，系统会对冻结的金额、法人、币种、组织等核心快照计算 SHA-256；若重放时快照内容被偷偷修改，直接拒绝发起。

### 4.3 多人会签（MI）计数器与 `MI_END` 历史判定守卫

多人并行会签（Multi-Instance）是 Flowable 工程落地中最容易踩坑的区域，Omni-Stack 总结并固化了三条底层规则：

| 技术难点 | 常见错误做法 | Omni-Stack 工程解法 |
|---|---|---|
| **串行两个会签节点互相污染票数** | 把 `approvedCount` / `rejectedCount` 存在流程实例全局级变量 | 在当前 MI 根执行（向上最多寻 32 层）局部初始化，并用本地标志 `_counters_init` 去重，确保下一会签节点从零计票 |
| **一票否决或提前达标后的跳过任务误判** | 依赖 `HistoricActivityInstance` 父节点查找或把跳过任务当成 `"deleted"` / 普通同意票 | Flowable 触发 `completionCondition` 自动结束剩余并发任务时写入的 `deleteReason` 是 **`MI_END`**（不是 `"deleted"`）；审批结果判定必须直接读取 `HistoricTaskInstance.getDeleteReason()`，明确区分真实同意与引擎跳过 |
| **动态加签/减签后全员通过阈值失效** | 初始写死 `requiredApprovals = initialSize` | 加/减签操作实时按 `已同意人数 + 仍待办人数` 重算 `requiredApprovals`，并在受控专用流程中彻底禁止加减签与委派（409） |

### 4.4 `omni:assignment` 唯一候选人解析链路

设计器在每个人工节点自动写入 `ExecutionListener(event="start")` 指向 `${scopedRoleAssignmentListener}`，统一解析 `omni:assignment` JSON 中的 `anchorType`（10 种锚点）、`scopeMode`（`SAME_UNIT` / `UNIT_AND_BELOW` / `CHILDREN_ONLY`）与 `fallbackStrategy`（`ERROR` / `ASSIGN_ADMIN` / 最多上溯 20 层的 `ESCALATE_PARENT`），将最终用户 ID 集合写入多实例 `candidateUserIds`。所有回退策略在找不到合法审批人时一律 **失败关闭（Fail-Closed）**，绝不静默自动通过。

---

## 延伸阅读

- [从零认识审批工作流](./workflow-principles.md)
- [双版本建模与发布](./workflow-models.md)
- [发起人、防重与候选解析](./workflow-assignment.md)
- [审批动作与多人会签](./workflow-tasks.md)
- [工作流工程事实与运行边界](../workflow.md)
