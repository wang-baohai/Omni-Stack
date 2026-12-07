import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B12-S03-CLOSING-SNAPSHOT'
const period = '2026-09'
const openingKey = scope + '-OPENING'
const closingKey = scope + '-CLOSE'
const origin = 'http://omni-frontend:3000'
const finance = '/api/finance'
const evidence = '/evidence/v1.0/WP-B12/S03/business'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
const windowStart = Number(process.env.ERP_RELEASE_WINDOW_START)
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
assert.ok(Number.isInteger(windowStart) && windowStart > 0)
const { pilot } = JSON.parse(readFileSync(tokenPath, 'utf8'))
assert.ok(pilot)
const stamp = tokenPath.split('/').at(-1).slice(7, -5)
const requests = []
const proof = { period, openingKey, closingKey, requests }

async function api(path, body) {
  const trace = randomBytes(16).toString('hex')
  const method = body === undefined ? 'GET' : 'POST'
  const response = await fetch(origin + finance + path, { method, headers: {
    Authorization: 'Bearer ' + pilot,
    ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    traceparent: '00-' + trace + '-' + randomBytes(8).toString('hex') + '-01',
  }, body: JSON.stringify(body), signal: AbortSignal.timeout(30000) })
  const result = await response.json()
  requests.push({ path, method, status: response.status, code: result.code, trace: response.headers.get('x-trace-id') ?? trace })
  assert.ok(response.ok && result.code === 200, method + ' ' + path + ' ' + result.code + ' ' + (result.message ?? ''))
  return result.data
}

const closingPath = '/closing?periodCode=' + period
const livePath = '/report/reconciliation?periodCode=' + period
const command = { periodCode: period, batchKey: closingKey }
const item = (report, name) => report.items.find(row => row.name === name)
const names = ['AR_CONTROL', 'AP_CONTROL', 'BANK_RECONCILIATION', 'INVENTORY_GL', 'WIP_CONTROL']

