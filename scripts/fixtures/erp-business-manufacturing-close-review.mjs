import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

const scope = 'ERP-B08-S04'
const evidence = '/evidence/v1.0'
const period = '2026-11'
const endDate = '2026-11-30'
const entity = 'LE-PILOT-01'
const ledger = 'LEDGER-PILOT-01'
const warehouse = 'WH-PILOT-01'
const timeZone = 'Asia/Shanghai'
const today = new Intl.DateTimeFormat('sv-SE', { timeZone, year: 'numeric', month: '2-digit', day: '2-digit' }).format()
const asOfDate = today < endDate ? today : endDate
const origin = 'http://omni-frontend:3000'
const finance = '/api/finance'
const ledgerId = process.argv[2]
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(ledgerId ?? '', /^[1-9][0-9]*$/)
assert.match(today, /^\d{4}-\d{2}-\d{2}$/)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const batch = tokenPath.split('/').at(-1).slice('tokens-'.length, -'.json'.length)
const { pilot } = JSON.parse(readFileSync(tokenPath, 'utf8'))
const internal = process.env.ERP_MFG_INTERNAL_TOKEN
assert.ok(pilot && internal)

const proofPath = `${evidence}/WP-B08/S04/business/manufacturing-close-review-${batch}.json`
const completionPath = `${evidence}/WP-B08/S03/business/manufacturing-completion-proof.json`
const original = JSON.parse(readFileSync(completionPath, 'utf8'))
const completedAsOf = original.stock.effectiveAsOfDate
assert.match(completedAsOf, /^\d{4}-\d{2}-\d{2}$/)
assert.ok(completedAsOf < asOfDate)
const requests = []

async function read(base, path) {
  const internalCall = base !== origin
  const trace = randomBytes(16).toString('hex')
  const response = await fetch(base + path, { headers: {
    ...(internalCall ? { 'X-Tenant-Id': '1', 'X-Internal-Token': internal } : { Authorization: `Bearer ${pilot}` }),
    traceparent: `00-${trace}-${randomBytes(8).toString('hex')}-01`,
  }, signal: AbortSignal.timeout(25000) })
  const result = await response.json()
  requests.push({ path, method: 'GET', status: response.status, code: result.code,
    trace: response.headers.get('x-trace-id') ?? trace })
  assert.ok(response.ok && result.code === 200, `${path} ${response.status} ${result.message ?? ''}`)
  return result.data
}

const financeReport = resource => read(origin, `${finance}/report/${resource}?periodCode=${period}`)
const inventoryValuation = date => read('http://omni-inventory:8080',
  `/api/internal/inventory/valuation?tenantId=1&warehouseCode=${warehouse}&asOfDate=${date}`)

const [trial, controls, closing, stock, historicalStock, wip, bank, exceptions, overhead, scrap, finished] = await Promise.all([
  financeReport('trial-balance'), financeReport('reconciliation'),
  read(origin, `${finance}/closing?periodCode=${period}`),
  inventoryValuation(asOfDate), inventoryValuation(completedAsOf),
  read('http://omni-manufacturing:8080', `/api/internal/manufacturing/wip-summary?tenantId=1&period=${period}&legalEntityCode=${entity}&asOfDate=${asOfDate}`),
  read(origin, `${finance}/bank/close-blockers?periodCode=${period}`), read(origin, `${finance}/posting-exception/list`),
  ...['5101', '6711', '1405'].map(account => read(origin, `${finance}/report/drill?periodCode=${period}&accountCode=${account}`)),
])
const unresolved = exceptions.filter(row => row.ledgerId === ledgerId && ['PENDING', 'FAILED'].includes(row.status))
const result = { mode: 'READ_ONLY', today, timeZone, endDate, asOfDate, periodElapsed: today > endDate,
  entity, ledger, ledgerId, period, warehouse, trial, controls, closing, stock, historicalStock, wip, bank, unresolved,
  drill: { overhead, scrap, finished }, requests }
const save = value => writeFileSync(proofPath, JSON.stringify(value, null, 2) + '\n', { mode: 0o600 })
save(result)

const gl = account => trial.lines.find(row => row.accountCode === account)?.balance ?? '0.00'
const control = name => controls.items.find(row => row.name === name)
assert.equal(trial.balanced, true)
assert.deepEqual([closing.periodCode, closing.periodStatus, closing.earliestClosingDate, closing.periodEnded],
  [period, 'OPEN', '2026-12-01', result.periodElapsed])
assert.deepEqual([stock.warehouseCode, stock.legalEntityCode, stock.effectiveAsOfDate, stock.valuationComplete],
  [warehouse, entity, asOfDate, true])
assert.deepEqual([historicalStock.warehouseCode, historicalStock.legalEntityCode, historicalStock.effectiveAsOfDate,
  historicalStock.valuationComplete, historicalStock.totalQty, historicalStock.totalValue],
  [warehouse, entity, completedAsOf, true, original.stock.totalQty, original.stock.totalValue])
