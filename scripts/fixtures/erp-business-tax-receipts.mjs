import assert from 'node:assert/strict'
import { createHash, randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B02-S02'
const evidence = '/evidence/v1.0/WP-B02/S02/business'
const prior = JSON.parse(readFileSync('/evidence/v1.0/WP-B09/S01/business/order-projects-checkpoint.json', 'utf8'))
const origin = 'http://omni-frontend:3000'
const startedAt = Math.floor(Date.now() / 1000)
const day = '2026-11-22'
const ledgerEntity = 'LE-PILOT-01'
const provider = scope + '-PILOT'
const finance = '/api/finance'
const taxes = finance + '/tax'
const purchase = '/api/procurement/purchase-order'
const goods = '/api/procurement/goods-receipt'
const sales = '/api/sales'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))
const captureId = tokenPath.split('/').at(-1).slice('tokens-'.length, -'.json'.length)

function save(name, value) {
  writeFileSync(evidence + '/' + name, JSON.stringify(value, null, 2) + '\n', { mode: 0o600 })
}

async function api(path, { body, actor = 'pilot', expected = 200 } = {}) {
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
  appendFileSync(evidence + '/tax-http.jsonl', JSON.stringify({
    at: new Date().toISOString(), path, method, actor, status: response.status, code: payload.code, trace,
  }) + '\n', { mode: 0o600 })
  assert.equal(payload.code, expected, method + ' ' + path + ' ' + actor + ': ' + (payload.message ?? response.status))
  return expected === 200 ? payload.data : { trace, message: payload.message }
}

async function waitFor(label, read, accept) {
  for (const stop = Date.now() + 180000; Date.now() < stop; await delay(2200)) {
    const result = await read()
    if (accept(result)) return result
  }
  throw new Error(label + ' 超时')
}

function configuration(direction, version = 'v1') {
  return {
    legalEntityCode: ledgerEntity, currencyCode: 'CNY', direction, providerCode: provider,
    externalConfigCode: scope + '-' + direction, externalVersion: version, invoiceType: 'PILOT-ZZ',
    taxCode: 'PILOT-RATE', rate: version === 'v1' ? '0.13' : '0.10',
    effectiveFrom: version === 'v1' ? '2026-11-01' : '2026-12-01',
    effectiveThrough: version === 'v1' ? '2026-11-30' : '2026-12-31',
    approvalRef: scope + '-FIXTURE-APPROVAL-' + version,
  }
}

const legacy = await api(purchase + '/' + prior.po.id)
assert.ok(legacy.lines.every(line => (line.taxSnapshot ?? null) === null))
const buyConfig = (await api(taxes + '/configurations', { body: configuration('PURCHASE') })).configuration
const saleConfig = (await api(taxes + '/configurations', { body: configuration('SALE') })).configuration
assert.equal((await api(taxes + '/configurations', { body: configuration('PURCHASE') })).configuration.id, buyConfig.id)
await api(taxes + '/configurations', { body: { ...configuration('PURCHASE'), rate: '0.14' }, expected: 409 })
await api(taxes + '/configurations', { body: configuration('PURCHASE', 'v2'), actor: 'qa', expected: 403 })
const future = (await api(taxes + '/configurations', { body: configuration('PURCHASE', 'v2') })).configuration
const [buyChoices, saleChoices] = await Promise.all([
  waitFor('采购读取本地财务发布版本', () => api(purchase + '/tax-configurations?currencyCode=CNY'),
    rows => rows.some(row => row.id === buyConfig.id)),
  waitFor('销售读取本地财务发布版本', () => api(sales + '/tax-configurations?currencyCode=CNY'),
    rows => rows.some(row => row.id === saleConfig.id)),
])
assert.ok(!buyChoices.some(row => row.id === future.id || row.id === saleConfig.id))
assert.ok(!saleChoices.some(row => row.id === buyConfig.id))

