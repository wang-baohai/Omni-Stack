import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'

/** TACT 公布运价记录 */
export interface TactRateVO {
  id: number
  agmId?: number | null
  sourceType: string
  period: string
  di: string
  origin: string
  dest: string
  carrierCode?: string
  cargoCode?: string
  parentCargoCode?: string
  rateClass: string
  weightBreak?: string | null
  unitPrice: string
  currencyCode: string
  effectiveDate: string
  expireDate: string
  status: string
  remark?: string
}

/** TACT 保存载荷 */
export interface TactRateSavePayload {
  agmId?: number | null
  sourceType: string
  period: string
  di: string
  origin: string
  dest: string
  carrierCode?: string
  cargoCode?: string
  parentCargoCode?: string
  rateClass: string
  weightBreak?: string | null
  unitPrice: string
  currencyCode: string
  effectiveDate: string
  expireDate: string
  status: string
  remark?: string
}

/** 特货倍率记录 */
export interface SpecialCargoRateVO {
  id: number
  splCode: string
  splName: string
  di: string
  origin?: string
  dest?: string
  carrierCode?: string
  nMultiplier: string
  mMultiplier: string
  agentMOverride?: string | null
  minChargeFloor?: string | null
  currencyCode: string
  effectiveDate: string
  expireDate: string
  status: string
  remark?: string
}

/** 杂费与服务费记录 */
export interface ExtraChargeRateVO {
  id: number
  extraCode: string
  extraName: string
  chargeCategory: string
  di: string
  origin?: string
  dest?: string
  carrierCode?: string
  splCode?: string
  chargeUnit: string
  unitPrice: string
  minWeight?: string | null
  minCharge?: string | null
  maxCharge?: string | null
  currencyCode: string
  effectiveDate: string
  expireDate: string
  status: string
  remark?: string
}

/** 运单调整记录 */
export interface AwbAdjustRateVO {
  id: number
  adjustNo: string
  adjustType: string
  awbPrefix: string
  awbNo: string
  di: string
  origin: string
  dest: string
  flightNo?: string
  flightDate?: string
  agentSixCode?: string
  isAllIn: number
  bulkyRate?: string | null
  adjustedUnitPrice?: string | null
  adjustedCharge?: string | null
  currencyCode: string
  reason: string
  status: string
  remark?: string
}

/** 单票额外费用记录 */
export interface AwbAdditionalFeeVO {
  id: number
  feeNo: string
  awbPrefix: string
  awbNo: string
  extraCode: string
  amount: string
  currencyCode: string
  reason: string
  status: string
}

/** 航线调整阈值 */
export interface AdjustThresholdVO {
  id: number
  di: string
  origin: string
  dest: string
  maxDiscountPct: string
  minUnitPrice: string
  maxAdjustAmount?: string | null
  currencyCode: string
  status: string
  remark?: string
}

/** 销售指导价记录 */
export interface GuideRateVO {
  id: number
  guideNo: string
  di: string
  origin: string
  dest: string
  cargoType: string
  breakCode: string
  weightBreak?: string | null
  guidePrice: string
  minGuidePrice: string
  currencyCode: string
  periodCode: string
  effectiveDate: string
  expireDate: string
  sourceType: string
  status: string
  remark?: string
}

/** 指导价自动生成配置 */
export interface GuideGenConfigVO {
  id: number
  configCode: string
  di: string
  origin: string
  dest: string
  cargoType: string
  quantilePct: string
  floorRatio: string
  lookbackDays: number
  validityDays: number
  currencyCode: string
  status: string
  remark?: string
}

/** 指导价生成汇总 */
export interface GuideGenerateSummaryVO {
  periodCode: string
  effectiveDate: string
  generatedCount: number
  closedPreviousCount: number
}

/** 匹配优先级规则 */
export interface RuleMatchPriorityVO {
  id: number
  ruleCode: string
  ruleName: string
  di: string
  policyType: string
  priorityOrder: number
  agmRuleMode: string
  status: string
  remark?: string
}

/** 兜底匹配规则 */
export interface RuleBottomMatchVO {
  id: number
  ruleCode: string
  ruleName: string
  di: string
  salesPolicyCode: string
  exclusionAgmTypes?: string
  fallbackOrder: number
  status: string
  remark?: string
}

/** TACT 杂费排除规则 */
export interface RuleTactExtraVO {
  id: number
  ruleCode: string
  di: string
  origin?: string
  dest?: string
  carrierCode?: string
  excludedExtraCodes: string
  status: string
  remark?: string
}

/** 多线联动规则 */
export interface RuleLinkageVO {
  id: number
  ruleCode: string
  ruleName: string
  di: string
  mainOrigin: string
  mainDest: string
  addonOrigin: string
  addonDest: string
  linkageMode: string
  discountRate: string
  status: string
  remark?: string
}

