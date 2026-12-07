# WP-R06 C-18 项目盈利授权与 Q-18 回归

状态为计划执行。需求 FIX-09、FIX-10。前置 R01-S03、现有 Project 成员口径与 C-17。交付同租户的项目/字段授权、公共和内部入口保护、两个工作台兼容及 19 位来源 ID 回归，供 R09 和 R10。范围为 Project 受控查询、Finance 盈利投影与权限、必要页面和种子。Q-16 的销售/采购归属保持阻塞。

最小阅读 [WP-501](../WP-501.md) · [C-17/C-18](../contracts.md) · [盈利服务](../../../../omni-backend/omni-finance/src/main/java/com/omni/finance/service/impl/ProjectFinanceServiceImpl.java) · [核心权限流程](../../../core-flows.md) · [API 契约](../../../api-contract.md) · [执行约束](execution.md)。

## WP-R06-S01 在两条盈利入口落实项目范围

**需求映射**　FIX-09。对每次请求校验可信主体、租户、盈利功能权限和项目范围。

**现状与目标检查**　定位 `ProjectFinanceController#profit`、`ProjectProfitInternalController#profit`、`ProjectFinanceServiceImpl#profit`、`ProjectServiceImpl#requireAccessibleProject`、`ProjectInternalClient` 与两个服务的 `SecurityConfig`。公共入口只检查功能码，内部入口由令牌+租户设置系统主体。工程已有 `GatewayPreAuthenticationFilter`、签名断言、`InternalApiAuthenticationFilter` 和 `ServiceIdentityContext`。

**开发范围**　Project 成员范围判定以及 Finance C-18 入口。复用项目所有者、成员和已授权管理员策略，由 Project 返回范围决定。范围校验不改变全局鉴权链或 C-17 的合法机器读取。

**开发**

- **任务描述**　将 Project 授权边界接到 Finance 实际读数前。
- **具体任务项**　可信主体、Project 授权入口、内部调用者清单、故障闭合。
- **代码编写步骤**
  1. 枚举仓库中 C-18 的公共和内部调用方。Project 抽取现有项目判定供原服务和受控范围校验共同使用。保留原来“所属项目不存在”和“同租户超范围”的语义。
  2. 在 Project 增加或复用最小内部读取，仅返回指定 tenantId/projectId 对主体的可见结果。由 Finance 对已认证请求取可信主体，按已有签名身份传递或受控委托机制校验；Project 校验内部凭证、可信委托及租户对应。复用公共服务里的验证逻辑，禁止凭未签名 X-User 头或内部令牌本身推断原用户。
  3. 在 Finance 两个 C-18 入口经同一应用服务完成鉴权再汇总工时和成本。公共入口保留 `finance:project-profit:read`。内部页面类调用需具可验证的授权主体与实际权限，旧调用方迁移后才启用。只有既定允许的系统调用可使用独立限定资源的授权。不能证明权限或 Project 不可用时返回可处理错误，不返金额、存在性或源明细。
  4. 检查 Feign 错误处理、超时和 trace。用测试证明范围校验被所有 C-18 返回路径共用。保持 Forwarded 校验和 Q-18 的 Long/字符串兼容。

**验收步骤**　隔离测试租户中，一个有盈利功能权限但非成员的用户访问该项目返回既有业务鉴权码且 body 无金额。授权成员得到对应项目。异租户、缺可信委托的内部路径拒绝。Project 范围查询不可用时服务可见失败，不泄漏旧缓存。使用已有身份夹具和 Docker 中的 Gateway/API。预期证据 EV-R06-S01。

**完成与交接**　提供调用清单、公共/内部授权合同、已有主体的兼容迁移和失败样例。中断检查调用者是否已有可信上下文。

## WP-R06-S02 约束字段和下钻并复验 19 位 ID

**需求映射**　FIX-09、FIX-10。只返回授权字段和源单，原工时游标、金额精度、源 ID 不变。

**现状与目标检查**　`ProjectFinanceDtos.ProfitView/ProfitLine`、`ProjectFinanceServiceImpl#profit`、`omni-frontend/src/views/project/overview/index.vue` 与 `views/finance/overview/index.vue`。前端用已有 `finance:project-profit:read`，后端统一返回成本及来源。`JacksonConfig` 同时注册 Jackson 2/3 的 Long 序列化，`JacksonFeignDecoder` 和 C-17 typed DTO 已有历史成功。

**开发范围**　Finance 字段映射、权限种子约束、现有页面与本地负例。若需新增明细权限，推荐 `finance:project-profit:detail`，既有限定授权原则适用。权限矩阵须和原业务职责一致，禁止自动扩大授权。

**开发**

- **任务描述**　实现最小可见字段和明细保护，同时保留既有金额和 ID 协议。
- **具体任务项**　字段矩阵、权限码和种子、后端裁剪、双工作台及一次 Q-18 实链路。
- **代码编写步骤**
  1. 从既有权限目录、角色和原 WP 明确摘要和明细矩阵。安全默认只提供已确认开放的字段，成本分解和来源明细要求显式授权。会反推出被隐藏数据的合计同样评估。若现有合同无法确定具体角色可见性，提交最小字段推荐及备选给项目/财务责任人决定，仅停该字段的放开，先交付缺授权拒绝。
  2. 在 Finance 服务统一按矩阵生成响应，字段缺失用兼容可识别表达，避免用零冒充受限数据。来源行按原单权限交集过滤。若需新权限，在本步同步 Auth 前向 changeSet、种子、manifest 和断言并验证当前夹具。由 R09 汇总核对，串行合入共享文件。同步现有两个工作台的 API 类型、权限显示和拒绝反馈，后端继续强制授权。
  3. 服务调用继续以 Java Long 持有 ID，以字符串作为 JSON 边界。复用 C-17 的游标和明细，前端无需把 ID 转 Number。沿用确实受影响的构建、lint 和 API 门。
  4. 配置及证据保留真实 Finance→Project 调用标识。复用正负请求检查请求指标和跨服务 trace，避免记录费率、姓名、敏感来源或使用高基数标签。

**验收步骤**　由 S01 的已授权成员分别使用摘要和明细两类授权，预期摘要无法读受限字段/源行，明细能查已授权来源。准备两笔已确认工时 800.00、400.00 和一笔退回工时。C-17 原始 JSON 两条 ID 为 19 位字符串，`afterId` 只返回后一条，退回排除。Finance C-18 经真实 Feign 返回成本 1,200.00，两条来源 ID 与原件逐位一致。在 Docker 内验证工作台权限和前端 build/lint。预期证据 EV-R06-S02。

**完成与交接**　提供字段矩阵、权限/种子差异、Q-18 对照和两页入口。若授权决定仍未出，只标具体字段阻塞。下游依实际允许场景验收。