const buyInput = {
  ...prior.poInput, requestId: scope + '-PO', title: scope,
  lines: [{ ...prior.poInput.lines[0], quantity: '6', unitPrice: '100.00', taxConfigurationId: buyConfig.id }],
}
await api(purchase + '/direct', {
  body: { ...buyInput, requestId: scope + '-FUTURE', lines: [{ ...buyInput.lines[0], taxConfigurationId: future.id }] },
  expected: 409,
})
let po = await api(purchase + '/direct', { body: buyInput })
const poPath = purchase + '/' + po.id
assert.equal(po.lines[0].taxSnapshot.netAmount, '600.00')
assert.equal(po.lines[0].taxSnapshot.estimatedTaxAmount, '78.00')
assert.equal(po.lines[0].taxSnapshot.grossAmount, '678.00')
if (po.status === 'DRAFT') po = await api(poPath + '/send', { body: { version: po.version } })
if (po.status === 'SENT') po = await api(poPath + '/confirm', { body: { version: po.version } })
const poLine = po.lines[0]
assert.equal(poLine.taxSnapshot.configuration.id, buyConfig.id)

function receipt(direction, suffix, partnerId, orderId, line, amounts) {
  const number = scope + '-' + suffix
  return {
    legalEntityCode: ledgerEntity, currencyCode: 'CNY', direction, kind: 'INVOICE', providerCode: provider,
    externalReceiptNo: number, receiptVersion: 'v1', invoiceType: 'PILOT-ZZ', invoiceDate: day, partnerId,
    originalEvidenceRef: 'pilot-fixture/' + number, originalSha256: createHash('sha256').update(number).digest('hex'),
    ...amounts, lines: [{ sourceOrderId: orderId, sourceLineId: line.id, quantity: '6', taxCode: 'PILOT-RATE', ...amounts }],
  }
}

const buy = receipt('PURCHASE', 'IN', po.supplierId, po.id, poLine,
  { netAmount: '600.00', taxAmount: '78.00', grossAmount: '678.00' })
const beforeGoods = await api(taxes + '/receipts', { body: buy })
const receipts = (await api(goods + '/list?poId=' + po.id)).records
assert.ok(receipts.length ? ['PENDING_SOURCE', 'MATCHED'].includes(beforeGoods.status) : beforeGoods.status === 'PENDING_SOURCE')
let receiptRecord = receipts.length > 0 ? await api(goods + '/' + receipts[0].id)
  : await api(goods, { body: { poId: po.id, receiveTime: day + ' 09:00:00', remark: scope,
      lines: [{ poLineId: poLine.id, receivedQuantity: '6', qualityStatus: 'PENDING' }] } })
const receiptPath = goods + '/' + receiptRecord.id
if (receiptRecord.status === 'DRAFT') {
  receiptRecord = await api(receiptPath + '/confirm', { body: { version: receiptRecord.version } })
}
if (receiptRecord.lines[0].qualityStatus === 'PENDING') {
  receiptRecord = await waitFor('入库进入待检库存', () => api(receiptPath), record =>
    record.lines[0].postingResults?.some(result => result.movementType === 'RECEIPT_PENDING' && result.movementId))
  await api(receiptPath + '/quality-result', { actor: 'qa', body: {
    version: receiptRecord.version, lines: [{ goodsReceiptLineId: receiptRecord.lines[0].id, qualityStatus: 'PASS' }],
  } })
}
receiptRecord = await waitFor('独立质检放行', () => api(receiptPath), record =>
  record.lines[0].postingResults?.some(result => result.movementType === 'RELEASE' && result.financeStatus === 'POSTED'))
assert.equal(receiptRecord.lines[0].qualityStatus, 'PASS')

const saleInput = {
  ...prior.quoteInput, requestId: scope + '-QUOTE',
  lines: [{ ...prior.quoteInput.lines[0], quantity: '6', unitPrice: '100.00',
    discountRate: '0.10', taxConfigurationId: saleConfig.id }],
}
const quote = await api(sales + '/quote', { body: saleInput })
const order = await api(sales + '/quote/' + quote.id + '/confirm', { body: { confirmRequestId: scope + '-SO' } })
const saleLine = order.lines[0]
assert.equal(saleLine.taxSnapshot.configuration.id, saleConfig.id)
assert.equal(saleLine.taxSnapshot.grossAmount, '610.20')
await api(sales + '/order/' + order.id + '/deliver', { body: {
  lineId: saleLine.id, quantity: '6', actionId: scope + '-DELIVER', businessDate: day,
} })
const output = receipt('SALE', 'OUT', order.partnerId, order.id, saleLine,
  { netAmount: '540.00', taxAmount: '70.20', grossAmount: '610.20' })
