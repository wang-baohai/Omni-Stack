import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

const scope = 'ERP-B11-S02-SUBLEDGER-OPENING'
const directory = '/evidence/v1.0/WP-B11/S02/business'
const origin = 'http://omni-frontend:3000'
const route = '/api/finance/opening/subledger'
const reader = 'erp_b11_opening_reader'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
const customer = process.env.ERP_OPENING_CUSTOMER
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
assert.match(customer ?? '', /^[1-9][0-9]*$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))
const stamp = tokenPath.split('/').at(-1).slice(7, -5)
const requests = []

async function api(path, { body, actor = 'pilot', expected = 200, httpStatus } = {}) {
  assert.ok(tokens[actor])
  const method = body === undefined ? 'GET' : 'POST'
  const trace = randomBytes(16).toString('hex')
  const response = await fetch(origin + path, { method, headers: {
    Authorization: 'Bearer ' + tokens[actor],
    ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    traceparent: `00-${trace}-${randomBytes(8).toString('hex')}-01`,
  }, body: body === undefined ? undefined : JSON.stringify(body), signal: AbortSignal.timeout(30000) })
  const result = await response.json().catch(() => ({ code: response.status }))
  requests.push({ path, method, actor, status: response.status, code: result.code, trace: response.headers.get('x-trace-id') ?? trace })
  if (httpStatus !== undefined) assert.equal(response.status, httpStatus)
  assert.equal(result.code, expected, `${method} ${path}: ${result.message ?? response.status}`)
  return result.data
}

async function until(name, read, pass) {
  const deadline = Date.now() + 100000
  do {
    const actual = await read()
    if (pass(actual)) return actual
    await delay(2500)
  } while (Date.now() < deadline)
  assert.fail(name + '未在等待窗口内就绪')
}

if (process.argv[2] === 'setup') {
  const { records } = await api('/api/auth/user/list?page=1&size=100')
  if (!records.some(row => row.username === reader)) {
    await api('/api/auth/user', { body: { tenantId: 1, username: reader, password: 'B11!' + randomBytes(18).toString('hex') } })
  }
  console.log('往来期初普通岗位已就绪')
  process.exit(0)
}
assert.equal(process.argv[2], 'verify')
const actors = JSON.parse(readFileSync(directory + '/approval-actors.json', 'utf8'))

const openingDate = '2026-11-01'
const glCommand = { batchKey: scope, openingDate, memo: '隔离试点旧账未清',
  lines: [{ accountCode: '1122', debit: '70.00' }, { accountCode: '2202', credit: '60.00' },
    { accountCode: '4001', credit: '10.00' }] }
const receivables = [
  { sourceDocumentId: 'LEGACY-AR-01', invoiceNo: 'LEGACY-SI-31', partnerId: customer, invoiceDate: '2026-10-01',
    dueDate: '2026-10-23', originalAmount: '80.00', settledAmount: '30.00', settlementRef: 'LEGACY-RECEIPT-11' },
  { sourceDocumentId: 'LEGACY-AR-02', invoiceNo: 'LEGACY-SI-45', partnerId: customer, invoiceDate: '2026-10-20',
    dueDate: '2026-11-04', originalAmount: '20.00', settledAmount: '0' },
]
const payables = [
  { sourceDocumentId: 'LEGACY-AP-01', invoiceNo: 'LEGACY-PI-63', partnerId: '1', invoiceDate: '2026-10-05',
    dueDate: '2026-11-15', originalAmount: '100.00', settledAmount: '40.00', settlementRef: 'LEGACY-PAYMENT-05' },
]
const command = { batchKey: scope, sourceSystem: 'LEGACY-TRADE', receivables, payables }
const receiptUrl = `${route}?batchKey=${scope}`
const reconcile = async (period = '2026-11') => Object.fromEntries(
  (await api('/api/finance/report/reconciliation?periodCode=' + period)).items
    .filter(row => ['AR_CONTROL', 'AP_CONTROL'].includes(row.name)).map(row => [row.name, row]))
const verifyControl = (value, code, amount) => assert.deepEqual(
  [value[code].status, value[code].glAmount, value[code].subledgerAmount, value[code].difference],
  ['OK', amount, amount, '0.00'])
const proof = { scope, requests }