try {
  const initial = await api(closingPath)
  if (initial.periodStatus === 'OPEN') {
    const opening = await api('/opening/import', { batchKey: openingKey, openingDate: period + '-01', lines: [
      { accountCode: '1002', debit: '1000.00' }, { accountCode: '1405', debit: '200.00' },
      { accountCode: '4001', credit: '1200.00' },
    ] })
    const receipt = await api('/opening/inventory', { batchKey: openingKey, warehouseCode: 'WH-PILOT-01', lines: [
      { sourceDocumentId: scope, sourceLineId: '1', skuCode: 'SKU-PILOT-001', baseUnit: '件', quantity: '2', value: '200.00' },
    ] })
    assert.equal(receipt.status, 'MATCHED')
    proof.openingVoucherId = opening.voucherId
    proof.beforeClose = await api(livePath)
    assert.equal(proof.beforeClose.balanced, true, JSON.stringify(proof.beforeClose.items))
  } else {
    assert.deepEqual([initial.periodStatus, initial.batch?.batchKey], ['CLOSED', closingKey])
    proof.openingVoucherId = (await api('/opening/batches')).find(row => row.batchKey === openingKey)?.voucherId
  }
  assert.match(proof.openingVoucherId ?? '', /^[1-9][0-9]*$/)
  const close = await api('/closing', command)
  assert.equal(close.status, 'CLOSED', close.checkResult)
  const snapshot = close.reconciliationSnapshot
  assert.deepEqual([snapshot.periodCode, snapshot.balanced, snapshot.watermark], [period, true, close.watermark])
  for (const name of names) assert.equal(item(snapshot, name)?.status, 'OK')
  assert.deepEqual([item(snapshot, 'INVENTORY_GL').glAmount, item(snapshot, 'INVENTORY_GL').subledgerAmount,
    item(snapshot, 'BANK_RECONCILIATION').glAmount], ['200.00', '200.00', '1000.00'])
  const reread = (await api(closingPath)).batch
  assert.deepEqual([reread.id, reread.reconciliationSnapshot], [close.id, snapshot])
  proof.close = close
  proof.current = await api(livePath)
  const traceId = requests.at(-1).trace

  const browser = await chromium.launch({ executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome',
    headless: true, args: ['--no-sandbox'] })
  try {
    const page = await browser.newPage({ viewport: { width: 1500, height: 1050 }, locale: 'zh-CN' })
    await page.addInitScript(({ frontend, token }) => {
      if (location.origin !== frontend) return
      localStorage.setItem('token', token)
      localStorage.setItem('username', 'admin')
      localStorage.setItem('omni-lang', 'zh-CN')
    }, { frontend: origin, token: pilot })
    await page.goto(origin + '/admin/finance/closing', { waitUntil: 'domcontentloaded' })
    const closing = page.locator('.finance-page')
    await closing.getByRole('textbox').fill(period)
    await closing.getByRole('button', { name: '加载', exact: true }).click()
    const basis = closing.getByRole('radiogroup', { name: '对账数据来源' })
    const snapshotRadio = basis.getByRole('radio', { name: '关账对账快照', exact: true })
    assert.ok(await snapshotRadio.isChecked())
    const inventory = closing.getByRole('row').filter({ has: page.getByRole('cell', { name: 'INVENTORY_GL', exact: true }) })
    assert.equal(await inventory.getByRole('cell', { name: '200.00', exact: true }).count(), 2)
    await page.screenshot({ path: evidence + '/closing-snapshot-' + stamp + '.png', fullPage: true })
    await basis.getByText('实时复核', { exact: true }).click()
    assert.ok(await basis.getByRole('radio', { name: '实时复核', exact: true }).isChecked())
    assert.equal(await inventory.getByRole('cell', { name: '200.00', exact: true }).count(), 2)
    proof.browserVerified = true
  } finally {
    await browser.close()
  }

  const authorization = 'Basic ' + Buffer.from(process.env.GRAFANA_PILOT_USER + ':' + process.env.GRAFANA_PILOT_PASSWORD).toString('base64')
  const grafana = 'http://grafana:3000/api/datasources/proxy/uid/omni-prometheus/api/v1/query?query='
  const query = 'sum(http_server_requests_seconds_count{instance=~"omni-finance:[0-9]+",method="POST",uri="/api/finance/closing",status="200"} '
    + 'and on(instance) (process_start_time_seconds{job="omni-platform"} >= ' + windowStart + '))'
  const deadline = Date.now() + 120000
  do {
    const [metrics, trace] = await Promise.all([
      fetch(grafana + encodeURIComponent(query), { headers: { authorization }, signal: AbortSignal.timeout(15000) }),
      fetch('http://tempo:3200/api/traces/' + traceId, { signal: AbortSignal.timeout(15000) }),
    ])
    assert.ok(metrics.ok, 'Grafana HTTP ' + metrics.status)
    const traffic = Number((await metrics.json()).data.result[0]?.value[1] ?? 0)
    const payload = trace.ok ? await trace.json() : {}
    const traced = [...new Set((payload.batches ?? payload.resourceSpans ?? []).flatMap(batch => (batch.resource?.attributes ?? [])
      .filter(attribute => attribute.key === 'service.name').map(attribute => attribute.value.stringValue)))].sort()
    proof.monitoring = { traffic, traceId, traced }
    if (traffic > 0 && ['omni-finance', 'omni-inventory', 'omni-manufacturing'].every(service => traced.includes(service))) break
    if (Date.now() >= deadline) assert.fail('本轮关账流量或实时复核 Trace 未就绪')
    await delay(5000)
  } while (true)
  proof.passed = true
  console.log('已关账，五项快照随原批次回读，工作台可查看快照和实时复核')
} finally {
  writeFileSync(evidence + '/closing-snapshot-' + stamp + '.json', JSON.stringify(proof, null, 2) + '\n', { mode: 0o600 })
}