const saleReconciliation = await api(taxes + '/receipts', { body: output })
assert.equal(saleReconciliation.status, 'MATCHED')
const bad = { ...buy, externalReceiptNo: scope + '-BAD', grossAmount: '677.99' }
bad.lines = [{ ...buy.lines[0], grossAmount: '677.99' }]
assert.equal((await api(taxes + '/receipts', { body: bad })).status, 'DIFFERENCE')
await api(taxes + '/receipts', { body: { ...buy, legalEntityCode: 'LE-OTHER' }, expected: 409 })

const browser = await chromium.launch({
  executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
})
let purchaseReconciliation
try {
  const context = await browser.newContext({ viewport: { width: 1536, height: 960 }, locale: 'zh-CN' })
  await context.addInitScript(({ host, token }) => {
    if (location.origin !== host) return
    localStorage.setItem('token', token)
    localStorage.setItem('username', 'admin')
    localStorage.setItem('omni-lang', 'zh-CN')
  }, { host: origin, token: tokens.pilot })
  const page = await context.newPage()
  page.setDefaultTimeout(25000)
  await page.goto(origin + '/admin/finance/tax-receipt', { waitUntil: 'domcontentloaded' })
  await page.getByRole('button', { name: '导入归一化票据', exact: true }).click()
  const upload = page.getByRole('dialog', { name: '导入归一化票据' })
  save('normalized-purchase-receipt.json', buy)
  await upload.locator('input[type=file]').setInputFiles(evidence + '/normalized-purchase-receipt.json')
  const [response] = await Promise.all([
    page.waitForResponse(item => new URL(item.url()).pathname === taxes + '/receipts' && item.request().method() === 'POST'),
    upload.getByRole('button', { name: '确认', exact: true }).click(),
  ])
  const submitted = await response.json()
  assert.equal(submitted.code, 200)
  purchaseReconciliation = submitted.data
  assert.equal(purchaseReconciliation.id, beforeGoods.id)
  assert.equal(purchaseReconciliation.status, 'MATCHED')
  assert.equal(purchaseReconciliation.reason ?? null, null)
  const row = page.getByRole('row').filter({ hasText: buy.externalReceiptNo })
  await row.getByRole('button', { name: '来源明细' }).click()
  await page.getByRole('cell', { name: String(poLine.id), exact: true }).waitFor()
  await page.screenshot({ path: evidence + '/tax-receipt-workspace-' + captureId + '.png', fullPage: true })
} finally {
  await browser.close()
}

const repeated = await api(taxes + '/receipts', { body: { ...buy, originalEvidenceRef: 'another-pilot-ref' } })
assert.equal(repeated.id, purchaseReconciliation.id)
assert.equal(repeated.status, 'MATCHED')
const conflict = await api(taxes + '/receipts', { body: { ...buy, grossAmount: '677.99', lines: bad.lines } })
assert.equal(conflict.status, 'DIFFERENCE')
assert.ok(conflict.conflictId)
assert.equal(conflict.id, repeated.id)
assert.deepEqual((await api(taxes + '/receipts/' + repeated.id + '/conflicts')).map(row => row.conflictId), [conflict.conflictId])

const credit = {
  ...buy, kind: 'CREDIT', externalReceiptNo: scope + '-CREDIT', originalReceiptNo: buy.externalReceiptNo,
  returnActionId: scope + '-RETURN-REFERENCE', originalEvidenceRef: scope + '-CREDIT-REFERENCE',
  originalSha256: createHash('sha256').update(scope + '-CREDIT').digest('hex'),
  netAmount: '-100.00', taxAmount: '-13.00', grossAmount: '-113.00',
  lines: [{ ...buy.lines[0], quantity: '1', netAmount: '-100.00', taxAmount: '-13.00', grossAmount: '-113.00' }],
}
const creditResult = await api(taxes + '/receipts', { body: credit })
assert.equal(creditResult.status, 'PENDING_CREDIT')
assert.equal(creditResult.receipt.originalReceiptNo, buy.externalReceiptNo)
await api(finance + '/supplier-invoice', { expected: 409, body: { requestId: scope + '-UNSAFE-AP',
  poId: po.id, invoiceNo: scope + '-UNSAFE-AP', invoiceDate: day,
  lines: [{ poLineId: poLine.id, quantity: '6', unitPrice: '100.00' }] } })
