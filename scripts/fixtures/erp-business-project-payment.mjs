import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, renameSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B06-S03'
const directory = '/evidence/v1.0/WP-B06/S03/business'
const origin = 'http://omni-frontend:3000'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
const statePath = directory + '/project-payment-checkpoint.json'
const bankAccountCode = '1002'
const paymentDate = '2026-11-21'
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))
const actors = JSON.parse(readFileSync(directory + '/approval-actors.json', 'utf8'))
const state = existsSync(statePath) ? JSON.parse(readFileSync(statePath, 'utf8')) : { advance: {}, reimbursement: {} }

function save(path, value) {
  writeFileSync(path + '.next', JSON.stringify(value, null, 2) + '\n', { mode: 0o600 })
  renameSync(path + '.next', path)
}

function record(path, method, actor, status, result, trace) {
  appendFileSync(directory + '/project-payment-http.jsonl', JSON.stringify({
    at: new Date().toISOString(), method, path, actor, status, code: result.code, trace,
  }) + '\n', { mode: 0o600 })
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
      traceparent: `00-${trace}-${randomBytes(8).toString('hex')}-01`,
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(25000),
  })
  const result = await response.json().catch(() => ({ code: response.status }))
  record(path, method, actor, response.status, result, trace)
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

async function approve(processId, read, accepted) {
  assert.ok(processId)
  let completed = false
  return until('Finance 接收人审后的 Workflow 回执 ' + processId, async () => {
    const current = await read()
    if (accepted(current) || completed) return current
    const { records } = await api('/api/workflow/task/todo?page=1&size=30', { actor: 'approver' })
    const task = records.find(row => row.processInstanceId === processId)
    if (task) {
      await api(`/api/workflow/approval/${task.taskId}/complete`, { actor: 'approver', body: { approved: true } })
      completed = true
    }
    return current
  }, accepted)
}

const projectsPath = '/api/project/projects'
const existing = (await api(projectsPath)).find(row => row.projectCode === scope)
const project = existing ?? await api(projectsPath, { body: {
  projectCode: scope, projectName: '项目借支与报销联验', legalEntityCode: 'LE-PILOT-01',
  startDate: '2026-11-01', currencyCode: 'CNY', requestId: `${scope}-PROJECT`,
} })
assert.equal(project.legalEntityCode, 'LE-PILOT-01')
assert.equal(project.currencyCode, 'CNY')
for (const name of ['applicant', 'approver', 'cashier']) {
  await api(`${projectsPath}/${project.id}/members`, { body: { userId: actors[name].id } })
}
const paymentsPath = `/api/finance/project-payments?projectId=${project.id}`
await api(paymentsPath, { actor: 'outside', expected: 403 })
const payments = (actor = 'cashier') => api(paymentsPath, { actor })

async function confirmInBrowser(row, path, execution, checkpoint) {
  const browser = await chromium.launch({
    executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
  })
  let page
  try {
    const context = await browser.newContext({ viewport: { width: 1536, height: 960 }, locale: 'zh-CN' })
    await context.addInitScript(({ host, token }) => {
      if (location.origin !== host) return
      localStorage.setItem('token', token)
      localStorage.setItem('username', 'erp_b06_cashier')
      localStorage.setItem('omni-lang', 'zh-CN')
    }, { host: origin, token: tokens.cashier })
    page = await context.newPage()
    page.setDefaultTimeout(20000)
    await page.goto(origin + '/admin/finance/project-finance', { waitUntil: 'domcontentloaded' })
    const entry = page.getByRole('row').filter({ hasText: row.reimbursementNo })
    await entry.waitFor()
    assert.equal(await page.getByRole('button', { name: '报销申请', exact: true }).isVisible(), false)
    if (checkpoint.execution?.actionId && await entry.getByText('已付款', { exact: true }).isVisible()) {
      checkpoint.browser = true
    } else {
      await entry.getByText('已批准待付款', { exact: true }).waitFor()
      await entry.getByRole('button', { name: '确认付款' }).click()
      const dialog = page.getByRole('dialog', { name: '确认付款' })
      assert.equal(await dialog.getByLabel('银行科目编码').inputValue(), bankAccountCode)
      await dialog.getByLabel('回单或凭证号').fill(execution.paymentRef)
      const date = dialog.getByLabel('付款日期')
      await date.fill(paymentDate)
      await date.press('Tab')
      const requested = page.waitForResponse(response =>
        new URL(response.url()).pathname === path && response.request().method() === 'POST')
      page.on('request', request => {
        if (new URL(request.url()).pathname !== path || request.method() !== 'POST') return
        checkpoint.execution = request.postDataJSON()
        save(statePath, state)
      })
      await dialog.getByRole('button', { name: '确认付款', exact: true }).click()
      const response = await requested
      const result = await response.json()
      record(path, 'POST', 'cashier-browser', response.status(), result, response.headers()['x-trace-id'])
      assert.equal(result.code, 200, result.message ?? '报销净额出纳确认')
      const { actionId, ...submitted } = checkpoint.execution
      assert.ok(actionId)
      const { actionId: expectedId, ...expected } = execution
      assert.ok(expectedId)
      assert.deepEqual(submitted, expected)
      checkpoint.browser = true
    }
    await entry.getByText('已付款', { exact: true }).waitFor()
    await page.screenshot({ path: directory + '/project-payment-confirmed.png' })
    save(statePath, state)
  } catch (error) {
    if (page) save(directory + '/project-payment-browser-error.json', {
      path: new URL(page.url()).pathname,
      tabs: await page.getByRole('tab').allTextContents().catch(() => []), error: String(error.message),
    })
    throw error
  } finally {
    await browser.close()
  }
}

