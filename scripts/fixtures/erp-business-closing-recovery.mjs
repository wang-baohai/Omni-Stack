import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B08-CLOSING-RECOVERY'
const evidence = '/evidence/v1.0/WP-B08/S04/business'
const origin = 'http://omni-frontend:3000'
const periodCode = '2026-11'
const closingPath = '/api/finance/closing'
const statusPath = `${closingPath}?periodCode=${periodCode}`
const batchKey = 'ERP-B05-S03-BLOCK-CLOSE'
const closingBatchId = '2124281455095205890'
const sourceAction = 'ERP-B05-S03-OPEN:ADJUST'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.ok(existsSync('/.dockerenv'), '关账夹具须在本机 Docker 中执行')
assert.equal(process.env.ERP_REPAIR_SCOPE, scope, '关账复核须使用盘点隔离场景')
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const runId = tokenPath.split('/').at(-1).slice('tokens-'.length, -'.json'.length)
const { pilot, limited } = JSON.parse(readFileSync(tokenPath, 'utf8'))
assert.ok(pilot && limited)

const requests = []
async function api(path, { token = pilot, body, status = 200, code = status, reason } = {}) {
  const trace = randomBytes(16).toString('hex')
  const method = body === undefined ? 'GET' : 'POST'
  const response = await fetch(origin + path, { method, headers: {
    Authorization: `Bearer ${token}`,
    ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    traceparent: `00-${trace}-${randomBytes(8).toString('hex')}-01`,
  }, body: body === undefined ? undefined : JSON.stringify(body), signal: AbortSignal.timeout(25000) })
  const result = await response.json()
  requests.push({ path, method, status: response.status, code: result.code, trace: response.headers.get('x-trace-id') ?? trace })
  assert.deepEqual([response.status, result.code], [status, code], `${path} ${result.message ?? ''}`)
  if (reason) assert.ok(result.message.includes(reason))
  return result.data
}

const command = { periodCode, batchKey }
const before = await api(statusPath)
assert.deepEqual([before.periodCode, before.periodStatus, before.batch?.id, before.batch?.batchKey, before.batch?.status],
  [periodCode, 'OPEN', closingBatchId, batchKey, 'BLOCKED'])
assert.equal(before.batch.closingVoucherId, null)
assert.ok(before.batch.checkResult.includes(sourceAction))
assert.equal(typeof before.periodEnded, 'boolean')
assert.equal(before.earliestClosingDate, '2026-12-01')
const controls = await api(`/api/finance/report/reconciliation?periodCode=${periodCode}`)
const stocktake = controls.items.find(row => row.name === 'STOCKTAKE_CONTROL')
assert.equal(stocktake?.status, 'BLOCKED')
assert.ok(stocktake.detail.includes(sourceAction))

await api(statusPath, { token: limited, status: 403 })
await api(closingPath, { token: limited, body: command, status: 403 })
await api(`/api/finance/report/statement-entries?periodCode=${periodCode}&accountCode=1405&statement=BALANCE_SHEET`,
  { token: limited, status: 403 })

const proof = { before, stocktake, requests }
if (!before.periodEnded) {
  await api(closingPath, { body: command, code: 409, reason: before.earliestClosingDate })
  proof.earlyRejection = requests.at(-1)
}
const save = () => writeFileSync(`${evidence}/closing-recovery-${runId}.json`,
  JSON.stringify(proof, null, 2) + '\n', { mode: 0o600 })
save()

const browser = await chromium.launch({ executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome',
  headless: true, args: ['--no-sandbox'] })
try {
  const page = await browser.newPage({ viewport: { width: 1440, height: 980 }, locale: 'zh-CN' })
  await page.addInitScript(({ frontend, token }) => {
    if (location.origin !== frontend) return
    localStorage.setItem('token', token)
    localStorage.setItem('username', 'admin')
    localStorage.setItem('omni-lang', 'zh-CN')
  }, { frontend: origin, token: pilot })
  await page.goto(origin + '/admin/finance/closing', { waitUntil: 'domcontentloaded' })
  const closing = page.locator('.finance-page')
  const blocked = closing.locator('.closing-status')
  await blocked.getByText(batchKey, { exact: true }).waitFor()
  await blocked.getByText('关账受阻', { exact: true }).waitFor()
  await blocked.getByText(new RegExp(sourceAction)).waitFor()

  const resume = closing.getByRole('button', { name: '继续关账', exact: true })
  if (before.periodEnded) {
    const posted = page.waitForResponse(response => new URL(response.url()).pathname === closingPath
      && response.request().method() === 'POST')
    await resume.click()
    const response = await posted
    assert.deepEqual(response.request().postDataJSON(), command)
    const envelope = await response.json()
    assert.deepEqual([response.status(), envelope.code, envelope.data?.id, envelope.data?.status],
      [200, 200, closingBatchId, 'BLOCKED'])
    assert.equal(envelope.data.closingVoucherId, null)
    await blocked.getByText(new RegExp(sourceAction)).waitFor()
    assert.equal(await page.locator('.el-message--success').count(), 0)
    proof.browser = { command: response.request().postDataJSON(), batch: envelope.data,
      trace: await response.headerValue('x-trace-id') }
  } else {
    await blocked.getByText(`最早可在 ${before.earliestClosingDate} 关账`, { exact: true }).waitFor()
    assert.ok(await resume.isDisabled())
    proof.browser = { earliestClosingDate: before.earliestClosingDate, resumeDisabled: true }
  }

  await page.reload({ waitUntil: 'domcontentloaded' })
  await tab.click()
  await blocked.getByText(batchKey, { exact: true }).waitFor()
  await blocked.getByText('关账受阻', { exact: true }).waitFor()
  await resume.waitFor()
  assert.equal(await resume.isEnabled(), before.periodEnded)
  await page.screenshot({ path: `${evidence}/closing-recovery-${runId}.png` })
  proof.browser.visibleAfterReload = true
} finally {
  await browser.close()
}

const after = await api(statusPath)
assert.deepEqual([after.periodStatus, after.batch?.id, after.batch?.status, after.batch?.closingVoucherId],
  ['OPEN', closingBatchId, 'BLOCKED', null])
assert.ok(after.batch.checkResult.includes(sourceAction))
if (!before.periodEnded) assert.deepEqual(after.batch, before.batch)
proof.after = after
save()

const auth = 'Basic ' + Buffer.from(process.env.GRAFANA_PILOT_USER + ':' + process.env.GRAFANA_PILOT_PASSWORD).toString('base64')
async function sample(expression) {
  const url = 'http://grafana:3000/api/datasources/proxy/uid/omni-prometheus/api/v1/query?query=' + encodeURIComponent(expression)
  const response = await fetch(url, { headers: { Authorization: auth }, signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok, `Grafana HTTP ${response.status}`)
  return (await response.json()).data.result
}

const deadline = Date.now() + 90000
do {
  const [up, traffic] = await Promise.all([
    sample('up{instance=~"omni-finance:[0-9]+"}'),
    sample('sum by (method) (http_server_requests_seconds_count{uri="/api/finance/closing",status="200"})'),
  ])
  if (up[0]?.value[1] === '1' && ['GET', 'POST'].every(method =>
    traffic.some(row => row.metric.method === method && Number(row.value[1]) >= 1))) {
    proof.monitoring = { up, traffic }
    break
  }
  await delay(2500)
} while (Date.now() < deadline)
assert.ok(proof.monitoring, 'Grafana 尚未采到查询和重试流量')
save()
console.log(before.periodEnded ? '原批次重试、刷新恢复和权限均已核对' : '期末未结束的关账拒绝、原批次只读回查和权限均已核对')
