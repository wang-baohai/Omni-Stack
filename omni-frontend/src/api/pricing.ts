/**
 * @module api/pricing
 * 产品与运价微服务（omni-pricing）前端接口客户端。
 * 全部 DTO/VO 字段与 `omni-pricing` 后端严格对齐。
 */
import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'

/** 运价与产品概览指标视图（对应 PricingDtos.PricingOverviewVO） */
export interface PricingOverviewVO {
  onlineProductCount: number
  activePolicyCount: number
  activeTariffCount: number
  activeQuotaCount: number
  activeAwbRangeCount: number
  flightCostCount: number
  policyCountByApplyType: Record<string, number>
}

/** 货运在线产品视图（对应 PrcProduct） */
export interface PrcProductVO {
  id: number
  productCode: string
  productName: string
  productNameEn?: string | null
  allowedVoyageFlightsJson?: string | null
  allowedSplCodes?: string | null
  allowedCommodities?: string | null
  status: string
}

/** 货运产品保存载荷（对应 PricingDtos.ProductSaveRequest） */
export interface ProductSavePayload {
  productCode: string
  productName: string
  productNameEn?: string
  allowedVoyageFlightsJson?: string
  allowedSplCodes?: string
  allowedCommodities?: string
  status: string
}

/** 销售政策视图（对应 PrcSalesPolicy） */
export interface PrcSalesPolicyVO {
  id: number
  salesPolicyCode: string
  salesPolicyName: string
  salesPolicyNameEn?: string | null
  policyType: string
  applyType: string
  requireLimitFlag: number
  status: string
}

/** 销售政策保存载荷（对应 PricingDtos.SalesPolicySaveRequest） */
export interface SalesPolicySavePayload {
  salesPolicyCode: string
  salesPolicyName: string
  salesPolicyNameEn?: string
  policyType: string
  applyType: string
  requireLimitFlag: number
  status: string
}

/** 阶梯运价视图（对应 PrcRateTariff 规范化行表） */
export interface PrcRateTariffVO {
  id: number
  tariffCode: string
  salesPolicyCode: string
  origin: string
  dest: string
  agentSixCode?: string | null
  vipCode?: string | null
  productCode?: string | null
  commodityCode?: string | null
  splCode?: string | null
  di: string
  weightBreakCode: string
  minWeight: string | number
  maxWeight?: string | number | null
  unitPrice: string | number
  minCharge?: string | number | null
  currencyCode: string
  effectiveDate: string
  expireDate?: string | null
  status: string
}

/** 阶梯运价保存载荷（对应 PricingDtos.RateTariffSaveRequest） */
export interface RateTariffSavePayload {
  tariffCode: string
  salesPolicyCode: string
  origin: string
  dest: string
  agentSixCode?: string
  vipCode?: string
  productCode?: string
  commodityCode?: string
  splCode?: string
  di: string
  weightBreakCode: string
  minWeight: string
  maxWeight?: string
  unitPrice: string
  minCharge?: string
  currencyCode: string
  effectiveDate: string
  expireDate?: string
  status: string
}

/** 运价试算查询载荷（对应 PricingDtos.RateCalcQuery） */
export interface RateCalcQuery {
  origin: string
  dest: string
  salesPolicyCode?: string
  agentSixCode?: string
  vipCode?: string
  productCode?: string
  commodityCode?: string
  splCode?: string
  di: string
  flightDate: string
  grossWeight: string
  volume?: string
  chargeWeight?: string
  addUpWeight?: string
}

/** 航段分摊明细（对应 PricingDtos.SegmentCostInfo） */
export interface SegmentCostInfoVO {
  segmentId?: number | null
  depAirportCode: string
  arrAirportCode: string
  shareRate: string
  segmentPrice: string
  segmentFee: string
}

/** 杂费分项明细（对应 PricingDtos.ExtraChargeItem） */
export interface RateExtraChargeItemVO {
  extraCode: string
  extraName?: string | null
  chargeCategory?: string | null
  chargeUnit?: string | null
  unitPrice?: string | null
  amount: string
  currencyCode?: string | null
  source?: string | null
}

