import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B10-S03'
const directory = '/evidence/v1.0/WP-B10/S03/business'
const origin = 'http://omni-frontend:3000'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
const mode = process.argv[2]
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.ok(['draft', 'approval', 'locked', 'payment'].includes(mode))
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))
const actors = JSON.parse(readFileSync(directory + '/approval-actors.json', 'utf8'))
const entity = 'LE-PILOT-01'
const batchKey = scope + '-BATCH'
const employees = '/api/hr/employees'
const batches = '/api/hr/payroll-batches'
const payments = '/api/finance/payroll-payments'
const bankAccountCode = '1002'

function save(name, value) {
  writeFileSync(directory + '/' + name, JSON.stringify(value, null, 2) + '\n', { mode: 0o600 })
}

async function api(path, { body, actor = 'pilot', expected = 200 } = {}) {
  assert.ok(tokens[actor])
  const method = body === undefined ? 'GET' : 'POST'
  const trace = randomBytes(16).toString('hex')
  const response = await fetch(origin + path, {
    method,
    headers: {
      Authorization: 'Bearer ' + tokens[actor],
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      traceparent: `00-${trace}-${randomBytes(8).toString('hex')}-01`,
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(25000),
  })
  const result = await response.json().catch(() => ({ code: response.status }))
  appendFileSync(directory + '/payroll-payment-http.jsonl', JSON.stringify({
    at: new Date().toISOString(), method, path, actor, status: response.status, code: result.code, trace,
  }) + '\n', { mode: 0o600 })
  assert.equal(result.code, expected, `${method} ${path} ${actor}: ${result.message ?? response.status}`)
  return result.data
}

async function until(label, read, accept) {
  const deadline = Date.now() + 120000
  do {
    const result = await read()
    if (accept(result)) return result
    await delay(2200)
  } while (Date.now() < deadline)
  throw new Error(label + ' 超时')
}

const employeeNo = scope + '-EMP'
if (!(await api(employees)).some(row => row.employeeNo === employeeNo)) {
  await api(employees, { body: {
    employeeNo, employeeName: '隔离验收员工', legalEntityCode: entity, departmentId: '100', hireDate: '2026-01-01',
  } })
}
const input = {
  batchKey, legalEntityCode: entity, period: '2026-11', currencyCode: 'CNY', approvalRef: scope + '-SAMPLE-APPROVAL',
  approvedNetAmount: '3000.00', lines: [{ employeeNo, amount: '3000.00' }],
}
if (mode === 'draft') await api(batches, { body: { ...input, legalEntityCode: 'LE-OUTSIDE-PAYROLL' }, expected: 409 })
const batch = await api(batches, { body: input })
assert.equal(batch.approvedNetAmount, '3000.00')
const hr = `${batches}/${batch.id}`
if (batch.status === 'IMPORTED') await api(hr + '/approve', { body: {} })
const originalAction = { actionId: scope + '-HANDOFF' }
const accrual = await api(hr + '/handoff', { body: originalAction })
assert.equal(accrual.status, 'POSTED')
const replay = await api(hr + '/handoff', { body: originalAction })
assert.equal(replay.voucherId, accrual.voucherId)
await api(batches, { body: { ...input, approvedNetAmount: '2999.99' }, expected: 409 })

const row = async () => (await api(`${payments}?legalEntityCode=${entity}`, { actor: 'cashier' }))
  .find(item => item.batchKey === batchKey)
const ready = await row()
assert.equal(ready.accrualVoucherId, accrual.voucherId)
assert.equal(ready.retainedAmount, '0.00')
const submit = `${payments}/${ready.id}/submit`
const confirm = `${payments}/${ready.id}/confirm`
const application = {
  actionId: scope + '-APPLY', bankAccountCode, version: ready.applicationVersion ?? ready.version,
}
if (mode === 'draft') {
  assert.equal(ready.status, 'READY')
  await api(submit, { actor: 'applicant', body: application, expected: 409 })
  const hrStatus = await api(hr + '/payment-status')
  assert.equal(hrStatus.status, 'READY')
  assert.equal(hrStatus.paymentVoucherId, null)
  save('payroll-draft-guard.json', { batchId: batch.id, accrualVoucherId: accrual.voucherId, status: ready.status, code: 409 })
  console.log('草案规则拒绝申请，保留原工资计提凭证')
  process.exit(0)
}

await api(`${payments}?legalEntityCode=${entity}`, { actor: 'outside', expected: 403 })
const execution = {
  actionId: scope + '-CASH', bankAccountCode, amount: '3000.00', paymentDate: '2026-11-21', referenceNo: scope + '-BANK',
}
if (mode === 'approval' && ['READY', 'PENDING_APPROVAL', 'START_FAILED'].includes(ready.status)) {
  await api(confirm, { actor: 'cashier', body: execution, expected: 409 })
  const frozen = await api(submit, { actor: 'applicant', body: application })
  assert.equal(frozen.status, 'PENDING_APPROVAL')
  assert.ok(frozen.processInstanceId, `固定付款流程启动结果 ${frozen.lastStartErrorCode}`)
  const again = await api(submit, { actor: 'applicant', body: application })
  assert.equal(again.requestId, frozen.requestId)
  let finishedTask = false
  await until('工资付款独立审批回执', async () => {
    const current = await row()
    if (current.status === 'APPROVED' || finishedTask) return current
    const { records } = await api('/api/workflow/task/todo?page=1&size=30', { actor: 'approver' })
    const task = records.find(item => item.processInstanceId === frozen.processInstanceId)
    if (task) {
      const action = `/api/workflow/approval/${task.taskId}/complete`
      await api(action, { actor: 'applicant', body: { approved: true }, expected: 403 })
      await api(action, { actor: 'approver', body: { approved: true } })
      finishedTask = true
    }
    return current
  }, item => item.status === 'APPROVED')
}
const approved = await row()
assert.ok(['APPROVED', 'CONFIRMED'].includes(approved.status))
assert.equal(approved.approverUserId, actors.approver.id)
if (mode === 'approval') {
  await api(confirm, { actor: 'applicant', body: execution, expected: 403 })
  await api(confirm, { actor: 'approver', body: execution, expected: 403 })
  await api(confirm, { actor: 'cashier', body: { ...execution, amount: '2999.99' }, expected: 409 })
  console.log('工资付款角色分离、固定流程和冻结金额已核对')
  process.exit(0)
}
if (mode === 'locked') {
  assert.equal(approved.status, 'APPROVED')
  await api(confirm, { actor: 'cashier', body: execution, expected: 409 })
  const rejected = await row()
  assert.equal(rejected.status, 'APPROVED')
  assert.equal(rejected.bankOutflowId, null)
  assert.equal(rejected.paymentVoucherId, null)
  save('payroll-locked.json', { id: approved.id, requestId: approved.requestId, status: rejected.status, code: 409 })
  console.log('锁期拒绝出账，原审批和动作可接续')
  process.exit(0)
}
const confirmed = await api(confirm, { actor: 'cashier', body: execution })
assert.equal(confirmed.status, 'CONFIRMED')
assert.equal(confirmed.cashierUserId, actors.cashier.id)
assert.ok(confirmed.bankOutflowId && confirmed.paymentVoucherId)
assert.equal((await api(confirm, { actor: 'cashier', body: execution })).paymentVoucherId, confirmed.paymentVoucherId)
await api(confirm, { actor: 'cashier', body: { ...execution, referenceNo: scope + '-OTHER' }, expected: 409 })
const hrStatus = await api(hr + '/payment-status')
assert.deepEqual(hrStatus, { batchKey, status: 'CONFIRMED', approvedNetAmount: '3000.00',
  accrualVoucherId: confirmed.accrualVoucherId, paymentVoucherId: confirmed.paymentVoucherId })

async function voucher(id, type, source, lines) {
  const record = await api(`/api/finance/voucher/${id}`)
  assert.equal(record.postingType, type)
  assert.equal(record.sourceActionId, source)
  assert.equal(record.totalDebit, '3000.00')
  assert.equal(record.totalDebit, record.totalCredit)
  assert.deepEqual(record.lines.map(item => [item.accountCode, item.debit, item.credit]).sort(), lines)
  return record.id
}
const source = `PAYROLL:${batchKey}`
const accrualId = await voucher(confirmed.accrualVoucherId, 'PAYROLL', source,
  [['2211', '0.00', '3000.00'], ['6601', '3000.00', '0.00']])
const paymentId = await voucher(confirmed.paymentVoucherId, 'PAYROLL_PAYMENT', source + ':PAY',
  [['1002', '0.00', '3000.00'], ['2211', '3000.00', '0.00']])
save('payroll-payment-posted.json', { batchId: batch.id, accrualId, paymentId, hrStatus, confirmed })

async function browserCheck() {
  const browser = await chromium.launch({
    executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
  })
  const open = async (actor, username, destination, tab) => {
    const context = await browser.newContext({ viewport: { width: 1536, height: 960 }, locale: 'zh-CN' })
    await context.addInitScript(({ host, token, username }) => {
      if (location.origin !== host) return
      localStorage.setItem('token', token)
      localStorage.setItem('username', username)
      localStorage.setItem('omni-lang', 'zh-CN')
    }, { host: origin, token: tokens[actor], username })
    const page = await context.newPage()
    page.setDefaultTimeout(20000)
    await page.goto(origin + destination, { waitUntil: 'domcontentloaded' })
    if (tab) await page.getByRole('tab', { name: tab, exact: true }).click()
    return { page, context, entry: page.getByRole('row').filter({ hasText: batchKey }) }
  }
  try {
    const finance = await open('cashier', 'erp_b10_pay_cashier', '/admin/finance/payroll-payment')
    await finance.entry.getByText('已确认付款', { exact: true }).waitFor()
    await finance.entry.getByText(paymentId, { exact: true }).waitFor()
    await finance.page.screenshot({ path: directory + '/payroll-finance.png' })
    await finance.context.close()
    const hrPage = await open('pilot', 'admin', '/admin/hr/payroll')
    await hrPage.entry.getByRole('button', { name: '付款状态' }).click()
    const dialog = hrPage.page.getByRole('dialog', { name: '付款状态' })
    await dialog.getByText('已确认付款', { exact: true }).waitFor()
    await dialog.getByText(paymentId, { exact: true }).waitFor()
    assert.equal(await dialog.getByText('结算账户编码').count(), 0)
    await hrPage.page.screenshot({ path: directory + '/payroll-hr-status.png' })
  } finally {
    await browser.close()
  }
}

async function observation() {
  const headers = { Authorization: 'Basic ' + Buffer.from(
    process.env.GRAFANA_QUALITY_USER + ':' + process.env.GRAFANA_QUALITY_PASSWORD).toString('base64') }
  const get = async path => {
    const response = await fetch('http://grafana:3000' + path, { headers, signal: AbortSignal.timeout(15000) })
    assert.ok(response.ok, 'Grafana HTTP ' + response.status)
    return response.json()
  }
  const { dashboard } = await get('/api/dashboards/uid/omni-red')
  const panel = dashboard.panels.find(item => item.title === '工资付款结果')
  assert.ok(panel)
  const series = async expression => (await get('/api/datasources/proxy/uid/' + panel.datasource.uid
    + '/api/v1/query?query=' + encodeURIComponent(expression))).data.result
  const samples = await until('Grafana 工资审批和付款真实数据',
    () => series(`max_over_time((${panel.targets[0].expr})[30m:15s])`), rows => ['approved', 'confirmed', 'execution_failed'].every(
      result => rows.some(item => item.metric.result === result && Number(item.value[1]) >= 1)))
  assert.equal((await series('up{instance="omni-finance:19910"}'))[0]?.value[1], '1')
  const query = `{service_name="omni-finance"} |= "工资付款状态确认" |= "batchId=${confirmed.id}"`
  const logs = await until('Loki 原批次审批和确认', async () => {
    const range = new URLSearchParams({ query, limit: '10', start: String((Date.now() - 1800000) / 1000) })
    const response = await fetch('http://loki:3100/loki/api/v1/query_range?' + range,
      { signal: AbortSignal.timeout(15000) })
    assert.ok(response.ok)
    return (await response.json()).data.result.flatMap(stream => stream.values.map(([, line]) => line))
  }, lines => ['APPROVED', 'CONFIRMED'].every(result => lines.some(line => line.includes(`result=${result}`))))
  return { dashboard: dashboard.uid, panel: panel.id, up: 1, samples: Object.fromEntries(samples.map(
    item => [item.metric.result, Number(item.value[1])])), logs }
}

await browserCheck()
const monitoring = await observation()
save('payroll-payment-observation.json', monitoring)
console.log('隔离工资计提及实发 3000.00 元，审批和出账可追溯。', JSON.stringify({ accrualId, paymentId,
  bankOutflowId: confirmed.bankOutflowId, requestId: confirmed.requestId, panel: monitoring.panel }))
