/**
 * @module stores/workspaceSignals
 * @description 工作台业务信号卡独立状态库（与 `stores/workspace.ts` 解耦，不改动原有系统统计卡契约）。
 *
 * 每张业务信号卡发请求前必须依次通过四道门控：
 * 1. 登录态与有效 `(tenantId, userId)`；
 * 2. 当前部署包含对应模块（`isDeploymentPermissionEnabled`）；
 * 3. 当前账号持有对应概览权限码（`*:overview:list`）；
 * 4. 命中同期 A/B 实验桶（`isSignalCardBucketed`，由 `VITE_WORKSPACE_SIGNAL_ROLLOUT` 控制，默认 50%）。
 * 任一门控未通过即落 `unavailable` 且发起 0 次请求；失败使用 `describeError` 归一化，绝不透传后端原文。
 */
import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { getAssetOverviewSummary } from '@/api/asset-overview'
import { getCrmOverviewSummary } from '@/api/crm-overview'
import { getProcurementOverviewSummary } from '@/api/procurement-overview'
import { getSrmOverviewSummary } from '@/api/srm-overview'
import { usePermissionStore } from '@/stores/permission'
import { useUserStore } from '@/stores/user'
import { isDeploymentPermissionEnabled } from '@/utils/deployment-modules'
import { describeError } from '@/utils/errors'
import { getTenantIdFromToken, getUserIdFromToken } from '@/utils/jwt'
import {
  WORKSPACE_SIGNAL_CARD_CAPACITY,
  WORKSPACE_SIGNAL_REGISTRY,
  isSignalCardBucketed,
  type WorkspaceSignalCardDefinition,
  type WorkspaceSignalCardId,
} from '@/utils/workspace-signals'
import type { ErrorDisplay } from '@/utils/error-display'
import type { WorkspaceExperimentBucket } from '@/utils/workspace-telemetry'

/** 业务信号卡状态。 */
export type WorkspaceSignalStatus = 'idle' | 'unavailable' | 'loading' | 'loaded' | 'empty' | 'failed'

/** 单项业务信号指标。 */
export interface WorkspaceSignalMetric {
  id: string
  labelKey: string
  value: number | null
  /** 异常突出语义：大于 0 时可高亮提示。 */
  emphasis?: 'warning' | 'default'
}

/** 单张业务信号卡快照。 */
export interface WorkspaceSignalCardState {
  status: WorkspaceSignalStatus
  metrics: WorkspaceSignalMetric[]
  display: ErrorDisplay | null
}

function blankSignalCard(status: WorkspaceSignalStatus): WorkspaceSignalCardState {
  return { status, metrics: [], display: null }
}

/** 解析放量百分比（0~100），WP-WS-04 定型后默认 100% 全量放开，仍支持通过环境变量调整分流。 */
function resolveDefaultRolloutPercent(): number {
  const env = (import.meta as unknown as { env?: Record<string, string | undefined> }).env
  const raw = env?.VITE_WORKSPACE_SIGNAL_ROLLOUT
  if (raw === undefined || raw.trim() === '') return 100
  const parsed = Number(raw)
  if (!Number.isFinite(parsed)) return 100
  return Math.min(100, Math.max(0, parsed))
}

function readMetricCount(source: Record<string, unknown>, key: string): number | null {
  const value = source[key]
  if (typeof value === 'number') return Number.isFinite(value) ? value : null
  if (typeof value === 'string' && /^\d+$/.test(value.trim())) {
    const parsed = Number(value.trim())
    return Number.isSafeInteger(parsed) ? parsed : null
  }
  return null
}

function mapSignalMetrics(cardId: WorkspaceSignalCardId, payload: unknown): WorkspaceSignalMetric[] | null {
  if (payload === null || typeof payload !== 'object') return null
  const source = payload as Record<string, unknown>
  let metrics: WorkspaceSignalMetric[]
  if (cardId === 'crm') {
    metrics = [
      { id: 'overdueFollowupCount', labelKey: 'workspace.signals.crm.overdueFollowup', value: readMetricCount(source, 'overdueFollowupCount'), emphasis: 'warning' },
      { id: 'todayFollowupCount', labelKey: 'workspace.signals.crm.todayFollowup', value: readMetricCount(source, 'todayFollowupCount'), emphasis: 'default' },
      { id: 'openOpportunityCount', labelKey: 'workspace.signals.crm.openOpportunity', value: readMetricCount(source, 'openOpportunityCount'), emphasis: 'default' },
    ]
  } else if (cardId === 'srm') {
    metrics = [
      { id: 'pendingReviewCount', labelKey: 'workspace.signals.srm.pendingReview', value: readMetricCount(source, 'pendingReviewCount'), emphasis: 'warning' },
      { id: 'suspendedCount', labelKey: 'workspace.signals.srm.suspended', value: readMetricCount(source, 'suspendedCount'), emphasis: 'warning' },
      { id: 'totalSuppliers', labelKey: 'workspace.signals.srm.totalSuppliers', value: readMetricCount(source, 'totalSuppliers'), emphasis: 'default' },
    ]
  } else if (cardId === 'procurement') {
    metrics = [
      { id: 'pendingApprovalRequisitionCount', labelKey: 'workspace.signals.procurement.pendingRequisition', value: readMetricCount(source, 'pendingApprovalRequisitionCount'), emphasis: 'warning' },
      { id: 'waitingQuotationRfqCount', labelKey: 'workspace.signals.procurement.waitingRfq', value: readMetricCount(source, 'waitingQuotationRfqCount'), emphasis: 'default' },
      { id: 'draftGoodsReceiptCount', labelKey: 'workspace.signals.procurement.draftReceipt', value: readMetricCount(source, 'draftGoodsReceiptCount'), emphasis: 'default' },
    ]
  } else {
    metrics = [
      { id: 'disposalPendingCount', labelKey: 'workspace.signals.asset.disposalPending', value: readMetricCount(source, 'disposalPendingCount'), emphasis: 'warning' },
      { id: 'transferCount', labelKey: 'workspace.signals.asset.transferCount', value: readMetricCount(source, 'transferCount'), emphasis: 'default' },
      { id: 'inStockCount', labelKey: 'workspace.signals.asset.inStockCount', value: readMetricCount(source, 'inStockCount'), emphasis: 'default' },
    ]
  }
  return metrics.some((item) => item.value !== null) ? metrics : null
}

