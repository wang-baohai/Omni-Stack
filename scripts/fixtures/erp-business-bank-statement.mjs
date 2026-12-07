import assert from 'node:assert/strict'
import { createHash, randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B07-S02'
const directory = '/evidence/v1.0/WP-B07/S02/business'
const origin = 'http://omni-frontend:3000'
const bank = '/api/finance/bank'
const entity = 'LE-PILOT-01'
const period = '2026-11'
const accountCode = '1002'
const accountReference = 'PILOT-ACCOUNT-***0421'
const approvalReference = scope + '-PILOT-APPROVAL'
const customer = process.env.ERP_BANK_PILOT_CUSTOMER
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
const mode = process.argv[2]
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
assert.match(customer ?? '', /^[1-9][0-9]*$/)
assert.ok(['opening', 'reconcile'].includes(mode))
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))

function save(name, value) {
  writeFileSync(directory + '/' + name, JSON.stringify(value, null, 2) + '\n', { mode: 0o600 })
}

function record(path, method, actor, status, code, trace) {
  appendFileSync(directory + '/bank-http.jsonl', JSON.stringify({
    at: new Date().toISOString(), path, method, actor, status, code, trace,
  }) + '\n', { mode: 0o600 })
}

async function api(path, { body, method = body === undefined ? 'GET' : 'POST', actor = 'pilot', expected = 200 } = {}) {
  assert.ok(tokens[actor])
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
  record(path, method, actor, response.status, result.code, trace)
  assert.equal(result.code, expected, `${method} ${path} ${actor}: ${result.message ?? response.status}`)
  return result.data
}

async function until(label, get, accepts) {
  const stop = Date.now() + 120000
  do {
    const found = await get()
    if (accepts(found)) return found
    await delay(2500)
  } while (Date.now() < stop)
  throw new Error(label + ' 超时')
}

function flat(nodes) {
  return nodes.flatMap(node => [node, ...flat(node.children ?? [])])
}

if (mode === 'opening') {
  const opening = await api('/api/finance/opening/import', { body: {
    batchKey: scope + '-OPEN', openingDate: `${period}-01`, lines: [
      { accountCode: '1002', debit: '1000.00' }, { accountCode: '1122', debit: '600.00' },
      { accountCode: '4001', credit: '1600.00' },
    ],
  } })
  assert.equal(opening.status, 'IMPORTED')
  assert.ok(opening.voucherId)
  const roles = await api('/api/auth/role/all')
  const roleCode = 'ERP_B07_BANK_OBSERVER'
  const permissions = flat(await api('/api/auth/permission/tree'))
  const role = roles.find(item => item.roleCode === roleCode) ?? await api('/api/auth/role', { body: {
    roleCode, roleName: '银行隔离验收查询岗', dataScope: 'DEPT', permissionIds:
      ['finance', 'finance:overview', 'finance:bank:list'].map(code => permissions.find(item => item.permissionCode === code)?.id),
  } })
  const userPath = '/api/auth/user'
  const username = 'erp_b07_observer'
  const find = async () => (await api(userPath + '/list?page=1&size=100')).records.find(row => row.username === username)
  let observer = await find()
  if (!observer) {
    await api(userPath, { body: { tenantId: '1', username, nickname: scope, password: randomBytes(16).toString('hex') + 'Aa1!' } })
    observer = await find()
  }
  await api(`${userPath}/${observer.id}`, { method: 'PUT', body: { primaryUnitId: '100' } })
  await api(`${userPath}/${observer.id}/roles`, { body: [role.id] })
  save('bank-opening.json', { voucherId: opening.voucherId, customer, observerId: observer.id })
  console.log('隔离试点现金及应收期初已过账，银行只读岗位已建立')
  process.exit(0)
}

const prior = JSON.parse(readFileSync('/evidence/v1.0/WP-B06/S02/business/supplier-payment-summary.json', 'utf8'))
const outgoingRef = prior.confirmed.referenceNo ?? 'ERP-B06-S02-BANK-CONTROL'
const outgoingDate = `${period}-21`
const incomingRef = scope + '-BANK-IN'
const incomingDate = `${period}-20`
const bound = { accountCode, accountReference, approvalReference }
const receipt = await api('/api/finance/ar/receive', { body: {
  requestId: scope + '-RECEIVE', partnerId: customer, amount: '600.00', bankAccountCode: accountCode,
  referenceNo: incomingRef, receiptDate: incomingDate,
} })
assert.ok(receipt.voucherId)
await api(bank + '/account', { body: bound, actor: 'observer', expected: 403 })
const configured = await api(bank + '/account', { body: bound })
assert.equal(configured.accountReference, accountReference)
assert.equal((await api(bank + '/account', { actor: 'observer' })).accountReference, accountReference)

