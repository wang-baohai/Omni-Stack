/**
 * @module api/finance
 * 财务服务：凭证、异常、应收、关账对账与项目费控。
 */
import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'

export interface BankStatementAccount {
  legalEntityCode: string
  currencyCode: string
  accountCode: string | null
  accountReference: string | null
  approvalReference: string | null
}

export interface BankStatementLine {
  id: string
  batchId: string
  lineNo: number
  externalKey: string
  direction: 'IN' | 'OUT'
  amount: string
  currencyCode: string
  txnDate: string
  counterparty: string | null
  accountCode: string
  status: 'UNMATCHED' | 'MATCHED' | 'DIFFERENCE'
  matchedType: BankCashCandidate['matchType'] | null
  matchedId: string | null
  matchActionId: string | null
  differenceReason: string | null
}

export interface BankStatementBatch {
  id: string
  batchKey: string
  accountCode: string
  status: 'IMPORTED' | 'DIFFERENCE' | 'DISMISSED'
  rowCount: number
  duplicateCount: number
  openingBalance: string | null
  closingBalance: string | null
  fromDate: string | null
  throughDate: string | null
  fileSha256: string | null
  differenceReason: string | null
  resolutionReference: string | null
  lines: BankStatementLine[]
}

export interface BankCashCandidate {
  matchType: 'CUSTOMER_RECEIPT' | 'SUPPLIER_PAYMENT' | 'SUPPLIER_REFUND'
  matchedId: string
  referenceNo: string
  businessDate: string
  voucherId: string
}

export function getBankStatementAccount() {
  return request.get<ApiResponse<BankStatementAccount>>('/finance/bank/account')
}

export function bindBankStatementAccount(data: { accountCode: string; accountReference: string; approvalReference: string }) {
  return request.post<ApiResponse<BankStatementAccount>>('/finance/bank/account', data)
}

export function listBankStatementBatches() {
  return request.get<ApiResponse<BankStatementBatch[]>>('/finance/bank/batches')
}

export function listUnmatchedBankStatementLines() {
  return request.get<ApiResponse<BankStatementLine[]>>('/finance/bank/lines', { params: { status: 'UNMATCHED' } })
}

export function getBankStatementBlockers(periodCode?: string) {
  return request.get<ApiResponse<{ unmatched: number; differences: number }>>('/finance/bank/close-blockers', { params: { periodCode } })
}

export function importBankStatement(data: {
  batchKey: string; accountCode: string; legalEntityCode: string; fileName: string; csv: string
  openingBalance: string; closingBalance: string
}) {
  return request.post<ApiResponse<BankStatementBatch>>('/finance/bank/import', data)
}

export function getBankCashCandidates(lineId: string) {
  return request.get<ApiResponse<BankCashCandidate[]>>(`/finance/bank/lines/${lineId}/candidates`)
}

export function matchBankStatementLine(lineId: string, data: Pick<BankCashCandidate, 'matchType' | 'matchedId'> & { actionId: string }) {
  return request.post<ApiResponse<BankStatementLine>>(`/finance/bank/lines/${lineId}/match`, data)
}

export function unmatchBankStatementLine(lineId: string) {
  return request.post<ApiResponse<BankStatementLine>>(`/finance/bank/lines/${lineId}/unmatch`)
}

export function discardBankStatementDifference(batchId: string, approvalReference: string) {
  return request.post<ApiResponse<BankStatementBatch>>(`/finance/bank/batches/${batchId}/discard-difference`, { approvalReference })
}

export interface PayrollPaymentView {
  id: string
  batchKey: string
  legalEntityCode: string
  period: string
  currencyCode: string
  accruedAmount: string
  approvedNetAmount: string | null
  retainedAmount: string | null
  version: number
  status: string
  accrualVoucherId: string | null
  paymentVoucherId: string | null
  bankOutflowId: string | null
  bankAccountCode: string | null
  requestId: string | null
  processInstanceId: string | null
  applicationActionId: string | null
  applicationVersion: number | null
}

export function listPayrollPayments(legalEntityCode: string) {
  return request.get<ApiResponse<PayrollPaymentView[]>>('/finance/payroll-payments', { params: { legalEntityCode } })
}

