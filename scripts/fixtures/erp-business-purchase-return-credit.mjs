import assert from 'node:assert/strict'
import { createHash, randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B04-S03'
const directory = '/evidence/v1.0/WP-B04/S03/business'
const origin = 'http://omni-frontend:3000'
const finance = '/api/finance'
const taxes = finance + '/tax/receipts'
const orders = '/api/procurement/purchase-order'
const goods = '/api/procurement/goods-receipt'
const returns = '/api/procurement/purchase-return'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))
const batch = tokenPath.split('/').at(-1).slice('tokens-'.length, -'.json'.length)
const day = new Intl.DateTimeFormat('sv-SE', { dateStyle: 'short', timeZone: 'Asia/Shanghai' }).format(new Date())
assert.match(day, /^2026-11-\d{2}$/)
const start = Math.floor(Date.now() / 1000)
const evidenceRef = scope + '-FIXTURE-CREDIT-EVIDENCE'
const treatment = 'UNCLAIMED_INPUT_VAT'
const fixtureDigest = name => createHash('sha256').update(scope + '-FIXTURE-' + name).digest('hex')

function record(path, method, status, code, trace) {
  appendFileSync(directory + '/purchase-return-credit-http.jsonl',
    JSON.stringify({ at: new Date().toISOString(), path, method, status, code, trace }) + '\n', { mode: 0o600 })
}

async function api(path, { body, actor = 'pilot', expected = 200 } = {}) {
  assert.ok(tokens[actor])
  const trace = randomBytes(16).toString('hex')
  const method = body === undefined ? 'GET' : 'POST'
  const response = await fetch(origin + path, {
    method, headers: {
      Authorization: 'Bearer ' + tokens[actor],
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      traceparent: '00-' + trace + '-' + randomBytes(8).toString('hex') + '-01',
    },
    body: body === undefined ? undefined : JSON.stringify(body), signal: AbortSignal.timeout(30000),
  })
  const payload = await response.json().catch(() => ({ code: response.status }))
  record(path, method, response.status, payload.code, trace)
  assert.equal(payload.code, expected, method + ' ' + path + ' ' + actor + ' ' + (payload.message ?? response.status))
  return expected === 200 ? payload.data : { message: payload.message, trace }
}

async function waitFor(description, read, accept) {
  const until = Date.now() + 150000
  do {
    const record = await read()
    if (accept(record)) return record
    await delay(2500)
  } while (Date.now() < until)
  throw new Error(description + ' 超时')
}

function cents(amount) {
  const value = /^(-?)(\d+)(?:\.(\d+))?$/.exec(amount)
  assert.ok(value && /^0*$/.test((value[3] ?? '').slice(2)), '金额必须精确到分')
  return BigInt(value[1] + value[2] + (value[3] ?? '').slice(0, 2).padEnd(2, '0'))
}

const { buyConfig, purchaseReconciliation } = JSON.parse(readFileSync(
  '/evidence/v1.0/WP-B02/S02/business/tax-reconciliation-proof-20261122-191330.json', 'utf8'))