const header = 'externalKey,direction,amount,currency,txnDate,counterparty,legalEntityCode,accountReference'
const income = `${incomingRef},IN,600.00,CNY,${incomingDate},"试点客户,收款",${entity},${accountReference}`
const expense = `${outgoingRef},OUT,600.00,CNY,${outgoingDate},试点供应商,${entity},${accountReference}`
const csv = '\uFEFF' + [header, income, expense, ''].join('\r\n')
const same = {
  batchKey: scope + '-RESEND', accountCode, legalEntityCode: entity, fileName: 'statement-copy.csv', csv,
  openingBalance: '1000.00', closingBalance: '1000.00',
}
await api(bank + '/import', { body: same, actor: 'observer', expected: 403 })
await api(bank + '/import', { body: { ...same, csv: csv.replaceAll(accountReference, 'OUTSIDE-***0999') }, expected: 409 })
await api(bank + '/import', { body: { ...same, closingBalance: '999.99' }, expected: 409 })

const headers = { Authorization: 'Basic ' + Buffer.from(
  process.env.GRAFANA_QUALITY_USER + ':' + process.env.GRAFANA_QUALITY_PASSWORD).toString('base64') }
async function grafana(path) {
  const response = await fetch('http://grafana:3000' + path, { headers, signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok, 'Grafana HTTP ' + response.status)
  return response.json()
}
const { dashboard } = await grafana('/api/dashboards/uid/omni-red')
const panel = dashboard.panels.find(item => item.title === '银行对账与未达')
assert.ok(panel)
const samples = async expression => (await grafana('/api/datasources/proxy/uid/' + panel.datasource.uid
  + '/api/v1/query?query=' + encodeURIComponent(expression))).data.result

const browser = await chromium.launch({
  executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
})
let original
let incoming
let outgoing
let difference
let pending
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
  await page.goto(origin + '/admin/finance/bank-statement', { waitUntil: 'domcontentloaded' })
  await page.getByRole('button', { name: '导入银行文件' }).click()
  const upload = page.getByRole('dialog', { name: '导入银行文件' })
  await upload.locator('input[type="file"]').setInputFiles({
    name: 'statement-pilot.csv', mimeType: 'text/csv', buffer: Buffer.from(csv),
  })
  await upload.getByLabel('期初余额', { exact: true }).fill('1000.00')
  await upload.getByLabel('期末余额', { exact: true }).fill('1000.00')
  const browserImport = page.waitForResponse(response => new URL(response.url()).pathname === bank + '/import'
    && response.request().method() === 'POST')
  await upload.getByRole('button', { name: '确认', exact: true }).click()
  const response = await browserImport
  const result = await response.json()
  record(bank + '/import', 'POST', 'pilot-browser', response.status(), result.code, response.headers()['x-trace-id'])
  assert.equal(result.code, 200, result.message)
  original = result.data
  assert.equal(original.rowCount, 2)
  assert.equal(original.duplicateCount, 0)
  assert.equal(original.fileSha256, createHash('sha256').update(csv).digest('hex'))
  assert.equal(original.openingBalance, '1000.00')
  assert.equal(original.closingBalance, '1000.00')
  incoming = original.lines.find(item => item.direction === 'IN')
  outgoing = original.lines.find(item => item.direction === 'OUT')
  assert.equal(incoming.counterparty, '试点客户,收款')
  assert.ok(outgoing.id)
  assert.equal((await api(bank + '/import', { body: same })).id, original.id)

  const duplicate = await api(bank + '/import', { body: {
    ...same, batchKey: scope + '-DUPLICATE', csv: [header, expense].join('\n'), closingBalance: '400.00',
  } })
  assert.equal(duplicate.duplicateCount, 1)
  assert.equal(duplicate.rowCount, 0)
  const conflict = { ...same, batchKey: scope + '-DIFFERENCE', csv: [header, expense.replace(',600.00,', ',601.00,')].join('\n'),
    closingBalance: '399.00' }
  await api(bank + '/import', { body: { ...conflict, batchKey: original.batchKey }, expected: 409 })
  difference = await api(bank + '/import', { body: conflict })
  assert.ok(['DIFFERENCE', 'DISMISSED'].includes(difference.status))
  assert.equal(difference.rowCount, 0)
  assert.ok(difference.differenceReason)
  const close = `${bank}/close-blockers?periodCode=${period}`
  const blockers = await api(close)
  assert.equal(String(blockers.differences), difference.status === 'DIFFERENCE' ? '1' : '0')
  pending = await until('Grafana 银行未达实际数据', () => samples(
    `max_over_time((${panel.targets[1].expr})[30m:15s])`), rows => rows.some(item =>
      item.metric.status === 'unmatched' && Number(item.value[1]) === 2))
  await api(`${bank}/batches/${difference.id}/discard-difference`, { body: { approvalReference: scope + '-DISCARD' } })
  assert.equal(String((await api(close)).differences), '0')

  if (incoming.status === 'UNMATCHED') {
    const entry = page.getByRole('row').filter({ hasText: incomingRef })
    await entry.getByRole('button', { name: '匹配', exact: true }).click()
    const dialog = page.getByRole('dialog', { name: '匹配', exact: true })
    const path = `${bank}/lines/${incoming.id}/match`
    const matching = page.waitForResponse(res => new URL(res.url()).pathname === path && res.request().method() === 'POST')
    await dialog.getByRole('button', { name: '确认', exact: true }).click()
    const matched = await matching
    const body = await matched.json()
    record(path, 'POST', 'pilot-browser', matched.status(), body.code, matched.headers()['x-trace-id'])
    assert.equal(body.code, 200, body.message)
    incoming = body.data
  }
  assert.equal(incoming.matchedId, receipt.id)
  const replay = { actionId: incoming.matchActionId, matchedId: incoming.matchedId, matchType: incoming.matchedType }
  assert.equal((await api(`${bank}/lines/${incoming.id}/match`, { body: replay })).id, incoming.id)
  await api(`${bank}/lines/${incoming.id}/match`, { body: { ...replay, actionId: scope + '-CONFLICT' }, expected: 409 })

  const outPath = `${bank}/lines/${outgoing.id}`
  const outMatch = { actionId: scope + '-MATCH-OUT', matchedId: prior.confirmed.id, matchType: 'SUPPLIER_PAYMENT' }
  if (outgoing.status !== 'MATCHED') {
    const available = await api(outPath + '/candidates')
    assert.deepEqual(available.map(item => [item.matchedId, item.voucherId]),
      [[prior.confirmed.id, prior.confirmed.voucherId]])
    outgoing = await api(outPath + '/match', { body: outMatch })
  }
  assert.equal(outgoing.matchedId, prior.confirmed.id)
  assert.equal(String((await api(close)).unmatched), '0')
  assert.equal((await api(outPath + '/unmatch', { body: {} })).status, 'UNMATCHED')
  assert.equal(String((await api(close)).unmatched), '1')
  outgoing = await api(outPath + '/match', { body: { ...outMatch, actionId: scope + '-REMATCH-OUT' } })
  assert.equal(outgoing.matchedId, prior.confirmed.id)
  assert.equal(String((await api(close)).unmatched), '0')
  await page.getByRole('button', { name: '刷新', exact: true }).click()
  await page.getByRole('row').filter({ hasText: outgoingRef }).getByText('已匹配', { exact: true }).waitFor()
  await page.screenshot({ path: directory + '/bank-matched.png' })
} finally {
  await browser.close()
}