export function submitPayrollPayment(id: string, data: { actionId: string; version: number; bankAccountCode: string }) {
  return request.post<ApiResponse<PayrollPaymentView>>(`/finance/payroll-payments/${id}/submit`, data)
}

export function confirmPayrollPayment(id: string, data: {
  actionId: string
  amount: string
  bankAccountCode: string
  paymentDate: string
  referenceNo: string
}) {
  return request.post<ApiResponse<PayrollPaymentView>>(`/finance/payroll-payments/${id}/confirm`, data)
}

/** 盘点待处理子账。源单、移动和首证使用完整字符串标识。 */
export interface StocktakePendingView {
  id: string
  stocktakeId: string
  movementId: string
  voucherId: string
  warehouseCode: string
  skuCode: string
  batchNo?: string
  sourceDocumentId: string
  sourceActionId: string
  businessDate: string
  periodCode: string
  direction: 'GAIN' | 'LOSS'
  reason: string
  inventoryAccountCode: string
  pendingAccountCode: string
  ruleVersion: string
  currencyCode: string
  amount: string
  pendingAmount: string
  status: 'PENDING' | 'RESOLVED'
  version: number
  resolutionId?: string
  resolutionVoucherId?: string
  resolutionDate?: string
}

export function listStocktakePending(params: {
  ledgerCode: string
  periodCode?: string
  throughPeriod?: string
  sourceActionId?: string
  page: number
  size: number
}) {
  return request.get<ApiResponse<PageResult<StocktakePendingView>>>('/finance/stocktake-pending', { params })
}

/** 冻结后的盘点处置审批与重分类凭证。 */
export interface StocktakeResolutionView {
  id: string
  actionId: string
  requestId: string
  modelVersionId: string
  processInstanceId?: string
  status: string
  firstVoucherId: string
  voucherId?: string
  reasonCode: string
  reason: string
  responsibility: string
  evidenceRef: string
  postingDate: string
  offsetAccountCode: string
  ruleVersion: string
  applicantUserId: string
  decisionUserId?: string
  decisionAt?: string
  failureMessage?: string
}

export interface StocktakeResolutionReason {
  code: string
  name: string
  accountCode: string
  ruleVersion: string
}

export interface StocktakeResolutionSubmit {
  actionId: string
  version: number
  reasonCode: string
  reason: string
  responsibility: string
  evidenceRef: string
  postingDate: string
}

function stocktakeResolutionPath(pendingId: string) {
  return '/finance/stocktake-pending/' + encodeURIComponent(pendingId) + '/resolution'
}

export function getStocktakeResolution(pendingId: string) {
  return request.get<ApiResponse<StocktakeResolutionView | null>>(stocktakeResolutionPath(pendingId))
}

export function listStocktakeResolutionReasons(pendingId: string, postingDate: string) {
  return request.get<ApiResponse<StocktakeResolutionReason[]>>(
    stocktakeResolutionPath(pendingId) + '/reasons', { params: { postingDate } },
  )
}

export function submitStocktakeResolution(pendingId: string, body: StocktakeResolutionSubmit) {
  return request.post<ApiResponse<StocktakeResolutionView>>(stocktakeResolutionPath(pendingId), body)
}

export function retryStocktakeResolution(pendingId: string, actionId: string) {
  return request.post<ApiResponse<StocktakeResolutionView>>(
    stocktakeResolutionPath(pendingId) + '/' + encodeURIComponent(actionId) + '/retry',
  )
}

export interface FinanceModuleInfo {
  serviceId: string
  status: string
}

export interface VoucherView {
  id: number
  voucherNo: string
  periodCode: string
  businessDate: string
  sourceDomain: string
  sourceActionId: string
  postingType: string
  currencyCode: string
  totalDebit: string
  totalCredit: string
  status: string
  memo: string
}

export interface VoucherDetail extends Omit<VoucherView, 'id'> {
  id: string
  lines: {
    lineNo: number
    accountCode: string
    accountName: string
    debit: string
    credit: string
  }[]
}