async function fetchSignalPayload(cardId: WorkspaceSignalCardId): Promise<unknown> {
  if (cardId === 'crm') return (await getCrmOverviewSummary()).data.data
  if (cardId === 'srm') return (await getSrmOverviewSummary()).data.data
  if (cardId === 'procurement') return (await getProcurementOverviewSummary()).data.data
  return (await getAssetOverviewSummary()).data.data
}

export const useWorkspaceSignalsStore = defineStore('workspaceSignals', () => {
  const userStore = useUserStore()
  const permissionStore = usePermissionStore()

  /** 同期 A/B 实验放量比例（0~100）。 */
  const rolloutPercent = ref<number>(resolveDefaultRolloutPercent())

  /** 按卡片 ID 存放的实时状态。 */
  const cards = ref<Record<WorkspaceSignalCardId, WorkspaceSignalCardState>>({
    crm: blankSignalCard('idle'),
    srm: blankSignalCard('idle'),
    procurement: blankSignalCard('idle'),
    asset: blankSignalCard('idle'),
  })

  const inFlight = new Map<WorkspaceSignalCardId, Promise<void>>()

  /** 当前登录身份（取自 JWT claim，用于确定性分桶与无 PII 遥测）。 */
  const currentIdentity = computed<{ tenantId: number; userId: number } | null>(() => {
    const token = userStore.token
    if (token === '') return null
    const tenantId = getTenantIdFromToken(token)
    const userId = getUserIdFromToken(token)
    if (tenantId === null || userId === null) return null
    if (!Number.isFinite(tenantId) || !Number.isFinite(userId)) return null
    return { tenantId, userId }
  })

  /** 当前用户在同期 A/B 实验中的分桶。 */
  const experimentBucket = computed<WorkspaceExperimentBucket>(() => {
    const identity = currentIdentity.value
    if (identity === null) return 'control'
    return isSignalCardBucketed(identity.tenantId, identity.userId, rolloutPercent.value)
      ? 'treatment'
      : 'control'
  })

  /** 判定单张信号卡当前是否允许展示与请求。 */
  function isCardAllowed(def: WorkspaceSignalCardDefinition): boolean {
    if (currentIdentity.value === null) return false
    if (experimentBucket.value !== 'treatment') return false
    if (!isDeploymentPermissionEnabled(def.permissionCode)) return false
    return permissionStore.permissions.includes(def.permissionCode)
  }

  /** 当前账号在工作台首屏可见的业务信号卡定义（严格不超唯一容量上限 4）。 */
  const visibleDefinitions = computed<readonly WorkspaceSignalCardDefinition[]>(() =>
    WORKSPACE_SIGNAL_REGISTRY.filter((def) => isCardAllowed(def)).slice(0, WORKSPACE_SIGNAL_CARD_CAPACITY),
  )

  /** 载入单张业务信号卡；未通过权限或分桶门控时直接落 `unavailable` 且不发请求。 */
  function loadCard(cardId: WorkspaceSignalCardId): Promise<void> {
    const existing = inFlight.get(cardId)
    if (existing !== undefined) return existing

    const def = WORKSPACE_SIGNAL_REGISTRY.find((item) => item.id === cardId)
    if (!def || !isCardAllowed(def)) {
      cards.value[cardId] = blankSignalCard('unavailable')
      return Promise.resolve()
    }

    cards.value[cardId] = blankSignalCard('loading')
    const task = performLoad(cardId).finally(() => {
      inFlight.delete(cardId)
    })
    inFlight.set(cardId, task)
    return task
  }

  async function performLoad(cardId: WorkspaceSignalCardId): Promise<void> {
    try {
      const payload = await fetchSignalPayload(cardId)
      const metrics = mapSignalMetrics(cardId, payload)
      if (metrics === null) {
        cards.value[cardId] = blankSignalCard('failed')
        return
      }
      const isEmpty = metrics.every((item) => item.value === 0)
      cards.value[cardId] = { status: isEmpty ? 'empty' : 'loaded', metrics, display: null }
    } catch (error) {
      cards.value[cardId] = { status: 'failed', metrics: [], display: describeError(error) }
    }
  }

  /** 刷新全部当前可见的业务信号卡。 */
  function refreshVisible(): void {
    for (const def of visibleDefinitions.value) {
      void loadCard(def.id)
    }
  }

  /** 允许测试显式设置同期 A/B 放量比例。 */
  function setRolloutPercent(percent: number): void {
    rolloutPercent.value = Math.min(100, Math.max(0, percent))
  }

  return {
    cards,
    rolloutPercent,
    currentIdentity,
    experimentBucket,
    visibleDefinitions,
    loadCard,
    refreshVisible,
    setRolloutPercent,
  }
})
