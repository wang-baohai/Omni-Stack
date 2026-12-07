import assert from 'node:assert/strict'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B08-S02'
const directory = '/evidence/v1.0/WP-B08/S02/business'
const frontend = 'http://omni-frontend:3000'
const finance = '/api/finance'
const manufacturing = '/api/manufacturing'
const businessDate = '2026-11-21'
const period = '2026-11'
const legalEntityCode = 'LE-PILOT-01'

assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const pilot = JSON.parse(readFileSync(tokenPath, 'utf8')).pilot
const internal = process.env.ERP_MFG_INTERNAL_TOKEN
assert.ok(pilot && internal)

const save = (name, value) => writeFileSync(directory + '/' + name, JSON.stringify(value, null, 2), { mode: 0o600 })
const evidence = []
async function api(path, { body, code = 200, internalCall = false } = {}) {
  const url = internalCall ? path : frontend + path
  const response = await fetch(url, {
    method: body ? 'POST' : 'GET',
    headers: {
      'X-Tenant-Id': '1',
      ...(internalCall ? { 'X-Internal-Token': internal } : { Authorization: 'Bearer ' + pilot }),
      ...(body ? { 'Content-Type': 'application/json' } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
    signal: AbortSignal.timeout(25000),
  })
  const result = await response.json()
  evidence.push({ url, method: body ? 'POST' : 'GET', status: response.status,
    code: result.code, traceId: response.headers.get('x-trace-id') })
  assert.equal(result.code, code, url + ' ' + (result.message ?? ''))
  return result.data
}

async function until(label, read, check) {
  const deadline = Date.now() + 90000
  let value
  do {
    value = await read()
    if (check(value)) return value
    await delay(2500)
  } while (Date.now() < deadline)
  throw new Error(label + ' 超时 ' + JSON.stringify(value))
}

const orders = await api(manufacturing + '/work-orders')
const order = orders.find(row => row.workOrderNo === scope + '-WO')
assert.ok(order?.id && order.operations?.length === 1)
const operation = order.operations[0]
const orderPath = manufacturing + '/work-orders/' + order.id
const costs = () => api(orderPath + '/costs')
const operationCost = async () => (await costs()).collections.find(row => String(row.operationId) === String(operation.id))
const retry = id => api(orderPath + '/operation-costs/' + id + '/retry', { body: {} })
const wip = () => api('http://omni-manufacturing:8080/api/internal/manufacturing/wip-summary'
  + '?tenantId=1&period=' + period + '&legalEntityCode=' + legalEntityCode + '&asOfDate=' + businessDate, { internalCall: true })
const trial = () => api(finance + '/report/trial-balance?periodCode=' + period)

async function browserAction(work) {
  const browser = await chromium.launch({ executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome',
    headless: true, args: ['--no-sandbox'] })
  const page = await browser.newPage({ viewport: { width: 1580, height: 1040 }, locale: 'zh-CN' })
  try {
    page.setDefaultTimeout(20000)
    await page.addInitScript(({ origin, token }) => {
      if (location.origin !== origin) return
      localStorage.setItem('token', token)
      localStorage.setItem('username', 'admin')
      localStorage.setItem('omni-lang', 'zh-CN')
    }, { origin: frontend, token: pilot })
    await page.goto(frontend + '/admin/manufacturing/work-order', { waitUntil: 'domcontentloaded' })
    const row = page.getByRole('row').filter({ hasText: order.workOrderNo })
    await work(page, row)
  } catch (error) {
    const dialog = await page.getByRole('dialog').first().ariaSnapshot({ timeout: 3000 }).catch(() => '')
    save('manufacturing-operation-browser-diagnostic.json', { url: page.url(), dialog })
    await page.screenshot({ path: directory + '/manufacturing-operation-browser-diagnostic.png', timeout: 3000 }).catch(() => {})
    throw error
  } finally {
    await browser.close()
  }
}

async function pending() {
  const issue = await api(orderPath + '/issues', { body: { actionId: scope + '-ISSUE', warehouseCode: 'WH-PILOT-01',
    sourceDocumentId: order.workOrderNo, businessDate: businessDate + ' 09:00:00',
    lines: [{ componentSkuCode: 'SKU-AVG-001', quantity: '6' }] } })
  const material = issue.materials.find(row => row.actionType === 'ISSUE')
  assert.equal(material.status, 'APPLIED', material.failureMessage)
  assert.equal(material.value, '60.00')
  let cost = await operationCost()
  if (!cost) {
    await browserAction(async (page, row) => {
      await row.getByRole('button', { name: '确认工序', exact: true }).click()
      const dialog = page.getByRole('dialog', { name: '确认工序' })
      await dialog.getByLabel('实际工时（分钟）').fill('120')
      const date = dialog.getByLabel('工序业务日期')
      await date.fill(businessDate)
      await date.press('Enter')
      await date.press('Tab')
      await dialog.screenshot({ path: directory + '/manufacturing-operation-entry.png' })
      const response = page.waitForResponse(value => value.url().endsWith(orderPath + '/operations/' + operation.id + '/confirm')
        && value.request().method() === 'POST')
      await dialog.getByRole('button', { name: '确认', exact: true }).click()
      assert.equal((await (await response).json()).code, 200)
    })
    cost = await operationCost()
  }
  const history = directory + '/manufacturing-operation-pending.json'
  if (existsSync(history) && cost.status !== 'PENDING_COST') return
  const initial = directory + '/manufacturing-operation-unrated.json'
  if (cost.status === 'PENDING_COST') {
    const waiting = await wip()
    assert.deepEqual([waiting.legalEntityCode, waiting.asOfDate, waiting.totalMaterialCost, waiting.totalEndingWip, waiting.pendingCostCount],
      [legalEntityCode, businessDate, '60.00', '60.00', 1])
    save('manufacturing-operation-unrated.json', { cost, waiting, recordedAt: new Date().toISOString() })
  }
  const unrated = JSON.parse(readFileSync(initial, 'utf8'))
  const center = (await api(manufacturing + '/work-centers')).find(row => row.workCenterCode === scope + '-CENTER')
  assert.ok(center?.id)
  const requested = { workCenterId: center.id, effectiveFrom: '2026-11-01', ratePerHour: '15.00',
    approvedBy: '试点费率样例', approvalRef: scope + '-RATE' }
  const rate = await api(manufacturing + '/work-center-rates', { body: requested })
  const failed = await retry(cost.id)
  assert.deepEqual([failed.status, failed.amount, failed.rateId, failed.voucherId], ['POSTING_FAILED', '30.00', rate.id, null])
  assert.match(failed.postingFailure, /工序成本过账规则/)
  save('manufacturing-operation-pending.json', { order: order.id, operation: operation.id, material, ...unrated,
    rate, failed, requests: evidence, failedAt: new Date().toISOString() })
  console.log('未批准费率进入待计，草案科目拒绝原动作并保留 30.00 元快照')
}

async function dashboard(previous) {
  const base = 'http://grafana:3000'
  const identity = process.env.GRAFANA_PILOT_USER + ':' + process.env.GRAFANA_PILOT_PASSWORD
  const headers = { Authorization: 'Basic ' + Buffer.from(identity).toString('base64'), 'Content-Type': 'application/json' }
  async function read(path, request) {
    const response = await fetch(base + path, { headers, signal: AbortSignal.timeout(15000), ...request })
    assert.ok(response.ok, path + ' HTTP ' + response.status)
    return response.json()
  }
  const { dashboard: configured } = await read('/api/dashboards/uid/omni-red')
  const panel = configured.panels.find(item => item.id === 14)
  assert.ok(panel)
  const queries = [{ refId: 'A', expr: panel.targets[0].expr },
    { refId: 'B', expr: 'up{instance=~"omni-manufacturing:19912|omni-finance:19910"}' }]
    .map(row => ({ ...row, datasource: panel.datasource, instant: false, range: true, intervalMs: 15000 }))
  const from = String(Date.parse(previous.recordedAt) - 45000)
  const samples = await until('Grafana 制造工序成本', async () => {
    const { results } = await read('/api/ds/query', { method: 'POST', body: JSON.stringify({ from, to: 'now', queries }) })
    return Object.fromEntries(Object.entries(results).map(([ref, data]) => [ref, data.frames.flatMap(frame => {
      const column = frame.schema.fields.findIndex(field => field.type === 'number')
      return column < 0 ? [] : [{ labels: frame.schema.fields[column].labels, max: Math.max(...frame.data.values[column]) }]
    })]))
  }, result => ['pending_cost', 'posting_failed', 'posted'].every(state => result.A?.some(row => row.labels.result === state && row.max >= 1))
    && result.B?.filter(row => row.max === 1).length === 2)
  const logs = await until('Loki 工序成本异常', async () => {
    const query = '{service_name="omni-manufacturing"} |= "工序过账待处理" |= "' + previous.cost.sourceActionId + '"'
    const response = await fetch('http://loki:3100/loki/api/v1/query_range?limit=10&query=' + encodeURIComponent(query),
      { signal: AbortSignal.timeout(15000) })
    assert.ok(response.ok)
    return (await response.json()).data.result
  }, rows => rows.length > 0)
  return { uid: configured.uid, panel: panel.id, from, samples, logs }
}

async function posted() {
  const previous = JSON.parse(readFileSync(directory + '/manufacturing-operation-pending.json', 'utf8'))
  if ((await operationCost()).status !== 'COLLECTED') {
    await browserAction(async (page, row) => {
      await row.getByRole('button', { name: '成本', exact: true }).click()
      const collection = page.getByRole('row').filter({ hasText: previous.cost.sourceActionId })
      await collection.getByRole('button', { name: '重试', exact: true }).click()
      await collection.getByText('COLLECTED', { exact: true }).waitFor()
      await page.screenshot({ path: directory + '/manufacturing-operation-posting.png' })
    })
  }
  const final = await operationCost()
  assert.deepEqual([final.status, final.amount, final.rateId, final.postingRuleVersion, final.postingFailure],
    ['COLLECTED', '30.00', previous.rate.id, 'MFG-OPERATION-COST-v1:v1', null])
  assert.ok(final.voucherId)
  const balances = await until('制造控制科目过账', trial,
    result => result.lines.some(row => row.accountCode === '5001' && row.balance === '90.00'))
  assert.deepEqual(['1405', '5001', '5101'].map(code => balances.lines.find(row => row.accountCode === code)?.balance),
    ['40.00', '90.00', '-30.00'])
  const recognized = await wip()
  assert.deepEqual([recognized.totalMaterialCost, recognized.totalEndingWip, recognized.pendingCostCount], ['60.00', '90.00', 0])
  const voucher = await api(finance + '/voucher/' + final.voucherId)
  assert.deepEqual(voucher.lines.map(row => [row.accountCode, row.debit, row.credit]),
    [['5001', '30.00', '0.00'], ['5101', '0.00', '30.00']])

  const rates = manufacturing + '/work-center-rates'
  const different = { workCenterId: previous.rate.workCenterId, ratePerHour: '18.00',
    approvedBy: '试点费率样例', approvalRef: scope + '-NEXT-RATE' }
  await api(rates, { code: 409, body: { ...different, effectiveFrom: '2026-11-01' } })
  const next = await api(rates, { body: { ...different, effectiveFrom: '2026-11-22' } })
  assert.notEqual(next.id, final.rateId)
  assert.equal((await retry(final.id)).voucherId, final.voucherId)
  const replayed = await api('http://omni-finance:8080/api/internal/finance/manufacturing/operation-cost?tenantId=1', {
    internalCall: true, body: { ledgerCode: 'LEDGER-PILOT-01', legalEntityCode, currencyCode: 'CNY',
      sourceActionId: 'OPERATION:' + operation.id, workOrderNo: order.workOrderNo, operationId: operation.id,
      rateId: final.rateId, businessDate, minutes: final.operationMinutes, ratePerHour: final.ratePerHour,
      amount: final.amount, rateApprovalRef: final.rateApprovalRef },
  })
  assert.equal(replayed.id, final.voucherId)
  save('manufacturing-operation-posted.json', { final, recognized, balances, voucher, replayed, next, requests: evidence })
  save('manufacturing-operation-grafana.json', await dashboard(previous))
  console.log('实际工时 120 分钟，费用吸收 30.00 元，库存领料 60.00 元，制造在制 90.00 元与总账一致')
}

switch (process.argv[2]) {
  case 'pending': await pending(); break
  case 'posted': await posted(); break
  default: throw new Error('缺少制造工序验收阶段')
}