await api(finance + '/ar/invoice', { expected: 409, body: { requestId: scope + '-UNSAFE-AR', orderId: order.id,
  invoiceNo: scope + '-UNSAFE-AR', invoiceDate: day } })

const headers = { Authorization: 'Basic ' + Buffer.from(
  process.env.GRAFANA_QUALITY_USER + ':' + process.env.GRAFANA_QUALITY_PASSWORD).toString('base64') }
async function grafana(path) {
  const response = await fetch('http://grafana:3000' + path, { headers, signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok, 'Grafana HTTP ' + response.status)
  return response.json()
}
const { dashboard } = await grafana('/api/dashboards/uid/omni-red')
const panel = dashboard.panels.find(item => item.title === '外部税务配置和票据核对')
assert.ok(panel)
const samples = async expression => (await grafana('/api/datasources/proxy/uid/' + panel.datasource.uid
  + '/api/v1/query?query=' + encodeURIComponent(expression))).data.result
const positive = item => Number(item.value[1]) > 0
const hasFrozen = (rows, direction) => rows.some(item =>
  item.metric.direction === direction && item.metric.result === 'frozen' && positive(item))
const panelQueries = panel.targets.map(target => 'max_over_time((' + target.expr + ')[30m:15s])')
const windowSnapshots = await samples(panelQueries[2])
const observationDrafts = {}
// 原业务动作重放时复用已冻结快照，未采集到的方向用隔离草稿产生真实业务指标。
if (!hasFrozen(windowSnapshots, 'PURCHASE')) {
  const purchaseDraft = await api(purchase + '/direct', { body: {
    ...buyInput, requestId: scope + '-WATCH-PO-' + captureId,
    lines: [{ ...buyInput.lines[0], quantity: '1' }],
  } })
  assert.equal(purchaseDraft.status, 'DRAFT')
  assert.equal(purchaseDraft.lines[0].taxSnapshot.grossAmount, '113.00')
  observationDrafts.purchase = purchaseDraft.id
}
if (!hasFrozen(windowSnapshots, 'SALE')) {
  const saleDraft = await api(sales + '/quote', { body: {
    ...saleInput, requestId: scope + '-WATCH-QUOTE-' + captureId,
    lines: [{ ...saleInput.lines[0], quantity: '1' }],
  } })
  assert.equal(saleDraft.status, 'DRAFT')
  assert.equal(saleDraft.lines[0].taxSnapshot.grossAmount, '101.70')
  observationDrafts.sale = saleDraft.id
}
const metrics = await waitFor('Grafana 实际票据和来源快照', () => Promise.all(
  panelQueries.map(samples)), ([configs, received, snapshots]) =>
  configs.some(item => item.metric.result === 'reused' && positive(item))
    && ['matched', 'difference', 'pending_credit'].every(status => received.some(item => item.metric.result === status && positive(item)))
    && ['PURCHASE', 'SALE'].every(direction => hasFrozen(snapshots, direction)))
const up = await samples('up{instance=~"omni-(finance:19910|sales:19911|procurement:19906)"}')
assert.equal(up.filter(item => item.value[1] === '1').length, 3)
const logQuery = '{service_name="omni-finance"} |= "conflictId=' + conflict.conflictId + ', status=DIFFERENCE"'
const logs = await waitFor('Loki 同版本差异', async () => {
  const query = new URLSearchParams({ query: logQuery, limit: '5', start: String(startedAt) })
  const response = await fetch('http://loki:3100/loki/api/v1/query_range?' + query, { signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok)
  return (await response.json()).data.result.flatMap(item => item.values.map(([, line]) => line))
}, rows => rows.length > 0)
save('tax-reconciliation-proof-' + captureId + '.json', {
  buyConfig, saleConfig, future, po: { id: po.id, line: poLine, receiptId: receiptRecord.id },
  sale: { id: order.id, line: saleLine }, purchaseReconciliation, saleReconciliation, conflict, creditResult,
  monitoring: { panel: panel.id, metrics, up, logs, observationDrafts },
})
console.log('隔离税务联验通过，采购 600.00/78.00/678.00，销售 540.00/70.20/610.20，原票据未进入无税过账')
