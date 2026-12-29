# 统一应用抽屉、5 域 16 应用分组与首屏零阻塞加载

> 一句话看懂本文：把 16 个应用从首屏移走之后，如何让用户在工作台内“两秒内跳到任何模块”，又在独立业务标签页中专注当前模块不被跨模块跳转打扰，同时不让菜单请求拖慢首屏渲染？本文拆解 Omni-Stack 的5 域同源应用目录、工作台顶栏全局应用抽屉以及首屏零阻塞并发策略。

## 一、为什么把 16 个应用收进“5 大业务域”？

认知心理学里有一个经典结论：人在没有分组的长列表中扫描超过 7~9 个条目时，搜寻耗时呈非线性上升。Omni-Stack 全栈 ERP 包含 16 个核心与业务模块，如果按字母顺序或上线时间平铺，用户每次找“固定资产”或“主数据治理”都像在抽屉里翻杂物。

因此，工作台 apps 视角与工作台顶栏全局应用抽屉共用同一份声明式分组规范（omni-frontend/src/utils/workspace-domains.ts），把全部 16 个应用归纳为 5 个符合企业组织分工的业务域：

```mermaid
flowchart LR
    REGISTRY["单一应用目录源<br/>apps 视角 & 工作台抽屉同源"] --> D1["财务与税务<br/>财务核算"]
    REGISTRY --> D2["供应链与产销<br/>CRM/SRM/采购/销售/库存"]
    REGISTRY --> D3["制造与项目<br/>生产制造·项目管理·固定资产"]
    REGISTRY --> D4["人力与组织<br/>人力资源"]
    REGISTRY --> D5["平台与治理<br/>主数据·系统·字典·监控·调度·工作流"]
```

| 业务域（域编码） | 收录核心应用（权限根编码） | 面向主要角色 | 权限与部署裁剪联动 |
| --- | --- | --- | --- |
| 财务与税务（finance-tax） | 财务核算（finance） | 会计、出纳、财务主管 | 自动过滤未启用预设或无菜单权限的应用 |
| 供应链与产销（supply-sales） | CRM（crm）、SRM（srm）、采购管理（procurement）、销售管理（sales）、库存管理（inventory） | 销售代表、采购员、仓管员 | 支持跨模块联动入口直达，按授权模块动态呈现 |
| 制造与项目（mfg-project） | 生产制造（manufacturing）、项目管理（project）、固定资产（asset） | 计划员、车间主管、项目经理、资产管理员 | 仅对开通对应模块的租户/角色呈现 |
| 人力与组织（hr-org） | 人力资源（hr） | HR 专员、人事主管 | 严格隔离组织人事与薪酬敏感入口 |
| 平台与治理（platform-gov） | 主数据治理（master）、系统管理（system）、字典与编码（base）、运维监控（monitor）、调度中心（job）、工作流（workflow） | MDM 管理员、平台与运维管理员 | 仅向具备治理/运维权限账号开放敏感入口 |

::: tip 同源设计与工作台/业务页的边界隔离
工作台 apps 视角与工作台顶栏“全部应用”抽屉（ConsoleHeader 的非 moduleOnly 模式）读取同一套应用元数据、权限过滤函数与收藏状态（localStorage + 响应式 Store）。你在 apps 视角收藏了「主数据治理」，切回 overview 视角点开工作台顶栏应用抽屉时，它已同步出现在顶部收藏栏，绝不会出现“两处菜单名字不一致”或“收藏不同步”的割裂感。

而在点击具体应用打开的独立业务模块标签页中，ConsoleHeader 运行在 moduleOnly 模式下，刻意隐藏了全局应用抽屉，并将顶栏搜索限定在当前业务模块内，防止用户处理单据时被跨模块跳转打扰；需要跨业务域切换时，切回工作台标签页即可。
:::

![工作台 apps 应用目录视角：按 5 大业务域分组检索并收藏已授权的业务应用](../images/zh-CN/platform-workspace-apps.png)

![工作台顶栏全局应用抽屉：与 apps 视角同源共享 5 域目录与实时收藏状态](../images/zh-CN/platform-app-drawer.png)

## 二、首屏零阻塞加载：把“串行等待”改成“分级并发”

传统后台首页常见的卡顿原因，是把“拉动态菜单树 → 等菜单回来 → 渲染左侧导航 → 再发业务统计请求 → 同时挂载审批表格”写成了一条长串行瀑布，甚至用全局全屏 Loading 盖住整个页面。

Omni-Stack 的工作台采用三级解耦加载策略：

```mermaid
sequenceDiagram
    participant U as 浏览器首屏
    participant STORE as Workspace Store
    participant SIG as WorkspaceSignals Store
    participant AUTH as 权限与菜单接口
    participant BIZ as 业务概览接口(≤4路)

    U->>STORE: 立即渲染页面骨架 + 账户身份卡（零阻塞）
    par 并行独立拉取
        U->>AUTH: 拉取用户权限码与动态菜单
    and
        U->>STORE: 拉取待办审批数 & 个人任务数
    end
    AUTH-->>SIG: 权限码与部署模块开关就绪
    SIG->>SIG: 双重门禁校验（moduleCode + *:overview:list）
    SIG->>BIZ: 仅对通过校验的卡片并行发只读概览请求
    BIZ-->>U: 各卡独立渲染或静默降级为 unavailable
```

### 三个关键工程细节

1. 菜单加载不阻塞账户与状态卡：账户身份来自已解码的会话上下文，待办与任务计数接口独立于菜单树，首屏不会因为菜单接口抖动而白屏。
2. 信号卡独立 Store 与零请求门禁：业务信号卡数据存放在独立的 stores/workspaceSignals.ts，与基础系统卡（stores/workspace.ts）彻底解耦。每张卡片发起请求前必须同时通过部署模块开关和后端概览权限码（*:overview:list）双重检查；不通过时直接标记 unavailable 并发出 0 次网络请求，彻底杜绝无权账号在控制台刷出一片 403 Forbidden 红字。
3. 重面板 mountedTabs 首次激活懒加载：approvals 和 jobs 视角对应的分页表格组件不会在打开 overview 时用 v-show 偷偷预挂载，而是记录一个 mountedTabs 集合——只有当用户真正点击切换（或携带 #approvals / #my-tasks 锚点直达）时才首次挂载并拉取列表，既保住了切回时的状态缓存，又把首屏请求数压到最低。

![工作台 jobs 个人任务全宽视角：首次切换或命中 #my-tasks 锚点时才触发挂载与列表拉取](../images/zh-CN/platform-jobs.png)

::: warning 为什么不能用 v-if 每次销毁，也不能用纯 v-show 首屏全挂？
纯 v-if 会导致用户在 overview 和 approvals 之间来回切换时反复重建表格并丢失筛选条件；纯 v-show 则会在首屏就触发全部隐藏表格的 onMounted 请求。“首次激活置入 mountedTabs（v-if）+ 激活后保活（v-show）” 兼得了首屏轻量化与切换零重载。
:::

## 三、延伸阅读

- 上一篇：[个人工作台信息架构（IA）演进](workspace-ia-evolution.md) — 理解 4 视角分离与业务/运维路由分流
- 下一篇：[业务信号卡 4 卡上限治理、同期 A/B 分桶与零 PII 信标遥测](workspace-signal-governance-telemetry.md) — 深入源码看单测如何锁死 4 卡上限与隐私安全遥测
- 图文教程：[平台全局与工作台使用指南](usage-platform.md)
