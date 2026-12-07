/**
 * @module utils/workspace-signals
 * @description 工作台业务信号卡注册表契约、唯一容量上限（A3）、痛点准入校验（A4）与同期 A/B 确定性分桶（A1）。
 *
 * 治理约束由本模块与 `tests/navigation/workspace-signals-governance.test.ts` 联合强制：
 * - 唯一容量上限：`WORKSPACE_SIGNAL_CARD_CAPACITY = 4`，注册表总容量即首屏最大渲染容量，不存在隐藏态二级池；
 * - 痛点准入：每张已注册卡片必须携带可观测的具体痛点陈述、责任人与证据引用，单测拦截空泛套话；
 * - 同期 A/B：对 `(tenantId, userId)` 做确定性 FNV-1a 32-bit 哈希取模 100，保证同一用户在同一分流比例下桶位稳定。
 */

/** 业务信号卡唯一容量上限（注册表容量 = 运行时首屏最大渲染容量）。 */
export const WORKSPACE_SIGNAL_CARD_CAPACITY = 4 as const

/** 允许接入工作台信号区的业务模块标识。 */
export type WorkspaceSignalCardId = 'crm' | 'srm' | 'procurement' | 'asset'

/** 单张业务信号卡的声明式治理契约。 */
export interface WorkspaceSignalCardDefinition {
  /** 卡片唯一标识，与业务模块编码对齐。 */
  readonly id: WorkspaceSignalCardId
  /** 所属业务模块根编码（与部署裁剪配置一致）。 */
  readonly moduleCode: string
  /** 发请求前必须持有的后端概览权限码（与后端 @PreAuthorize / @ServiceDataScope 一致）。 */
  readonly permissionCode: string
  /** 卡片标题 i18n 键。 */
  readonly titleKey: string
  /** Element Plus 图标名。 */
  readonly icon: string
  /** 点击「前往处理」跳转的站内行动路由，必须以 `/admin/` 开头。 */
  readonly actionRoute: string
  /** 行动按钮文案 i18n 键。 */
  readonly actionLabelKey: string
  /** 准入痛点陈述（A4）：一句话描述具体岗位与可观测动作/频次痛点（非 UI 文案，采用英文以符合 ui:i18n 零硬编码规范，中文同步登记于 docs/design/workspace-ia.md）。 */
  readonly painPointStatement: string
  /** 痛点提出与维护责任人。 */
  readonly painPointOwner: string
  /** 可追溯的证据路径或工单编号（匹配 `docs/plans/...`、`ISSUE-N` 或 `PR-N`）。 */
  readonly painPointEvidenceRef: string
  /** 单卡指标数量上限（严格限定 2 或 3 项，禁止图表与表格）。 */
  readonly maxMetrics: 2 | 3
  /** 对应的前端只读概览 API 模块名（如 `api/crm-overview`）。 */
  readonly apiModule: string
}

/** 禁止出现在痛点陈述中的空泛套话模式（覆盖中英文常见空话）。 */
export const FORBIDDEN_VAGUE_PAIN_POINT_PATTERN =
  /improve efficiency|easy to view|better experience|at a glance|unified display|提升效率|方便查看|优化体验|汇总数据|统一展示|一目了然/i

/** 痛点陈述必须包含的可观测动作、频次或异常状态词（覆盖中英文）。 */
export const OBSERVABLE_PAIN_POINT_PATTERN =
  /\b(daily|weekly|every|open|opens|check|checks|verify|triage|overdue|pending|draft|blocked)\b|每天|每周|每次|打开|切换|核对|排查|确认|超时|逾期|积压|阻塞/i

/** 证据引用格式校验（文档路径、Issue 或 PR 编号）。 */
export const EVIDENCE_REF_PATTERN = /^(docs\/plans\/|ISSUE-\d+|PR-\d+)/

/**
 * 已注册业务信号卡列表（满编 4/4，触达唯一容量上限 `WORKSPACE_SIGNAL_CARD_CAPACITY`；
 * 后续新增任何卡片必须先移除既有卡片，严禁突破容量上限）。
 */
export const WORKSPACE_SIGNAL_REGISTRY: readonly WorkspaceSignalCardDefinition[] = [
  {
    id: 'crm',
    moduleCode: 'crm',
    permissionCode: 'crm:overview:list',
    titleKey: 'workspace.signals.crm.title',
    icon: 'Briefcase',
    actionRoute: '/admin/crm/overview',
    actionLabelKey: 'workspace.signals.openAction',
    painPointStatement: 'Sales rep opens CRM daily to check overdue and due-today customer follow-ups',
    painPointOwner: 'workspace-ia-owner',
    painPointEvidenceRef: 'docs/plans/workspace-ia-refactor/entry-audit.md',
    maxMetrics: 3,
    apiModule: 'api/crm-overview',
  },
  {
    id: 'srm',
    moduleCode: 'srm',
    permissionCode: 'srm:overview:list',
    titleKey: 'workspace.signals.srm.title',
    icon: 'OfficeBuilding',
    actionRoute: '/admin/srm/overview',
    actionLabelKey: 'workspace.signals.openAction',
    painPointStatement: 'Supplier manager checks SRM daily to verify pending supplier reviews and suspended vendors',
    painPointOwner: 'workspace-ia-owner',
    painPointEvidenceRef: 'docs/plans/workspace-ia-refactor/entry-audit.md',
    maxMetrics: 3,
    apiModule: 'api/srm-overview',
  },
  {
    id: 'procurement',
    moduleCode: 'procurement',
    permissionCode: 'procurement:overview:list',
    titleKey: 'workspace.signals.procurement.title',
    icon: 'ShoppingCart',
    actionRoute: '/admin/procurement/overview',
    actionLabelKey: 'workspace.signals.openAction',
    painPointStatement: 'Buyer opens Procurement daily to triage pending requisitions, waiting RFQs and draft receipts',
    painPointOwner: 'workspace-ia-owner',
    painPointEvidenceRef: 'docs/plans/workspace-ia-refactor/entry-audit.md',
    maxMetrics: 3,
    apiModule: 'api/procurement-overview',
  },
  {
    id: 'asset',
    moduleCode: 'asset',
    permissionCode: 'asset:overview:list',
    titleKey: 'workspace.signals.asset.title',
    icon: 'Box',
    actionRoute: '/admin/asset/overview',
    actionLabelKey: 'workspace.signals.openAction',
    painPointStatement: 'Asset custodian checks Asset weekly to verify pending disposals and in-transit transfers',
    painPointOwner: 'workspace-ia-owner',
    painPointEvidenceRef: 'docs/plans/workspace-ia-refactor/entry-audit.md',
    maxMetrics: 3,
    apiModule: 'api/asset-overview',
  },
]

/**
 * 校验信号卡注册表是否满足全部治理约束（容量唯一上限、痛点可观测性、路由与权限规范）。
 *
 * @param cards 待校验的信号卡定义列表
 * @throws {Error} 违反任一条治理规则时抛出具体错误原因
 */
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

/**
 * 计算同期 A/B 实验分桶（FNV-1a 32-bit 哈希）：同一租户同一用户在相同放量比例下结果恒定。
 *
 * @param tenantId 租户 ID
 * @param userId 用户 ID
 * @param rolloutPercent 实验组放量百分比（0~100）
 * @returns 是否命中实验组（true=实验组展示信号卡，false=对照组不展示）
 */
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
