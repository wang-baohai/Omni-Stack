# 个人工作台信息架构（IA）与信号卡治理规范

> **生效基线**：`WORKSPACE-IA-2026`  
> **适用范围**：`omni-frontend/src/views/workspace/`、`omni-frontend/src/components/workspace/`、`omni-frontend/src/stores/workspace*.ts`、`omni-frontend/src/utils/workspace-*.ts`

---

## 1. 工作台定位与受众边界

个人工作台（`/workspace/overview`）面向所有已登录的内部业务与管理账号，是**行动与业务信号优先的开工桌面**，回答「今天我有哪些待办、异常和需要立即处理的业务事项」；它**不再**承担全量应用目录平铺职责。

| 路由 / 视角 | 定位与职责 | 可见受众 | 明确禁止事项 |
| --- | --- | --- | --- |
| `/workspace/overview`（`overview` 视角） | 行动中枢（待办审批与个人任务状态卡 + 业务信号卡）+ 紧凑个人侧轨（账户身份、最近访问 Top 6、我的收藏） | 全部内部管理/业务账号 | 禁止平铺全量 16 模块应用目录；禁止首屏预挂载审批/任务重表格；禁止用菜单加载态阻塞账户卡与统计卡 |
| `/workspace/overview`（`apps` 视角） | 独立全宽应用目录（按业务域分组 + 关键字筛选 + 收藏切换），与应用抽屉完全同源 | 全部内部管理/业务账号 | 不再渲染右侧信息轨（`.ws-side`），避免与 `overview` 重复 |
| `/workspace/overview`（`approvals` / `jobs` 视角） | 全宽执行面板，首次激活才挂载组件（`mountedTabs` 懒加载），保留 `#approvals` / `#my-tasks` 锚点兼容 | 按权限可见（`workflow:*` / 登录态） | 禁止无条件首屏 `v-show` 预挂载并发拉列表 |
| `/admin/dashboard` | 平台技术栈基线与开发/运维诊断页 | 仅具备 `system:*` 或 `monitor:*` 权限的账号 | 无运维权限的纯业务账号访问 `/admin` 或 `/admin/dashboard` 一律重定向至 `/workspace` |

---

## 2. 业务信号卡治理规则（代码与单测强约束）

全部治理规则通过 `omni-frontend/src/utils/workspace-signals.ts` 与 `omni-frontend/tests/navigation/workspace-signals-governance.test.ts` 在 `npm run test:unit` 中强制执行，不依赖人工自觉。

### 2.1 唯一容量约束（A3）
- `WORKSPACE_SIGNAL_CARD_CAPACITY = 4` 是**唯一容量上限**：注册表总容量即首屏最大渲染容量，不存在隐藏态二级卡片池。
- 新增第 5 张卡片时单测直接红灯，必须先移除一张旧卡（替换），严禁并存，从根源杜绝僵尸卡。

### 2.2 痛点准入约束（A4）
新增任何卡片前，提交者必须在 `WORKSPACE_SIGNAL_REGISTRY` 中提供以下必填字段并同步登记至本文件第 3 节：
- `painPointStatement`：一句话描述当前可观测的具体痛点（长度 12–120 字符，禁止「提升效率」「方便查看」「优化体验」「汇总数据」「统一展示」「一目了然」等空泛套话，必须包含可观测动作或频次词）。
- `painPointOwner`：该卡的责任人或模块归属。
- `painPointEvidenceRef`：可追溯的调研/审计/工单路径（匹配 `^(docs/plans/|ISSUE-\d+|PR-\d+)`）。
- `actionRoute`：必须指向 `/admin/...` 下的真实可处理业务路由，禁止纯展示无行动入口的统计卡。
- `maxMetrics`：单卡最多展示 `2` 或 `3` 个等宽数字指标，禁止在工作台首屏塞入图表或分页表格。

### 2.3 安全与权限底线
- 信号卡独立存放于 `stores/workspaceSignals.ts`，不污染既有 `stores/workspace.ts` 的系统卡契约。
- 每张卡在发请求前必须通过权限码（`*:overview:list`）与部署模块开关双校验；不通过时落 `unavailable` 且发起 `0` 次请求。
- 行级数据隔离完全由后端 `@ServiceDataScope` 保证；本阶段不做同模块内岗位权限码拆分（深度岗位视图留给各模块 `/admin/<module>/overview`）。

---

## 3. 已注册信号卡登记表

当前容量占用：**`4 / 4`（已满，新增任何卡片须先替换既有卡片）**。

| ID | 模块 | 权限码 | 行动路由 | 痛点一句话陈述 | 责任人 | 证据引用 |
| --- | --- | --- | --- | --- | --- | --- |
| `crm` | CRM | `crm:overview:list` | `/admin/crm/overview` | 销售每天登录系统后需反复打开 CRM 模块确认是否存在逾期与今日待跟进客户 | `workspace-ia-owner` | `docs/plans/workspace-ia-refactor/entry-audit.md` |
| `srm` | SRM | `srm:overview:list` | `/admin/srm/overview` | 供应商管理员每天需确认待审供应商与暂停合作供应商数量，避免准入积压 | `workspace-ia-owner` | `docs/plans/workspace-ia-refactor/entry-audit.md` |
| `procurement` | 采购 | `procurement:overview:list` | `/admin/procurement/overview` | 采购员每天需排查待审批请购、待报价询价单与草稿收货单以防采购阻塞 | `workspace-ia-owner` | `docs/plans/workspace-ia-refactor/entry-audit.md` |
| `asset` | 资产 | `asset:overview:list` | `/admin/asset/overview` | 资产管理员每周需核对待处置资产与调拨中资产状态，确保账实一致 | `workspace-ia-owner` | `docs/plans/workspace-ia-refactor/entry-audit.md` |