const { poInput } = JSON.parse(readFileSync('/evidence/v1.0/WP-B09/S01/business/order-projects-checkpoint.json', 'utf8'))
let order = await api(orders + '/direct', { body: {
  ...poInput, requestId: scope + '-PO', title: scope + '-PO',
  lines: [{ ...poInput.lines[0], quantity: '6', unitPrice: '100.00', taxConfigurationId: buyConfig.id }],
} })
if (order.status === 'DRAFT') order = await api(orders + '/' + order.id + '/send', { body: { version: order.version } })
let budgetAdjustment
if (order.status === 'SENT') {
  const budgetPath = finance + '/budgets'
  const periodCode = day.slice(0, 7)
  const budget = (await api(budgetPath + '?periodCode=' + periodCode)).find(row => row.budgetCode === 'PROC-PILOT'
    && row.ledgerCode === 'LEDGER-PILOT-01')
  assert.ok(budget, '隔离试点缺少原采购预算')
  const shortage = cents(order.totalAmount) - cents(budget.availableAmount)
  if (shortage > 0n) {
    const approved = cents(budget.amount) + shortage
    const amount = String(approved / 100n) + '.' + String(approved % 100n).padStart(2, '0')
    const current = await api(budgetPath, { body: { ledgerCode: budget.ledgerCode, periodCode,
      budgetCode: budget.budgetCode, budgetName: budget.budgetName, amount } })
    assert.equal(current.occupiedAmount, budget.occupiedAmount)
    assert.equal(current.actualAmount, budget.actualAmount)
    budgetAdjustment = { original: budget.amount, updated: current.amount, occupied: current.occupiedAmount }
    writeFileSync(directory + '/purchase-budget-' + batch + '.json', JSON.stringify(budgetAdjustment) + '\n', { mode: 0o600 })
  }
  order = await api(orders + '/' + order.id + '/confirm', { body: { version: order.version } })
}
const line = order.lines[0]
const existing = (await api(goods + '/list?poId=' + order.id)).records[0]
let receipt = existing ? await api(goods + '/' + existing.id) : await api(goods, { body: {
  poId: order.id, receiveTime: day + ' 08:20:00', remark: scope,
  lines: [{ poLineId: line.id, receivedQuantity: '6', qualityStatus: 'PENDING' }],
} })
const receiptPath = goods + '/' + receipt.id
if (receipt.status === 'DRAFT') receipt = await api(receiptPath + '/confirm', { body: { version: receipt.version } })
if (receipt.lines[0].qualityStatus === 'PENDING') {
  receipt = await waitFor('待检收货已入库', () => api(receiptPath), result =>
    result.lines[0].postingResults?.some(row => row.movementType === 'RECEIPT_PENDING' && row.movementId))
  await api(receiptPath + '/quality-result', { actor: 'qa', body: {
    version: receipt.version, lines: [{ goodsReceiptLineId: receipt.lines[0].id, qualityStatus: 'PASS' }],
  } })
}
receipt = await waitFor('原收货库存与暂估入账', () => api(receiptPath), result =>
  result.lines[0].postingResults?.some(row => row.movementType === 'RELEASE' && row.financeStatus === 'POSTED'))

const taxList = async () => (await api(taxes + '?size=100')).records
const post = (item, options = {}) => api(taxes + '/' + item.id + '/post', {
  body: { contentSha256: item.contentSha256, evidenceRef,
    ...(item.receipt.kind === 'CREDIT' ? { creditTaxTreatment: treatment } : {}) }, ...options,
})
const existingBlue = (await taxList()).find(item => item.receipt.externalReceiptNo === scope + '-BLUE')
const blue = existingBlue ?? await api(taxes, { body: {
  ...purchaseReconciliation.receipt, externalReceiptNo: scope + '-BLUE', invoiceDate: day,
  originalEvidenceRef: scope + '-FIXTURE-BLUE', originalSha256: fixtureDigest('BLUE'),
  lines: [{ ...purchaseReconciliation.receipt.lines[0], sourceOrderId: order.id, sourceLineId: line.id }],
} })
assert.equal(blue.status, 'MATCHED')
const bluePosting = await post(blue)
const blueBill = (await api(finance + '/supplier-invoice/list?poId=' + order.id)).records
  .find(row => row.voucherId === bluePosting.voucherId)
assert.ok(blueBill)
assert.equal(blueBill.totalAmount, '678.00')
const balance = async () => (await api(finance + '/ap/list?supplierId=' + blue.receipt.partnerId))
  .find(row => row.invoiceId === blueBill.id)
const recon = async () => (await api(finance + '/report/reconciliation?periodCode=2026-11')).items
  .find(row => row.name === 'AP_CONTROL')
const before = { balance: await balance(), reconciliation: await recon() }
const command = { requestId: scope + '-RETURN', receiptLineId: receipt.lines[0].id, quantity: '1',
  reason: scope, returnType: 'CREDIT' }
const submitted = await api(returns, { body: command })
const returnedRow = async () => (await api(returns + '/list?poId=' + order.id)).find(row => row.id === submitted.id)
const redNumber = scope + '-RED'
const knownPosted = (await taxList()).find(item => item.receipt.externalReceiptNo === redNumber)?.posting
const returned = await waitFor('确认退货及财务回执', returnedRow, row => row?.status === 'CONFIRMED'
  && row.postingResults?.some(result => knownPosted ? result.financeStatus === 'POSTED'
    : result.financeStatus === 'FAILED' && result.failureCode === 'PURCHASE_RETURN_CREDIT_PENDING'))