async function pay(kind, suffix, amount, body) {
  const sourcePath = `/api/finance/project-${kind === 'advance' ? 'advances' : 'reimbursements'}`
  const source = await api(sourcePath, { actor: 'applicant', body: {
    actionId: `${scope}-${suffix}`, projectId: project.id, ...body,
  } })
  assert.equal(typeof source.id, 'string')
  assert.equal(source.projectId, project.id)
  const read = async () => (await api(`${sourcePath}?projectId=${project.id}`, { actor: 'cashier' })).find(row => row.id === source.id)
  const payment = async () => (await payments()).find(row => row.documentId === source.id)
  const path = `${sourcePath}/${source.id}/pay`
  const confirm = (actor, input, expected = 200) => api(path, { actor, body: input, expected })
  const checkpoint = state[kind]
  const execution = { actionId: `${scope}-${suffix}-EXECUTE`, bankAccountCode,
    paymentRef: `${scope}-${suffix}-BANK`, paymentDate, amount }
  const submit = (input, expected = 200) => api(`${sourcePath}/${source.id}/payment-approval`, {
    actor: 'applicant', body: input, expected,
  })
  const ready = await approve(source.approvalRef, read, row => ['APPROVED', 'PAID', 'WRITTEN_OFF'].includes(row.status))
  if (!(await payment())) {
    await confirm('cashier', execution, 409)
    checkpoint.beforeApproval = true
    save(statePath, state)
  }
  const current = await payment()
  const frozenInput = { actionId: `${scope}-${suffix}-APPROVAL`,
    version: current?.approval.documentVersion ?? ready.version, bankAccountCode }
  const frozen = await submit(frozenInput)
  assert.equal(frozen.amount, amount)
  assert.equal(frozen.businessApprovalRef, source.approvalRef)
  assert.ok(frozen.approval.processInstanceId, frozen.status)
  assert.notEqual(frozen.approval.processInstanceId, source.approvalRef)
  assert.equal((await submit(frozenInput)).approval.requestId, frozen.approval.requestId)
  await submit({ ...frozenInput, bankAccountCode: '1001' }, 409)
  if (['PENDING_APPROVAL', 'START_FAILED'].includes(frozen.status)) {
    await confirm('cashier', execution, 409)
    assert.equal((await payment()).cashVoucherId, null)
    checkpoint.pending = true
    save(statePath, state)
  }
  const authorized = await approve(frozen.approval.processInstanceId, payment,
    row => ['APPROVED', 'CONFIRMED'].includes(row.status))
  assert.equal(authorized.approval.decisionUserId, actors.approver.id)
  assert.equal(authorized.applicantUserId, actors.applicant.id)
  if (authorized.status === 'APPROVED') {
    for (const actor of ['applicant', 'approver', 'outside']) await confirm(actor, execution, 403)
    await confirm('cashier', { ...execution, amount: '401.00' }, 409)
    assert.equal((await payment()).bankOutflowId, null)
    checkpoint.executionDenials = true
    save(statePath, state)
  }
  if (kind === 'reimbursement') {
    await confirmInBrowser(ready, path, execution, checkpoint)
  } else {
    checkpoint.execution = execution
    save(statePath, state)
    await confirm('cashier', execution)
  }
  const confirmed = await payment()
  assert.equal(confirmed.status, 'CONFIRMED')
  assert.equal(confirmed.cashierUserId, actors.cashier.id)
  assert.equal(confirmed.paymentRef, execution.paymentRef)
  const replay = await confirm('cashier', checkpoint.execution)
  assert.equal(kind === 'advance' ? replay.voucherId : replay.cashVoucherId, confirmed.cashVoucherId)
  await confirm('cashier', { ...checkpoint.execution, paymentRef: `${scope}-OTHER` }, 409)
  assert.ok(checkpoint.beforeApproval && checkpoint.pending && checkpoint.executionDenials)
  return { source: await read(), payment: confirmed, url: sourcePath }
}

