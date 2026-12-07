import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, renameSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B06-S02'
const directory = '/evidence/v1.0/WP-B06/S02/business'
const origin = 'http://omni-frontend:3000'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))
const actors = JSON.parse(readFileSync(directory + '/approval-actors.json', 'utf8'))
const receipt = JSON.parse(readFileSync(directory + '/invoice-source.json', 'utf8'))
const stateFile = directory + '/supplier-payment-checkpoint.json'
const state = existsSync(stateFile) ? JSON.parse(readFileSync(stateFile, 'utf8')) : {}
const paymentUrl = '/api/finance/payment'
const execution = { bankAccountCode: '1002', referenceNo: scope + '-BANK-CONTROL', paymentDate: receipt.period + '-21' }

function save(file, value) {
  writeFileSync(file + '.next', JSON.stringify(value, null, 2) + '\n', { mode: 0o600 })
  renameSync(file + '.next', file)
}

function record(path, method, actor, response, result, trace) {
  appendFileSync(directory + '/supplier-payment-http.jsonl', JSON.stringify({
    at: new Date().toISOString(), method, path, actor, status: response.status, code: result.code, trace,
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
  record(path, method, actor, response, result, trace)
  assert.equal(result.code, expected, `${method} ${path} ${actor}: ${result.message ?? response.status}`)
  return result.data
}

async function until(label, read, accept) {
  const deadline = Date.now() + 120000
  do {
    const result = await read()
    if (accept(result)) return result
    await delay(2500)
  } while (Date.now() < deadline)
  throw new Error(label + ' 超时')
}

async function confirmInBrowser(payment) {
  const browser = await chromium.launch({
    executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
  })
  let page
  try {
    const context = await browser.newContext({ viewport: { width: 1440, height: 950 }, locale: 'zh-CN' })
    await context.addInitScript(({ origin, token }) => {
      if (location.origin !== origin) return
      localStorage.setItem('token', token)
      localStorage.setItem('username', 'erp_b06_cashier')
      localStorage.setItem('omni-lang', 'zh-CN')
    }, { origin, token: tokens.cashier })
    page = await context.newPage()
    page.setDefaultTimeout(20000)
    await page.goto(origin + '/admin/finance/supplier-payment', { waitUntil: 'domcontentloaded' })
    const createDraft = page.getByRole('button', { name: '新建付款草稿' })
    assert.equal(await createDraft.isVisible(), false)
    const row = page.getByRole('row').filter({ hasText: payment.paymentNo })
    if (payment.status === 'APPROVED') {
      await row.getByText('已批准待付款', { exact: true }).waitFor()
      await row.getByRole('button', { name: '确认付款' }).click()
      const dialog = page.getByRole('dialog', { name: '确认付款' })
      assert.equal(await dialog.getByLabel('银行科目编码').inputValue(), execution.bankAccountCode)
      await dialog.getByLabel('回单或凭证号').fill(execution.referenceNo)
      const date = dialog.getByLabel('付款日期')
      await date.fill(execution.paymentDate)
      await date.press('Tab')
      const path = `${paymentUrl}/${payment.id}/confirm`
      const requested = page.waitForResponse(response => new URL(response.url()).pathname === path && response.request().method() === 'POST')
      await dialog.getByRole('button', { name: '确认付款', exact: true }).click()
      const response = await requested
      const result = await response.json()
      record(path, 'POST', 'cashier-browser', { status: response.status() }, result, response.headers()['x-trace-id'])
      assert.equal(result.code, 200, result.message ?? '出纳确认')
      assert.deepEqual(response.request().postDataJSON(), execution)
      state.browserExecution = { paymentId: payment.id, voucherId: result.data.voucherId }
      save(stateFile, state)
    }
    await row.getByText('已付款', { exact: true }).waitFor()
    await page.screenshot({ path: directory + '/supplier-payment-confirmed.png' })
  } catch (error) {
    if (page) {
      save(directory + '/supplier-payment-browser-error.json', {
        path: new URL(page.url()).pathname,
        tabs: await page.getByRole('tab').allTextContents().catch(() => []),
        error: String(error.message),
      })
    }
    throw error
  } finally {
    await browser.close()
  }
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
  const panel = dashboard.panels.find(item => item.title === '供应商付款审批与执行')
  assert.ok(panel)
  const read = async expr => (await get('/api/datasources/proxy/uid/' + panel.datasource.uid + '/api/v1/query?query='
    + encodeURIComponent(expr))).data.result
  // 连续验收跨越服务原位重启，复用同一验收窗口已抓取的状态样本。
  const samples = await until('Finance 付款状态看板', () => read(`max_over_time((${panel.targets[0].expr})[30m:15s])`), series =>
    ['approved', 'confirmed'].every(status => series.some(item =>
      item.metric.state === status && Number(item.value[1]) >= 1)))
  const up = await read('up{instance="omni-finance:19910"}')
  assert.equal(up[0]?.value[1], '1')
  return { uid: dashboard.uid, panelId: panel.id, up: 1, samples: Object.fromEntries(samples.map(
    item => [item.metric.state, Number(item.value[1])])) }
}

const invoice = await api('/api/finance/supplier-invoice', { body: {
  requestId: scope + '-INVOICE', poId: receipt.purchaseId, invoiceNo: scope + '-NET', invoiceDate: execution.paymentDate,
  lines: [{ poLineId: receipt.purchaseLineId, quantity: '6', unitPrice: '100.00' }],
} })
assert.equal(invoice.status, 'MATCHED')
assert.equal(invoice.totalAmount, '600.00')
assert.ok(invoice.voucherId)
const payable = async () => (await api('/api/finance/ap/list')).find(row => row.invoiceId === invoice.id)
const payment = await api(paymentUrl, { actor: 'applicant', body: {
  requestId: scope + '-PAYMENT', invoiceId: invoice.id, amount: '600.00',
} })
const path = `${paymentUrl}/${payment.id}`
const submit = (body, expected = 200) => api(path + '/submit', { actor: 'applicant', body, expected })
const readPayment = () => api(path, { actor: 'cashier' })
const outflows = async () => (await api('/api/finance/bank-outflow/list', { actor: 'cashier' }))
  .filter(row => row.paymentId === payment.id)

if (payment.status === 'APPLIED') {
  assert.equal((await payable()).outstandingAmount, '600.00')
  assert.equal((await outflows()).length, 0)
  await api(path + '/confirm', { body: execution, actor: 'cashier', expected: 409 })
  state.draftDenial = true
  save(stateFile, state)
}
const approval = await submit({
  actionId: scope + '-SUBMIT', version: payment.approval?.documentVersion ?? payment.version,
  bankAccountCode: execution.bankAccountCode,
})
assert.equal(approval.approval.actionId, scope + '-SUBMIT')
assert.ok(approval.approval.processInstanceId, `流程状态 ${approval.status}`)
assert.equal(approval.amount, '600.00')
const replay = await submit({ actionId: approval.approval.actionId, version: approval.approval.documentVersion,
  bankAccountCode: execution.bankAccountCode })
assert.equal(replay.approval.processInstanceId, approval.approval.processInstanceId)
assert.equal(replay.approval.requestId, approval.approval.requestId)
await submit({ actionId: approval.approval.actionId, version: approval.approval.documentVersion, bankAccountCode: '1001' }, 409)

if (approval.status === 'PENDING_APPROVAL') {
  await api(path + '/confirm', { body: execution, actor: 'cashier', expected: 409 })
  assert.equal((await payable()).outstandingAmount, '600.00')
  assert.equal((await outflows()).length, 0)
  state.pendingDenial = true
  save(stateFile, state)
  const tasks = await until('独立审批人待办', async () => (await api('/api/workflow/task/todo?page=1&size=20', { actor: 'approver' })).records,
    rows => rows.some(row => row.processInstanceId === approval.approval.processInstanceId))
  const task = tasks.find(row => row.processInstanceId === approval.approval.processInstanceId)
  await api(`/api/workflow/approval/${task.taskId}/complete`, { actor: 'approver', body: { approved: true } })
}
const authorized = await until('Finance 收到实际审批回执', readPayment, row => ['APPROVED', 'CONFIRMED'].includes(row.status))
assert.equal(authorized.approval.decisionUserId, actors.approver.id)
assert.equal(authorized.applicantUserId, actors.applicant.id)
assert.equal(authorized.bankAccountCode, execution.bankAccountCode)
if (authorized.status === 'APPROVED') {
  for (const actor of ['applicant', 'approver', 'outside']) {
    await api(path + '/confirm', { body: execution, actor, expected: 403 })
  }
  await api(path + '/confirm', { body: { ...execution, bankAccountCode: '1001' }, actor: 'cashier', expected: 409 })
  assert.equal((await payable()).outstandingAmount, '600.00')
  assert.equal((await outflows()).length, 0)
  state.executionDenials = true
  save(stateFile, state)
}

await confirmInBrowser(authorized)
assert.equal(state.browserExecution?.paymentId, payment.id)
const confirmed = await readPayment()
assert.equal(confirmed.cashierUserId, actors.cashier.id)
assert.equal(confirmed.referenceNo, execution.referenceNo)
assert.equal(confirmed.voucherId, state.browserExecution.voucherId)
const confirmedReplay = await api(path + '/confirm', { body: execution, actor: 'cashier' })
assert.equal(confirmedReplay.voucherId, confirmed.voucherId)
assert.equal(confirmedReplay.bankOutflowId, confirmed.bankOutflowId)
await api(path + '/confirm', { body: { ...execution, referenceNo: scope + '-OTHER' }, actor: 'cashier', expected: 409 })

assert.ok(state.draftDenial && state.pendingDenial && state.executionDenials)
const ap = await payable()
assert.equal(ap.outstandingAmount, '0.00')
assert.equal(ap.paidAmount, '600.00')
const cash = await outflows()
assert.equal(cash.length, 1)
assert.equal(cash[0].id, confirmed.bankOutflowId)
assert.equal(cash[0].voucherId, confirmed.voucherId)
assert.equal(cash[0].amount, '600.00')
const voucher = await api('/api/finance/voucher/' + confirmed.voucherId)
assert.equal(voucher.postingType, 'SUPPLIER_PAYMENT')
assert.equal(voucher.totalDebit, '600.00')
assert.equal(voucher.totalCredit, '600.00')
assert.deepEqual(voucher.lines.map(line => [line.accountCode, line.debit, line.credit]).sort(),
  [['1002', '0.00', '600.00'], ['2202', '600.00', '0.00']])
assert.ok(voucher.lines.every(line => line.sourceDocumentId === payment.id && line.sourceLineId === invoice.id))
const summary = { receipt, invoiceId: invoice.id, invoiceVoucherId: invoice.voucherId, confirmed,
  cash: cash[0], voucher, ap, monitoring: await monitoring() }
save(directory + '/supplier-payment-summary.json', summary)
console.log('供应商付款审批、独立出纳、应付核销和 Grafana 已核对', JSON.stringify(summary))