assert.ok(returned.inventoryMovementId)
assert.equal(returned.value, '100.0000')
const availability = (await api(orders + '/' + order.id + '/quantities')).lines[0]
assert.equal(availability.invoiceEligibleQty, '5.000000')
const redInput = {
  ...blue.receipt, kind: 'CREDIT', externalReceiptNo: redNumber, originalReceiptNo: blue.receipt.externalReceiptNo,
  returnActionId: returned.requestId, invoiceDate: returned.confirmedTime.slice(0, 10), originalEvidenceRef: scope + '-FIXTURE-RED',
  originalSha256: fixtureDigest('RED'),
  netAmount: '-100.00', taxAmount: '-13.00', grossAmount: '-113.00',
  lines: [{ ...blue.receipt.lines[0], quantity: '1', netAmount: '-100.00', taxAmount: '-13.00', grossAmount: '-113.00' }],
}
let bad
if (!knownPosted) {
  assert.equal(before.balance.outstandingAmount, '678.00')
  bad = await api(taxes, { body: { ...redInput, externalReceiptNo: scope + '-BAD-TAX', taxAmount: '-12.99',
    originalEvidenceRef: scope + '-FIXTURE-BAD-TAX', originalSha256: fixtureDigest('BAD-TAX'),
    grossAmount: '-112.99', lines: [{ ...redInput.lines[0], taxAmount: '-12.99', grossAmount: '-112.99' }] } })
  assert.equal(bad.status, 'PENDING_CREDIT')
  assert.match((await post(bad, { expected: 409 })).message, /原票据可贷范围/)
  assert.equal((await balance()).outstandingAmount, '678.00')
}
const red = await api(taxes, { body: redInput })
assert.equal(red.status, knownPosted ? 'CREDIT_POSTED' : 'PENDING_CREDIT')
await post(red, { actor: 'qa', expected: 403 })
await post(red, { body: { contentSha256: red.contentSha256, evidenceRef }, expected: 409 })

const browser = await chromium.launch({
  executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
})
let posted = red.posting
try {
  const context = await browser.newContext({ viewport: { width: 1500, height: 940 }, locale: 'zh-CN' })
  await context.addInitScript(({ host, token }) => {
    if (location.origin !== host) return
    localStorage.setItem('token', token)
    localStorage.setItem('username', 'admin')
    localStorage.setItem('omni-lang', 'zh-CN')
  }, { host: origin, token: tokens.pilot })
  const page = await context.newPage()
  page.setDefaultTimeout(25000)
  await page.goto(origin + '/admin/finance/tax-receipt', { waitUntil: 'domcontentloaded' })
  const row = page.getByRole('row').filter({ has: page.getByRole('cell', { name: redNumber, exact: true }) })
  if (!posted) {
    await row.getByRole('button', { name: '确认过账', exact: true }).click()
    const dialog = page.getByRole('dialog', { name: '确认过账', exact: true })
    await dialog.getByLabel('红字会计处理批准依据').fill(evidenceRef)
    const confirm = dialog.getByRole('button', { name: '确认', exact: true })
    assert.ok(await confirm.isDisabled())
    await dialog.getByText('已核对原票税额尚未申报抵扣', { exact: true }).click()
    const [response] = await Promise.all([
      page.waitForResponse(item => new URL(item.url()).pathname === taxes + '/' + red.id + '/post'
        && item.request().method() === 'POST'), confirm.click(),
    ])
    const result = await response.json()
    record(taxes + '/' + red.id + '/post', 'POST', response.status(), result.code, response.headers()['x-trace-id'])
    assert.equal(result.code, 200, result.message)
    posted = result.data
  }
  await row.getByRole('button', { name: '来源明细', exact: true }).click()
  await page.getByRole('button', { name: blueBill.id, exact: true }).click()
  const source = page.getByRole('dialog', { name: blueBill.invoiceNo, exact: true })
  await source.getByRole('cell', { name: line.id, exact: true }).waitFor()
  await page.keyboard.press('Escape')
  await page.getByRole('button', { name: posted.voucherId, exact: true }).click()
  await page.getByRole('cell', { name: 'B02.VAT.IN', exact: true }).waitFor()
  await page.screenshot({ path: directory + '/purchase-return-credit-' + batch + '.png', fullPage: true })
} finally {
  await browser.close()
}