const trial = await api(`/api/finance/report/trial-balance?periodCode=${period}`)
assert.equal(trial.balanced, true)
const settlement = trial.lines.find(item => item.accountCode === accountCode)
assert.deepEqual([settlement.debit, settlement.credit, settlement.balance], ['1600.00', '600.00', '1000.00'])
const receivable = trial.lines.find(item => item.accountCode === '1122')
assert.equal(receivable.balance, '0.00')
const payable = trial.lines.find(item => item.accountCode === '2202')
assert.equal(payable.balance, '0.00')
const receiptEntry = await api(`/api/finance/voucher/${receipt.voucherId}`)
const paidEntry = await api(`/api/finance/voucher/${prior.confirmed.voucherId}`)
assert.equal(receiptEntry.lines.find(item => item.accountCode === accountCode)?.debit, '600.00')
assert.equal(paidEntry.lines.find(item => item.accountCode === accountCode)?.credit, '600.00')

const operations = await until('Grafana 银行对账实际操作', () => samples(
  `max_over_time((${panel.targets[0].expr})[30m:15s])`), rows => [
  ['import', 'imported'], ['import', 'duplicate'], ['import', 'difference'], ['import', 'rejected'],
  ['match', 'committed'], ['unmatch', 'committed'], ['discard', 'committed'],
].every(([operation, result]) => rows.some(item => item.metric.operation === operation
  && item.metric.result === result && Number(item.value[1]) >= 1)))
const cleared = await until('Grafana 未达与差异已清', () => samples(panel.targets[1].expr), rows =>
  ['unmatched', 'difference'].every(status => rows.some(item => item.metric.status === status && Number(item.value[1]) === 0)))
assert.equal((await samples('up{instance="omni-finance:19910"}'))[0]?.value[1], '1')
const logQuery = `{service_name="omni-finance"} |= "银行对账动作 import，结果 difference，记录 ${difference.id}"`
const logs = await until('Loki 冲突批次 Trace', async () => {
  const range = new URLSearchParams({ query: logQuery, limit: '5', start: String((Date.now() - 1800000) / 1000) })
  const response = await fetch('http://loki:3100/loki/api/v1/query_range?' + range, { signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok)
  return (await response.json()).data.result.flatMap(item => item.values.map(([, line]) => line))
}, rows => rows.length > 0)
save('bank-reconciliation-proof.json', {
  opening: JSON.parse(readFileSync(directory + '/bank-opening.json', 'utf8')), batch: original.id, hash: original.fileSha256,
  incoming, outgoing, difference: difference.id, receiptVoucher: receiptEntry.id, paymentVoucher: paidEntry.id,
  closingBank: settlement.balance, payable: payable.balance, receivable: receivable.balance,
  monitoring: { uid: dashboard.uid, panel: panel.id, pending, cleared, operations, logs },
})
console.log('银行回单收付各 600.00 元，期初期末 1000.00 元，回单、原现金凭证和未达已对照',
  JSON.stringify({ batch: original.id, receiptVoucher: receiptEntry.id, paymentVoucher: paidEntry.id, difference: difference.id }))
