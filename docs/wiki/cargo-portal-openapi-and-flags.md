# 5. 代理人门户、OpenAPI 与 6 项租户级特征开关

航空货运既要向外部货代开放便捷的自助订舱与运价试算能力，又要向外部 ERP / 货代系统提供标准 OpenAPI 对接通道，同时还要满足不同航司在过渡期的规则差异化诉求。本章拆解 omni-booking 的外部身份隔离架构、OpenAPI 校验内核复用机制，以及 6 项租户级特征开关的安全设计。

## 一、外部代理人门户的双重隔离设计

与 SRM 供应商门户类似，货运代理人绝不能直接进入航司内部批舱后台。系统在路由、权限与数据绑定三层实施硬隔离：

```mermaid
flowchart LR
    U["CARGO_AGENT 账号<br/>仅持 booking:portal:access"] --> ROUTER["前端独立路由<br/>/agent-portal"]
    ROUTER --> CTRL["BookingPortalController<br/>/api/booking/portal/**"]
    CTRL --> GUARD["AgentPortalAccessGuard<br/>校验 bkg_agent_portal_user.status=ACTIVE"]
    GUARD --> BIND["锁定权威身份<br/>agentCode=AGT001 / accAgentCode=SH0001"]
    BIND --> ENGINE["复用 BookingValidationEngine<br/>12 步校验内核"]
```

1. 权限零交叉：种子脚本 scripts/sql/seed/cargo-permissions.sql 明确将 booking:portal:access 排除在 SUPER_ADMIN/CARGO_CONTROLLER 管理端目录外，同时将 CARGO_AGENT 严格限定为仅拥有 booking:portal:access，即使代理尝试手工拼凑 `/api/booking/approve/**` 或 `/api/booking/cba/**` 也会被 @PreAuthorize 直接 403 拦截。
2. 权威身份由后端覆盖，绝不信任前端传参：每次门户请求都先经过 AgentPortalAccessGuard 反查 bkg_agent_portal_user，确认当前登录 user_id 存在且 status = ACTIVE，随后强制用数据库中的 agent_code / acc_agent_code 覆盖查询过滤与建单归属字段，彻底堵死“改包冒充其他代理人订舱或偷看他人运单”的水平越权漏洞。
3. 事件驱动站内通知：建单、批复 SS/UU、无转有 ALLOCATE_SS/ALLOCATE_NN、单票与级联转订（TRANSFER/CASCADE_TRANSFER）均由 BookingPostProcessConsumer 自动写入 bkg_portal_notification，代理在门户「站内通知」页实时查看并消警。

![代理人门户站内通知实景：按权威代理身份推送全部批复、分票与转订状态回执](../images/zh-CN/cargo-agent-portal-notify.png)

## 二、OpenAPI 开放通道：统一校验内核，零规则分叉

面向外部货代系统或集成平台的 `/api/booking/open/**`（受 booking:open:read 与 booking:open:write 权限控制）并非另写一套简化逻辑，而是与后台管理端、代理人门户完全共用同一套 BookingValidationEngine 12 步校验与实时算价内核。这保证了无论订舱从 Web 后台、代理人门户还是 OpenAPI 进来：
- IATA 模 7 与 112 票证号段防线完全一致；
- 禁运规则（REX）、截单/联程 MCT、CRM 代理信用与包舱保护完全一致；
- RFS 卡车补段附件校验、协议配额与自动确认判定完全一致。

## 三、6 项租户级特征开关与按需工作流解耦

不同航司在系统切换初期往往有差异化的兼容诉求（例如临时跳过旧票证校验、或在接入外部审批流前先本地直通）。omni-booking 在 bkg_config_flag 中定义了 6 项按租户隔离的特征开关，并坚持“全量默认关闭（enabled = 0）+ 零 Flowable 硬依赖”原则：

| 开关键（flag_key） | 默认值 | 开启后的运行语义 | 生产安全建议 |
|---|---|---|---|
| SPC_BOOKING_FLIGHT_DEP_SS | 0（关） | 跳过航班已起飞时间窗口校验（批复/转订/变更/补运/无转有 24h 与改备注 48h 均按未起飞放行） | 仅限历史补录或联调窗口临时开启 |
| SPC_BOOKING_SALES_POLICY_EXTERNAL_VALIDATION | 0（关） | 仅查本地舱位政策开关，不与 omni-pricing 求外部政策交集 | 生产保持关闭，确保运价与舱位政策一致 |
| SPC_AGENT_TICKET_SKIP_VALIDATION | 0（关） | 新建、修改、无转有跳过 112 票证代理归属校验 | 生产严禁长期开启，防止越权盗用号段 |
| SPC_AGENT_TICKET_USE_INTERNAL | 0（关） | 112 票证校验优先走内部结算号段通道 | 按航司票证结算架构决定 |
| SPC_BOOKING_CHANGE_TRIGGER_WORKFLOW | 0（关） | 跳过订舱变更审批流触发，变更单停留在 APPLYING 由航控手工处置 | 未部署 omni-workflow 时可按需开启 |
| SPC_BOOKING_ENABLE_WORKFLOW_APPROVAL | 0（关） | 订舱变更跳过工作流在提交事务内直接生效并置 AGREED | 仅限无需二级审批的小型演练环境 |

- 零 Flowable 侵入：omni-booking 绝不引入 Flowable 运行时或 omni-common-workflow 强耦合，所有审批流程编排保留在独立微服务 omni-workflow（8103）中，通过开关与可靠消息实现松耦合协同。

![规则与开关配置实景：集中管理 6 项默认关闭的租户级兼容开关与禁运/自动确认规则](../images/zh-CN/booking-approve-rules.png)

![航空货运 6 项租户特征开关种子定义实证](../images/zh-CN/evidence-cargo-booking-flags-sql.png)

## 延伸阅读

- 上一章：[4. CBA 预配快照、FBL/4 报文与拉货收益滚动](cargo-cba-fbl-and-pull-goods.md)
- 日常实操：[航空货运教程（四）：代理人门户与审批特征规则](usage-cargo-portal-rules.md)
- 完整契约：[航空货运订舱域工程事实](../cargo-booking.md)