export interface ExceptionView {
  id: number
  sourceDomain: string
  sourceActionId: string
  postingType: string
  status: string
  failureCode: string
  failureMessage: string
  retryCount: number
  resolvedVoucherId: number | null
  createTime: string
}

export interface ArBalanceView {
  id: number
  invoiceId: number
  partnerId: number
  currencyCode: string
  originalAmount: string
  receivedAmount: string
  creditedAmount: string
  outstandingAmount: string
  status: string
}

export interface SupplierInvoiceLine {
  poLineId: string
  projectId?: string | null
  quantity: string
  unitPrice: string
}

export interface SupplierInvoiceView {
  id: string
  invoiceNo: string
  poId: string
  status: 'EXCEPTION' | 'MATCHED' | 'CANCELLED'
  currencyCode: string
  totalAmount: string
  voucherId: string | null
  version: number
  matchRevisionNo: number
  lines: SupplierInvoiceLine[]
}

export interface SupplierApBalance {
  id: string
  invoiceId: string
  supplierId: string
  currencyCode: string
  outstandingAmount: string
  status: 'OPEN' | 'PAID'
}

export interface SupplierInvoiceException {
  id: string
  invoiceId: string
  status: 'OPEN' | 'RESOLVED'
  detail: string
}

export interface SupplierInvoiceRematchRequest {
  requestId: string
  version: number
  approvalRef: string
  reason: string
  lines: SupplierInvoiceLine[]
}

export interface SupplierPaymentView {
  id: string
  paymentNo: string
  invoiceId: string
  amount: string
  currencyCode: string
  status: 'APPLIED' | 'PENDING_APPROVAL' | 'START_FAILED' | 'APPROVED' | 'REJECTED' | 'CANCELLED' | 'CONFIRMED' | 'FAILED'
  bankAccountCode?: string
  referenceNo?: string
  voucherId?: string
  bankOutflowId?: string
  version: number
  approval?: {
    requestId: string
    actionId: string
    documentVersion: number
    processInstanceId?: string
    startErrorCode?: number
  }
}

export interface TrialBalanceView {
  periodCode: string
  balanced: boolean
  totalDebit: string
  totalCredit: string
  lines: AccountBalanceView[]
}

export interface AccountBalanceView {
  accountCode: string
  accountName: string
  accountType: string
  debit: string
  credit: string
  balance: string
}

export type FinancialStatement = 'BALANCE_SHEET' | 'INCOME_STATEMENT'
export type FinancePeriodStatus = 'OPEN' | 'CLOSING' | 'CLOSED'

export interface FinancialReportView {
  periodCode: string
  asOfDate: string
  periodStatus: FinancePeriodStatus
  ledgerCode: string
  legalEntityCode: string
  currencyCode: string
  balanceSheet: AccountBalanceView[]
  incomeStatement: AccountBalanceView[]
  totalAssets: string
  totalLiabilitiesEquity: string
  unclosedProfit: string
  revenue: string
  expense: string
  grossProfit: string
}

export interface StatementEntryView {
  voucherId: string
  voucherNo: string
  voucherDate: string
  postingType: string
  sourceDomain: string
  sourceActionId: string
  sourceDocumentId: string | null
  sourceLineId: string | null
  debit: string
  credit: string
}

export interface ReconciliationView {
  periodCode: string
  balanced: boolean
  watermark: string
  items: {
    name: string
    glAmount: string
    subledgerAmount: string
    difference: string
    status: string
    detail: string
  }[]
}

export interface ClosingBatchView {
  id: string
  batchKey: string
  periodCode: string
  status: 'CHECKING' | 'BLOCKED' | 'CLOSED'
  checkResult: string | null
  watermark: string | null
  reconciliationSnapshot?: ReconciliationView | null
  closedTime: string | null
  closingVoucherId: string | null
}

export interface PeriodClosingView {
  periodCode: string
  periodStatus: FinancePeriodStatus
  earliestClosingDate?: string
  periodEnded?: boolean
  batch: ClosingBatchView | null
}

export interface ExpenseView {
  id: number
  expenseNo: string
  projectId: string | number
  expenseType: string
  amount: string
  status: string
  approvalRef: string
  voucherId: number | null
}

