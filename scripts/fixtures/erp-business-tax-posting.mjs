import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B02-S03'
const directory = '/evidence/v1.0/WP-B02/S03/business'
const sourceDirectory = '/evidence/v1.0/WP-B02/S02/business'
const origin = 'http://omni-frontend:3000'
const finance = '/api/finance'
const receiptsPath = finance + '/tax/receipts'
const rulesPath = finance + '/tax/posting-rules'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))
const actors = JSON.parse(readFileSync(directory + '/approval-actors.json', 'utf8'))
const batch = tokenPath.split('/').at(-1).slice('tokens-'.length, -'.json'.length)
const startedAt = Math.floor(Date.now() / 1000)
const day = '2026-11-22'
const input = 'B02.VAT.IN'
const output = 'B02.VAT.OUT'
const approvalRef = scope + '-FIXTURE-ACCOUNTING-v1'
const evidenceFor = direction => scope + '-FIXTURE-TAX-EVIDENCE-' + direction

function save(name, value) {
  writeFileSync(directory + '/' + name, JSON.stringify(value, null, 2) + '\n', { mode: 0o600 })
}

function record(path, method, actor, status, code, trace) {
  appendFileSync(directory + '/tax-posting-http.jsonl',
    JSON.stringify({ at: new Date().toISOString(), path, method, actor, status, code, trace }) + '\n', { mode: 0o600 })
}

