import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'

/** 算价追踪节点 */
export interface TraceEntryVO {
  seq: number
  stage: string
  subSession: string
  decision: string
  detail: string
}

/** 单项杂费计算结果 */
export interface ExtraChargeItemVO {
  extraCode: string
  extraName: string
  chargeCategory: string
  chargeUnit: string
  quantity: string
  unitPrice: string
  amount: string
  currencyCode: string
  source: string
}

/** 航段分摊项 */
export interface SegmentCostVO {
  segmentId?: number | null
  depAirportCode: string
  arrAirportCode: string
  shareRate: string
  segmentPrice: string
  segmentFee: string
}

/** 算价引擎 v2 请求 */
export interface RateCalcV2Request {
  awbPrefix?: string
  awbNo?: string
  focFlag?: boolean
  di: string
  origin: string
  dest: string
  carrierCode?: string
  flightNo?: string
  flightDate?: string
  agentSixCode?: string
  vipCode?: string
  salesPolicyCode?: string
  productCode?: string
  cargoCode?: string
  parentCargoCode?: string
  splCodes?: string
  uldType?: string
  uldCount?: number
  densityCode?: string
  pieces?: number
  grossWeight?: string
  volume?: string
  chargeWeight?: string
  addUpWeight?: string
  targetCurrency?: string
  areaCode?: string
  agentFeeType?: string
  grossFeeRate?: string
  invoiceWeightCharge?: string
  bxlFlag?: boolean
  segments?: Array<{ depAirportCode: string; arrAirportCode: string; distanceWeight: number }>
}

/** 算价引擎 v2 响应 */
export interface RateCalcV2Result {
  hasValidRate: boolean
  traceId: string
  matchedRateType: string
  matchedAgreementId?: number | null
  matchedAgreementNo?: string | null
  salesPolicyCode?: string | null
  pricingMeth?: string | null
  actualRateClass?: string | null
  weightBreakCode?: string | null
  billableWeight: string
  unitPrice?: string | null
  freightCharge?: string | null
  extraTotal: string
  commissionAmount: string
  totalCharge?: string | null
  sourceCurrency: string
  targetCurrency: string
  exchangeRate: string
  convertedTotalCharge?: string | null
  faceChargeAdjusted: boolean
  extraCharges: ExtraChargeItemVO[]
  costSegmentInfos: SegmentCostVO[]
  filterTraces: TraceEntryVO[]
  message: string
}

/** 算价追踪日志实体 */
export interface FreightCalcLogVO {
  id: number
  traceId: string
  awbPrefix?: string
  awbNo?: string
  di: string
  origin: string
  dest: string
  agentSixCode?: string
  salesPolicyCode?: string
  matchedRateType?: string
  matchedAgreementId?: number | null
  matchedAgreementNo?: string | null
  pricingMeth?: string
  actualRateClass?: string
  billableWeight: string
  unitPrice?: string
  freightCharge?: string
  extraTotal: string
  commissionAmount: string
  totalCharge?: string
  currencyCode: string
  exchangeRate: string
  faceChargeAdjusted: number
  extraDetailsJson?: string
  segmentAllocJson?: string
  filterTraceJson?: string
  calcStatus: string
  elapsedMs: number
  remark?: string
  createTime?: string
}

/** 算价异常记录 */
export interface RateAbnormalVO {
  id: number
  abnormalNo: string
  abnormalType: string
  awbPrefix?: string
  awbNo?: string
  di: string
  origin: string
  dest: string
  agentSixCode?: string
  flightDate?: string
  errorMessage: string
  status: string
  retryCount: number
  resolvedBy?: string
  resolvedTime?: string
  resolveRemark?: string
}

/** 国内票面价开关状态 */
export interface FaceChargeSwitchVO {
  enabled: boolean
  syncMode: string
  updatedAt: string
}

export function simulateRateV2(data: RateCalcV2Request) {
  return request.post<ApiResponse<RateCalcV2Result>>('/pricing/calc/simulate-v2', data)
}

export function pageCalcLogs(params?: { pageNum?: number; pageSize?: number; awbNo?: string; matchedRateType?: string; calcStatus?: string }) {
  return request.get<ApiResponse<PageResult<FreightCalcLogVO>>>('/pricing/calc/logs', { params })
}

export function getCalcLogByTraceId(traceId: string) {
  return request.get<ApiResponse<FreightCalcLogVO>>(`/pricing/calc/logs/${traceId}`)
}

export function pageRateAbnormals(params?: { pageNum?: number; pageSize?: number; abnormalType?: string; status?: string; awbNo?: string }) {
  return request.get<ApiResponse<PageResult<RateAbnormalVO>>>('/pricing/calc/abnormals', { params })
}

export function resolveRateAbnormal(id: number, data: { status: 'RESOLVED' | 'IGNORED'; resolveRemark?: string }) {
  return request.post<ApiResponse<RateAbnormalVO>>(`/pricing/calc/abnormals/${id}/resolve`, data)
}

export function recalcRateAbnormal(id: number) {
  return request.post<ApiResponse<RateCalcV2Result>>(`/pricing/calc/abnormals/${id}/recalc`)
}

export function getFaceChargeStatus() {
  return request.get<ApiResponse<FaceChargeSwitchVO>>('/pricing/calc/face-charge/status')
}

export function toggleFaceChargeSwitch() {
  return request.post<ApiResponse<FaceChargeSwitchVO>>('/pricing/calc/face-charge/toggle')
}