async function monitoring(importTrace) {
  const grafana = 'http://grafana:3000/api/datasources/proxy/uid/omni-prometheus/api/v1/query?query='
  const authorization = 'Basic ' + Buffer.from(`${process.env.GRAFANA_QUALITY_USER}:${process.env.GRAFANA_QUALITY_PASSWORD}`).toString('base64')
  const series = async query => {
    const response = await fetch(grafana + encodeURIComponent(query), {
      headers: { authorization }, signal: AbortSignal.timeout(15000),
    })
    assert.ok(response.ok, `Grafana HTTP ${response.status}`)
    const result = await response.json()
    assert.equal(result.status, 'success')
    return result.data.result
  }
  const trace = async () => {
    const response = await fetch('http://tempo:3200/api/traces/' + importTrace, { signal: AbortSignal.timeout(15000) })
    const actual = response.ok ? await response.json() : {}
    return [...new Set((actual.batches ?? actual.resourceSpans ?? []).flatMap(row => (row.resource?.attributes ?? [])
      .filter(attribute => attribute.key === 'service.name').map(attribute => attribute.value.stringValue)))].sort()
  }
  return until('往来期初监控', async () => {
    const [up, traffic, traced] = await Promise.all([
      series('up{job="omni-platform",instance=~"omni-(finance|master|srm):[0-9]+"}'),
      series('http_server_requests_seconds_count{job="omni-platform",method="POST",uri="/api/finance/opening/subledger"}'),
      trace(),
    ])
    return { up, traffic, importTrace, traced }
  }, value => value.up.filter(row => Number(row.value[1]) === 1).length === 3
    && value.traffic.some(row => Number(row.value[1]) > 0)
    && ['omni-gateway', 'omni-finance', 'omni-master', 'omni-srm'].every(name => value.traced.includes(name)))
}