export interface AdvanceView {
  id: string | number
  advanceNo: string
  projectId: string | number
  amount: string
  outstandingAmount: string
  status: string
  paymentRef?: string | null
  voucherId: string | number | null
  version: number
}

export interface ReimbursementView {
  id: string | number
  reimbursementNo: string
  projectId: string | number
  advanceId: string | number | null
  amount: string
  writeOffAmount: string
  payableAmount: string
  status: string
  voucherId: string | number | null
  version: number
}

export type ProjectPaymentDocument = 'PROJECT_ADVANCE' | 'PROJECT_REIMBURSEMENT'

export interface ProjectPaymentView {
  id: string | number
  documentType: ProjectPaymentDocument
  documentId: string | number
  documentVersion: number
  currencyCode: string
  amount: string
  bankAccountCode: string
  status: string
  cashVoucherId?: string | number | null
  paymentRef?: string | null
  paymentDate?: string | null
  approval?: SupplierPaymentView['approval'] | null
}

export interface ProjectProfitView {
  projectId: string | number
  period: string
  revenue: string
  timesheetCost?: string | null
  expenseCost?: string | null
  procurementCost?: string | null
  inventoryCost?: string | null
  totalCost?: string | null
  profit?: string | null
  disclosure: string
  accountingVersion?: string | null
  reconciliationStatus?: 'READY' | 'REVIEW' | null
  lines?: {
    sourceType: string
    sourceActionId: string
    amount: string
    voucherId?: string | number | null
    sourceLineId?: string | number | null
  }[] | null
}

export function getFinanceModuleInfo() {
  return request.get<ApiResponse<FinanceModuleInfo>>('/finance/status')
}

export function listVouchers(params: {
  page: number
  size: number
  periodCode?: string
  sourceDomain?: string
  status?: string
}) {
  return request.get<ApiResponse<PageResult<VoucherView>>>('/finance/voucher/list', { params })
}

export function getVoucherDetail(id: string) {
  return request.get<ApiResponse<VoucherDetail>>(`/finance/voucher/${id}`)
}

export function reverseVoucher(id: number, actionId: string, reason: string) {
  return request.post<ApiResponse<VoucherView>>(
    `/finance/voucher/${id}/reverse`, { actionId, reason })
}

export function listExceptions(status?: string) {
  return request.get<ApiResponse<ExceptionView[]>>('/finance/posting-exception/list', {
    params: { status },
  })
}

export function retryException(id: number) {
  return request.post<ApiResponse<VoucherView>>(`/finance/posting-exception/${id}/retry`)
}

/** 查询供应商账单的三单匹配差异。 */
export function listSupplierInvoiceExceptions() {
  return request.get<ApiResponse<SupplierInvoiceException[]>>('/finance/supplier-invoice/exceptions')
}

/** 读取差异对应的账单及当前匹配版本。 */
export function getSupplierInvoice(id: string) {
  return request.get<ApiResponse<SupplierInvoiceView>>(`/finance/supplier-invoice/${id}`)
}

export function listSupplierApBalances(supplierId: string) {
  return request.get<ApiResponse<SupplierApBalance[]>>('/finance/ap/list', { params: { supplierId } })
}

/** 提交已核对的账单行并使用原账单重新匹配。 */
export function rematchSupplierInvoice(id: string, data: SupplierInvoiceRematchRequest) {
  return request.post<ApiResponse<SupplierInvoiceView>>(`/finance/supplier-invoice/${id}/rematch`, data)
}

/** 查询当前账簿的供应商付款。 */
export function listSupplierPayments(page: number, size: number) {
  return request.get<ApiResponse<PageResult<SupplierPaymentView>>>('/finance/payment/list', { params: { page, size } })
}

/** 读取付款的当前版本和审批摘要。 */
export function getSupplierPayment(id: string) {
  return request.get<ApiResponse<SupplierPaymentView>>(`/finance/payment/${id}`)
}

/** 以已核对的供应商账单建立付款草稿。 */
export function createSupplierPayment(data: { requestId: string; invoiceId: string; amount: string }) {
  return request.post<ApiResponse<SupplierPaymentView>>('/finance/payment', data)
}

