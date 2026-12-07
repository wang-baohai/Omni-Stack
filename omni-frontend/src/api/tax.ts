import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'

export type TaxDirection = 'PURCHASE' | 'SALE'

export interface TaxConfigurationInput {
  legalEntityCode: string
  currencyCode: string
  direction: TaxDirection
  providerCode: string
  externalConfigCode: string
  externalVersion: string
  invoiceType: string
  taxCode: string
  rate: string
  effectiveFrom: string
  effectiveThrough: string
  approvalRef: string
}

export interface TaxConfiguration extends Omit<TaxConfigurationInput, 'approvalRef'> {
  id: string
}

export interface TaxSnapshot {
  configuration: TaxConfiguration
  netAmount: string
  estimatedTaxAmount: string
  grossAmount: string
}

interface TaxConfigurationView {
  configuration: TaxConfiguration
  approvalRef: string
}

interface ReceiptAmounts {
  netAmount: string
  taxAmount: string
  grossAmount: string
}

interface ReceiptLine extends ReceiptAmounts {
  sourceOrderId: string
  sourceLineId: string
  quantity: string
  taxCode: string
}

export interface TaxReceipt extends ReceiptAmounts {
  legalEntityCode: string
  currencyCode: string
  direction: TaxDirection
  kind: 'INVOICE' | 'CREDIT'
  providerCode: string
  externalReceiptNo: string
  receiptVersion: string
  invoiceType: string
  invoiceDate: string
  partnerId: string
  originalReceiptNo: string | null
  returnActionId: string | null
  originalEvidenceRef: string
  originalSha256: string
  lines: ReceiptLine[]
}

export type TaxReceiptStatus = 'MATCHED' | 'DIFFERENCE' | 'PENDING_SOURCE' | 'PENDING_CREDIT' | 'CREDIT_POSTED'

export interface CreditRecoveryInput {
  method: 'REFUND' | 'OFFSET'
  accountCode: string
  approvalRef: string
}

export interface TaxReceiptView {
  id: string
  conflictId: string | null
  status: TaxReceiptStatus
  reason: string | null
  contentSha256: string
  receipt: TaxReceipt
  posting: TaxReceiptPosting | null
  postingFailure: string | null
  supplierCredit?: {
    invoiceId: string
    originalReceiptId: string
    inventoryMovementId: string
    creditTaxTreatment: 'UNCLAIMED_INPUT_VAT'
    apAppliedAmount?: string
    recovery?: (CreditRecoveryInput & {
      status: 'PENDING' | 'PARTIAL' | 'SETTLED'
      amount: string
      originalPayments: { paymentId: string; voucherId: string; amount: string }[]
      outstandingAmount: string
      settlements: SupplierCreditSettlement[]
    }) | null
  } | null
}

export interface SupplierCreditSettlement {
  id: string
  method: CreditRecoveryInput['method']
  amount: string
  businessDate: string
  actionId: string
  evidenceRef: string
  voucherId: string
  bankLineId: string | null
  offsetInvoiceId: string | null
}

export interface TaxReceiptPosting {
  voucherId: string
  ruleVersion: string
  approvalRef: string
  evidenceRef: string
  operator: string
  postedAt: string
}

export interface TaxPostingRuleInput {
  versionNo: number
  effectiveFrom: string
  providerCode: string
  inputAccountCode: string | null
  outputAccountCode: string | null
  approvalRef: string
}

interface TaxPostingRule extends TaxPostingRuleInput {
  ruleVersion: string
}

export function listSourceTaxConfigurations(direction: TaxDirection, currencyCode: string) {
  const path = direction === 'SALE' ? '/sales/tax-configurations' : '/procurement/purchase-order/tax-configurations'
  return request.get<ApiResponse<TaxConfiguration[]>>(path, { params: { currencyCode } })
}

export function listTaxConfigurations() {
  return request.get<ApiResponse<TaxConfigurationView[]>>('/finance/tax/configurations')
}

export function publishTaxConfiguration(data: TaxConfigurationInput) {
  return request.post<ApiResponse<TaxConfigurationView>>('/finance/tax/configurations', data)
}

export function listTaxReceipts(page = 1, size = 20) {
  return request.get<ApiResponse<PageResult<TaxReceiptView>>>('/finance/tax/receipts', { params: { page, size } })
}

