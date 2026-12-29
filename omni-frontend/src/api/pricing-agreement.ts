import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'

/** 二级计价模板视图 */
export interface TemplateL2VO {
  id: number
  l1Id: number
  templateCode: string
  templateName: string
  pricingMeth: string
  packageType: string
  pmFlag: number
  optimalFlag: number
  bookingFlag: number
  weightLevelCode?: string
  densityLevelCode?: string
  defaultSalesPolicyCode?: string
  status: string
  remark?: string
}

/** 一级模板树视图 */
export interface TemplateTreeVO {
  id: number
  templateCode: string
  templateName: string
  businessLine: string
  di: string
  status: string
  remark?: string
  children: TemplateL2VO[]
}

/** 一级模板保存载荷 */
export interface TemplateL1SavePayload {
  templateCode: string
  templateName: string
  businessLine: string
  di: string
  status: string
  remark?: string
}

/** 二级模板保存载荷 */
export interface TemplateL2SavePayload {
  l1Id: number
  templateCode: string
  templateName: string
  pricingMeth: string
  packageType: string
  pmFlag: number
  optimalFlag: number
  bookingFlag: number
  weightLevelCode?: string
  densityLevelCode?: string
  defaultSalesPolicyCode?: string
  status: string
  remark?: string
}

/** 协议价格单元格输入 */
export interface AgreementPriceInput {
  breakCode: string
  weightBreak?: string | null
  densityCode?: string
  uldType?: string
  priceType: string
  unitPrice: string
  sortOrder: number
}

/** 协议航线与适用条件输入 */
export interface AgreementItemInput {
  origin?: string
  dest?: string
  originGroupId?: number | null
  destGroupId?: number | null
  transAirports?: string
  flightNo?: string
  cargoCode?: string
  splCode?: string
  cargoGroupId?: number | null
  uldType?: string
  isAllIn: number
  extraFlag: number
  allowedExtraCodes?: string
  optimalFlag: number
  pmFlag: number
  minCharge?: string | null
  sortOrder: number
  prices: AgreementPriceInput[]
}

/** 多期有效期输入 */
export interface AgreementDateRangeInput {
  startDate: string
  endDate: string
  dayOfWeek: string
}

/** 基准价联动输入 */
export interface AgreementBasePriceInput {
  baseAgreementNo: string
  salesPolicyCodeList: string
  discountRate: string
  adjustAmount: string
}

/** 运价协议草稿保存载荷 */
export interface AgreementSavePayload {
  agreementNo?: string
  agreementName: string
  templateL2Id?: number | null
  pricingMeth: string
  salesPolicyCode: string
  di: string
  agentSixCode?: string
  agentGroupId?: number | null
  vipCode?: string
  productCode?: string
  currencyCode: string
  areaCode: string
  effectiveDate: string
  expireDate: string
  parentAgreementId?: number | null
  remark?: string
  items: AgreementItemInput[]
  dateRanges: AgreementDateRangeInput[]
  basePrices: AgreementBasePriceInput[]
}

/** 运价协议分页项 */
export interface AgreementVO {
  id: number
  agreementNo: string
  agreementName: string
  templateL2Id?: number | null
  pricingMeth: string
  salesPolicyCode: string
  di: string
  agentSixCode?: string
  agentGroupId?: number | null
  vipCode?: string
  productCode?: string
  currencyCode: string
  areaCode: string
  effectiveDate: string
  expireDate: string
  status: string
  versionNo: number
  parentAgreementId?: number | null
  publishTime?: string | null
  processInstanceId?: string | null
  remark?: string
}

/** 协议价格单元格视图 */
export interface AgreementPriceVO extends AgreementPriceInput {
  id: number
}

/** 协议明细行视图 */
export interface AgreementItemVO extends Omit<AgreementItemInput, 'prices'> {
  id: number
  prices: AgreementPriceVO[]
}

/** 多期有效期视图 */
export interface AgreementDateRangeVO extends AgreementDateRangeInput {
  id: number
}

/** 基准价联动视图 */
export interface AgreementBasePriceVO extends AgreementBasePriceInput {
  id: number
}

/** 协议完整详情视图 */
export interface AgreementDetailVO extends AgreementVO {
  items: AgreementItemVO[]
  dateRanges: AgreementDateRangeVO[]
  basePrices: AgreementBasePriceVO[]
}

/** 重叠协议检测项 */
export interface OverlapConflictVO {
  conflictAgreementId: number
  conflictAgreementNo: string
  conflictAgreementName: string
  conflictEffectiveDate: string
  conflictExpireDate: string
  suggestedTruncatedExpireDate?: string | null
  overlapReason: string
}

/** 重叠协议检测汇总 */
export interface OverlapCheckResultVO {
  hasConflict: boolean
  conflicts: OverlapConflictVO[]
}

/** 精确价格差异单元格 */
export interface PriceCellDiffVO {
  routeKey: string
  breakCode: string
  densityCode?: string | null
  uldType?: string | null
  priceType: string
  diffType: 'ADDED' | 'REMOVED' | 'CHANGED'
  oldPrice?: string | null
  newPrice?: string | null
  delta?: string | null
  percentChange?: string | null
}

