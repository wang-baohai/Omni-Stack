import assert from 'node:assert/strict'
import { createHash, randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B04-S03-PAID'
const evidence = '/evidence/v1.0/'
const directory = evidence + 'WP-B04/S03/business'
const origin = 'http://omni-frontend:3000'
const finance = '/api/finance'
const taxes = finance + '/tax/receipts'
const returns = '/api/procurement/purchase-return'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))
const batch = tokenPath.split('/').at(-1).slice('tokens-'.length, -'.json'.length)
const accountCode = 'B04.SUP.RECOVERY'
const originalPaymentPath = 'WP-B02/S03/business/tax-posting-proof-20261123-083726.json'
const originalCreditPath = 'WP-B04/S03/business/purchase-return-credit-proof-20261123-092253.json'
const tradePath = 'WP-B12/S01/business/trade-ledger-proof-20261123-141007.json'
const load = path => JSON.parse(readFileSync(evidence + path, 'utf8'))
const { buy } = load(originalPaymentPath)
const oldCredit = load(originalCreditPath)
const trade = load(tradePath)
const cents = value => BigInt(value.replace('.', ''))

function record(path, method, code, trace) {
  appendFileSync(directory + '/paid-purchase-credit-http-' + batch + '.jsonl',
    JSON.stringify({ path, method, code, trace }) + '\n', { mode: 0o600 })
}

async function api(path, { body, actor = 'pilot', expected = 200 } = {}) {
  assert.ok(tokens[actor])
  const method = body === undefined ? 'GET' : 'POST'
  const trace = randomBytes(16).toString('hex')
  const response = await fetch(origin + path, {
    method,
    headers: { Authorization: 'Bearer ' + tokens[actor],
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      traceparent: '00-' + trace + '-' + randomBytes(8).toString('hex') + '-01' },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(25000),
  })
  const result = await response.json()
  record(path, method, result.code, trace)
  assert.equal(result.code, expected, method + ' ' + path + ' ' + result.message)
  return expected === 200 ? result.data : { message: result.message, trace }
}

async function waitFor(message, read, accepts) {
  const deadline = Date.now() + 120000
  do {
    const row = await read()
    if (accepts(row)) return row
    await delay(2500)
  } while (Date.now() < deadline)
  throw new Error(message)
}

const receipt = await api('/api/procurement/goods-receipt/' + trade.purchase.receiptId)
const line = receipt.lines.find(row => row.poLineId === buy.invoice.lines[0].poLineId)
assert.equal(line?.qualityStatus, 'PASS')
const list = async () => (await api(taxes + '?size=100')).records
const source = await list()
const blue = source.find(row => row.id === buy.receiptId)
assert.equal(blue?.posting.voucherId, buy.voucher.id)
const old = source.find(row => row.id === oldCredit.redId)
assert.deepEqual([old?.posting.voucherId, old?.supplierCredit.apAppliedAmount, old?.supplierCredit.recovery],
  [oldCredit.voucher.id, '113.00', null])
const paidBalance = async () => (await api(finance + '/ap/list?supplierId=' + buy.paid.supplierId))
  .find(row => row.invoiceId === buy.invoice.id)
const payment = await api(finance + '/payment/' + buy.paid.id)
assert.deepEqual([payment.id, payment.voucherId, payment.amount, payment.status],
  [buy.paid.id, buy.paid.voucherId, '678.00', 'CONFIRMED'])
const assertOriginalBalance = row => assert.deepEqual(
  [row.originalAmount, row.paidAmount, row.outstandingAmount, row.creditedAmount], ['678.00', '678.00', '0.00', '0.00'])
assertOriginalBalance(await paidBalance())

function post(row, decision, options = {}) {
  return api(taxes + '/' + row.id + '/post', { ...options, body: {
    contentSha256: row.contentSha256, evidenceRef: scope + '-VAT',
    creditTaxTreatment: 'UNCLAIMED_INPUT_VAT', creditRecovery: decision,
  } })
}

async function prepare(method) {
  const action = scope + '-' + method
  const created = await api(returns, { body: {
    requestId: action, receiptLineId: line.id, quantity: '1', returnType: 'CREDIT', reason: scope,
  } })
  const readReturn = async () => (await api(returns + '/list?poId=' + buy.invoice.poId)).find(row => row.id === created.id)
  const returned = await waitFor('原退货未进入待贷项或已过账状态', readReturn, row => row?.status === 'CONFIRMED'
    && row.postingResults.some(item => item.failureCode === 'PURCHASE_RETURN_CREDIT_PENDING' || item.financeStatus === 'POSTED'))
  const externalReceiptNo = action + '-RED'
  const netAmount = '-100.00'
  const taxAmount = '-13.00'
  const grossAmount = '-113.00'
  const red = await api(taxes, { body: {
    ...blue.receipt, kind: 'CREDIT', originalReceiptNo: blue.receipt.externalReceiptNo, externalReceiptNo,
    returnActionId: returned.requestId, invoiceDate: returned.confirmedTime.slice(0, 10),
    originalEvidenceRef: action + '-SAMPLE', originalSha256: createHash('sha256').update(externalReceiptNo).digest('hex'),
    netAmount, taxAmount, grossAmount,
    lines: [{ ...blue.receipt.lines[0], quantity: '1', netAmount, taxAmount, grossAmount }],
  } })
  return { red, returned, readReturn, decision: { method, accountCode, approvalRef: action + '-APPROVAL' } }
}