/** 运价试算结果（对应 PricingDtos.RateCalcResult，兼容 v2 增强透明明细） */
export interface RateCalcResultVO {
  hasValidRate: boolean
  tariffCode?: string | null
  salesPolicyCode?: string | null
  weightBreakCode?: string | null
  billableWeight: string
  unitPrice: string
  totalCharge: string
  currencyCode: string
  costSegmentInfos?: SegmentCostInfoVO[]
  message?: string | null
  matchedRateType?: string | null
  freightCharge?: string | null
  extraTotal?: string | null
  extraCharges?: RateExtraChargeItemVO[]
  commissionAmount?: string | null
  exchangeRate?: string | null
  calcTraceId?: string | null
  faceChargeAdjusted?: boolean | null
}

/** 协议考核量台账视图（对应 PrcAgreementQuota） */
export interface PrcAgreementQuotaVO {
  id: number
  agreementNo: string
  agentSixCode: string
  vipCode?: string | null
  salesPolicyCode: string
  origin: string
  dest: string
  transAirports?: string | null
  flightNo?: string | null
  commodityCode?: string | null
  splCode?: string | null
  periodType: string
  checkType: string
  checkDate?: string | null
  agreedWeight: string | number
  completedWeight: string | number
  dailyPlannedWeight?: string | number | null
  dailyActualWeight?: string | number | null
  effectiveDate: string
  expireDate?: string | null
  status: string
}

/** 协议考核量保存载荷（对应 PricingDtos.AgreementQuotaSaveRequest） */
export interface AgreementQuotaSavePayload {
  agreementNo: string
  agentSixCode: string
  vipCode?: string
  salesPolicyCode: string
  origin: string
  dest: string
  transAirports?: string
  flightNo?: string
  commodityCode?: string
  splCode?: string
  periodType: string
  checkType: string
  checkDate?: string
  agreedWeight: string
  dailyPlannedWeight?: string
  effectiveDate: string
  expireDate?: string
  status: string
}

/** 112 运单票证号段视图（对应 PrcAwbStockRange） */
export interface PrcAwbStockRangeVO {
  id: number
  awbPrefix: string
  ticketFrom: number
  ticketTo: number
  agentSixCode: string
  iataCode?: string | null
  di: string
  status: string
}

/** 112 运单票证号段保存载荷（对应 PricingDtos.AwbStockRangeSaveRequest） */
export interface AwbStockRangeSavePayload {
  awbPrefix: string
  ticketFrom: number
  ticketTo: number
  agentSixCode: string
  iataCode?: string
  di: string
  status: string
}

/** 112 票证校验结果（对应 PricingDtos.AwbValidateResult） */
export interface AwbValidateResultVO {
  valid: boolean
  awbPrefix: string
  awbNo: string
  ownerAgentSixCode?: string | null
  message?: string | null
}

/** 航班变动成本列表视图（对应 PricingDtos.FlightCostItemVO） */
export interface PrcFlightCostVO {
  id: number
  carrierCode: string
  flightNo: string
  flightDate: string
  depAirportCode: string
  actype?: string | null
  quotaFlightChargeT1: string
  chargeSubtotal: string
  chargeSubtotalDisplay: string
  varCostSubtotal: string
  profitSubtotal: string
}

/** 航班变动成本保存载荷（对应 PricingDtos.FlightCostSaveRequest） */
export interface FlightCostSavePayload {
  carrierCode: string
  flightNo: string
  flightDate: string
  depAirportCode: string
  actype?: string
  quotaFlightChargeT1?: string
  chargeSubtotal: string
  varCostSubtotal?: string
  profitSubtotal?: string
}

export function getPricingOverview() {
  return request.get<ApiResponse<PricingOverviewVO>>('/pricing/overview')
}

export function listProducts(params?: { keyword?: string; status?: string }) {
  return request.get<ApiResponse<PrcProductVO[]>>('/pricing/products', { params })
}

export function createProduct(data: ProductSavePayload) {
  return request.post<ApiResponse<PrcProductVO>>('/pricing/products', data)
}

export function updateProduct(id: number, data: ProductSavePayload) {
  return request.put<ApiResponse<PrcProductVO>>(`/pricing/products/${id}`, data)
}