export function pageTactRates(params?: { pageNum?: number; pageSize?: number; di?: string; origin?: string; dest?: string; period?: string }) {
  return request.get<ApiResponse<PageResult<TactRateVO>>>('/pricing/special/tact-rates', { params })
}
export function createTactRate(data: TactRateSavePayload) {
  return request.post<ApiResponse<TactRateVO>>('/pricing/special/tact-rates', data)
}
export function updateTactRate(id: number, data: TactRateSavePayload) {
  return request.put<ApiResponse<TactRateVO>>(`/pricing/special/tact-rates/${id}`, data)
}
export function deleteTactRate(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/special/tact-rates/${id}`)
}

export function pageSpecialCargos(params?: { pageNum?: number; pageSize?: number; di?: string; splCode?: string }) {
  return request.get<ApiResponse<PageResult<SpecialCargoRateVO>>>('/pricing/special/special-cargos', { params })
}
export function createSpecialCargo(data: Omit<SpecialCargoRateVO, 'id'>) {
  return request.post<ApiResponse<SpecialCargoRateVO>>('/pricing/special/special-cargos', data)
}
export function deleteSpecialCargo(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/special/special-cargos/${id}`)
}

export function pageExtraCharges(params?: { pageNum?: number; pageSize?: number; di?: string; extraCode?: string; chargeCategory?: string }) {
  return request.get<ApiResponse<PageResult<ExtraChargeRateVO>>>('/pricing/special/extra-charges', { params })
}
export function createExtraCharge(data: Omit<ExtraChargeRateVO, 'id'>) {
  return request.post<ApiResponse<ExtraChargeRateVO>>('/pricing/special/extra-charges', data)
}
export function deleteExtraCharge(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/special/extra-charges/${id}`)
}

export function pageAwbAdjusts(params?: { pageNum?: number; pageSize?: number; adjustType?: string; awbNo?: string }) {
  return request.get<ApiResponse<PageResult<AwbAdjustRateVO>>>('/pricing/special/awb-adjusts', { params })
}
export function createAwbAdjust(data: Partial<AwbAdjustRateVO>) {
  return request.post<ApiResponse<AwbAdjustRateVO>>('/pricing/special/awb-adjusts', data)
}
export function deleteAwbAdjust(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/special/awb-adjusts/${id}`)
}

export function pageAdditionalFees(params?: { pageNum?: number; pageSize?: number; awbNo?: string }) {
  return request.get<ApiResponse<PageResult<AwbAdditionalFeeVO>>>('/pricing/special/additional-fees', { params })
}
export function createAdditionalFee(data: Partial<AwbAdditionalFeeVO>) {
  return request.post<ApiResponse<AwbAdditionalFeeVO>>('/pricing/special/additional-fees', data)
}
export function deleteAdditionalFee(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/special/additional-fees/${id}`)
}

export function listAdjustThresholds(di?: string) {
  return request.get<ApiResponse<AdjustThresholdVO[]>>('/pricing/special/adjust-thresholds', { params: di ? { di } : undefined })
}

export function pageGuideRates(params?: { pageNum?: number; pageSize?: number; di?: string; origin?: string; dest?: string; status?: string }) {
  return request.get<ApiResponse<PageResult<GuideRateVO>>>('/pricing/special/guide-rates', { params })
}
export function listGuideConfigs() {
  return request.get<ApiResponse<GuideGenConfigVO[]>>('/pricing/special/guide-configs')
}
export function triggerGuideGenerate(effectiveDate?: string) {
  return request.post<ApiResponse<GuideGenerateSummaryVO>>('/pricing/special/guide-rates/generate', null, {
    params: effectiveDate ? { effectiveDate } : undefined,
  })
}

export function listMatchPriorities(di?: string) {
  return request.get<ApiResponse<RuleMatchPriorityVO[]>>('/pricing/special/rules/match-priority', { params: di ? { di } : undefined })
}
export function createMatchPriority(data: Omit<RuleMatchPriorityVO, 'id'>) {
  return request.post<ApiResponse<RuleMatchPriorityVO>>('/pricing/special/rules/match-priority', data)
}
export function deleteMatchPriority(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/special/rules/match-priority/${id}`)
}

export function listBottomMatches(di?: string) {
  return request.get<ApiResponse<RuleBottomMatchVO[]>>('/pricing/special/rules/bottom-match', { params: di ? { di } : undefined })
}
export function listTactExtraRules(di?: string) {
  return request.get<ApiResponse<RuleTactExtraVO[]>>('/pricing/special/rules/tact-extra', { params: di ? { di } : undefined })
}
export function listLinkageRules(di?: string) {
  return request.get<ApiResponse<RuleLinkageVO[]>>('/pricing/special/rules/linkage', { params: di ? { di } : undefined })
}