/** 提交或按原动作键续接供应商付款审批。 */
export function submitSupplierPayment(id: string, data: { actionId: string; version: number; bankAccountCode: string }) {
  return request.post<ApiResponse<SupplierPaymentView>>(`/finance/payment/${id}/submit`, data)
}

/** 出纳按已批准账户登记实际付款。 */
export function confirmSupplierPayment(id: string, data: { bankAccountCode: string; referenceNo: string; paymentDate: string }) {
  return request.post<ApiResponse<SupplierPaymentView>>(`/finance/payment/${id}/confirm`, data)
}

export function listArBalances(partnerId?: number) {
  return request.get<ApiResponse<ArBalanceView[]>>('/finance/ar/balances', {
    params: { partnerId },
  })
}

export function getTrialBalance(periodCode: string) {
  return request.get<ApiResponse<TrialBalanceView>>('/finance/report/trial-balance', {
    params: { periodCode },
  })
}

export function getFinancialReport(periodCode: string) {
  return request.get<ApiResponse<FinancialReportView>>('/finance/report', { params: { periodCode } })
}

export function listStatementEntries(params: {
  periodCode: string
  accountCode: string
  statement: FinancialStatement
  page: number
  size: number
}) {
  return request.get<ApiResponse<PageResult<StatementEntryView>>>('/finance/report/statement-entries', { params })
}

export function getReconciliation(periodCode: string) {
  return request.get<ApiResponse<ReconciliationView>>('/finance/report/reconciliation', {
    params: { periodCode },
  })
}

export function closePeriod(periodCode: string, batchKey: string) {
  return request.post<ApiResponse<ClosingBatchView>>('/finance/closing', {
    periodCode,
    batchKey,
  })
}

export function getClosingStatus(periodCode: string) {
  return request.get<ApiResponse<PeriodClosingView>>('/finance/closing', { params: { periodCode } })
}

export function listProjectExpenses(projectId: string | number) {
  return request.get<ApiResponse<ExpenseView[]>>('/finance/project-expenses', {
    params: { projectId },
  })
}

export function createProjectExpense(data: {
  actionId: string
  projectId: string | number
  expenseType: string
  amount: string
  description?: string
}) {
  return request.post<ApiResponse<ExpenseView>>('/finance/project-expenses', data)
}

export function listProjectAdvances(projectId: string | number) {
  return request.get<ApiResponse<AdvanceView[]>>('/finance/project-advances', {
    params: { projectId },
  })
}

export function createProjectAdvance(data: {
  actionId: string
  projectId: string | number
  amount: string
}) {
  return request.post<ApiResponse<AdvanceView>>('/finance/project-advances', data)
}

export function listProjectReimbursements(projectId: string | number) {
  return request.get<ApiResponse<ReimbursementView[]>>('/finance/project-reimbursements', {
    params: { projectId },
  })
}

export function createProjectReimbursement(data: {
  actionId: string
  projectId: string | number
  advanceId?: string | number
  amount: string
  writeOffAmount: string
}) {
  return request.post<ApiResponse<ReimbursementView>>('/finance/project-reimbursements', data)
}

export function listProjectPayments(projectId: string | number) {
  return request.get<ApiResponse<ProjectPaymentView[]>>('/finance/project-payments', {
    params: { projectId },
  })
}

const projectPaymentPaths: Record<ProjectPaymentDocument, string> = {
  PROJECT_ADVANCE: '/finance/project-advances',
  PROJECT_REIMBURSEMENT: '/finance/project-reimbursements',
}

export function submitProjectPayment(document: ProjectPaymentDocument, id: string | number, data: {
  actionId: string
  version: number
  bankAccountCode: string
}) {
  return request.post<ApiResponse<ProjectPaymentView>>(`${projectPaymentPaths[document]}/${id}/payment-approval`, data)
}

export function confirmProjectPayment(document: ProjectPaymentDocument, id: string | number, data: {
  actionId: string
  bankAccountCode: string
  paymentRef: string
  paymentDate: string
  amount: string
}) {
  return request.post<ApiResponse<AdvanceView | ProjectPaymentView>>(`${projectPaymentPaths[document]}/${id}/pay`, data)
}