assert.match(historicalStock.basis, /^MOVEMENT_RECOMPUTE/)
const stockPositions = valuation => valuation.lines.filter(row => Number(row.availableQty) > 0)
  .map(row => [row.skuCode, Number(row.availableQty), row.value]).sort()
assert.deepEqual(stockPositions(historicalStock), stockPositions(original.stock))
assert.deepEqual([wip.scope, wip.legalEntityCode, wip.period, wip.asOfDate, wip.pendingCostCount, wip.sourceGapCount],
  ['LEGAL_ENTITY', entity, period, asOfDate, 0, 0])
assert.match(wip.watermark, /^[0-9a-f]{64}$/)
assert.deepEqual([gl('1405'), gl('5001')], [stock.totalValue, wip.totalEndingWip])
assert.deepEqual([gl('5101'), gl('6711')], ['5.00', '30.00'])
assert.deepEqual([Number(bank.unmatched), Number(bank.differences), unresolved.length], [0, 0, 0])
for (const name of ['AR_CONTROL', 'AP_CONTROL', 'RECEIPT_ACCRUAL', 'BANK_RECONCILIATION', 'WIP_CONTROL']) {
  assert.equal(control(name)?.status, 'OK', control(name)?.detail)
}
const accrual = control('RECEIPT_ACCRUAL')
assert.deepEqual([accrual.glAmount, accrual.subledgerAmount], ['0.00', '0.00'])
const inventoryControl = control('INVENTORY_GL')
assert.equal(inventoryControl?.status, today < endDate ? 'BLOCKED' : 'OK', inventoryControl?.detail)
assert.match(inventoryControl.detail, /采购源单动作=0，待回执=0，来源水位=[a-f0-9]{64}/)
assert.match(inventoryControl.detail, /销售源单动作=0，待回执=0，来源水位=[a-f0-9]{64}/)
assert.doesNotMatch(inventoryControl.detail, /库存已登记待过账/)
if (today < endDate) assert.ok(inventoryControl.detail.includes(`实际日期=${asOfDate}`))
assert.equal(controls.balanced, today >= endDate)

// 已结转的工单及实际费用沿 S03 的原凭证定位。
for (const [report, voucherId, debit, credit] of [
  [overhead, original.overhead.id, '35.00', '0.00'], [overhead, original.operation.voucherId, '0.00', '30.00'],
  [scrap, original.scrap.voucherId, '30.00', '0.00'], [finished, original.finished.id, '60.00', '0.00'],
]) {
  const line = report.lines.find(row => row.voucherId === voucherId)
  assert.deepEqual([line?.debit, line?.credit], [debit, credit])
  assert.ok(line.voucherDate <= asOfDate && line.sourceActionId)
}

const grafanaAuth = 'Basic ' + Buffer.from(process.env.GRAFANA_PILOT_USER + ':' + process.env.GRAFANA_PILOT_PASSWORD).toString('base64')
async function prometheus(query) {
  const url = 'http://grafana:3000/api/datasources/proxy/uid/omni-prometheus/api/v1/query?query=' + encodeURIComponent(query)
  const response = await fetch(url, { headers: { Authorization: grafanaAuth }, signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok, `Grafana HTTP ${response.status}`)
  return (await response.json()).data.result
}

const deadline = Date.now() + 90000
const uris = new Set(['/api/finance/report/reconciliation', '/api/internal/inventory/valuation', '/api/internal/manufacturing/wip-summary'])
let monitoring
do {
  const [up, reads] = await Promise.all([
    prometheus('up{instance=~"omni-(finance|inventory|manufacturing):[0-9]+"}'),
    prometheus('sum by (uri) (http_server_requests_seconds_count{method="GET",uri=~"/api/(finance/report/reconciliation|internal/inventory/valuation|internal/manufacturing/wip-summary)"})'),
  ])
  if (up.length === 3 && up.every(row => row.value[1] === '1')
      && [...uris].every(uri => reads.some(row => row.metric.uri === uri && Number(row.value[1]) > 0))) {
    monitoring = { dataSource: 'omni-prometheus', up, reads }
    break
  }
  await delay(2500)
} while (Date.now() < deadline)
assert.ok(monitoring, 'Grafana 尚未取得 Finance、Inventory 和 Manufacturing 的本轮对账流量')
save({ ...result, monitoring })
console.log('制造期末只读复核', JSON.stringify({ today, asOfDate, endDate, periodElapsed: result.periodElapsed,
  inventory: stock.totalValue, historicalInventory: { date: completedAsOf, value: historicalStock.totalValue },
  wip: wip.totalEndingWip, overhead: gl('5101'), scrap: gl('6711'),
  controls: controls.items.map(row => [row.name, row.status]) }))
