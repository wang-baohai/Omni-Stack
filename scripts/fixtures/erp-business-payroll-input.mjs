import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B10-S02'
const directory = '/evidence/v1.0/WP-B10/S02/business'
const origin = 'http://omni-frontend:3000'
const input = '/api/hr/payroll-inputs'
const batches = '/api/hr/payroll-batches'
const legalEntityCode = 'LE-PILOT-01'
const period = '2026-11'
const inputKey = scope + '-IN'
const resultKey = scope + '-OUT'
const employeeNo = 'ERP-B10-EMPLOYEE'
const startedAt = Math.floor(Date.now() / 1000)
const query = new URLSearchParams({ legalEntityCode, period })
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))

function save(file, data) {
  writeFileSync(directory + '/' + file, JSON.stringify(data, null, 2) + '\n', { mode: 0o600 })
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
    signal: AbortSignal.timeout(25000),
  })
  const result = await response.json().catch(() => ({ code: response.status }))
  appendFileSync(directory + '/payroll-input-http.jsonl', JSON.stringify({
    at: new Date().toISOString(), path, method, actor, status: response.status, code: result.code, trace,
  }) + '\n', { mode: 0o600 })
  assert.equal(result.code, expected, method + ' ' + path + ' ' + actor + ': ' + (result.message ?? response.status))
  return result.data
}

const preview = input + '/preview?' + query
await api(preview, { actor: 'employee', expected: 403 })
const employeeId = (await api('/api/hr/employees')).find(employee => employee.employeeNo === employeeNo)?.id
assert.match(employeeId ?? '', /^[1-9][0-9]*$/)
const before = await api(preview)
const attendance = []
for (const [workDate, hours, status] of [['2026-11-10', '8.00', 'NORMAL'], ['2026-11-11', '4.00', 'LATE']]) {
  const record = await api('/api/hr/attendance', { body: { employeeId, workDate, hours, status } })
  assert.equal(record.hours, hours)
  assert.equal(record.status, status)
  attendance.push(record.id)
}
const draft = await api(preview)
const employee = draft.employees.find(row => row.employeeNo === employeeNo)
assert.equal(employee.workedHours, '12.00')
assert.deepEqual(employee.attendanceByStatus, { NORMAL: 1, LATE: 1 })
assert.equal(employee.approvedLeaveDays.ANNUAL, '3')
assert.match(draft.sourceSha256, /^[0-9a-f]{64}$/)
const seal = { batchKey: inputKey, legalEntityCode, period, sourceSha256: draft.sourceSha256, approvalRef: scope + '-REVIEW' }
const prior = (await api(input + '?' + query)).find(batch => batch.batchKey === inputKey)
const stale = before.sourceSha256 === draft.sourceSha256 ? '0'.repeat(64) : before.sourceSha256
await api(input, { body: { ...seal, batchKey: inputKey + '-STALE', sourceSha256: stale }, expected: 409 })
const frozen = await api(input, { body: seal })
assert.equal(frozen.summary.sourceSha256, draft.sourceSha256)
const repeated = await api(input, { body: seal })
assert.equal(repeated.id, frozen.id)
await api(input, { body: { ...seal, approvalRef: scope + '-CONFLICT' }, expected: 409 })
assert.equal((await api(input + '?' + query)).filter(batch => batch.batchKey === inputKey).length, 1)

const returned = {
  batchKey: resultKey, legalEntityCode, period, currencyCode: 'CNY', approvalRef: scope + '-RETURN-APPROVAL',
  approvedNetAmount: '3000.00', inputBatchKey: inputKey, inputSourceSha256: frozen.summary.sourceSha256,
  lines: [{ employeeNo, amount: '3000.00' }],
}
await api(batches, { body: { ...returned, inputSourceSha256: stale }, expected: 409 })
await api(batches, { body: { ...returned, lines: [...returned.lines, ...returned.lines] }, expected: 409 })

const headers = { Authorization: 'Basic ' + Buffer.from(
  process.env.GRAFANA_QUALITY_USER + ':' + process.env.GRAFANA_QUALITY_PASSWORD).toString('base64') }
