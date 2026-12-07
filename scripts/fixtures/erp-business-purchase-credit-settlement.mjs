import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readdirSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B04-S03-SETTLEMENT'
const evidence = '/evidence/v1.0/'
const directory = evidence + 'WP-B04/S03/business'
const origin = 'http://omni-frontend:3000'
const finance = '/api/finance'
const taxes = finance + '/tax/receipts'
const bank = finance + '/bank'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))
const batch = tokenPath.split('/').at(-1).slice('tokens-'.length, -'.json'.length)
const sourceFile = readdirSync(directory).filter(name => /^paid-purchase-credit-proof-\d+-\d+\.json$/.test(name)).sort().at(-1)
assert.ok(sourceFile, '缺少已付款贷项实际验收记录')
const baseline = JSON.parse(readFileSync(directory + '/' + sourceFile, 'utf8'))
const [refund, offset] = baseline.proof.map(item => ({ id: item.receiptId, ...item.recovery }))
assert.deepEqual([refund.method, offset.method, refund.amount, offset.amount], ['REFUND', 'OFFSET', '113.00', '113.00'])
const [, originalCreditPath, tradePath] = baseline.baseline
const oldCredit = JSON.parse(readFileSync(evidence + originalCreditPath, 'utf8'))
const trade = JSON.parse(readFileSync(evidence + tradePath, 'utf8'))
const targetInvoice = oldCredit.after.balance.invoiceId
const originalInvoice = baseline.originalBalance.invoiceId
assert.notEqual(targetInvoice, originalInvoice)

function record(path, method, code, trace) {
  appendFileSync(directory + '/settlement-http-' + batch + '.jsonl',
    JSON.stringify({ path, method, code, trace }) + '\n', { mode: 0o600 })
}

async function api(path, { body, actor = 'pilot', expected = 200 } = {}) {
  assert.ok(tokens[actor])
  const method = body === undefined ? 'GET' : 'POST'
  const trace = randomBytes(16).toString('hex')
  const response = await fetch(origin + path, {
    method,
    headers: { Authorization: 'Bearer ' + tokens[actor],
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      traceparent: '00-' + trace + '-' + randomBytes(8).toString('hex') + '-01' },
    body: body === undefined ? undefined : JSON.stringify(body), signal: AbortSignal.timeout(25000),
  })
  const result = await response.json()
  record(path, method, result.code, trace)
  assert.equal(result.code, expected, method + ' ' + path + ' ' + result.message)
  return expected === 200 ? result.data : { message: result.message, trace }
}

const listCredits = async () => (await api(taxes + '?size=100')).records
const recoveryOf = (rows, id) => rows.find(row => row.id === id)?.supplierCredit.recovery
const initial = await listCredits()
assert.deepEqual(recoveryOf(initial, refund.id).originalPayments, refund.originalPayments)
assert.deepEqual(recoveryOf(initial, offset.id).originalPayments, offset.originalPayments)
const account = await api(bank + '/account')
assert.deepEqual([account.accountCode, account.legalEntityCode, account.currencyCode], ['1002', 'LE-PILOT-01', 'CNY'])
assert.ok(account.accountReference)
const date = initial.find(row => row.id === refund.id).receipt.invoiceDate
assert.equal(initial.find(row => row.id === offset.id).receipt.invoiceDate, date)
const period = date.slice(0, 7)
const refundAmounts = ['40.00', '73.00']
const bankKeys = refundAmounts.map((_, index) => scope + `-BANK-${index + 1}`)
const csv = ['externalKey,direction,amount,currency,txnDate,counterparty,legalEntityCode,accountReference',
  ...bankKeys.map((key, index) => [key, 'IN', refundAmounts[index], account.currencyCode, date,
    '隔离账供应商退款', account.legalEntityCode, account.accountReference].join(',')),
].join('\n')
const imported = await api(bank + '/import', { body: {
  batchKey: scope, accountCode: account.accountCode, legalEntityCode: account.legalEntityCode,
  fileName: 'supplier-refund-pilot.csv', csv, openingBalance: '532.20', closingBalance: '645.20',
} })
assert.deepEqual([imported.status, imported.rowCount, imported.closingBalance], ['IMPORTED', 2, '645.20'])
const refundLines = bankKeys.map(key => imported.lines.find(row => row.externalKey === key))

function refundRequest(line) {
  return { actionId: 'SUPPLIER-REFUND:' + line.id, bankLineId: line.id, evidenceRef: scope + '-REFUND-' + line.lineNo }
}

function offsetRequest(number, amount, invoiceId = targetInvoice, businessDate = date) {
  return { actionId: scope + '-OFFSET-' + number, invoiceId, amount, businessDate, evidenceRef: scope + '-SIGNED-OFFSET' }
}