try {
  const gl = await api('/api/finance/opening/import', { body: glCommand })
  const initial = await api(receiptUrl)
  await api(route, { body: command, actor: 'reader', expected: 403, httpStatus: 403 })
  await api(receiptUrl, { actor: 'reader', expected: 403, httpStatus: 403 })
  const checkpoint = directory + '/subledger-opening-import-trace.txt'
  if (initial.status === 'PENDING') {
    const missing = await reconcile()
    proof.missingSubledger = missing
    assert.ok(Object.values(missing).every(row => row.status === 'BLOCKED' && row.detail.includes(scope)))
    await api(route, { body: { ...command, payables: [{ ...payables[0], settledAmount: '40.01' }] }, expected: 409 })
    await api(route, { body: { ...command, payables: [{ ...payables[0], partnerId: '99999999' }] }, expected: 409 })
    await api(route, { body: { ...command, receivables: [receivables[0], {
      ...receivables[1], invoiceNo: receivables[0].invoiceNo,
    }] }, expected: 409 })
    assert.equal((await api(receiptUrl)).status, 'PENDING')
    assert.deepEqual(await reconcile(), missing)
    proof.failedImportPreservesOpening = true
  }
  const accepted = await api(route, { body: command })
  if (initial.status === 'PENDING') {
    writeFileSync(checkpoint, requests.at(-1).trace, { mode: 0o600 })
  }
  assert.deepEqual([accepted.status, accepted.voucherId, accepted.openingDate, accepted.currencyCode,
    accepted.arControlAmount, accepted.apControlAmount], ['MATCHED', gl.voucherId, openingDate, 'CNY', '70.00', '60.00'])
  assert.deepEqual(accepted.items.map(row => [row.side, row.sourceDocumentId, row.outstandingAmount]),
    [['AP', 'LEGACY-AP-01', '60.00'], ['AR', 'LEGACY-AR-01', '50.00'], ['AR', 'LEGACY-AR-02', '20.00']])
  assert.deepEqual(await api(receiptUrl), accepted)
  const reordered = [...receivables].reverse().map(row => ({ ...row, originalAmount: String(Number(row.originalAmount)) }))
  assert.deepEqual(await api(route, { body: { ...command, receivables: reordered } }), accepted)
  await api(route, { body: { ...command, sourceSystem: 'OTHER-TRADE' }, expected: 409 })
  await api(`/api/finance/voucher/${gl.voucherId}/reverse`, {
    body: { actionId: scope + '-REVERSE', reason: '隔离验收核对原凭证的往来依赖' }, expected: 409,
  })
  if (initial.status === 'PENDING') {
    const controls = await reconcile()
    verifyControl(controls, 'AR_CONTROL', '70.00')
    verifyControl(controls, 'AP_CONTROL', '60.00')
    proof.initialReconciled = controls
  }
  proof.accepted = accepted
  const ap = accepted.items.find(row => row.side === 'AP')
  const ar = accepted.items.filter(row => row.side === 'AR')
  const receive = { requestId: scope + '-RECEIPT', partnerId: customer, amount: '25.00', bankAccountCode: '1002',
    receiptDate: '2026-11-03', referenceNo: scope + '-IN' }
  await api('/api/finance/ar/receive', { body: { ...receive, receiptDate: '2026-10-31', requestId: scope + '-EARLY-RC' }, expected: 409 })
  const received = await api('/api/finance/ar/receive', { body: receive })
  assert.equal((await api('/api/finance/ar/receive', { body: receive })).voucherId, received.voucherId)
  const arBalances = (await api('/api/finance/ar/balances?partnerId=' + customer))
    .filter(row => ar.some(item => item.balanceId === row.id))
  assert.equal(arBalances.reduce((sum, row) => sum + Number(row.outstandingAmount), 0), 45)

  const paymentUrl = '/api/finance/payment'
  const payment = await api(paymentUrl, { actor: 'applicant', body: {
    requestId: scope + '-PAYMENT', invoiceId: ap.invoiceId, amount: '15.00',
  } })
  const paymentPath = `${paymentUrl}/${payment.id}`
  const execution = { bankAccountCode: '1002', referenceNo: scope + '-OUT', paymentDate: '2026-11-04' }
  if (payment.status === 'APPLIED') {
    await api(paymentPath + '/submit', { actor: 'applicant', body: {
      actionId: scope + '-SUBMIT', version: payment.version, bankAccountCode: execution.bankAccountCode,
    } })
  }
  const readPayment = () => api(paymentPath, { actor: 'cashier' })
  const awaiting = await readPayment()
  if (awaiting.status === 'PENDING_APPROVAL') {
    const todo = await until('独立审批人待办',
      async () => (await api('/api/workflow/task/todo?page=1&size=20', { actor: 'approver' })).records,
      tasks => tasks.some(task => task.processInstanceId === awaiting.approval.processInstanceId))
    const task = todo.find(row => row.processInstanceId === awaiting.approval.processInstanceId)
    await api(`/api/workflow/approval/${task.taskId}/complete`, { actor: 'approver', body: { approved: true } })
  }
  const authorized = await until('付款审批', readPayment, row => ['APPROVED', 'CONFIRMED'].includes(row.status))
  assert.equal(authorized.approval.decisionUserId, actors.approver.id)
  assert.equal(authorized.applicantUserId, actors.applicant.id)
  await api(paymentPath + '/confirm', { actor: 'cashier', body: { ...execution, paymentDate: '2026-10-31' }, expected: 409 })
  const paid = await api(paymentPath + '/confirm', { actor: 'cashier', body: execution })
  assert.equal(paid.cashierUserId, actors.cashier.id)
  assert.equal((await api(paymentPath + '/confirm', { actor: 'cashier', body: execution })).voucherId, paid.voucherId)
  const remaining = (await api('/api/finance/ap/list')).find(row => row.id === ap.balanceId)
  assert.deepEqual([remaining.originalAmount, remaining.paidAmount, remaining.outstandingAmount], ['60.00', '15.00', '45.00'])

  const final = await reconcile()
  verifyControl(final, 'AR_CONTROL', '45.00')
  verifyControl(final, 'AP_CONTROL', '45.00')
  const lastMonth = await reconcile('2026-10')
  verifyControl(lastMonth, 'AR_CONTROL', '0.00')
  verifyControl(lastMonth, 'AP_CONTROL', '0.00')
  assert.deepEqual(await api(receiptUrl), accepted)
  proof.movements = { received, paid, arBalances, remaining }
  proof.controls = { final, lastMonth }
  const importTrace = readFileSync(checkpoint, 'utf8').trim()
  assert.match(importTrace, /^[0-9a-f]{32}$/)
  proof.monitoring = await monitoring(importTrace)
  proof.passed = true
  console.log('未清往来、旧账抵销依据、收付核销、期间控制额和观测已核对')
} finally {
  writeFileSync(`${directory}/subledger-opening-${stamp}.json`, JSON.stringify(proof, null, 2) + '\n', { mode: 0o600 })
}
