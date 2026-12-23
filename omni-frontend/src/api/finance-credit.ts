/**
 * @module api/finance-credit
 * 财务客商账期、三层继承规则、客商自定义汇率、应收收款回滚与信控资金池/流水/对账 API。
 */
import request from './request'
import type { ApiResponse } from '@/types/api'

/** 财务实体主键类型（兼容 64 位长整型字符串与数值）。 */
export type FinanceId = string | number

/** 付款条件模板视图。 */
export interface PaymentTerm {
  id: FinanceId
  termCode: string
  termName: string
  settlementMode: string
  calcBasis: string
  netDays: number
  graceDays: number
  isDefault: number
  status: number
  version: number
}

/** 付款条件新建/编辑请求。 */
export interface PaymentTermPayload {
  termCode: string
  termName: string
  settlementMode?: string
  calcBasis?: string
  netDays?: number
  graceDays?: number
  isDefault?: number
  status?: number
  version?: number
}

/** 客商三层继承结算规则视图。 */
export interface SettlementRule {
  id: FinanceId
  scopeLevel: string
  legalEntityCode: string
  partnerId: FinanceId
  paymentTermCode: string
  settlementMode: string
  statementReviewerUserId?: FinanceId | null
  requireActiveContract: number
  overdueBlockEnabled: number
  status: number
  version: number
}

/** 客商结算规则新建/编辑请求。 */
export interface SettlementRulePayload {
  scopeLevel: string
  legalEntityCode?: string
  partnerId?: FinanceId
  paymentTermCode: string
  settlementMode?: string
  statementReviewerUserId?: FinanceId | null
  requireActiveContract?: number
  overdueBlockEnabled?: number
  status?: number
  version?: number
}

/** 客商自定义汇率视图。 */
export interface PartnerFxRate {
  id: FinanceId
  legalEntityCode: string
  partnerId: FinanceId
  fromCurrency: string
  toCurrency: string
  rate: string
  effectiveFrom: string
  effectiveTo: string
  status: number
  version: number
}

/** 客商自定义汇率新建/更新/导入条目。 */
export interface PartnerFxRatePayload {
  legalEntityCode: string
  partnerId: FinanceId
  fromCurrency: string
  toCurrency: string
  rate: string
  effectiveFrom: string
  effectiveTo: string
  status?: number
  version?: number
}

/** 信控资金池视图。 */
export interface CreditPool {
  id: FinanceId
  poolCode: string
  poolScope: string
  legalEntityCode: string
  partnerId: FinanceId
  partnerGroupId: FinanceId
  currencyCode: string
  creditLimit: string
  depositAmount: string
  guaranteeAmount: string
  tempLimit: string
  tempLimitExpireTime?: string | null
  prepaidBalance: string
  frozenAmount: string
  occupiedAmount: string
  effectiveLimit: string
  availableAmount: string
  warningRatioL1: string
  warningRatioL2: string
  frozenFlag: number
  status: number
  version: number
}

/** 信控 Append-Only 流水视图。 */
export interface CreditLedger {
  id: FinanceId
  actionType: string
  sourceType: string
  sourceId?: FinanceId | null
  sourceNo?: string | null
  sourceActionId: string
  amount: string
  creditDelta: string
  prepaidDelta: string
  frozenDelta: string
  occupiedDelta: string
  beforeSnapshotJson: string
  afterSnapshotJson: string
  remark?: string | null
  createTime?: string
}

/** 额度调整申请单视图。 */
export interface CreditLimitRequest {
  id: FinanceId
  requestNo: string
  poolId: FinanceId
  adjustType: string
  deltaAmount?: string | null
  targetAmount?: string | null
  expireTime?: string | null
  reason?: string | null
  status: string
  processInstanceId?: string | null
  version: number
}

/** 信控对账巡检日志视图。 */
export interface CreditReconciliationLog {
  id: FinanceId
  runId: string
  poolId: FinanceId
  expectedFrozen: string
  actualFrozen: string
  frozenDiff: string
  expectedOccupied: string
  actualOccupied: string
  occupiedDiff: string
  alertLevel: string
  detailJson?: string | null
  checkedTime?: string
}

/** 应收收款单视图（与后端 ArDtos.ReceiptView 对齐）。 */
export interface ArReceiptView {
  id: FinanceId
  receiptNo: string
  partnerId: FinanceId
  amount: string
  currencyCode: string
  status: string
  referenceNo?: string | null
  ledgerCode?: string | null
  receiveDate?: string | null
  voucherId?: FinanceId | null
  reversalVoucherId?: FinanceId | null
  cancelReason?: string | null
}

/** 查询付款条件列表。 */
export function listPaymentTerms() {
  return request.get<ApiResponse<PaymentTerm[]>>('/finance/payment-terms')
}

/** 新建付款条件。 */
export function createPaymentTerm(payload: PaymentTermPayload) {
  return request.post<ApiResponse<PaymentTerm>>('/finance/payment-terms', payload)
}

/** 更新付款条件。 */
export function updatePaymentTerm(id: FinanceId, payload: PaymentTermPayload) {
  return request.put<ApiResponse<PaymentTerm>>(`/finance/payment-terms/${id}`, payload)
}

/** 查询三层继承结算规则列表。 */
export function listSettlementRules() {
  return request.get<ApiResponse<SettlementRule[]>>('/finance/partner-settlement-rules')
}