export function receiveTaxReceipt(data: TaxReceipt) {
  return request.post<ApiResponse<TaxReceiptView>>('/finance/tax/receipts', data)
}

export function listTaxReceiptConflicts(id: string) {
  return request.get<ApiResponse<TaxReceiptView[]>>(`/finance/tax/receipts/${id}/conflicts`)
}

export function listTaxPostingRules() {
  return request.get<ApiResponse<TaxPostingRule[]>>('/finance/tax/posting-rules')
}

export function publishTaxPostingRule(data: TaxPostingRuleInput) {
  return request.post<ApiResponse<TaxPostingRule>>('/finance/tax/posting-rules', data)
}

export function postTaxReceipt(
  id: string, contentSha256: string, evidenceRef: string, creditTaxTreatment?: 'UNCLAIMED_INPUT_VAT',
  creditRecovery?: CreditRecoveryInput,
) {
  return request.post<ApiResponse<TaxReceiptPosting>>(`/finance/tax/receipts/${id}/post`, {
    contentSha256,
    evidenceRef,
    creditTaxTreatment,
    creditRecovery,
  })
}

export function confirmSupplierCreditRefund(id: string, data: { actionId: string; bankLineId: string; evidenceRef: string }) {
  return request.post<ApiResponse<SupplierCreditSettlement>>(`/finance/tax/receipts/${id}/refund`, data)
}

export function confirmSupplierCreditOffset(
  id: string,
  data: { actionId: string; invoiceId: string; amount: string; businessDate: string; evidenceRef: string },
) {
  return request.post<ApiResponse<SupplierCreditSettlement>>(`/finance/tax/receipts/${id}/offset`, data)
}

export interface TaxReconciliationScope {
  batchKey: string
  legalEntityCode: string
  providerCode: string
  currencyCode: string
  accountingPeriod: string
  invoiceFrom: string
  invoiceThrough: string
  invoiceTypes: string[]
  direction?: TaxDirection | null
  exportedAt: string
  evidenceRef: string
  sourceSha256: string
}

type ReconciliationReceipt = Pick<TaxReceipt,
  'externalReceiptNo' | 'receiptVersion' | 'direction' | 'kind' | 'invoiceType' | 'invoiceDate' | 'originalReceiptNo'
  | 'netAmount' | 'taxAmount' | 'grossAmount'> & { originalSha256?: string | null }

type ReconciliationGroup = Pick<ReconciliationReceipt, 'direction' | 'kind' | 'invoiceType'>
export type TaxReconciliationTotals = ReceiptAmounts & { count: number }

interface TaxReconciliationHandoff {
  reference: string
  evidenceRef: string
  status: 'ACCEPTED' | 'PENDING' | 'REJECTED'
  groups: (TaxReconciliationTotals & { group: ReconciliationGroup })[]
}

export interface TaxReconciliationInput {
  scope: TaxReconciliationScope
  receipts: ReconciliationReceipt[]
  handoff?: TaxReconciliationHandoff | null
}

export interface TaxReconciliationReport {
  scope: TaxReconciliationScope
  ledgerCode: string
  checkedAt: string
  inputSha256: string
  status: 'ALIGNED' | 'REVIEW_REQUIRED'
  handoff: TaxReconciliationHandoff | null
  issues: string[]
  summary: {
    group: ReconciliationGroup
    external: TaxReconciliationTotals
    erpPosted: TaxReconciliationTotals
    handoff: TaxReconciliationTotals | null
  }[]
  rows: {
    externalReceiptNo: string
    external: ReconciliationReceipt | null
    erp: {
      receiptId: string
      receipt: ReconciliationReceipt
      status: TaxReceiptStatus
      reason: string | null
      contentSha256: string
      orderIds: string[]
      voucherId: string | null
      voucherNo: string | null
      voucherPeriod: string | null
    } | null
    versions: { receiptId: string; receiptVersion: string; status: TaxReceiptStatus }[]
    issues: string[]
  }[]
}

export function previewTaxReconciliation(batch: TaxReconciliationInput) {
  return request.post<ApiResponse<TaxReconciliationReport>>('/finance/tax/receipts/reconciliation/preview', batch)
}