/** 协议版本精确 Diff 视图 */
export interface AgreementDiffResultVO {
  baseAgreementId: number
  baseAgreementNo: string
  targetAgreementId: number
  targetAgreementNo: string
  currencyCode: string
  decimalScale: number
  addedCount: number
  removedCount: number
  changedCount: number
  diffs: PriceCellDiffVO[]
}

/** 已发布协议删除申请视图 */
export interface AgreementDeleteVO {
  id: number
  deleteNo: string
  agreementId: number
  agreementNo: string
  reason: string
  status: string
  processInstanceId?: string | null
}

/** 发布读模型平铺行 */
export interface RatePublishedVO {
  id: number
  publishedGroupId: number
  agreementId: number
  agreementItemId: number
  agreementNo: string
  pricingMeth: string
  salesPolicyCode: string
  di: string
  origin: string
  dest: string
  agentSixCode?: string
  cargoCode?: string
  splCode?: string
  uldType?: string
  isAllIn: number
  extraFlag: number
  allowedExtraCodes?: string
  optimalFlag: number
  pmFlag: number
  minCharge?: string | null
  currencyCode: string
  effectiveDate: string
  expireDate: string
  publishTime?: string | null
  status: string
}

/** 查询二级运价模板树 */
export function listTemplateTree(params?: { di?: string; status?: string }) {
  return request.get<ApiResponse<TemplateTreeVO[]>>('/pricing/templates/tree', { params })
}

/** 新增一级模板 */
export function createTemplateL1(data: TemplateL1SavePayload) {
  return request.post<ApiResponse<TemplateTreeVO>>('/pricing/templates/l1', data)
}

/** 更新一级模板 */
export function updateTemplateL1(id: number, data: TemplateL1SavePayload) {
  return request.put<ApiResponse<TemplateTreeVO>>(`/pricing/templates/l1/${id}`, data)
}

/** 删除一级模板 */
export function deleteTemplateL1(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/templates/l1/${id}`)
}

/** 新增二级计价模板 */
export function createTemplateL2(data: TemplateL2SavePayload) {
  return request.post<ApiResponse<TemplateL2VO>>('/pricing/templates/l2', data)
}

/** 更新二级计价模板 */
export function updateTemplateL2(id: number, data: TemplateL2SavePayload) {
  return request.put<ApiResponse<TemplateL2VO>>(`/pricing/templates/l2/${id}`, data)
}

/** 删除二级计价模板 */
export function deleteTemplateL2(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/templates/l2/${id}`)
}

/** 分页查询运价协议 */
export function pageAgreements(params?: {
  pageNum?: number
  pageSize?: number
  pricingMeth?: string
  salesPolicyCode?: string
  status?: string
  keyword?: string
}) {
  return request.get<ApiResponse<PageResult<AgreementVO>>>('/pricing/agreements', { params })
}

/** 查询协议完整详情 */
export function getAgreementDetail(id: number) {
  return request.get<ApiResponse<AgreementDetailVO>>(`/pricing/agreements/${id}`)
}

/** 新建协议草稿 */
export function createAgreement(data: AgreementSavePayload) {
  return request.post<ApiResponse<AgreementDetailVO>>('/pricing/agreements', data)
}

/** 更新协议草稿 */
export function updateAgreement(id: number, data: AgreementSavePayload) {
  return request.put<ApiResponse<AgreementDetailVO>>(`/pricing/agreements/${id}`, data)
}

/** 复制既有协议为新版本草稿 */
export function copyAgreement(id: number) {
  return request.post<ApiResponse<AgreementDetailVO>>(`/pricing/agreements/${id}/copy`)
}

/** 提交前重叠协议检测 */
export function checkAgreementOverlaps(id: number) {
  return request.get<ApiResponse<OverlapCheckResultVO>>(`/pricing/agreements/${id}/overlap-check`)
}

/** 获取两个协议版本的精确绿红 Diff */
export function diffAgreements(baseId: number, targetId: number) {
  return request.get<ApiResponse<AgreementDiffResultVO>>('/pricing/agreements/diff', {
    params: { baseId, targetId },
  })
}

/** 草稿直接删除 */
export function deleteAgreementDraft(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/agreements/${id}`)
}

/** 提交协议审批 */
export function submitAgreementForApproval(id: number) {
  return request.post<ApiResponse<AgreementDetailVO>>(`/pricing/agreements/${id}/submit`)
}

/** 已发布协议提交删除审批 */
export function submitAgreementDeleteRequest(id: number, reason: string) {
  return request.post<ApiResponse<AgreementDeleteVO>>(`/pricing/agreements/${id}/delete-request`, { reason })
}

/** 查询协议删除审批单 */
export function listAgreementDeleteRequests(agreementId?: number) {
  return request.get<ApiResponse<AgreementDeleteVO[]>>('/pricing/agreements/delete-requests', {
    params: agreementId ? { agreementId } : undefined,
  })
}

/** 查询已发布读模型行 */
export function listPublishedRows(id: number) {
  return request.get<ApiResponse<RatePublishedVO[]>>(`/pricing/agreements/${id}/published-rows`)
}
