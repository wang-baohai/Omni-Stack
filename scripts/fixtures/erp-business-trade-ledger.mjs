import assert from 'node:assert/strict'
import { createHash, randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

const scope = 'ERP-B12-S01'
const evidence = '/evidence/v1.0/'
const directory = evidence + 'WP-B12/S01/business'
const period = '2026-11'
const cutoff = '2026-11-23'
const entity = 'LE-PILOT-01'
const currency = 'CNY'
const cashCode = '1002'
const accountReference = 'PILOT-B12-***0421'
const finance = '/api/finance'
const bank = finance + '/bank'
const origin = 'http://omni-frontend:3000'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const batch = tokenPath.split('/').at(-1).slice('tokens-'.length, -'.json'.length)
const { pilot } = JSON.parse(readFileSync(tokenPath, 'utf8'))
const internal = process.env.ERP_TRADE_INTERNAL_TOKEN
assert.ok(pilot && internal)

const positivePath = 'WP-B02/S03/business/tax-posting-proof-20261123-083726.json'
const priorCashPath = 'WP-B02/S03/business/earlier-allocated-20261123-083726.json'
const creditPath = 'WP-B04/S03/business/purchase-return-credit-proof-20261123-092253.json'
const orderProjectsPath = 'WP-B09/S01/business/order-projects-checkpoint.json'
const load = path => JSON.parse(readFileSync(evidence + path, 'utf8'))
const { buy, sale } = load(positivePath)
const earlier = load(priorCashPath)
const red = load(creditPath)
const originalPartialReturn = load(orderProjectsPath).accepted.acceptedReturn

function save(part, value) {
  writeFileSync(directory + '/trade-ledger-' + part + '-' + batch + '.json',
    JSON.stringify(value, null, 2) + '\n', { mode: 0o600 })
}

async function api(path, body, host = origin) {
  const trusted = host !== origin
  assert.ok(!trusted || body === undefined, '内部估值与在制入口仅用于读取')
  const response = await fetch(host + path, {
    method: body === undefined ? 'GET' : 'POST',
    headers: {
      ...(trusted ? { 'X-Tenant-Id': '1', 'X-Internal-Token': internal } : { Authorization: 'Bearer ' + pilot }),
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      traceparent: '00-' + randomBytes(16).toString('hex') + '-' + randomBytes(8).toString('hex') + '-01',
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(25000),
  })
  const result = await response.json()
  appendFileSync(directory + '/trade-ledger-http-' + batch + '.jsonl', JSON.stringify({
    path, method: body === undefined ? 'GET' : 'POST', status: response.status,
    code: result.code, trace: response.headers.get('x-trace-id'),
  }) + '\n', { mode: 0o600 })
  assert.equal(result.code, 200, path + ' ' + (result.message ?? response.status))
  return result.data
}

function cents(value) {
  assert.match(value, /^-?[0-9]+\.[0-9]{2}$/)
  return BigInt(value.replace('.', ''))
}

function decimal(value) {
  const digits = (value < 0n ? -value : value).toString().padStart(3, '0')
  return (value < 0n ? '-' : '') + digits.slice(0, -2) + '.' + digits.slice(-2)
}

const net = line => cents(line.debit) - cents(line.credit)
const sum = lines => lines.reduce((balance, line) => balance + net(line), 0n)
const voucher = id => api(finance + '/voucher/' + id)
const trial = () => api(finance + '/report/trial-balance?periodCode=' + period)
const ledgerCash = () => api(finance + '/report/drill?periodCode=' + period + '&accountCode=' + cashCode)
const controls = () => api(finance + '/report/reconciliation?periodCode=' + period)

const taxReceipts = (await api(finance + '/tax/receipts?size=100')).records
const creditSettlements = taxReceipts.flatMap(row => row.supplierCredit?.recovery?.settlements ?? [])
const refunds = creditSettlements.filter(row => row.method === 'REFUND' && row.businessDate.startsWith(period))
const [purchaseTax, saleTax, creditTax] = [buy.receiptId, sale.receiptId, red.redId].map(id =>
  taxReceipts.find(receipt => receipt.id === id))
assert.deepEqual([purchaseTax?.posting?.voucherId, saleTax?.posting?.voucherId, creditTax?.posting?.voucherId],
  [buy.voucher.id, sale.voucher.id, red.voucher.id])
const originalTax = taxReceipts.find(receipt => receipt.id === creditTax.supplierCredit.originalReceiptId)
assert.equal(originalTax?.receipt?.externalReceiptNo, creditTax.receipt.originalReceiptNo)
assert.equal(originalTax.posting?.voucherId, red.blueBill.voucherId)
assert.equal(creditTax.supplierCredit.invoiceId, red.blueBill.id)
assert.equal(creditTax.supplierCredit.inventoryMovementId, red.effectiveReturn.inventoryMovementId)
const receiptPath = '/api/procurement/goods-receipt'
const purchaseReceipts = (await api(receiptPath + '/list?poId=' + buy.invoice.poId)).records
assert.equal(purchaseReceipts.length, 1)
const purchaseReceipt = await api(receiptPath + '/' + purchaseReceipts[0].id)
const purchaseLine = purchaseReceipt.lines.find(line => line.poLineId === buy.invoice.lines[0].poLineId)
assert.equal(purchaseLine?.qualityStatus, 'PASS')
assert.equal(purchaseLine.receivedQuantity, '6.000000')
const release = purchaseLine.postingResults.find(row => row.movementType === 'RELEASE')
assert.equal(release?.financeStatus, 'POSTED')
const stockAccrual = await voucher(release.voucherId)
assert.equal(net(stockAccrual.lines.find(line => line.accountCode === '1405')), 60000n)
assert.equal(net(stockAccrual.lines.find(line => line.accountCode === '2202.01')), -60000n)
const supplierInvoice = await voucher(buy.voucher.id)
assert.equal(net(supplierInvoice.lines.find(line => line.accountCode === '2202.01')), 60000n)
const saleLine = saleTax.receipt.lines[0]
const salesMovements = await api('/api/sales/order/' + saleLine.sourceOrderId + '/fulfillments')
const shipped = salesMovements.find(row => row.orderLineId === saleLine.sourceLineId && row.actionType === 'DELIVER')
assert.equal(shipped?.status, 'POSTED')
assert.equal(Number(shipped.quantity), Number(saleLine.quantity))
const shippedCost = shipped.postingResults.find(row => row.financeStatus === 'POSTED' && row.postingType === 'SALES_COGS')
assert.ok(shippedCost?.voucherId)
const invoiceRevenue = await voucher(sale.voucher.id)
assert.equal(net(invoiceRevenue.lines.find(line => line.accountCode === '6001')), -54000n)

// 沿同一退货动作恢复已确认的未开票部分，核对原暂估与原账单。
const partialAction = originalPartialReturn.requestId
assert.equal(partialAction, 'ERP-B09-S01-PURCHASE-RETURN')
const partialPath = '/api/procurement/purchase-return/list?poId=' + originalPartialReturn.poId
const [partialReturn, exception, partialScope] = await Promise.all([
  api(partialPath).then(rows => rows.find(row => row.requestId === partialAction)),
  api(finance + '/posting-exception/list').then(rows => rows.find(row =>
    row.sourceActionId === partialAction && row.sourceDomain === 'PROCUREMENT_RETURN' && row.postingType === 'PURCHASE_RETURN')),
  api('/api/internal/procurement/purchase-orders/return-match-context?tenantId=1&requestId=' + partialAction,
    undefined, 'http://omni-procurement:8080'),
])
assert.equal(partialReturn?.id, originalPartialReturn.id)
assert.deepEqual([partialReturn.status, partialReturn.inventoryMovementId, partialReturn.originalMovementId],
  ['CONFIRMED', originalPartialReturn.inventoryMovementId, originalPartialReturn.originalMovementId])
assert.equal(partialScope.line.poLineId, partialReturn.poLineId)
assert.deepEqual([partialScope.line.receivedQty, partialScope.line.returnedQty, partialScope.line.invoiceEligibleQty],
  ['2.000000', '1.000000', '1.000000'])
assert.ok(exception?.inboxEventId && ['PENDING', 'RESOLVED'].includes(exception.status))
const retry = finance + '/posting-exception/' + exception.id + '/retry'
const restoredReturn = await api(retry, {})
assert.equal(restoredReturn?.sourceActionId, partialAction)
assert.equal(net(restoredReturn.lines.find(line => line.accountCode === '2202.01')), 10000n)
assert.equal(net(restoredReturn.lines.find(line => line.accountCode === '1405')), -10000n)
assert.equal((await api(retry, {})).id, restoredReturn.id)
const resolved = (await api(finance + '/posting-exception/list?status=RESOLVED')).find(row => row.id === exception.id)
assert.equal(resolved?.resolvedVoucherId, restoredReturn.id)
let postingResult
const returnDeadline = Date.now() + 80000
do {
  const updated = (await api(partialPath)).find(row => row.requestId === partialAction)
  postingResult = updated?.postingResults.find(row => row.financeStatus === 'POSTED')
  if (postingResult?.voucherId === restoredReturn.id) break
  await delay(2500)
} while (Date.now() < returnDeadline)
assert.equal(postingResult?.voucherId, restoredReturn.id, '采购端尚未收到原退货 C-05 成功回执')
const returnRecovery = { source: partialScope, exceptionId: exception.id, inboxId: exception.inboxEventId,
  voucherId: restoredReturn.id, movementId: partialReturn.inventoryMovementId, postingResult }
save('return-recovery', returnRecovery)

const [ap, ar, paid, before, cashDrill] = await Promise.all([
  api(finance + '/ap/list?supplierId=' + buy.paid.supplierId),
  api(finance + '/ar/balances?partnerId=' + sale.received.partnerId),
  api(finance + '/payment/' + buy.paid.id),
  trial(),
  ledgerCash(),
])
assert.equal(ap.find(row => row.invoiceId === buy.balance.invoiceId)?.outstandingAmount, '0.00')
assert.equal(ar.find(row => row.invoiceId === sale.balance.invoiceId)?.outstandingAmount, '0.00')
const offsetAmount = creditSettlements.filter(row => row.offsetInvoiceId === red.blueBill.id)
  .reduce((amount, row) => amount + cents(row.amount), 0n)
const redBalance = decimal(56500n - offsetAmount)
assert.equal(ap.find(row => row.invoiceId === red.blueBill.id)?.outstandingAmount, redBalance)
assert.deepEqual([paid.id, paid.invoiceId, paid.status, paid.voucherId],
  [buy.paid.id, buy.balance.invoiceId, 'CONFIRMED', buy.paid.voucherId])
const paymentUsers = [paid.applicantUserId, paid.approval?.decisionUserId, paid.cashierUserId]
assert.ok(paymentUsers.every(id => /^[1-9][0-9]*$/.test(id)))
assert.equal(new Set(paymentUsers).size, 3)
assert.equal(before.balanced, true)

// 使用同一账簿已经发生的现金凭证生成归一化银行测试样本。
const cashActions = []
for (const [source, direction, type] of [
  [buy.paid, 'OUT', 'SUPPLIER_PAYMENT'],
  [earlier.receipt, 'IN', 'CUSTOMER_RECEIPT'],
  [sale.received, 'IN', 'CUSTOMER_RECEIPT'],
]) {
  const original = await voucher(source.voucherId)
  assert.deepEqual([original.legalEntityCode, original.periodCode, original.currencyCode, original.status],
    [entity, period, currency, 'POSTED'])
  assert.ok(original.businessDate <= cutoff)
  const entry = cashDrill.lines.find(row => row.voucherId === original.id)
  assert.ok(entry, '找不到试点现金凭证下钻')
  assert.equal(net(entry), (direction === 'IN' ? 1n : -1n) * cents(source.amount))
  cashActions.push({ id: source.id, voucherId: original.id, date: original.businessDate,
    reference: source.referenceNo, amount: source.amount, direction, type })
}
const openings = cashDrill.lines.filter(row => row.postingType === 'OPENING_BALANCE')
const cashActivity = cashDrill.lines.filter(row => row.postingType !== 'OPENING_BALANCE')
save('cash-before', { openings, cashActivity, cashActions, refunds })
assert.deepEqual(cashActivity.map(row => row.voucherId).sort(),
  [...cashActions, ...refunds].map(row => row.voucherId).sort())
const refunded = refunds.reduce((amount, row) => amount + cents(row.amount), 0n)
const firstDay = cashActions.map(row => row.date).sort()[0]
assert.ok(openings.every(row => row.voucherDate <= firstDay))
const opening = decimal(sum(openings))
const glEnding = sum(cashDrill.lines)
const ending = decimal(glEnding - refunded)
assert.equal(before.lines.find(row => row.accountCode === cashCode)?.balance, decimal(glEnding))
if (refunds.length > 0) {
  const lines = await api(bank + '/lines?status=MATCHED')
  for (const refund of refunds) {
    const line = lines.find(row => row.id === refund.bankLineId)
    const journal = cashActivity.find(row => row.voucherId === refund.voucherId)
    assert.deepEqual([line?.matchedType, line?.matchedId, line?.amount], ['SUPPLIER_REFUND', refund.id, refund.amount])
    assert.equal(net(journal), cents(refund.amount))
  }
}

const account = await api(bank + '/account')
assert.deepEqual([account.legalEntityCode, account.currencyCode], [entity, currency])
const bound = account.accountCode === null && account.accountReference === null
  ? await api(bank + '/account', { accountCode: cashCode, accountReference, approvalReference: scope + '-FIXTURE' })
  : account
assert.deepEqual([bound.accountCode, bound.accountReference, bound.legalEntityCode, bound.currencyCode],
  [cashCode, accountReference, entity, currency])
const csv = ['externalKey,direction,amount,currency,txnDate,counterparty,legalEntityCode,accountReference',
  ...cashActions.map(row => [row.reference, row.direction, row.amount, currency,
    row.date, '商贸隔离试点', entity, accountReference].join(',')),
].join('\n')
const statement = { batchKey: scope + '-BANK', accountCode: cashCode, legalEntityCode: entity,
  fileName: 'trade-pilot-statement.csv', csv, openingBalance: opening, closingBalance: ending }
const imported = await api(bank + '/import', statement)
assert.equal(imported.rowCount, cashActions.length)
assert.equal(imported.fileSha256, createHash('sha256').update(csv).digest('hex'))
assert.deepEqual([imported.openingBalance, imported.closingBalance], [opening, ending])
const matched = []
for (const action of cashActions) {
  const row = imported.lines.find(line => line.externalKey === action.reference)
  assert.ok(row)
  const endpoint = bank + '/lines/' + row.id
  if (row.status === 'UNMATCHED') {
    const candidates = await api(endpoint + '/candidates')
    assert.deepEqual(candidates.map(candidate => [candidate.matchedId, candidate.voucherId, candidate.matchType]),
      [[action.id, action.voucherId, action.type]])
  }
  const match = await api(endpoint + '/match', {
    actionId: scope + '-' + action.id, matchedId: action.id, matchType: action.type,
  })
  assert.deepEqual([match.status, match.matchedId], ['MATCHED', action.id])
  matched.push({ lineId: row.id, ...action })
}
assert.equal((await api(bank + '/import', statement)).id, imported.id)
const blockers = await api(bank + '/close-blockers?periodCode=' + period)
assert.deepEqual([Number(blockers.unmatched), Number(blockers.differences)], [0, 0])

const [stock, wip, after, reconcile, inventoryDrill] = await Promise.all([
  api('/api/internal/inventory/valuation?tenantId=1&warehouseCode=WH-PILOT-01&asOfDate=' + cutoff,
    undefined, 'http://omni-inventory:8080'),
  api('/api/internal/manufacturing/wip-summary?tenantId=1&period=' + period + '&legalEntityCode=' + entity
    + '&asOfDate=' + cutoff, undefined, 'http://omni-manufacturing:8080'),
  trial(),
  controls(),
  api(finance + '/report/drill?periodCode=' + period + '&accountCode=1405'),
])
const result = { entity, period, cutoff, evidenceSources: [positivePath, priorCashPath, creditPath, orderProjectsPath],
  purchase: { poId: buy.invoice.poId, receiptId: purchaseReceipt.id, release, voucherId: supplierInvoice.id,
    payment: { id: paid.id, modelVersionId: paid.approval.modelVersionId, paymentUsers } },
  sale: { orderId: saleLine.sourceOrderId, fulfillment: shipped, invoiceVoucherId: invoiceRevenue.id },
  red: { receiptId: red.redId, voucherId: red.voucher.id, balance: redBalance },
  returnRecovery,
  bank: { batchId: imported.id, hash: imported.fileSha256, opening, ending, glEnding: decimal(glEnding), matched, refunds, blockers },
  trial: after, reconciliation: reconcile, stock, wip, inventoryDrill }
save('business', result)
assert.equal(after.balanced, true)
assert.deepEqual(after, before, '银行匹配应复用原凭证，试算应保持一致')
for (const name of ['AR_CONTROL', 'AP_CONTROL', 'RECEIPT_ACCRUAL']) {
  const item = reconcile.items.find(value => value.name === name)
  assert.deepEqual([item?.status, item?.difference], ['OK', '0.00'])
}
assert.deepEqual([stock.legalEntityCode, stock.effectiveAsOfDate, stock.valuationComplete], [entity, cutoff, true])
assert.deepEqual([wip.legalEntityCode, wip.asOfDate, wip.totalEndingWip, wip.pendingCostCount, wip.sourceGapCount],
  [entity, cutoff, '0.00', 0, 0])
assert.ok(inventoryDrill.lines.every(row => row.voucherDate <= cutoff), '库存分录超出比较截止日')
assert.equal(cents(stock.totalValue), cents(reconcile.items.find(row => row.name === 'INVENTORY_GL').glAmount),
  '开账期间当日 C-11 库存价值与总账不符')

const auth = 'Basic ' + Buffer.from(process.env.GRAFANA_QUALITY_USER + ':'
  + process.env.GRAFANA_QUALITY_PASSWORD).toString('base64')
async function grafana(path) {
  const response = await fetch('http://grafana:3000' + path, {
    headers: { Authorization: auth }, signal: AbortSignal.timeout(15000),
  })
  assert.ok(response.ok, 'Grafana HTTP ' + response.status)
  return response.json()
}

const { dashboard } = await grafana('/api/dashboards/uid/omni-red')
const panel = dashboard.panels.find(row => row.title === '银行对账与未达')
assert.ok(panel)
const samples = async expression => (await grafana('/api/datasources/proxy/uid/' + panel.datasource.uid
  + '/api/v1/query?query=' + encodeURIComponent(expression))).data.result
const until = Date.now() + 90000
let operations
let up
let observed
do {
  operations = await samples(panel.targets[0].expr)
  up = await samples('up{instance=~"omni-(finance|inventory|manufacturing|sales|procurement):[0-9]+"}')
  observed = operations.some(row => row.metric.operation === 'import' && row.metric.result === 'duplicate'
    && Number(row.value[1]) >= 1)
    && up.length === 5 && up.every(row => row.value[1] === '1')
  if (observed) break
  await delay(2500)
} while (Date.now() < until)
assert.ok(observed, 'Grafana 未采到本轮同文件复用和域服务健康数据')
save('proof', { ...result, monitoring: { panel: panel.id, operations, up } })
console.log('已在同一商贸隔离账核对收货、库存和往来，银行匹配复用原现金凭证',
  JSON.stringify({ bankBatch: imported.id, opening, ending, glEnding: decimal(glEnding), stockAmount: stock.totalValue,
    stockQty: stock.totalQty, debit: after.totalDebit, credit: after.totalCredit }))