const [replay, repeated] = await Promise.all([post(red), post(red)])
assert.deepEqual(replay, posted)
assert.deepEqual(repeated, posted)
assert.equal((await api(taxes, { body: redInput })).posting.voucherId, posted.voucherId)
const alternative = await api(taxes, { body: { ...redInput, externalReceiptNo: scope + '-SECOND-RED',
  originalEvidenceRef: scope + '-FIXTURE-SECOND-RED', originalSha256: fixtureDigest('SECOND-RED') } })
assert.match((await post(alternative, { expected: 409 })).message, /已有财务凭证/)
await api(finance + '/voucher/' + posted.voucherId + '/reverse', { expected: 409,
  body: { actionId: scope + '-PROTECT-CREDIT', reason: scope } })
const voucher = await api(finance + '/voucher/' + posted.voucherId)
assert.equal(voucher.postingType, 'PURCHASE_RETURN')
assert.equal(voucher.sourceActionId, returned.requestId)
assert.equal(voucher.totalDebit, '113.00')
assert.equal(voucher.totalCredit, '113.00')
assert.deepEqual(voucher.lines.map(row => [row.accountCode, row.debit, row.credit]).sort(),
  [['1405', '0.00', '100.00'], ['2202', '113.00', '0.00'], ['B02.VAT.IN', '0.00', '13.00']])
const effectiveReturn = await waitFor('C-05 回写原采购退货', returnedRow, row =>
  row?.postingResults?.some(result => result.financeStatus === 'POSTED' && result.voucherId === posted.voucherId))
const after = { balance: await balance(), reconciliation: await recon() }
assert.equal(after.balance.originalAmount, '678.00')
const appliedOffsets = (await taxList()).flatMap(row => row.supplierCredit?.recovery?.settlements ?? [])
  .filter(row => row.offsetInvoiceId === blueBill.id).reduce((sum, row) => sum + cents(row.amount), 0n)
assert.equal(cents(after.balance.creditedAmount), 11300n + appliedOffsets)
assert.equal(cents(after.balance.outstandingAmount), 56500n - appliedOffsets)
if (!knownPosted) {
  assert.equal(cents(before.reconciliation.glAmount) - cents(after.reconciliation.glAmount), 11300n)
  assert.equal(cents(before.reconciliation.subledgerAmount) - cents(after.reconciliation.subledgerAmount), 11300n)
}
assert.equal(after.reconciliation.difference, before.reconciliation.difference)

const headers = { Authorization: 'Basic ' + Buffer.from(
  process.env.GRAFANA_QUALITY_USER + ':' + process.env.GRAFANA_QUALITY_PASSWORD).toString('base64') }
async function grafana(path) {
  const response = await fetch('http://grafana:3000' + path, { headers, signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok, 'Grafana HTTP ' + response.status)
  return response.json()
}
const { dashboard } = await grafana('/api/dashboards/uid/omni-red')
const panel = dashboard.panels.find(item => item.title === '外部票据过账')
assert.ok(panel)
const metrics = await waitFor('Grafana 实际红字及重放指标', async () => (await grafana(
  '/api/datasources/proxy/uid/' + panel.datasource.uid + '/api/v1/query?query='
  + encodeURIComponent(panel.targets[0].expr))).data.result,
rows => [knownPosted ? 'reused' : 'credit_posted', 'rejected'].every(result =>
  rows.some(item => item.metric.result === result && Number(item.value[1]) > 0)))
const logs = await waitFor('Loki 红字异常链路', async () => {
  const query = new URLSearchParams({ query: '{service_name="omni-finance"} |= "receiptId=' + alternative.id
    + ', code=409"', limit: '5', start: String(start) })
  const response = await fetch('http://loki:3100/loki/api/v1/query_range?' + query, { signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok)
  return (await response.json()).data.result.flatMap(item => item.values.map(([, line]) => line))
}, rows => rows.length > 0)

writeFileSync(directory + '/purchase-return-credit-proof-' + batch + '.json',
  JSON.stringify({ blueBill, redId: red.id, voucher, effectiveReturn, availability, before, after, budgetAdjustment,
    rejected: { amountMismatch: bad?.id ?? null, reuseOfReturn: alternative.id }, monitoring: { panel: panel.id, metrics, logs } }, null, 2)
    + '\n', { mode: 0o600 })
console.log('已确认库存退货 1 件，红字 113.00 元冲减原应付，原账单与过账回执可追溯')