export function deleteProduct(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/products/${id}`)
}

export function listSalesPolicies(params?: { applyType?: string; status?: string }) {
  return request.get<ApiResponse<PrcSalesPolicyVO[]>>('/pricing/sales-policies', { params })
}

export function createSalesPolicy(data: SalesPolicySavePayload) {
  return request.post<ApiResponse<PrcSalesPolicyVO>>('/pricing/sales-policies', data)
}

export function updateSalesPolicy(id: number, data: SalesPolicySavePayload) {
  return request.put<ApiResponse<PrcSalesPolicyVO>>(`/pricing/sales-policies/${id}`, data)
}

export function deleteSalesPolicy(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/sales-policies/${id}`)
}

export function pageRateTariffs(params: {
  pageNum?: number
  pageSize?: number
  origin?: string
  dest?: string
  salesPolicyCode?: string
  agentSixCode?: string
}) {
  return request.get<ApiResponse<PageResult<PrcRateTariffVO>>>('/pricing/tariffs', { params })
}

export function createRateTariff(data: RateTariffSavePayload) {
  return request.post<ApiResponse<PrcRateTariffVO>>('/pricing/tariffs', data)
}

export function updateRateTariff(id: number, data: RateTariffSavePayload) {
  return request.put<ApiResponse<PrcRateTariffVO>>(`/pricing/tariffs/${id}`, data)
}

export function deleteRateTariff(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/tariffs/${id}`)
}

export function simulateRate(data: RateCalcQuery) {
  return request.post<ApiResponse<RateCalcResultVO>>('/pricing/tariffs/simulate', data)
}

export function pageAgreementQuotas(params: {
  pageNum?: number
  pageSize?: number
  agentSixCode?: string
  salesPolicyCode?: string
  status?: string
}) {
  return request.get<ApiResponse<PageResult<PrcAgreementQuotaVO>>>('/pricing/agreement-quotas', { params })
}

export function createAgreementQuota(data: AgreementQuotaSavePayload) {
  return request.post<ApiResponse<PrcAgreementQuotaVO>>('/pricing/agreement-quotas', data)
}

export function updateAgreementQuota(id: number, data: AgreementQuotaSavePayload) {
  return request.put<ApiResponse<PrcAgreementQuotaVO>>(`/pricing/agreement-quotas/${id}`, data)
}

export function deleteAgreementQuota(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/agreement-quotas/${id}`)
}

export function pageAwbStockRanges(params: {
  pageNum?: number
  pageSize?: number
  agentSixCode?: string
  di?: string
  status?: string
}) {
  return request.get<ApiResponse<PageResult<PrcAwbStockRangeVO>>>('/pricing/awb-stocks', { params })
}

export function createAwbStockRange(data: AwbStockRangeSavePayload) {
  return request.post<ApiResponse<PrcAwbStockRangeVO>>('/pricing/awb-stocks', data)
}

export function updateAwbStockRange(id: number, data: AwbStockRangeSavePayload) {
  return request.put<ApiResponse<PrcAwbStockRangeVO>>(`/pricing/awb-stocks/${id}`, data)
}

export function deleteAwbStockRange(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/awb-stocks/${id}`)
}

export function validateAwbStock(data: {
  awbPrefix: string
  awbNo: string
  agentSixCode: string
  iataCode?: string
  di: string
}) {
  return request.post<ApiResponse<AwbValidateResultVO>>('/pricing/awb-stocks/validate', data)
}

export function pageFlightCosts(params: {
  pageNum?: number
  pageSize?: number
  startDate?: string
  endDate?: string
  carrierCode?: string
  flightNo?: string
}) {
  return request.get<ApiResponse<PageResult<PrcFlightCostVO>>>('/pricing/flight-costs', { params })
}

export function createFlightCost(data: FlightCostSavePayload) {
  return request.post<ApiResponse<PrcFlightCostVO>>('/pricing/flight-costs', data)
}

export function updateFlightCost(id: number, data: FlightCostSavePayload) {
  return request.put<ApiResponse<PrcFlightCostVO>>(`/pricing/flight-costs/${id}`, data)
}

export function deleteFlightCost(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/flight-costs/${id}`)
}