/** 新建结算规则。 */
export function createSettlementRule(payload: SettlementRulePayload) {
  return request.post<ApiResponse<SettlementRule>>('/finance/partner-settlement-rules', payload)
}

/** 更新结算规则。 */
export function updateSettlementRule(id: FinanceId, payload: SettlementRulePayload) {
  return request.put<ApiResponse<SettlementRule>>(`/finance/partner-settlement-rules/${id}`, payload)
}

/** 查询客商自定义汇率列表。 */
export function listPartnerFxRates(params?: { partnerId?: FinanceId; legalEntityCode?: string }) {
  return request.get<ApiResponse<PartnerFxRate[]>>('/finance/partner-fx-rates', { params })
}

/** 新建单条客商自定义汇率。 */
export function createPartnerFxRate(payload: PartnerFxRatePayload) {
  return request.post<ApiResponse<PartnerFxRate>>('/finance/partner-fx-rates', payload)
}

/** 更新单条客商自定义汇率。 */
export function updatePartnerFxRate(id: FinanceId, payload: PartnerFxRatePayload) {
  return request.put<ApiResponse<PartnerFxRate>>(`/finance/partner-fx-rates/${id}`, payload)
}

/** 批量导入客商自定义汇率。 */
export function importPartnerFxRates(items: PartnerFxRatePayload[]) {
  return request.post<ApiResponse<{ imported: number }>>('/finance/partner-fx-rates/import', { items })
}

/** 查询信控资金池列表。 */
export function listCreditPools(params?: { partnerId?: FinanceId; legalEntityCode?: string }) {
  return request.get<ApiResponse<CreditPool[]>>('/finance/credit/pools', { params })
}

/** 新建信控资金池。 */
export function createCreditPool(payload: {
  partnerId: FinanceId
  legalEntityCode: string
  currencyCode: string
  roleCode?: string
  creditLimit?: string
  depositAmount?: string
  guaranteeAmount?: string
  tempLimit?: string
  tempLimitExpireTime?: string
}) {
  return request.post<ApiResponse<CreditPool>>('/finance/credit/pools', payload)
}

/** 查询资金池 Append-Only 流水。 */
export function listCreditLedgers(poolId: FinanceId) {
  return request.get<ApiResponse<CreditLedger[]>>(`/finance/credit/pools/${poolId}/ledgers`)
}

/** 预收充值。 */
export function rechargeCreditPool(poolId: FinanceId, amount: string, requestNo: string) {
  return request.post<ApiResponse<CreditPool>>(`/finance/credit/pools/${poolId}/recharge`, {
    poolId,
    amount,
    requestNo,
  })
}

/** 查询额度调整申请单列表。 */
export function listCreditLimitRequests(poolId?: FinanceId) {
  return request.get<ApiResponse<CreditLimitRequest[]>>('/finance/credit/limit-requests', {
    params: poolId ? { poolId } : undefined,
  })
}

/** 提交额度调整申请单。 */
export function submitCreditLimitRequest(payload: {
  poolId: FinanceId
  adjustType: string
  deltaAmount?: string
  targetAmount?: string
  expireTime?: string
  reason?: string
  requestNo?: string
}) {
  return request.post<ApiResponse<CreditLimitRequest>>('/finance/credit/limit-requests', payload)
}

/** 切换资金池冻结开关。 */
export function toggleCreditPoolFreeze(poolId: FinanceId, frozenFlag: number) {
  return request.post<ApiResponse<CreditPool>>(`/finance/credit/pools/${poolId}/freeze-toggle`, {
    frozenFlag,
  })
}

/** 一键重算在途冻结余额。 */
export function resetCreditPoolInTransit(poolId: FinanceId) {
  return request.post<ApiResponse<CreditPool>>(`/finance/credit/pools/${poolId}/reset-in-transit`)
}

/** 资金池余额无损迁移。 */
export function migrateCreditPool(poolId: FinanceId, targetPoolId: FinanceId) {
  return request.post<ApiResponse<CreditPool>>(
    `/finance/credit/pools/${poolId}/migrate-to/${targetPoolId}`,
  )
}

/** 手工触发信控对账巡检。 */
export function reconcileCredit() {
  return request.post<ApiResponse<CreditReconciliationLog[]>>('/finance/credit/reconcile')
}

/** 查询信控对账历史日志。 */
export function listCreditReconciliationLogs(poolId?: FinanceId) {
  return request.get<ApiResponse<CreditReconciliationLog[]>>('/finance/credit/reconcile/logs', {
    params: poolId ? { poolId } : undefined,
  })
}

/** 查询应收收款单列表。 */
export function listArReceipts(partnerId?: FinanceId) {
  return request.get<ApiResponse<ArReceiptView[]>>('/finance/ar/receipts', {
    params: partnerId ? { partnerId } : undefined,
  })
}

/** 取消已确认收款并回滚信控占用与应收核销（reason 必填，最长 500 字符）。 */
export function cancelArReceipt(id: FinanceId, requestId: string, reason: string, cancelDate?: string) {
  return request.post<ApiResponse<ArReceiptView>>(`/finance/ar/receipt/${id}/cancel`, {
    requestId,
    reason,
    ...(cancelDate ? { cancelDate } : {}),
  })
}
