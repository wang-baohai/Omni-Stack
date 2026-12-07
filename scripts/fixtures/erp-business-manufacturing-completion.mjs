import assert from 'node:assert/strict'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B08-S03'
const directory = '/evidence/v1.0/WP-B08/S03/business'
const frontend = 'http://omni-frontend:3000'
const finance = '/api/finance'
const manufacturing = '/api/manufacturing'
const legalEntityCode = 'LE-PILOT-01'
const warehouseCode = 'WH-PILOT-01'
const postingDate = '2026-11-21'
const period = '2026-11'

assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope && process.argv[2] === 'completion')
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const { pilot, qa } = JSON.parse(readFileSync(tokenPath, 'utf8'))
const internal = process.env.ERP_MFG_INTERNAL_TOKEN
assert.ok(pilot && qa && internal)
const requests = []

async function api(path, { body, actor = 'pilot', code = 200 } = {}) {
  const url = actor === 'internal' ? path : frontend + path
  const response = await fetch(url, {
    method: body ? 'POST' : 'GET',
    headers: {
      'X-Tenant-Id': '1',
      ...(actor === 'internal' ? { 'X-Internal-Token': internal } : { Authorization: 'Bearer ' + (actor === 'qa' ? qa : pilot) }),
      ...(body ? { 'Content-Type': 'application/json' } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
    signal: AbortSignal.timeout(25000),
  })
  const result = await response.json()
  requests.push({ url, actor, method: body ? 'POST' : 'GET', status: response.status, code: result.code,
    traceId: response.headers.get('x-trace-id') })
  assert.equal(result.code, code, url + ' ' + (result.message ?? ''))
  return code === 200 ? result.data : result.message
}

async function until(label, read, check) {
  const limit = Date.now() + 90000
  let value
  do {
    value = await read()
    if (check(value)) return value
    await delay(2500)
  } while (Date.now() < limit)
  throw new Error(label + ' 超时 ' + JSON.stringify(value))
}

const save = (name, value) => writeFileSync(directory + '/' + name, JSON.stringify(value, null, 2), { mode: 0o600 })
const startRecord = directory + '/manufacturing-completion-start.json'
if (!existsSync(startRecord)) save('manufacturing-completion-start.json', { started: Date.now() })
const { started } = JSON.parse(readFileSync(startRecord, 'utf8'))
const order = (await api(manufacturing + '/work-orders')).find(row => row.workOrderNo === 'ERP-B08-S02-WO')
assert.ok(order?.id)
const orderPath = manufacturing + '/work-orders/' + order.id
const costs = () => api(orderPath + '/costs')
const original = await costs()
const operation = original.collections.find(row => row.sourceType === 'OPERATION' && row.status === 'COLLECTED')
assert.equal(original.collectedCost, '90.00')
assert.ok(operation?.voucherId && operation.amount === '30.00')

const qcRequest = { actionId: scope + '-QC', inspectedQty: '3', passedQty: '2', failedQty: '1',
  batchNo: scope + '-FG', disposition: 'SCRAP', remark: '制造会计隔离用例的一件异常报废' }
const separationPath = directory + '/manufacturing-completion-separation.json'
if (!existsSync(separationPath)) {
  const rejected = await api(orderPath + '/qc-results', { body: { ...qcRequest, actionId: scope + '-DENIED' }, code: 403 })
  assert.match(rejected, /生产操作人不能/)
  save('manufacturing-completion-separation.json', { request: requests.at(-1), message: rejected })
}
const qc = await api(orderPath + '/qc-results', { body: qcRequest, actor: 'qa' })
assert.deepEqual([Number(qc.passedQty), Number(qc.failedQty), qc.disposition], [2, 1, 'SCRAP'])

const command = { actionId: scope + '-COMPLETE', qcResultId: qc.id, warehouseCode,
  businessDate: postingDate + ' 10:30:00', fgBatchNo: qcRequest.batchNo }
if (!order.completions.some(row => row.sourceActionId === command.actionId)) {
  const invalid = await api(orderPath + '/completions', { body: { ...command, actionId: scope + '-COST-MISMATCH', unitCost: '31.00' }, code: 409 })
  assert.match(invalid, /批准的在制分配不符/)
  assert.equal((await costs()).allocations.length, 0)
}
const completion = await api(orderPath + '/completions', { body: command })
assert.deepEqual([completion.value, Number(completion.completedQty), completion.fgBatchNo], ['60.00', 2, qcRequest.batchNo])
const replay = await api(orderPath + '/completions', { body: command })
assert.deepEqual([replay.id, replay.movementId], [completion.id, completion.movementId])

const receiptApi = 'http://omni-inventory:8080/api/internal/inventory/production-receipts?tenantId=1'
const receipt = { warehouseCode, skuCode: order.productSkuCode, quantity: '2', unitCost: '30.000000', approvedValue: '60.00',
  batchNo: qcRequest.batchNo, sourceActionId: command.actionId, sourceDocumentId: order.workOrderNo, businessDate: command.businessDate }
assert.equal((await api(receiptApi, { body: receipt, actor: 'internal' })).movementId, completion.movementId)
await api(receiptApi, { body: { ...receipt, unitCost: '30.500000', approvedValue: '61.00' }, code: 409, actor: 'internal' })

const trace = await costs()
assert.deepEqual([trace.collectedCost, trace.allocatedCost, trace.scrapCost, trace.endingWip], ['90.00', '60.00', '30.00', '0.00'])
const scrap = trace.allocations.find(row => row.allocationType === 'SCRAP')
assert.ok(scrap?.voucherId && scrap.status === 'POSTED')
assert.equal((await api(orderPath)).status, 'COMPLETED')
const scrapView = await api(finance + '/voucher/' + scrap.voucherId)
assert.deepEqual(scrapView.lines.map(row => [row.accountCode, row.debit, row.credit]),
  [['6711', '30.00', '0.00'], ['5001', '0.00', '30.00']])

const vouchers = finance + '/voucher/list?periodCode=' + period + '&sourceDomain=MANUFACTURING&size=50'
const inventoryVoucher = await until('成品入库凭证', async () => (await api(vouchers)).records.filter(row =>
  row.sourceActionId === command.actionId && row.postingType === 'FG_RECEIPT'),
rows => rows.length === 1 && rows[0].status === 'POSTED')
const finished = await api(finance + '/voucher/' + inventoryVoucher[0].id)
assert.deepEqual(finished.lines.map(row => [row.accountCode, row.debit, row.credit]),
  [['1405', '60.00', '0.00'], ['5001', '0.00', '60.00']])

const center = (await api(manufacturing + '/work-centers')).find(row => row.workCenterCode === 'ERP-B08-S02-CENTER')
assert.ok(center?.id)
const overhead = await api('http://omni-finance:8080/api/internal/finance/postings?tenantId=1', { actor: 'internal', body: {
  ledgerCode: 'LEDGER-PILOT-01', legalEntityCode, currencyCode: 'CNY', sourceDomain: 'MANUFACTURING',
  sourceActionId: scope + '-ACTUAL-OVERHEAD', postingType: 'PROD_ACTUAL_OVERHEAD', businessDate: postingDate,
  memo: '同一工作中心的隔离样例制造费用 35.00',
  lines: [{ accountCode: '5101', debit: '35.00', sourceDocumentId: center.workCenterCode, sourceLineId: center.id },
    { accountCode: '2211', credit: '35.00', sourceDocumentId: center.workCenterCode, sourceLineId: center.id }],
} })
const balances = await api(finance + '/report/trial-balance?periodCode=' + period)
const gl = code => balances.lines.find(row => row.accountCode === code)?.balance
assert.deepEqual(['1405', '5001', '5101', '6711'].map(gl), ['100.00', '0.00', '5.00', '30.00'])
const variance = await api(finance + '/report/drill?periodCode=' + period + '&accountCode=5101')
assert.deepEqual(variance.lines.map(row => [row.voucherId, row.debit, row.credit]).sort(),
  [[overhead.id, '35.00', '0.00'], [operation.voucherId, '0.00', '30.00']].sort())
assert.equal(variance.lines.find(row => row.voucherId === overhead.id)?.sourceDocumentId, center.workCenterCode)

const stock = await api('http://omni-inventory:8080/api/internal/inventory/valuation?tenantId=1&warehouseCode=' + warehouseCode
  + '&asOfDate=' + postingDate, { actor: 'internal' })
assert.deepEqual([stock.valuationComplete, stock.legalEntityCode, stock.totalValue], [true, legalEntityCode, '100.00'])
assert.deepEqual(stock.lines.filter(row => ['SKU-AVG-001', order.productSkuCode].includes(row.skuCode))
  .map(row => [row.skuCode, Number(row.availableQty), row.value]).sort(),
[['SKU-AVG-001', 4, '40.00'], [order.productSkuCode, 2, '60.00']].sort())
const wip = await api('http://omni-manufacturing:8080/api/internal/manufacturing/wip-summary?tenantId=1&period=' + period
  + '&legalEntityCode=' + legalEntityCode + '&asOfDate=' + postingDate, { actor: 'internal' })
assert.deepEqual([wip.totalAllocatedCost, wip.totalEndingWip, wip.pendingCostCount, wip.sourceGapCount], ['90.00', '0.00', 0, 0])
save('manufacturing-completion-proof.json', { operation, material: order.materials, qc, completion, scrap, scrapView, finished, overhead,
  center, trace, stock, wip, balances, variance, requests })

const browser = await chromium.launch({ executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome',
  headless: true, args: ['--no-sandbox'] })
try {
  const page = await browser.newPage({ viewport: { width: 1580, height: 1040 }, locale: 'zh-CN' })
  await page.addInitScript(({ origin, token }) => {
    if (location.origin !== origin) return
    localStorage.setItem('token', token)
    localStorage.setItem('username', 'admin')
    localStorage.setItem('omni-lang', 'zh-CN')
  }, { origin: frontend, token: pilot })
  await page.goto(frontend + '/admin/manufacturing/work-order', { waitUntil: 'domcontentloaded' })
  await page.getByRole('row').filter({ hasText: order.workOrderNo }).getByRole('button', { name: '成本', exact: true }).click()
  await page.getByText(scrap.voucherId, { exact: true }).waitFor()
  await page.screenshot({ path: directory + '/manufacturing-completion-costs.png' })
} finally {
  await browser.close()
}

async function grafana(path, options) {
  const auth = process.env.GRAFANA_PILOT_USER + ':' + process.env.GRAFANA_PILOT_PASSWORD
  const response = await fetch('http://grafana:3000' + path, { signal: AbortSignal.timeout(15000), headers: {
    Authorization: 'Basic ' + Buffer.from(auth).toString('base64'), 'Content-Type': 'application/json',
  }, ...options })
  assert.ok(response.ok, path + ' HTTP ' + response.status)
  return response.json()
}
const { dashboard } = await grafana('/api/dashboards/uid/omni-red')
const panel = dashboard.panels.find(row => row.title === '制造工单独立质检')
assert.ok(panel)
const queries = [{ refId: 'A', expr: panel.targets[0].expr }, { refId: 'B', expr:
  'sum by (uri) (http_server_requests_seconds_count{uri=~"/api/internal/inventory/production-receipts|/api/internal/manufacturing/wip-summary"})' }]
  .map(query => ({ ...query, datasource: panel.datasource, instant: false, range: true, intervalMs: 15000 }))
const observed = await until('Grafana 质检与完工流量', async () => {
  const { results } = await grafana('/api/ds/query', { method: 'POST',
    body: JSON.stringify({ from: String(started - 15000), to: 'now', queries }) })
  return Object.fromEntries(Object.entries(results).map(([ref, result]) => [ref, result.frames.flatMap(frame => {
    const index = frame.schema.fields.findIndex(field => field.type === 'number')
    return index < 0 ? [] : [{ labels: frame.schema.fields[index].labels, value: Math.max(...frame.data.values[index]) }]
  })]))
}, result => ['same_actor', 'recorded'].every(key => result.A?.some(row => row.labels.result === key && row.value >= 1))
  && result.B?.filter(row => row.value > 0).length === 2)
save('manufacturing-completion-grafana.json', { uid: dashboard.uid, panel: panel.id, observed })
console.log('合格 2 件入库 60.00 元，异常报废 1 件结转 30.00 元，在制 0.00 元，制造费用差异 5.00 元')
