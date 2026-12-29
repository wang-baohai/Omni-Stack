# 个人工作台信息架构（IA）演进：从静态列表到云控制台开工桌面

> 一句话看懂本文：当企业应用从 5 个模块膨胀到 16 个 ERP 与平台模块时，工作台首页最容易退化成“满屏瓷砖 + 慢查询泥潭”。本文拆解 Omni-Stack 如何通过 4 视角分离、开工桌面与运维看板分流、以及行动信号优先的信息架构重构，让业务人员一登录就能直奔今天最紧急的事。

## 一、为什么“大而全首页”会在 ERP 规模下失灵？

早期只有 4~5 个业务模块时，把“所有应用入口 + 审批表格 + 任务列表 + 系统监控”全部堆在首页看起来很方便。但当 Omni-Stack 演进到 5 大业务域、16 个业务与平台应用后，这套旧架构立刻暴露出三个典型反模式：

| 直觉陷阱 | 真实线上后果 | 云控制台 IA 工程解法 |
| --- | --- | --- |
| 把 16 个应用全平铺在首屏 | 用户每天要滚两屏才能看到待办审批；新模块越多，首屏信噪比越低 | 拆出独立 apps 视角与全局应用抽屉，overview 视角只保留“今天要处理什么” |
| 在首屏预挂载审批与任务重表格 | 每次刷新首页同时发出 6~10 个列表请求，即使用户只想跳去采购单也被迫等待 | 采用 mountedTabs 首次激活懒挂载，首屏只拉轻量的聚合计数与最多 4 张信号卡 |
| 业务账号和运维账号共用同一个后台首页 | 销售或采购误入 /admin/dashboard 看到一堆 JVM/中间件技术基线，一脸茫然 | 严格分流：纯业务账号访问 /admin/dashboard 自动重定向至 /workspace，仅 system:* / monitor:* 账号可见运维诊断页 |

## 二、4 视角分离与路由分流全景

重构后的个人工作台（/workspace/overview）以行动与业务信号优先为核心原则，把概览、应用目录、审批和个人任务拆成可独立切换的视角。实际页面为 [workspace/index.vue](../../omni-frontend/src/views/workspace/index.vue)，目录组件为 [WorkspaceAppCatalog.vue](../../omni-frontend/src/components/workspace/WorkspaceAppCatalog.vue)，路由守卫见 [router/index.ts](../../omni-frontend/src/router/index.ts)。下列流程只描述路由分流，不表示运维页对纯业务账号公开。

```mermaid
flowchart TD
    LOGIN["内部账号登录"] --> CHECK{"具备 system:* 或<br/>monitor:* 权限?"}
    CHECK -- "纯业务访问运维页" --> REDIRECT["路由守卫自动重定向<br/>至 /workspace"]
    CHECK -- "运维/系统管理员" --> OPS["/admin/dashboard<br/>平台技术基线与运维诊断"]
    CHECK -- "默认入口" --> WS["/workspace/overview<br/>个人工作台"]
    REDIRECT --> WS

    subgraph FOUR_VIEWS["工作台 4 大视角（按需挂载）"]
        V1["overview 概览视角<br/>状态卡 · 信号卡 · 紧凑侧轨"]
        V2["apps 应用目录视角<br/>5 域 16 应用检索与收藏"]
        V3["approvals 待办审批<br/>懒挂载 · #approvals"]
        V4["jobs 个人任务视角<br/>懒挂载 · #my-tasks"]
    end

    WS --> V1
    WS --> V2
    WS --> V3
    WS --> V4
```

每个视角的职责与明确禁止事项被写入工程基线 [workspace-ia.md](../design/workspace-ia.md)，防止后续迭代重新堆砌：

| 路由 / 视角 | 定位与职责 | 可见受众 | 明确禁止事项 |
| --- | --- | --- | --- |
| /workspace/overview（overview） | 行动中枢（待办审批与个人任务状态卡 + 最多 4 张业务信号卡）+ 紧凑个人侧轨（身份、最近访问 Top 6、我的收藏） | 全部内部管理/业务账号 | 禁止平铺 16 个应用瓷砖；禁止首屏预挂载审批/任务表格；禁止用菜单加载态阻塞账户卡 |
| /workspace/overview（apps） | 独立全宽应用目录 WorkspaceAppCatalog（按 5 域分组 + 关键字过滤 + 收藏切换），与全局应用抽屉使用同一领域定义 | 全部内部管理/业务账号 | 目录只展示当前用户已授权且可见的应用，不凭空补齐未授权模块，也不重复渲染右侧信息轨 |
| /workspace/overview（approvals / jobs） | 全宽执行面板，首次激活才挂载组件，保留 #approvals / #my-tasks 锚点兼容 | 按权限可见（workflow:* / 登录态） | 禁止无条件 v-show 首屏预挂载并发拉取明细列表 |
| /admin/dashboard | 平台技术栈基线与开发/运维诊断页 | 仅具备平台运维诊断权限的管理账号；仅供应商角色的账号不能进入管理后台 | 资产自助服务受限账号回到资产自助入口；其他无运维权限账号按守卫重定向，不能一律写成 /workspace |

![平台官网首页入口：区分公开文档浏览与已登录账号进入工作台及控制台的导航分流](../images/zh-CN/platform-site-home.png)

::: tip 为什么保留 #approvals 和 #my-tasks 锚点兼容？
很多通知邮件、待办提醒和历史书签里直接链接到了 /workspace/overview#approvals 或 #my-tasks。工作台在初始化时会解析 URL Hash 并自动切换到对应视角，同时按需挂载该视角组件——既升级了信息架构，又不破坏存量链接。
:::

## 三、双栏主次视觉层级：主工作区与紧凑侧轨

在 overview 视角中，桌面端采用“左主右辅”的双栏布局，让视线自然落在最需要立即采取行动的内容上：

- 左侧主区（行动中枢）：顶部是个人待办审批与个人定时任务的双状态卡，紧接着是经严格治理的业务信号卡区（最多 4 张）。每张卡片只展示 2~3 个等宽数字指标，并强制绑定一个直达 /admin/... 的「前往处理」行动按钮，杜绝“只看数字、找不到入口”的死胡同。
- 右侧紧凑侧轨（个人上下文）：只保留三件高频小事——当前登录账户与租户身份、最近访问 Top 6、以及我的收藏。无论你在哪个业务域穿梭，回到工作台都能一键续接刚才的工作流。

![个人工作台 overview 概览视角：左侧行动中枢与业务信号卡、右侧紧凑个人上下文侧轨](../images/zh-CN/platform-workspace.png)

![工作台 approvals 待办审批全宽视角：按需懒挂载并保留 #approvals 锚点直达能力](../images/zh-CN/platform-approvals.png)

## 四、延伸阅读

- 图文实操：[平台全局与工作台使用指南](usage-platform.md) — 结合四语实测截图体验 4 视角切换、应用抽屉与导航路径
- 下一篇原理：[统一应用抽屉、5 域 16 应用分组与首屏零阻塞加载](workspace-navigation-and-perf.md) — 拆解同源注册表、路由预判与首屏并发控制
- 治理与遥测：[业务信号卡 4 卡上限治理、同期 A/B 分桶与零 PII 信标遥测](workspace-signal-governance-telemetry.md) — 看代码和单测如何强制守住信息架构底线
- 设计规范：[个人工作台信息架构与信号卡治理规范](../design/workspace-ia.md)
