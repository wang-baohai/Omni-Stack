import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'
import { extractBlobDownload, triggerBrowserDownload } from '@/utils/blob-download'

export interface QuotaPeriodItemVO {
  id: number
  quotaId: number
  periodCode: string
  periodStart: string
  periodEnd: string
  plannedWeight: string
  plannedUldCount: number
  marketCompletedWeight: string
  financeCompletedWeight: string
  bookingCompletedWeight: string
  completedUldCount: number
  achievementRate: string
  status: string
}

export interface QuotaAwbDetailVO {
  id: number
  quotaId: number
  fltId: string
  flightNo: string
  flightDate: string
  policyType: string
  awbPrefix: string
  awbNo: string
  blnUld: number
  blnPivotWeight: string
  blnWeightDiff: string
  actualWeight: string
  isIata: number
  segmentStatus: string
}

export interface QuotaReliefVO {
  id: number
  reliefNo: string
  batchNo?: string
  quotaId: number
  reliefType: 'DELAY' | 'REDUCTION' | 'WRONG_ACCOUNT'
  awbNo?: string
  reliefWeight: string
  extendDays: number
  reason: string
  status: string
}

export interface PenaltyRuleVO {
  id: number
  ruleCode: string
  ruleName: string
  di: string
  origin?: string
  dest?: string
  salesPolicyCode?: string
  calcMode: 'FIXED_UNIT' | 'REF_PRICE_PCT'
  fixedUnitPrice?: string | null
  refPricePct?: string | null
  graceThresholdPct: string
  currencyCode: string
  status: string
}

export interface PenaltyRecordVO {
  id: number
  billNo: string
  batchNo: string
  quotaId: number
  agreementNo: string
  agentSixCode: string
  periodStart: string
  periodEnd: string
  shortfallWeight: string
  unitPenalty: string
  penaltyAmount: string
  currencyCode: string
  status: string
  remark?: string
}

export interface EqMergedRowVO {
  fltId: string
  flightNo: string
  flightDate: string
  policyTypes: string[]
  awbCount: number
  totalBlnUld: number
  mergedBlnPivotWeight: string
  mergedBlnWeightDiff: string
  totalActualWeight: string
  awbNumbers: string[]
}

export function listQuotaPeriods(quotaId?: number) {
  return request.get<ApiResponse<QuotaPeriodItemVO[]>>('/pricing/quota-assessment/periods', {
    params: quotaId ? { quotaId } : undefined,
  })
}

export function listQuotaAwbDetails(quotaId?: number, fltId?: string) {
  return request.get<ApiResponse<QuotaAwbDetailVO[]>>('/pricing/quota-assessment/awb-details', {
    params: { quotaId, fltId },
  })
}

export function pageQuotaReliefs(params?: { pageNum?: number; pageSize?: number; reliefType?: string; status?: string }) {
  return request.get<ApiResponse<PageResult<QuotaReliefVO>>>('/pricing/quota-assessment/reliefs', { params })
}

export function createQuotaRelief(data: {
  quotaId: number
  reliefType: 'DELAY' | 'REDUCTION' | 'WRONG_ACCOUNT'
  awbNo?: string
  reliefWeight: string
  extendDays: number
  reason: string
}) {
  return request.post<ApiResponse<QuotaReliefVO>>('/pricing/quota-assessment/reliefs', data)
}

export function batchActionQuotaReliefs(ids: number[], action: 'SUBMIT' | 'APPROVE' | 'REJECT') {
  return request.post<ApiResponse<QuotaReliefVO[]>>('/pricing/quota-assessment/reliefs/batch-action', { ids, action })
}

export function listPenaltyRules() {
  return request.get<ApiResponse<PenaltyRuleVO[]>>('/pricing/quota-assessment/penalty-rules')
}

export function pagePenaltyRecords(params?: { pageNum?: number; pageSize?: number; batchNo?: string; status?: string }) {
  return request.get<ApiResponse<PageResult<PenaltyRecordVO>>>('/pricing/quota-assessment/penalty-records', { params })
}

export function generatePenaltyBills(data: { startDate: string; endDate: string; defaultReferenceUnitPrice?: string }) {
  return request.post<ApiResponse<PenaltyRecordVO[]>>('/pricing/quota-assessment/penalty-records/generate', data)
}

export function queryEqMergedRows(params?: { startDate?: string; endDate?: string; policyType?: string }) {
  return request.get<ApiResponse<EqMergedRowVO[]>>('/pricing/quota-assessment/eq/rows', { params })
}

/** 安全下载 EQ 合并清单 CSV（零 sessionStorage 竞态） */
export async function downloadEqCsv(params?: { startDate?: string; endDate?: string; policyType?: string }) {
  const res = await request.get<Blob>('/pricing/quota-assessment/eq/export', {
    params,
    responseType: 'blob',
  })
  const { blob, filename } = extractBlobDownload(
    res.data,
    res.headers as Record<string, unknown> | undefined,
    'eq-merged-list.csv',
  )
  triggerBrowserDownload(blob, filename)
}