const refundPath = taxes + '/' + refund.id + '/refund'
const offsetPath = taxes + '/' + offset.id + '/offset'
const firstRefund = refundRequest(refundLines[0])
await api(refundPath, { body: firstRefund, actor: 'qa', expected: 403 })
const oldOutgoing = trade.bank.matched.find(row => row.direction === 'OUT')
assert.ok(oldOutgoing?.lineId)
await api(refundPath, { body: { ...firstRefund, bankLineId: oldOutgoing.lineId, actionId: scope + '-OLD-BANK' }, expected: 409 })
await api(taxes + '/' + refund.id + '/offset', { body: offsetRequest('WRONG-METHOD', '40.00'), expected: 409 })
await api(offsetPath, { body: offsetRequest('OVER', '113.01'), expected: 409 })
const offsetBillError = await api(offsetPath, { body: offsetRequest('ORIGINAL', '23.00', originalInvoice), expected: 409 })
assert.match(offsetBillError.message, /另一张账单|尚未结算/)

let bookedRefund = recoveryOf(initial, refund.id).settlements.some(row => row.actionId === firstRefund.actionId)
  ? await api(refundPath, { body: firstRefund }) : null
if (!bookedRefund) {
  const browser = await chromium.launch({
    executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
  })
  try {
    const context = await browser.newContext({ viewport: { width: 1500, height: 940 }, locale: 'zh-CN' })
    await context.addInitScript(({ host, token }) => {
      if (location.origin !== host) return
      localStorage.setItem('token', token)
      localStorage.setItem('username', 'admin')
      localStorage.setItem('omni-lang', 'zh-CN')
    }, { host: origin, token: tokens.pilot })
    const page = await context.newPage()
    page.setDefaultTimeout(23000)
    await page.goto(origin + '/admin/finance/tax-receipt', { waitUntil: 'domcontentloaded' })
    await page.getByRole('row').filter({
      has: page.getByRole('cell', { name: initial.find(row => row.id === refund.id).receipt.externalReceiptNo, exact: true }),
    }).getByRole('button', { name: '来源明细', exact: true }).click()
    await page.getByRole('button', { name: '确认贷项结算', exact: true }).click()
    const dialog = page.getByRole('dialog', { name: '确认贷项结算', exact: true })
    const select = dialog.getByRole('combobox')
    await dialog.locator('.el-select').click()
    const listId = await select.getAttribute('aria-controls')
    await page.locator('#' + listId).getByRole('option', { name: new RegExp(bankKeys[0]) }).click()
    await dialog.getByLabel('结算批准依据').fill(firstRefund.evidenceRef)
    const [response] = await Promise.all([
      page.waitForResponse(res => new URL(res.url()).pathname === refundPath && res.request().method() === 'POST'),
      dialog.getByRole('button', { name: '确认', exact: true }).click(),
    ])
    const result = await response.json()
    record(refundPath, 'POST', result.code, response.headers()['x-trace-id'])
    assert.equal(result.code, 200, result.message)
    bookedRefund = result.data
    await page.getByText('部分结算', { exact: false }).waitFor()
    await page.getByRole('button', { name: '凭证 ' + bookedRefund.voucherId, exact: true }).click()
    await page.getByRole('cell', { name: '1002', exact: true }).waitFor()
    await page.screenshot({ path: directory + '/settlement-voucher-' + batch + '.png' })
  } finally {
    await browser.close()
  }
}

assert.deepEqual(await api(refundPath, { body: firstRefund }), bookedRefund)
await api(refundPath, { body: { ...firstRefund, evidenceRef: 'CONFLICT' }, expected: 409 })
const bankLinePath = bank + '/lines/' + firstRefund.bankLineId
assert.equal((await api(bankLinePath + '/unmatch', { body: {} })).status, 'UNMATCHED')
const candidates = await api(bankLinePath + '/candidates')
assert.deepEqual(candidates.map(row => [row.matchType, row.matchedId, row.voucherId]),
  [['SUPPLIER_REFUND', bookedRefund.id, bookedRefund.voucherId]])
const matched = await api(bankLinePath + '/match', { body: {
  actionId: scope + '-REMATCH', matchType: candidates[0].matchType, matchedId: candidates[0].matchedId,
} })
assert.deepEqual([matched.status, matched.matchedType, matched.matchedId], ['MATCHED', 'SUPPLIER_REFUND', bookedRefund.id])
const secondRefund = await api(refundPath, { body: refundRequest(refundLines[1]) })

const firstOffset = offsetRequest('1', '60.00')
const [bookedOffset, repeatedOffset] = await Promise.all([
  api(offsetPath, { body: firstOffset }), api(offsetPath, { body: firstOffset }),
])
assert.deepEqual(repeatedOffset, bookedOffset)
assert.deepEqual(await api(offsetPath, { body: { ...firstOffset, actionId: firstOffset.actionId.toLowerCase() } }), bookedOffset)
assert.match((await api(offsetPath, { body: { ...firstOffset, amount: '61.00' }, expected: 409 })).message, /动作号/)
const secondOffset = await api(offsetPath, { body: offsetRequest('2', '53.00') })
const credits = await listCredits()
const refundResult = recoveryOf(credits, refund.id)
const offsetResult = recoveryOf(credits, offset.id)
for (const [result, settled] of [[refundResult, [bookedRefund, secondRefund]], [offsetResult, [bookedOffset, secondOffset]]]) {
  assert.deepEqual([result.status, result.outstandingAmount], ['SETTLED', '0.00'])
  assert.equal(result.settlements.length, 2)
  assert.deepEqual(result.settlements.map(row => row.voucherId).sort(), settled.map(row => row.voucherId).sort())
  assert.deepEqual(result.originalPayments, refund.originalPayments)
}