async function api(path, { body, actor = 'pilot', expected = 200 } = {}) {
  assert.ok(tokens[actor])
  const trace = randomBytes(16).toString('hex')
  const method = body === undefined ? 'GET' : 'POST'
  const response = await fetch(origin + path, {
    method,
    headers: {
      Authorization: 'Bearer ' + tokens[actor],
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      traceparent: '00-' + trace + '-' + randomBytes(8).toString('hex') + '-01',
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(30000),
  })
  const payload = await response.json().catch(() => ({ code: response.status }))
  record(path, method, actor, response.status, payload.code, trace)
  assert.equal(payload.code, expected, method + ' ' + path + ' ' + actor + ' ' + (payload.message ?? response.status))
  return expected === 200 ? payload.data : { trace, message: payload.message }
}

async function until(description, read, accepted) {
  const end = Date.now() + 150000
  do {
    const found = await read()
    if (accepted(found)) return found
    await delay(2500)
  } while (Date.now() < end)
  throw new Error(description + ' 超时')
}

async function pageReceipts() {
  return (await api(receiptsPath + '?page=1&size=100')).records
}

const post = (row, evidenceRef, options = {}) => api(receiptsPath + '/' + row.id + '/post', {
  body: { contentSha256: row.contentSha256, evidenceRef }, ...options,
})
const matched = await pageReceipts()
const buy = matched.find(row => row.receipt.externalReceiptNo === 'ERP-B02-S02-IN')
const sale = matched.find(row => row.receipt.externalReceiptNo === 'ERP-B02-S02-OUT')
const difference = matched.find(row => row.receipt.externalReceiptNo === 'ERP-B02-S02-BAD')
const red = matched.find(row => row.receipt.externalReceiptNo === 'ERP-B02-S02-CREDIT')
assert.equal(buy?.status, 'MATCHED')
assert.equal(sale?.status, 'MATCHED')
assert.equal(difference?.status, 'DIFFERENCE')
assert.equal(red?.status, 'PENDING_CREDIT')
assert.equal(buy.receipt.grossAmount, '678.00')
assert.equal(sale.receipt.grossAmount, '610.20')
assert.ok(existsSync(sourceDirectory + '/tax-reconciliation-proof-20261122-191330.json'))
const prior = JSON.parse(readFileSync(sourceDirectory + '/tax-reconciliation-proof-20261122-191330.json', 'utf8'))
assert.equal(buy.id, prior.purchaseReconciliation.id)
assert.equal(sale.id, prior.saleReconciliation.id)

const ruleInput = {
  versionNo: 1, effectiveFrom: '2026-10-01', providerCode: buy.receipt.providerCode,
  inputAccountCode: input, outputAccountCode: output, approvalRef,
}
const rules = await api(rulesPath)
if (rules.length === 0) {
  const disabled = await post(buy, evidenceFor('IN'), { expected: 409 })
  assert.match(disabled.message, /批准的过账规则/)
  await api(rulesPath, { body: { ...ruleInput, inputAccountCode: '2202' }, expected: 409 })
}
await api(rulesPath, { body: ruleInput, actor: 'qa', expected: 403 })
await post(buy, evidenceFor('IN'), { actor: 'qa', expected: 403 })
await post(difference, evidenceFor('DIFFERENCE'), { expected: 409 })
await post(red, evidenceFor('CREDIT'), { expected: 409 })

const browser = await chromium.launch({
  executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
})
let purchasePosting
try {
  const context = await browser.newContext({ viewport: { width: 1560, height: 990 }, locale: 'zh-CN' })
  await context.addInitScript(({ host, token }) => {
    if (location.origin !== host) return
    localStorage.setItem('token', token)
    localStorage.setItem('username', 'admin')
    localStorage.setItem('omni-lang', 'zh-CN')
  }, { host: origin, token: tokens.pilot })
  const page = await context.newPage()
  page.setDefaultTimeout(25000)
  await page.goto(origin + '/admin/finance/tax-receipt', { waitUntil: 'domcontentloaded' })
  await page.getByRole('tab', { name: '会计规则', exact: true }).click()
  if (rules.length === 0) {
    await page.getByRole('button', { name: '发布会计规则', exact: true }).click()
    const dialog = page.getByRole('dialog', { name: '发布会计规则', exact: true })
    await dialog.getByLabel('外部平台编码').fill(ruleInput.providerCode)
    await dialog.getByLabel('批准依据').fill(ruleInput.approvalRef)
    await dialog.getByLabel('进项税额科目').fill(input)
    await dialog.getByLabel('销项税额科目').fill(output)
    const date = dialog.getByLabel('生效开始日')
    await date.fill(ruleInput.effectiveFrom)
    await date.press('Tab')
    const [response] = await Promise.all([
      page.waitForResponse(item => new URL(item.url()).pathname === rulesPath && item.request().method() === 'POST'),
      dialog.getByRole('button', { name: '确认', exact: true }).click(),
    ])
    const published = await response.json()
    assert.equal(published.code, 200, published.message)
    assert.equal(published.data.inputAccountCode, input)
  }
  const rule = await api(rulesPath, { body: ruleInput })
  assert.equal(rule.ruleVersion, 'TAX-INVOICE-POSTING:v1')
  await api(rulesPath, { body: { ...ruleInput, approvalRef: approvalRef + '-CHANGED' }, expected: 409 })
  const future = { ...ruleInput, versionNo: 2, effectiveFrom: '2026-12-01', approvalRef: approvalRef + '-NEXT' }
  const [publishedFuture, replayedFuture] = await Promise.all([api(rulesPath, { body: future }), api(rulesPath, { body: future })])
  assert.deepEqual(publishedFuture, replayedFuture)
  assert.equal(publishedFuture.ruleVersion, 'TAX-INVOICE-POSTING:v2')
  const ruleRow = page.getByRole('row').filter({
    has: page.getByRole('cell', { name: rule.ruleVersion, exact: true }),
  })
  await ruleRow.getByRole('cell', { name: input, exact: true }).waitFor()

  const closed = await api(receiptsPath, { body: {
    ...buy.receipt, externalReceiptNo: scope + '-CLOSED', invoiceDate: '2026-10-31',
  } })
  assert.equal(closed.status, 'MATCHED')
  if (!buy.posting) {
    const refused = await post(closed, evidenceFor('CLOSED'), { expected: 409 })
    assert.match(refused.message, /期间.*锁定|期间.*未开放/)
    const rejected = (await pageReceipts()).find(row => row.id === closed.id)
    assert.equal(rejected.posting, null)
    assert.match(rejected.postingFailure, /期间/)
  }
  await page.getByRole('tab', { name: '票据核对', exact: true }).click()
  await page.getByRole('button', { name: '刷新', exact: true }).click()
  const purchaseRow = page.getByRole('row').filter({
    has: page.getByRole('cell', { name: buy.receipt.externalReceiptNo, exact: true }),
  })
  if (!buy.posting) {
    await purchaseRow.getByRole('button', { name: '确认过账', exact: true }).click()
    const dialog = page.getByRole('dialog', { name: '确认过账', exact: true })
    await dialog.getByLabel('进项抵扣批准依据').fill(evidenceFor('IN'))
    const [response] = await Promise.all([
      page.waitForResponse(item => new URL(item.url()).pathname === receiptsPath + '/' + buy.id + '/post'
        && item.request().method() === 'POST'),
      dialog.getByRole('button', { name: '确认', exact: true }).click(),
    ])
    const posted = await response.json()
    record(receiptsPath + '/' + buy.id + '/post', 'POST', 'pilot-browser', response.status(), posted.code,
      response.headers()['x-trace-id'] ?? null)
    assert.equal(posted.code, 200, posted.message)
    purchasePosting = posted.data
  } else {
    purchasePosting = buy.posting
  }
  await purchaseRow.getByRole('button', { name: '来源明细', exact: true }).click()
  await page.getByRole('button', { name: purchasePosting.voucherId, exact: true }).click()
  await page.getByRole('cell', { name: input, exact: true }).waitFor()
  await page.screenshot({ path: directory + '/tax-posting-voucher-' + batch + '.png', fullPage: true })
} finally {
  await browser.close()
}

const [salesPosting, salesReplay] = await Promise.all([post(sale, evidenceFor('OUT')), post(sale, evidenceFor('OUT'))])
assert.deepEqual(salesReplay, salesPosting)
assert.deepEqual(await post(buy, evidenceFor('IN')), purchasePosting)
await post(buy, evidenceFor('CHANGED'), { expected: 409 })

const repeatedQuantity = await api(receiptsPath, { body: {
  ...buy.receipt, externalReceiptNo: scope + '-EXCESS',
} })
assert.equal(repeatedQuantity.status, 'MATCHED')
const exhausted = await post(repeatedQuantity, evidenceFor('EXCESS'), { expected: 409 })
assert.match(exhausted.message, /可匹配数量不足/)

async function verifyVoucher(posted, expectedType, gross, expectedLines) {
  const voucher = await api(finance + '/voucher/' + posted.voucherId)
  assert.equal(voucher.ruleVersion, 'TAX-INVOICE-POSTING:v1')
  assert.equal(voucher.postingType, expectedType)
  assert.equal(voucher.totalDebit, gross)
  assert.equal(voucher.totalCredit, gross)
  assert.deepEqual(voucher.lines.map(line => [line.accountCode, line.debit, line.credit]).sort(), expectedLines.sort())
  return voucher
}

const pv = await verifyVoucher(purchasePosting, 'TAX_PURCHASE_INVOICE', '678.00',
  [['2202.01', '600.00', '0.00'], [input, '78.00', '0.00'], ['2202', '0.00', '678.00']])
const sv = await verifyVoucher(salesPosting, 'TAX_SALES_INVOICE', '610.20',
  [['1122', '610.20', '0.00'], ['6001', '0.00', '540.00'], [output, '0.00', '70.20']])
assert.ok(pv.lines.every(line => line.sourceDocumentId === buy.id))
assert.ok(sv.lines.every(line => line.sourceDocumentId === sale.id))
await api(finance + '/voucher/' + purchasePosting.voucherId + '/reverse', { expected: 409,
  body: { actionId: scope + '-UNSAFE-REVERSAL', reason: '隔离验收错误传入普通冲销' } })

async function purchaseSource(requestSuffix, basis) {
  const purchases = '/api/procurement/purchase-order'
  const goodsReceipts = '/api/procurement/goods-receipt'
  let order = await api(purchases + '/direct', { body: {
    ...basis, title: scope + '-' + requestSuffix, requestId: scope + '-' + requestSuffix,
    lines: [{ ...basis.lines[0], quantity: '1', unitPrice: '100.00', taxConfigurationId: prior.buyConfig.id }],
  } })
  const orderPath = purchases + '/' + order.id
  if (order.status === 'DRAFT') order = await api(orderPath + '/send', { body: { version: order.version } })
  if (order.status === 'SENT') order = await api(orderPath + '/confirm', { body: { version: order.version } })
  const line = order.lines[0]
  assert.equal(line.taxSnapshot.grossAmount, '113.00')
  const existing = (await api(goodsReceipts + '/list?poId=' + order.id)).records[0]
  let goods = existing ? await api(goodsReceipts + '/' + existing.id) : await api(goodsReceipts, { body: {
    poId: order.id, receiveTime: day + ' 10:30:00', remark: scope + '-' + requestSuffix,
    lines: [{ poLineId: line.id, receivedQuantity: '1', qualityStatus: 'PENDING' }],
  } })
  const goodsPath = goodsReceipts + '/' + goods.id
  if (goods.status === 'DRAFT') goods = await api(goodsPath + '/confirm', { body: { version: goods.version } })
  if (goods.lines[0].qualityStatus === 'PENDING') {
    goods = await until('待检数量入账', () => api(goodsPath),
      row => row.lines[0].postingResults?.some(result => result.movementType === 'RECEIPT_PENDING' && result.movementId))
    await api(goodsPath + '/quality-result', { actor: 'qa', body: {
      version: goods.version, lines: [{ goodsReceiptLineId: goods.lines[0].id, qualityStatus: 'PASS' }],
    } })
  }
  await until('多来源收货已过账', () => api(goodsPath),
    row => row.lines[0].postingResults?.some(result => result.movementType === 'RELEASE' && result.financeStatus === 'POSTED'))
  return { sourceOrderId: order.id, sourceLineId: line.id, quantity: '1',
    taxCode: line.taxSnapshot.configuration.taxCode, netAmount: '100.00', taxAmount: '13.00', grossAmount: '113.00' }
}

const { poInput } = JSON.parse(readFileSync('/evidence/v1.0/WP-B09/S01/business/order-projects-checkpoint.json', 'utf8'))
const multiLines = [await purchaseSource('MULTI-A', poInput), await purchaseSource('MULTI-B', poInput)]
const multi = await api(receiptsPath, { body: {
  ...buy.receipt, externalReceiptNo: scope + '-MULTI', netAmount: '200.00', taxAmount: '26.00',
  grossAmount: '226.00', lines: multiLines,
} })
assert.equal(multi.status, 'MATCHED')
const multiPosting = await post(multi, evidenceFor('MULTI'))
assert.deepEqual(await post(multi, evidenceFor('MULTI')), multiPosting)
const multiVoucher = await verifyVoucher(multiPosting, 'TAX_PURCHASE_INVOICE', '226.00',
  [['2202.01', '200.00', '0.00'], [input, '26.00', '0.00'], ['2202', '0.00', '226.00']])

const apList = () => api(finance + '/ap/list?supplierId=' + buy.receipt.partnerId)
const ap = (await apList()).find(row => row.originalAmount === '678.00')
assert.ok(ap?.invoiceId)
const supplierInvoice = await api(finance + '/supplier-invoice/' + ap.invoiceId)
assert.equal(supplierInvoice.voucherId, purchasePosting.voucherId)
assert.equal(supplierInvoice.totalAmount, '678.00')
assert.equal(supplierInvoice.lines[0].totalAmount, '600.00')
const paymentRoot = finance + '/payment'
let payment = await api(paymentRoot, { actor: 'applicant',
  body: { requestId: scope + '-PAY', invoiceId: ap.invoiceId, amount: '678.00' } })
const paymentPath = paymentRoot + '/' + payment.id
if (['APPLIED', 'START_FAILED'].includes(payment.status)) {
  payment = await api(paymentPath + '/submit', { actor: 'applicant', body: {
    actionId: scope + '-PAY-APPROVAL', version: payment.approval?.documentVersion ?? payment.version, bankAccountCode: '1002',
  } })
}
if (payment.status === 'PENDING_APPROVAL') {
  const tasks = await until('含税采购付款待办', async () =>
    (await api('/api/workflow/task/todo?page=1&size=20', { actor: 'approver' })).records,
  rows => rows.some(row => row.processInstanceId === payment.approval.processInstanceId))
  const task = tasks.find(row => row.processInstanceId === payment.approval.processInstanceId)
  await api('/api/workflow/approval/' + task.taskId + '/complete', { actor: 'approver', body: { approved: true } })
}
const approved = await until('含税采购付款审批回执', () => api(paymentPath, { actor: 'cashier' }),
  data => ['APPROVED', 'CONFIRMED'].includes(data.status))
assert.equal(approved.approval.decisionUserId, actors.approver.id)
assert.equal(approved.applicantUserId, actors.applicant.id)
const paid = await api(paymentPath + '/confirm', { actor: 'cashier', body: {
  bankAccountCode: '1002', referenceNo: scope + '-PILOT-PAY', paymentDate: day,
} })
assert.equal(paid.cashierUserId, actors.cashier.id)
assert.equal(paid.amount, '678.00')
const paidBalance = (await apList()).find(row => row.invoiceId === ap.invoiceId)
assert.equal(paidBalance.outstandingAmount, '0.00')
assert.equal(paidBalance.paidAmount, '678.00')

const arList = () => api(finance + '/ar/balances?partnerId=' + sale.receipt.partnerId)
const arBalances = await arList()
const receivable = arBalances.find(row => row.originalAmount === '610.20')
assert.ok(receivable?.invoiceId)
await api(finance + '/ar/credit', { expected: 409, body: {
  requestId: scope + '-UNSAFE-CREDIT', invoiceId: receivable.invoiceId, amount: '1.00', reason: '隔离测试普通贷项拒绝',
} })
const older = arBalances.filter(row => BigInt(row.id) < BigInt(receivable.id) && Number(row.outstandingAmount) > 0)
if (older.length) {
  // 按现有 FIFO 规则先核销同一隔离客户的较早账单。
  const olderTotal = older.reduce((sum, row) => sum + Number(row.outstandingAmount), 0).toFixed(2)
  const earlier = await api(finance + '/ar/receive', { body: {
    requestId: scope + '-FIFO-PRECONDITION', partnerId: sale.receipt.partnerId, amount: olderTotal,
    bankAccountCode: '1002', referenceNo: scope + '-PILOT-PRIOR-AR', receiptDate: day,
  } })
  save('earlier-allocated-' + batch + '.json', { older, receipt: earlier })
}
const received = await api(finance + '/ar/receive', { body: {
  requestId: scope + '-RECEIVE', partnerId: sale.receipt.partnerId, amount: '610.20',
  bankAccountCode: '1002', referenceNo: scope + '-PILOT-IN', receiptDate: day,
} })
assert.equal(received.amount, '610.20')
const receivedBalance = (await arList()).find(row => row.invoiceId === receivable.invoiceId)
assert.equal(receivedBalance.outstandingAmount, '0.00')
assert.equal(receivedBalance.receivedAmount, '610.20')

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
const samples = async expression => (await grafana('/api/datasources/proxy/uid/' + panel.datasource.uid
  + '/api/v1/query?query=' + encodeURIComponent(expression))).data.result
const metrics = await until('票据过账真实指标',
  () => samples('max_over_time((' + panel.targets[0].expr + ')[60m:15s])'),
  rows => ['posted', 'reused', 'rejected'].every(result =>
    rows.some(row => row.metric.result === result && Number(row.value[1]) > 0)))
const up = await samples('up{instance="omni-finance:19910"}')
assert.equal(up[0]?.value[1], '1')
const logs = await until('Loki 票据拒绝链路', async () => {
  const query = new URLSearchParams({
    query: '{service_name="omni-finance"} |= "receiptId=' + repeatedQuantity.id + ', code=409"',
    limit: '5', start: String(startedAt),
  })
  const response = await fetch('http://loki:3100/loki/api/v1/query_range?' + query, { signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok)
  return (await response.json()).data.result.flatMap(item => item.values.map(([, line]) => line))
}, rows => rows.length > 0)

save('tax-posting-proof-' + batch + '.json', {
  buy: { receiptId: buy.id, invoice: supplierInvoice, posting: purchasePosting, voucher: pv, balance: paidBalance, paid },
  sale: { receiptId: sale.id, posting: salesPosting, voucher: sv, balance: receivedBalance, received },
  multi: { receiptId: multi.id, lines: multiLines, voucher: multiVoucher },
  negative: { duplicateQuantityReceipt: repeatedQuantity.id, quotaRejection: exhausted.trace, difference: difference.id, red: red.id },
  monitoring: { panel: panel.id, metrics, up, logs },
})
console.log('试点含税采购和销售已实际入账，独立审批付款 678.00 元，按原账单核销收款 610.20 元')
