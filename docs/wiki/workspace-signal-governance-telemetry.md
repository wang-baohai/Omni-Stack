# 业务信号卡 4 卡上限治理、同期 A/B 分桶与零 PII 信标遥测

> 一句话看懂本文：信息架构重构最怕的不是上线当天不好看，而是三个月后每个业务团队都想往首页塞一张“我们也很重要”的卡片。本文结合真实源码，拆解 Omni-Stack 如何用编译与单测级强约束锁死 4 卡上限、拦截空泛需求话术，并用确定性 A/B 分桶 + 零 PII 的 Nginx 信标验证工作台改版是否真的提升了处理效率。

## 一、用代码和单测守住首页：为什么不能靠“口头约定”？

几乎所有中后台产品都写过“首页卡片不超过 4 张”的评审纪要，但半年后往往变成 12 张。根本原因在于：口头规范没有机器守门员。

Omni-Stack 把信号卡治理直接写进了 omni-frontend/src/utils/workspace-signals.ts，并由单元测试 workspace-signals-governance.test.ts 在 CI 阶段强行卡门：

- 唯一容量上限（A3）：WORKSPACE_SIGNAL_CARD_CAPACITY = 4，注册表总容量就是首屏最大渲染容量，不允许存在“隐藏态二级卡片池”。想加第 5 张卡，必须先下线一张既有卡片，从根源消灭僵尸卡。
- 痛点准入正则（A4）：每张卡片注册时必须填写 painPointStatement、painPointOwner 和 painPointEvidenceRef。校验函数会用正则直接拦截“提升效率 / 方便查看 / 一目了然 / improve efficiency”这类空泛套话，强制要求包含可观测动作、频次或异常状态词（如 daily、overdue、pending、核对、排查、积压）。
- 强制行动闭环：每张卡片必须声明以 :overview:list 结尾的权限码、以 /admin/ 开头的真实行动路由，且 maxMetrics 只能是 2 或 3（禁止把 ECharts 大图表或分页表格塞进首屏卡片）。

![个人工作台信号卡承载区域：受注册表单测约束的 4 卡容量上限与直达处理入口](../images/zh-CN/platform-workspace.png)

<!-- omni:source path="omni-frontend/src/utils/workspace-signals.ts" -->
```typescript
export function validateSignalRegistry(cards: readonly WorkspaceSignalCardDefinition[]): void {
  if (cards.length > WORKSPACE_SIGNAL_CARD_CAPACITY) {
    throw new Error(
      `signal card count ${cards.length} exceeds unique capacity limit ${WORKSPACE_SIGNAL_CARD_CAPACITY}`,
    )
  }

  const seenIds = new Set<string>()
  for (const card of cards) {
    if (seenIds.has(card.id)) {
      throw new Error(`duplicate signal card id: ${card.id}`)
    }
    seenIds.add(card.id)

    if (!card.permissionCode.endsWith(':overview:list')) {
      throw new Error(`signal card ${card.id} permissionCode must end with :overview:list`)
    }
    if (!card.actionRoute.startsWith('/admin/')) {
      throw new Error(`signal card ${card.id} actionRoute must start with /admin/`)
    }
    if (card.maxMetrics !== 2 && card.maxMetrics !== 3) {
      throw new Error(`signal card ${card.id} maxMetrics must be 2 or 3`)
    }

    const statement = card.painPointStatement.trim()
    if (statement.length < 12 || statement.length > 160) {
      throw new Error(`signal card ${card.id} painPointStatement length out of range: ${statement.length}`)
    }
    if (FORBIDDEN_VAGUE_PAIN_POINT_PATTERN.test(statement)) {
      throw new Error(`signal card ${card.id} painPointStatement contains vague wording`)
    }
    if (!OBSERVABLE_PAIN_POINT_PATTERN.test(statement)) {
      throw new Error(`signal card ${card.id} painPointStatement lacks observable action or frequency`)
    }
    if (card.painPointOwner.trim() === '') {
      throw new Error(`signal card ${card.id} missing painPointOwner`)
    }
    if (!EVIDENCE_REF_PATTERN.test(card.painPointEvidenceRef.trim())) {
      throw new Error(`signal card ${card.id} invalid painPointEvidenceRef: ${card.painPointEvidenceRef}`)
    }
  }
}
```

## 二、同期 A/B 确定性分桶：零后端改动的科学灰度

信号卡上线后，如何客观判断“展示信号卡”真的比“纯应用目录入口”更快把用户带到业务处理页？最常见的方法是做同期 A/B 实验（treatment 展示信号卡，control 不展示）。

为了避免给后端额外增加实验配置库和远程分桶 RPC，Omni-Stack 在前端使用 FNV-1a 32-bit 确定性哈希 对 ws-signal:${tenantId}:${userId} 取模 100：