const voucherProof = []
for (const item of [bookedRefund, secondRefund, bookedOffset, secondOffset]) {
  const detail = await api(finance + '/voucher/' + item.voucherId)
  const debit = item.method === 'REFUND' ? '1002' : '2202'
  assert.deepEqual([detail.postingType, detail.sourceActionId, detail.totalDebit, detail.totalCredit],
    ['SUPPLIER_' + item.method, item.actionId, item.amount, item.amount])
  assert.deepEqual(detail.lines.map(row => [row.accountCode, row.debit, row.credit]).sort(),
    [[debit, item.amount, '0.00'], [refund.accountCode, '0.00', item.amount]])
  voucherProof.push(detail)
}
await api(finance + '/voucher/' + bookedRefund.voucherId + '/reverse', { body: {
  actionId: scope + '-GENERIC-REVERSE', reason: '验证核销凭证不可单独冲销',
}, expected: 409 })
const ap = await api(finance + '/ap/list?supplierId=' + baseline.originalBalance.supplierId)
const originalBalance = ap.find(row => row.invoiceId === originalInvoice)
const targetBalance = ap.find(row => row.invoiceId === targetInvoice)
assert.deepEqual(originalBalance, baseline.originalBalance)
assert.deepEqual([targetBalance.outstandingAmount, targetBalance.creditedAmount, targetBalance.paidAmount], ['452.00', '226.00', '0.00'])
const reconciliation = await api(finance + '/report/reconciliation?periodCode=' + period)
const control = name => reconciliation.items.find(row => row.name === name)
assert.deepEqual([control('SUPPLIER_CREDIT_RECOVERY').glAmount, control('SUPPLIER_CREDIT_RECOVERY').subledgerAmount],
  ['0.00', '0.00'])
assert.match(control('SUPPLIER_CREDIT_RECOVERY').detail, /待处置 0 笔/)
assert.deepEqual([control('AP_CONTROL').glAmount, control('AP_CONTROL').subledgerAmount], ['978.00', '978.00'])
assert.equal(control('BANK_RECONCILIATION').glAmount, '645.20')
assert.equal(control('INVENTORY_GL').glAmount, '333.33')
const blockers = await api(bank + '/close-blockers?periodCode=' + period)
assert.deepEqual([Number(blockers.unmatched), Number(blockers.differences)], [0, 0])
assert.equal((await api(finance + '/report/trial-balance?periodCode=' + period)).balanced, true)

const headers = { Authorization: 'Basic ' + Buffer.from(process.env.GRAFANA_QUALITY_USER + ':'
  + process.env.GRAFANA_QUALITY_PASSWORD).toString('base64') }
async function grafana(path) {
  const response = await fetch('http://grafana:3000' + path, { headers, signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok)
  return response.json()
}

const { dashboard } = await grafana('/api/dashboards/uid/omni-red')
const panel = dashboard.panels.find(row => row.id === 19)
const query = '/api/datasources/proxy/uid/' + panel.datasource.uid + '/api/v1/query?query='
const samples = async expression => (await grafana(query + encodeURIComponent(expression))).data.result
const requiredResults = ['settlement_reused', 'settlement_rejected']
if (recoveryOf(initial, refund.id).status !== 'SETTLED') requiredResults.push('recovery_refund')
if (recoveryOf(initial, offset.id).status !== 'SETTLED') requiredResults.push('recovery_offset')
let metrics
const deadline = Date.now() + 90000
do {
  metrics = await samples(panel.targets[0].expr)
  if (requiredResults.every(result => metrics.some(row => row.metric.result === result && Number(row.value[1]) > 0))) break
  await delay(2500)
} while (Date.now() < deadline)
assert.ok(requiredResults.every(result => metrics.some(row => row.metric.result === result && Number(row.value[1]) > 0)))
const up = await samples('up{instance="omni-finance:19910"}')
assert.equal(up[0]?.value[1], '1')
writeFileSync(directory + '/purchase-credit-settlement-proof-' + batch + '.json', JSON.stringify({
  sourceFile, originalCreditPath, bankBatchId: imported.id, date, refundResult, offsetResult, matched,
  voucherProof, originalBalance, targetBalance, ap: control('AP_CONTROL'), cash: control('BANK_RECONCILIATION'),
  recovery: control('SUPPLIER_CREDIT_RECOVERY'), blockers, monitoring: { panel: panel.id, metrics, up },
}, null, 2) + '\n', { mode: 0o600 })
console.log('退款 40.00/73.00 元及抵扣 60.00/53.00 元已核销，供应商待收归零，银行 645.20 元，应付 978.00 元')