export function getProjectProfit(projectId: string | number, period: string) {
  return request.get<ApiResponse<ProjectProfitView>>('/finance/project-profit', {
    params: { projectId, period },
  })
}

/** 会计科目视图。 */
export interface FinanceAccountView {
  id: number
  ledgerId: number
  accountCode: string
  accountName: string
  accountType: 'ASSET' | 'LIABILITY' | 'EQUITY' | 'REVENUE' | 'EXPENSE'
  status: number
  version: number
}

/** 新建会计科目请求体。 */
export interface CreateFinanceAccountPayload {
  ledgerId?: number
  accountCode: string
  accountName: string
  accountType: 'ASSET' | 'LIABILITY' | 'EQUITY' | 'REVENUE' | 'EXPENSE'
}

/** 账簿视图。 */
export interface FinanceBookView {
  id: number
  ledgerCode: string
  ledgerName: string
  legalEntityCode: string
  baseCurrency: string
  status: string
  generatedAt?: string
}

/** 外币汇率快照视图。 */
export interface ExchangeRateView {
  id: number
  ledgerCode: string
  fromCurrency: string
  toCurrency: string
  rateDate: string
  rateValue: string
}

/** 保存外币汇率快照请求体。 */
export interface SaveExchangeRatePayload {
  ledgerCode?: string
  fromCurrency: string
  toCurrency: string
  rateDate: string
  rateValue: string
}

/** 税务配置版本结构。 */
export interface TaxConfigurationVersion {
  id: number
  providerCode: string
  externalConfigCode: string
  externalVersion: string
  legalEntityCode: string
  currencyCode: string
  direction: 'PURCHASE' | 'SALE'
  invoiceType: string
  taxCode: string
  rate: string
  effectiveFrom: string
  effectiveThrough: string
}

/** 税务配置视图。 */
export interface TaxConfigurationView {
  configuration: TaxConfigurationVersion
  approvalRef: string
}

/** 发布税务配置请求体。 */
export interface PublishTaxConfigurationPayload {
  legalEntityCode: string
  currencyCode: string
  direction: 'PURCHASE' | 'SALE'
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

/** 分页查询会计科目列表。 */
export function listFinanceAccounts(params: {
  ledgerId?: number
  accountType?: string
  keyword?: string
  status?: number
  page?: number
  size?: number
}) {
  return request.get<ApiResponse<PageResult<FinanceAccountView>>>('/finance/accounts', { params })
}

/** 新建会计科目。 */
export function createFinanceAccount(data: CreateFinanceAccountPayload) {
  return request.post<ApiResponse<FinanceAccountView>>('/finance/accounts', data)
}

/** 切换会计科目启停状态。 */
export function updateFinanceAccountStatus(id: number, data: { status: number; version: number }) {
  return request.put<ApiResponse<FinanceAccountView>>(`/finance/accounts/${id}/status`, data)
}

/** 查询可用账簿列表。 */
export function listFinanceBooks() {
  return request.get<ApiResponse<FinanceBookView[]>>('/finance/multibook/books')
}

/** 按账簿查询外币汇率快照。 */
export function listExchangeRates(ledgerCode?: string) {
  return request.get<ApiResponse<ExchangeRateView[]>>('/finance/multibook/rates', {
    params: ledgerCode ? { ledgerCode } : undefined,
  })
}

/** 保存外币汇率快照。 */
export function saveExchangeRate(data: SaveExchangeRatePayload) {
  return request.post<ApiResponse<ExchangeRateView>>('/finance/multibook/rates', data)
}

/** 查询已发布的外部税务配置版本。 */
export function listTaxConfigurations() {
  return request.get<ApiResponse<TaxConfigurationView[]>>('/finance/tax/configurations')
}

/** 发布新的外部税务配置版本。 */
export function publishTaxConfiguration(data: PublishTaxConfigurationPayload) {
  return request.post<ApiResponse<TaxConfigurationView>>('/finance/tax/configurations', data)
}