const refund = await prepare('REFUND')
await post(refund.red, refund.decision, { actor: 'qa', expected: 403 })
assert.match((await post(refund.red, undefined, { expected: 409 })).message, /退款或抵扣|固定依据/)
if (!refund.red.posting) {
  assert.match((await post(refund.red, { ...refund.decision, accountCode: '1002' }, { expected: 409 })).message, /待收科目/)
}
const browser = await chromium.launch({
  executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
})
let postedRefund = refund.red.posting
try {
  const context = await browser.newContext({ viewport: { width: 1500, height: 940 }, locale: 'zh-CN' })
  await context.addInitScript(({ host, token }) => {
    if (location.origin !== host) return
    localStorage.setItem('token', token)
    localStorage.setItem('username', 'admin')
    localStorage.setItem('omni-lang', 'zh-CN')
  }, { host: origin, token: tokens.pilot })
  const page = await context.newPage()
  page.setDefaultTimeout(23000)
  await page.goto(origin + '/admin/finance/tax-receipt', { waitUntil: 'domcontentloaded' })
  const row = page.getByRole('row').filter({
    has: page.getByRole('cell', { name: refund.red.receipt.externalReceiptNo, exact: true }),
  })
  if (!postedRefund) {
    await row.getByRole('button', { name: '确认过账', exact: true }).click()
    const dialog = page.getByRole('dialog', { name: '确认过账', exact: true })
    await dialog.getByLabel('红字会计处理批准依据').fill(scope + '-VAT')
    await dialog.getByText('已核对原票税额尚未申报抵扣', { exact: true }).click()
    const method = dialog.getByRole('combobox')
    await dialog.locator('.el-select').click()
    const listId = await method.getAttribute('aria-controls')
    await page.locator('#' + listId).getByRole('option', { name: '待供应商退款', exact: true }).click()
    await dialog.getByLabel('供应商待收科目').fill(accountCode)
    await dialog.getByLabel('退款或抵扣批准号').fill(refund.decision.approvalRef)
    const [response] = await Promise.all([
      page.waitForResponse(res => new URL(res.url()).pathname === taxes + '/' + refund.red.id + '/post'
        && res.request().method() === 'POST'),
      dialog.getByRole('button', { name: '确认', exact: true }).click(),
    ])
    const result = await response.json()
    record(taxes + '/' + refund.red.id + '/post', 'POST', result.code, response.headers()['x-trace-id'])
    assert.equal(result.code, 200, result.message)
    postedRefund = result.data
  }
  await row.getByRole('button', { name: '来源明细', exact: true }).click()
  await page.getByText('待追回金额', { exact: true }).waitFor()
  await page.getByRole('button', { name: '凭证 ' + buy.paid.voucherId, exact: true }).click()
  await page.getByRole('cell', { name: '1002', exact: true }).waitFor()
  await page.screenshot({ path: directory + '/paid-purchase-original-voucher-' + batch + '.png' })
} finally {
  await browser.close()
}

const offset = await prepare('OFFSET')
const postedOffset = await post(offset.red, offset.decision)
const proof = []
for (const [item, posted] of [[refund, postedRefund], [offset, postedOffset]]) {
  assert.deepEqual(await post(item.red, item.decision), posted)
  assert.match((await post(item.red, { ...item.decision, approvalRef: 'CONFLICT' }, { expected: 409 })).message, /固定依据/)
  const postedRow = (await list()).find(row => row.id === item.red.id)
  assert.equal(postedRow?.posting.voucherId, posted.voucherId)
  assert.equal(postedRow.supplierCredit.invoiceId, buy.invoice.id)
  assert.equal(postedRow.supplierCredit.apAppliedAmount, '0.00')
  const { status, outstandingAmount, settlements, ...originalRecovery } = postedRow.supplierCredit.recovery
  assert.deepEqual(originalRecovery, {
    ...item.decision, amount: '113.00',
    originalPayments: [{ paymentId: buy.paid.id, voucherId: buy.paid.voucherId, amount: '678.00' }],
  })
  const settled = settlements.reduce((amount, entry) => amount + cents(entry.amount), 0n)
  assert.equal(cents(outstandingAmount), 11300n - settled)
  assert.equal(status, settled === 0n ? 'PENDING' : (settled === 11300n ? 'SETTLED' : 'PARTIAL'))
  const voucher = await api(finance + '/voucher/' + posted.voucherId)
  assert.equal(voucher.sourceActionId, item.returned.requestId)
  assert.deepEqual(voucher.lines.map(line => [line.accountCode, line.debit, line.credit]).sort(), [
    ['1405', '0.00', '100.00'], ['B02.VAT.IN', '0.00', '13.00'], [accountCode, '113.00', '0.00'],
  ])
  const returned = await waitFor('C-05 尚未回写原退货', item.readReturn,
    row => row?.postingResults.some(result => result.financeStatus === 'POSTED' && result.voucherId === voucher.id))
  proof.push({ recovery: postedRow.supplierCredit.recovery, receiptId: item.red.id, returnId: returned.id,
    movementId: returned.inventoryMovementId, voucherId: voucher.id })
}

