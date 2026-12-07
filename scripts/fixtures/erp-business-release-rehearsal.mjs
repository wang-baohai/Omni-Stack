import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

const scope = 'ERP-B12-S03-RELEASE'
const period = '2026-09'
const origin = 'http://omni-frontend:3000'
const history = '/history/v1.0/WP-R10/S02/2026-09'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
const windowStart = Number(process.env.ERP_RELEASE_WINDOW_START)
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
assert.ok(windowStart > 0 && Number.isInteger(windowStart))
const { pilot } = JSON.parse(readFileSync(tokenPath, 'utf8'))
assert.ok(pilot)
const stamp = tokenPath.split('/').at(-1).slice('tokens-'.length, -'.json'.length)
const { steps, beforeClose } = JSON.parse(readFileSync(`${history}/pilot-state.json`, 'utf8'))
const linked = JSON.parse(readFileSync(`${history}/linked-latest.json`, 'utf8'))
const project = linked.find(row => row.contract === 'C-18' && row.status === 'passed')
const payroll = linked.find(row => row.contract === 'C-19' && row.status === 'passed')
const workOrder = linked.find(row => row.contract === 'C-15/C-16' && row.status === 'passed')
assert.ok(project && payroll && workOrder && steps['month-close'].status === 'CLOSED')

const requests = {}
async function read(name, path) {
  const trace = randomBytes(16).toString('hex')
  const response = await fetch(origin + path, { headers: {
    Authorization: `Bearer ${pilot}`,
    traceparent: `00-${trace}-${randomBytes(8).toString('hex')}-01`,
  }, signal: AbortSignal.timeout(25000) })
  requests[name] = { path, status: response.status, trace: response.headers.get('x-trace-id') ?? trace }
  assert.equal(response.status, 200, `${name} HTTP ${response.status}`)
  const envelope = await response.json()
  assert.equal(envelope.code, 200, `${name}: ${envelope.message ?? ''}`)
  return envelope.data
}