<!-- omni:source path="omni-frontend/src/utils/workspace-signals.ts" -->
```typescript
export function isSignalCardBucketed(
  tenantId: number,
  userId: number,
  rolloutPercent: number,
): boolean {
  if (!Number.isFinite(tenantId) || !Number.isFinite(userId)) return false
  if (!Number.isFinite(rolloutPercent) || rolloutPercent <= 0) return false
  if (rolloutPercent >= 100) return true

  const input = `ws-signal:${tenantId}:${userId}`
  let hash = 0x811c9dc5
  for (let i = 0; i < input.length; i += 1) {
    hash ^= input.charCodeAt(i)
    hash = Math.imul(hash, 0x01000193) >>> 0
  }
  return hash % 100 < rolloutPercent
}
```

这个不到 20 行的纯函数同时满足三个实验工程性质：

1. 跨设备恒定：同一个租户的同一个用户在办公室电脑、笔记本或刷新页面后，始终落入同一个桶，不会出现“刷新一下卡片消失了”的闪跳体验。
2. 单调放量：当 rolloutPercent 从 20% 逐步提升到 50% 再到 100% 时，原本已在实验组的用户永远留在实验组，不会反复横跳污染实验样本。
3. 零外部依赖：纯数学计算，离线可用、单测可精确复现。

## 三、零 PII、零阻塞的同源 Nginx 信标遥测

有了实验分桶，下一步是采集点击转化数据（对比 signal_card、app_catalog、app_drawer、recent_entry 四种入口面的点击转化）。但如果在前端引入重型埋点 SDK 或新建后端埋点微服务，既增加维护成本，又容易不小心把用户名、单据号等 PII（个人敏感信息）打进日志。

Omni-Stack 的工程解法极其克制：前端用浏览器原生 navigator.sendBeacon 向同源 Nginx 端点 /_ws_beacon 发一个极简短参数请求，Nginx 直接返回 204 并落结构化访问日志，零后端代码改动、零页面跳转阻塞。

```mermaid
flowchart LR
    CLICK["用户点击工作台入口<br/>信号卡/目录/抽屉/最近访问"] --> BUILD["buildWorkspaceBeaconUrl<br/>白名单短参数 + 字符清洗"]
    BUILD --> HASH["hashTelemetryUserId<br/>FNV-1a 8 位单向摘要"]
    HASH --> BEACON["navigator.sendBeacon<br/>同源 /_ws_beacon 短参数"]
    BEACON --> NGINX["同源 Nginx /_ws_beacon<br/>返回 204 并落结构化日志"]
    BEACON -. "静默 catch" .-> NAV["正常执行前端路由跳转<br/>遥测失败绝不阻塞业务"]
```

![平台可观测监控总览页面：结合同源信标日志与平台指标评估入口改版后的真实效率](../images/zh-CN/monitor-platform.png)

来看核心实现：仅允许 v/s/m/c/b/t/u 七个白名单短参数，所有标识符经过 sanitizeToken 清洗，用户 ID 经过 hashTelemetryUserId 转为 8 位十六进制单向摘要，绝不携带用户名、令牌、路由 query 或业务单据号：

<!-- omni:source path="omni-frontend/src/utils/workspace-telemetry.ts" -->
```typescript
export function buildWorkspaceBeaconUrl(payload: WorkspaceClickPayload): string | null {
  if (!Number.isFinite(payload.tenantId) || !Number.isFinite(payload.userId)) return null
  const moduleCode = sanitizeToken(payload.moduleCode)
  if (moduleCode === '') return null

  const params = new URLSearchParams()
  params.set('v', '1')
  params.set('s', payload.surface)
  params.set('m', moduleCode)
  if (payload.cardId) {
    const cardId = sanitizeToken(payload.cardId)
    if (cardId !== '') params.set('c', cardId)
  }
  params.set('b', payload.bucket)
  params.set('t', String(Math.trunc(payload.tenantId)))
  params.set('u', hashTelemetryUserId(payload.tenantId, payload.userId))
  return `/_ws_beacon?${params.toString()}`
}
```

::: warning 安全红线：为什么绝不能在信标里传明文 userId 或 URL Query？
Nginx 访问日志通常会被集中采集到可观测平台供数据分析团队查询。如果在信标中透传明文用户名或完整业务 URL，会导致单据号、客户名甚至身份信息泄露到低密级分析管道。通过白名单短参数 + FNV-1a 单向摘要，既能按 u 统计去重 UV 和实验留存，又严格守住了零 PII 底线。
:::

## 四、延伸阅读

- 信息架构总览：[个人工作台信息架构（IA）演进](workspace-ia-evolution.md)
- 导航与性能：[统一应用抽屉、5 域 16 应用分组与首屏零阻塞加载](workspace-navigation-and-perf.md)
- 图文教程：[平台全局与工作台使用指南](usage-platform.md)
- 设计基线：[个人工作台信息架构与信号卡治理规范](../design/workspace-ia.md)