const [trial, reconciliation] = await Promise.all([
  api(finance + '/report/trial-balance?periodCode=2026-11'),
  api(finance + '/report/reconciliation?periodCode=2026-11'),
])
const control = name => reconciliation.items.find(row => row.name === name)
assert.equal(trial.balanced, true)
const sumOfSettled = method => proof.flatMap(row => row.recovery.settlements)
  .filter(row => row.method === method).reduce((amount, row) => amount + cents(row.amount), 0n)
const totalRefund = sumOfSettled('REFUND')
const totalOffset = sumOfSettled('OFFSET')
for (const [name, expected] of [
  ['AP_CONTROL', 109100n - totalOffset], ['SUPPLIER_CREDIT_RECOVERY', 22600n - totalRefund - totalOffset],
]) {
  assert.deepEqual([control(name).glAmount, control(name).subledgerAmount].map(cents), [expected, expected])
}
assert.equal(cents(control('BANK_RECONCILIATION').glAmount), 53220n + totalRefund)
assert.equal(control('INVENTORY_GL').glAmount, '333.33')
const cutoff = offset.returned.confirmedTime.slice(0, 10)
const internalToken = process.env.ERP_PAID_CREDIT_INTERNAL_TOKEN
assert.ok(internalToken)
const valuationPath = '/api/internal/inventory/valuation?tenantId=1&warehouseCode=WH-PILOT-01&asOfDate=' + cutoff
const valuationResponse = await fetch('http://omni-inventory:8080' + valuationPath, {
  headers: { 'X-Tenant-Id': '1', 'X-Internal-Token': internalToken }, signal: AbortSignal.timeout(25000),
})
const valuationResult = await valuationResponse.json()
record(valuationPath, 'GET', valuationResult.code, valuationResponse.headers.get('x-trace-id'))
assert.equal(valuationResult.code, 200)
const valuation = valuationResult.data
assert.deepEqual([valuation.legalEntityCode, valuation.effectiveAsOfDate, valuation.valuationComplete, valuation.totalValue],
  ['LE-PILOT-01', cutoff, true, control('INVENTORY_GL').glAmount])
const originalBalance = await paidBalance()
assertOriginalBalance(originalBalance)

const headers = { Authorization: 'Basic ' + Buffer.from(process.env.GRAFANA_QUALITY_USER + ':'
  + process.env.GRAFANA_QUALITY_PASSWORD).toString('base64') }
async function grafana(path) {
  const response = await fetch('http://grafana:3000' + path, { headers, signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok)
  return response.json()
}
const { dashboard } = await grafana('/api/dashboards/uid/omni-red')
const panel = dashboard.panels.find(row => row.id === 19)
const query = '/api/datasources/proxy/uid/' + panel.datasource.uid + '/api/v1/query?query='
const samples = async expression => (await grafana(query + encodeURIComponent(expression))).data.result
const metrics = await waitFor('Grafana 尚无本轮贷项实际流量', () => samples(panel.targets[0].expr),
  rows => rows.some(row => row.metric.result === 'reused' && Number(row.value[1]) >= 2))
const readiness = await samples('up{instance="omni-finance:19910"}')
assert.equal(readiness[0]?.value[1], '1')
writeFileSync(directory + '/paid-purchase-credit-proof-' + batch + '.json', JSON.stringify({
  baseline: [originalPaymentPath, originalCreditPath, tradePath],
  proof, originalBalance, cash: control('BANK_RECONCILIATION'), ap: control('AP_CONTROL'),
  subledger: control('SUPPLIER_CREDIT_RECOVERY'), stock: control('INVENTORY_GL'), valuation,
  monitoring: { panel: panel.id, metrics, readiness },
}, null, 2) + '\n', { mode: 0o600 })
console.log('原付款、待退款及待抵扣贷项已核对，待收 226.00 元、原应付和现金匹配保持一致')