async function grafana(path) {
  const response = await fetch('http://grafana:3000' + path, { headers, signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok, 'Grafana HTTP ' + response.status)
  return response.json()
}
const { dashboard } = await grafana('/api/dashboards/uid/omni-red')
const panel = dashboard.panels.find(item => item.title === '工资输入批次')
assert.ok(panel)
const samples = async expression => (await grafana('/api/datasources/proxy/uid/' + panel.datasource.uid
  + '/api/v1/query?query=' + encodeURIComponent(expression))).data.result
const minimumMetrics = prior ? ['stale', 'reused', 'conflict'] : ['frozen', 'stale', 'reused', 'conflict']
let observations
for (const end = Date.now() + 90000; Date.now() < end; await delay(2500)) {
  const results = await samples(panel.targets[0].expr)
  if (minimumMetrics.every(label => results.some(item => item.metric.result === label && Number(item.value[1]) > 0))) {
    observations = results
    break
  }
}
assert.ok(observations, 'Grafana 本轮工资封存、原键复用及拒绝指标未齐')
const up = (await samples('up{instance="omni-hr:19914"}'))[0]?.value[1]
assert.equal(up, '1')
const range = new URLSearchParams({
  query: '{service_name="omni-hr"} |= "结果批次存在重复的员工明细"', start: String(startedAt), limit: '5',
})
let rejectionLogs = []
for (const end = Date.now() + 30000; Date.now() < end; await delay(2500)) {
  const response = await fetch('http://loki:3100/loki/api/v1/query_range?' + range, { signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok, 'Loki HTTP ' + response.status)
  rejectionLogs = (await response.json()).data.result.flatMap(item => item.values.map(([, line]) => line))
  if (rejectionLogs.length) break
}
assert.ok(rejectionLogs.length, 'Loki 缺少本轮重复员工拒绝')
save('payroll-input-observations.json', { panelId: panel.id, up, observations, rejectionLogs })

const browser = await chromium.launch({
  executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
})
try {
  const context = await browser.newContext({ viewport: { width: 1536, height: 960 }, locale: 'zh-CN' })
  await context.addInitScript(({ host, token }) => {
    if (location.origin !== host) return
    localStorage.setItem('token', token)
    localStorage.setItem('username', 'admin')
    localStorage.setItem('omni-lang', 'zh-CN')
  }, { host: origin, token: tokens.pilot })
  const page = await context.newPage()
  page.setDefaultTimeout(20000)
  await page.goto(origin + '/admin/hr/payroll', { waitUntil: 'domcontentloaded' })
  await page.getByText('工资输入批次', { exact: true }).first().click()
  const source = page.locator('.payroll-inputs')
  const fields = source.locator('form').first().locator('input')
  await fields.nth(0).fill(legalEntityCode)
  await fields.nth(1).fill(period)
  await fields.nth(1).press('Tab')
  await source.getByRole('button', { name: '预览考勤和休假' }).click()
  const row = source.getByRole('row').filter({ hasText: inputKey })
  await row.waitFor()
  const [download] = await Promise.all([
    page.waitForEvent('download'), row.getByRole('button', { name: '下载批次摘要' }).click(),
  ])
  const exportPath = directory + '/payroll-input-export.json'
  await download.saveAs(exportPath)
  const normalized = JSON.parse(readFileSync(exportPath, 'utf8'))
  assert.deepEqual(normalized, { batchKey: inputKey, ...frozen.summary })
  assert.ok(normalized.employees.every(item => Object.keys(item).sort().join(',')
    === 'approvedLeaveDays,attendanceByStatus,employeeNo,workedHours'))
  await row.getByRole('button', { name: '导入工资批次' }).click()
  const dialog = page.getByRole('dialog', { name: '导入工资批次' })
  assert.equal(await dialog.getByLabel('工资输入批次').inputValue(), inputKey)
  await dialog.getByLabel('批次键').fill(resultKey)
  await dialog.getByLabel('外部批准依据').fill(returned.approvalRef)
  await dialog.getByLabel('批准实发净额').fill(returned.approvedNetAmount)
  await dialog.locator('textarea').fill(employeeNo + ':3000.00')
  const [receipt] = await Promise.all([
    page.waitForResponse(response => new URL(response.url()).pathname === batches && response.request().method() === 'POST'),
    dialog.getByRole('button', { name: '确认', exact: true }).click(),
  ])
  const { code, data } = await receipt.json()
  assert.equal(code, 200)
  assert.equal(data.inputBatchKey, inputKey)
  assert.equal(data.totalAmount, '3000.00')
  await page.getByRole('row').filter({ hasText: resultKey }).waitFor()
  await page.screenshot({ path: directory + '/payroll-input-workspace.png', fullPage: true })
} finally {
  await browser.close()
}

const imported = (await api(batches)).find(batch => batch.batchKey === resultKey)
assert.equal(imported.inputBatchKey, inputKey)
assert.equal(imported.inputSourceSha256, frozen.summary.sourceSha256)
assert.equal(imported.totalAmount, '3000.00')
assert.equal(imported.approvedNetAmount, '3000.00')
assert.equal(imported.lineCount, 1)
const replay = await api(batches, { body: returned })
assert.equal(replay.id, imported.id)
const approved = await api(batches + '/' + imported.id + '/approve', { body: {} })
assert.equal(approved.status, 'APPROVED')
await api(batches, { body: { ...returned, lines: [{ employeeNo, amount: '3001.00' }] }, expected: 409 })
save('payroll-input-proof.json', {
  legalEntityCode, period, attendance, employee, input: frozen, approved,
  authorization: 403, stale: 409, duplicateEmployee: 409, modifiedApprovedResult: 409, panelId: panel.id, up,
})
console.log('隔离工资输入已封存和下载，考勤 ' + employee.workedHours + ' 小时、批准休假 '
  + employee.approvedLeaveDays.ANNUAL + ' 天，受权回传合计 ' + approved.totalAmount + '，已批准并保留原摘要')