const proof = { period, windowStart, requests }
try {
  const opening = steps.opening
  const closed = steps['month-close']
  const receipt = steps['receipt-confirm']
  const delivery = steps['sales-deliver']
  const order = steps['sales-order']
  const [menus, openings, closing, report, trial, stock, skus, receipts, dispatches, genealogy, sheets, batches, assets, models] = await Promise.all([
    read('auth', '/api/auth/menus'), read('opening', '/api/finance/opening/batches'),
    read('closing', `/api/finance/closing?periodCode=${period}`), read('report', `/api/finance/report?periodCode=${period}`),
    read('trial', `/api/finance/report/trial-balance?periodCode=${period}`),
    read('inventory', '/api/inventory/balances?warehouseCode=WH-PILOT-01&skuCode=SKU-PILOT-001'),
    read('master', '/api/master/skus/list?size=100'), read('procurement', `/api/procurement/goods-receipt/${receipt.id}`),
    read('sales', `/api/sales/order/${order.id}/fulfillments`),
    read('manufacturing', `/api/manufacturing/work-orders/${workOrder.workOrderId}/genealogy`),
    read('project', `/api/project/timesheets?projectId=${project.projectId}`), read('hr', '/api/hr/payroll-batches'),
    read('asset', '/api/asset/asset/list?page=1&size=1'), read('workflow', '/api/workflow/model/list?page=1&size=1'),
  ])
  const menuCodes = nodes => nodes.flatMap(node => [node.permissionCode, ...menuCodes(node.children ?? [])])
  const enabledMenus = new Set(menuCodes(menus))
  for (const menu of ['finance:overview', 'sales:overview', 'procurement:goods-receipt', 'manufacturing:overview', 'project:overview', 'hr:overview']) {
    assert.ok(enabledMenus.has(menu), `缺少授权菜单 ${menu}`)
  }
  assert.ok(Array.isArray(assets.records) && Array.isArray(models.records))
  const imported = openings.find(row => row.id === opening.id)
  assert.deepEqual([imported?.status, imported?.voucherId, imported?.totalDebit, imported?.totalCredit],
    ['IMPORTED', opening.voucherId, '1000.00', '1000.00'])
  assert.deepEqual([closing.periodStatus, closing.batch?.id, closing.batch?.closingVoucherId], ['CLOSED', closed.id, closed.closingVoucherId])
  assert.equal(closing.batch.reconciliationSnapshot ?? null, null)
  proof.legacyClosingVoucher = closing.batch.closingVoucherId
  assert.deepEqual([report.ledgerCode, report.legalEntityCode, report.totalAssets, report.totalLiabilitiesEquity, report.grossProfit],
    ['LEDGER-PILOT-01', 'LE-PILOT-01', '1200.00', '1200.00', '200.00'])
  assert.equal(trial.balanced, true)
  const balances = Object.fromEntries(trial.lines.map(row => [row.accountCode, row.balance]))
  assert.deepEqual(['1002', '1405', '1122', '2202'].map(code => balances[code]),
    ['1000.00', '200.00', '0.00', '0.00'])
  assert.deepEqual([Number(stock.availableQty), Number(stock.value)], [2, 200])
  assert.ok(skus.records.some(row => row.skuCode === 'SKU-PILOT-001'))
  assert.ok(receipts.lines.some(line => line.postingResults.some(row => row.voucherId === beforeClose.receiptPosting.voucherId)))
  const shipped = dispatches.find(row => row.actionId === delivery.actionId)
  assert.ok(shipped?.postingResults.some(row => row.voucherId === beforeClose.deliveryPosting.voucherId))
  assert.ok(genealogy.some(row => row.componentBatchNo === 'ERP-FIX-R05-DATED-B' && row.returnSources.length === 1))
  assert.ok(project.sourceIds.every(id => sheets.some(row => row.id === id && row.status === 'CONFIRMED')))
  assert.ok(batches.some(row => row.id === payroll.batchId && row.voucherId === payroll.voucherId && row.status === 'HANDED_OFF'))

  const [ap, ar, profit, controls, page] = await Promise.all([
    read('ap', '/api/finance/ap/list'), read('ar', '/api/finance/ar/balances'),
    read('projectProfit', `/api/finance/project-profit?projectId=${project.projectId}&period=${period}`),
    read('reconciliation', `/api/finance/report/reconciliation?periodCode=${period}`),
    fetch(`${origin}/admin/finance/overview`, { signal: AbortSignal.timeout(15000) }),
  ])
  const payable = ap.find(row => row.invoiceId === steps['supplier-invoice'].id)?.outstandingAmount
  const receivable = ar.find(row => row.invoiceId === steps['customer-invoice'].id)?.outstandingAmount
  assert.deepEqual([payable, receivable], ['0.00', '0.00'])
  assert.equal(profit.timesheetCost, project.timesheetCost)
  assert.ok(page.ok && (await page.text()).includes('id="app"'), '标准前端入口未加载')
  proof.controls = controls.items.map(row => ({ name: row.name, status: row.status, difference: row.difference }))
  const receiptAccrual = controls.items.find(row => row.name === 'RECEIPT_ACCRUAL')
  proof.receiptAccrual = receiptAccrual
  assert.deepEqual([receiptAccrual?.status, receiptAccrual?.glAmount, receiptAccrual?.subledgerAmount],
    ['OK', '0.00', '0.00'], receiptAccrual?.detail)
  const inventoryControl = controls.items.find(row => row.name === 'INVENTORY_GL')
  assert.match(inventoryControl?.detail ?? '', /采购源单动作=[1-9]\d*，待回执=0，来源水位=[a-f0-9]{64}/)
  assert.match(inventoryControl.detail, /销售源单动作=[1-9]\d*，待回执=0，来源水位=[a-f0-9]{64}/)
  proof.stockClosingSources = inventoryControl.detail
  proof.totals = { stockQuantity: stock.availableQty, stockValue: stock.value, bank: balances['1002'], payable, receivable,
    assets: report.totalAssets, profit: report.grossProfit }
  proof.sources = { openingVoucher: imported.voucherId, closingVoucher: closing.batch.closingVoucherId,
    receiptVoucher: beforeClose.receiptPosting.voucherId, deliveryVoucher: beforeClose.deliveryPosting.voucherId,
    project: project.projectId, payrollVoucher: payroll.voucherId }

  const grafana = 'http://grafana:3000/api/datasources/proxy/uid/omni-prometheus/api/v1/query?query='
  const authorization = 'Basic ' + Buffer.from(`${process.env.GRAFANA_PILOT_USER}:${process.env.GRAFANA_PILOT_PASSWORD}`).toString('base64')
  async function series(query) {
    const response = await fetch(grafana + encodeURIComponent(query), { headers: { authorization }, signal: AbortSignal.timeout(15000) })
    assert.ok(response.ok, `Grafana HTTP ${response.status}`)
    const result = await response.json()
    assert.equal(result.status, 'success')
    return Object.fromEntries(result.data.result.map(row => [row.metric.instance, Number(row.value[1])]))
  }
  const current = `process_start_time_seconds{job="omni-platform"} >= ${windowStart}`
  const target = 'up{job="omni-platform"}'
  const traffic = 'sum by (instance) (http_server_requests_seconds_count{job="omni-platform",method="GET",status="200",uri=~"/api/.*"})'
  const services = ['auth', 'base', 'gateway', 'workflow', 'crm', 'srm', 'procurement', 'asset', 'master', 'inventory',
    'finance', 'sales', 'manufacturing', 'project', 'hr']
  const reads = services.filter(service => !['base', 'gateway', 'crm', 'srm'].includes(service))
  const traceId = requests.reconciliation.trace
  const deadline = Date.now() + 120000
  do {
    const [up, http, trace] = await Promise.all([
      series(`${target} and on(instance) (${current})`), series(`${traffic} and on(instance) (${current})`),
      fetch(`http://tempo:3200/api/traces/${traceId}`, { signal: AbortSignal.timeout(15000) }),
    ])
    const payload = trace.ok ? await trace.json() : {}
    const traced = [...new Set((payload.batches ?? payload.resourceSpans ?? []).flatMap(batch => (batch.resource?.attributes ?? [])
      .filter(attribute => attribute.key === 'service.name').map(attribute => attribute.value.stringValue)))].sort()
    proof.monitoring = { up, http, traceId, traced }
    const measured = kind => Object.keys(kind).filter(name => kind[name] > 0).map(name => name.split(':')[0])
    if (services.every(service => measured(up).includes(`omni-${service}`)) &&
        reads.every(service => measured(http).includes(`omni-${service}`)) &&
        ['omni-finance', 'omni-inventory', 'omni-manufacturing', 'omni-procurement', 'omni-sales']
          .every(service => traced.includes(service))) break
    if (Date.now() >= deadline) assert.fail('发布演练未取得本窗口的抓取、业务请求和跨服务 Trace')
    await delay(5000)
  } while (true)
  proof.passed = true
  console.log('当前镜像组已核对九月原账、业务接口与 Grafana、Tempo')
} finally {
  writeFileSync(`/evidence/v1.0/WP-B12/S03/business/release-rehearsal-${stamp}.json`, JSON.stringify(proof, null, 2) + '\n', { mode: 0o600 })
}