async function voucher(id, type, lines) {
  const entry = await api(`/api/finance/voucher/${id}`)
  assert.equal(entry.postingType, type)
  assert.equal(entry.totalDebit, entry.totalCredit)
  assert.deepEqual(entry.lines.map(row => [row.accountCode, row.debit, row.credit]).sort(), lines)
  return entry
}

async function monitoring() {
  const headers = { Authorization: 'Basic ' + Buffer.from(
    process.env.GRAFANA_QUALITY_USER + ':' + process.env.GRAFANA_QUALITY_PASSWORD).toString('base64') }
  const get = async path => {
    const response = await fetch('http://grafana:3000' + path, { headers, signal: AbortSignal.timeout(15000) })
    assert.ok(response.ok, 'Grafana HTTP ' + response.status)
    return response.json()
  }
  const { dashboard } = await get('/api/dashboards/uid/omni-red')
  const panel = dashboard.panels.find(item => item.title === '项目借支与报销付款')
  assert.ok(panel)
  const read = async expression => (await get('/api/datasources/proxy/uid/' + panel.datasource.uid + '/api/v1/query?query='
    + encodeURIComponent(expression))).data.result
  const expected = ['project_advance', 'project_reimbursement'].flatMap(type => ['approved', 'confirmed'].map(status => `${type}:${status}`))
  const samples = await until('项目付款 Grafana 实际请求',
    () => read(`max_over_time((${panel.targets[0].expr})[30m:15s])`), series => expected.every(key => series.some(item =>
      `${item.metric.document_type}:${item.metric.state}` === key && Number(item.value[1]) >= 1)))
  assert.equal((await read('up{instance="omni-finance:19910"}'))[0]?.value[1], '1')
  return { uid: dashboard.uid, panelId: panel.id, up: 1, samples: Object.fromEntries(samples.map(
    item => [`${item.metric.document_type}:${item.metric.state}`, Number(item.value[1])])) }
}

const advance = await pay('advance', 'ADVANCE', '300.00', { amount: '300.00' })
const reimbursement = await pay('reimbursement', 'REIMBURSEMENT', '100.00', {
  amount: '400.00', advanceId: advance.source.id, writeOffAmount: '300.00',
})
assert.ok(state.reimbursement.browser)
const settled = (await api(`${advance.url}?projectId=${project.id}`, { actor: 'cashier' })).find(row => row.id === advance.source.id)
assert.equal(settled.status, 'WRITTEN_OFF')
assert.equal(settled.outstandingAmount, '0.00')
assert.equal(reimbursement.payment.advanceId, advance.source.id)
assert.equal(reimbursement.payment.writeOffAmount, '300.00')
assert.equal(reimbursement.payment.accrualVoucherId, reimbursement.source.voucherId)
const advanceVoucher = await voucher(advance.payment.cashVoucherId, 'PROJECT_ADVANCE',
  [['1002', '0.00', '300.00'], ['1222', '300.00', '0.00']])
const accrual = await voucher(reimbursement.payment.accrualVoucherId, 'PROJECT_REIMBURSEMENT',
  [['1222', '0.00', '300.00'], ['2211', '0.00', '100.00'], ['6601', '400.00', '0.00']])
const cash = await voucher(reimbursement.payment.cashVoucherId, 'PROJECT_REIMBURSEMENT_PAYMENT',
  [['1002', '0.00', '100.00'], ['2211', '100.00', '0.00']])
for (const [entry, result] of [[advanceVoucher, advance], [cash, reimbursement]]) {
  assert.ok(entry.lines.every(row => row.sourceDocumentId === result.source.id && row.sourceLineId === result.payment.id))
}
assert.equal((await payments()).length, 2)
const result = { projectId: project.id, advance: advance.payment, advanceBalance: settled.outstandingAmount,
  reimbursement: reimbursement.payment, accrualVoucherId: accrual.id, monitoring: await monitoring() }
save(directory + '/project-payment-summary.json', result)
console.log('项目核准、核销、三岗、现金凭证和 Grafana 已核对', JSON.stringify(result))
