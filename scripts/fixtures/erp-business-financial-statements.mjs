import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B12-S03'
const evidence = '/evidence/v1.0/WP-B12/S03/business'
const origin = 'http://omni-frontend:3000'
const period = '2026-09'
const nextPeriod = '2026-10'
const finance = '/api/finance'
const openingVoucherId = '2123658756969476097'
const closingVoucherId = '2123659024377327618'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const batch = tokenPath.split('/').at(-1).slice('tokens-'.length, -'.json'.length)
const { pilot, limited } = JSON.parse(readFileSync(tokenPath, 'utf8'))
assert.ok(pilot)
const historyPath = '/history/v1.0/WP-R10/S02/2026-09/pilot-state.json'
const original = JSON.parse(readFileSync(historyPath, 'utf8')).steps
const invoice = original['customer-invoice']
const initialSale = original['sales-order']

const requests = []
async function read(path, token = pilot, expected = 200) {
  const trace = randomBytes(16).toString('hex')
  const response = await fetch(origin + path, { headers: {
    ...(token ? { Authorization: `Bearer ${token}` } : {}),
    traceparent: `00-${trace}-${randomBytes(8).toString('hex')}-01`,
  }, signal: AbortSignal.timeout(25000) })
  const result = await response.json()
  requests.push({ path, status: response.status, code: result.code, trace: response.headers.get('x-trace-id') ?? trace })
  assert.equal(result.code, expected, `${path} HTTP ${response.status} ${result.message ?? ''}`)
  if (expected === 200) assert.equal(response.status, 200)
  return result.data
}

const reportPath = month => `${finance}/report?periodCode=${month}`
const entriesPath = (accountCode, statement, page = 1, size = 20) => `${finance}/report/statement-entries?`
  + new URLSearchParams({ periodCode: period, accountCode, statement, page: String(page), size: String(size) })
const [report, subsequent, trial, sales, cash, equity] = await Promise.all([
  read(reportPath(period)), read(reportPath(nextPeriod)),
  read(`${finance}/report/trial-balance?periodCode=${period}`),
  read(entriesPath('6001', 'INCOME_STATEMENT')), read(entriesPath('1002', 'BALANCE_SHEET', 1, 1)),
  read(entriesPath('4103', 'BALANCE_SHEET')),
])
assert.deepEqual([report.periodStatus, report.asOfDate, report.ledgerCode, report.legalEntityCode, report.currencyCode],
  ['CLOSED', '2026-09-30', 'LEDGER-PILOT-01', 'LE-PILOT-01', 'CNY'])
assert.deepEqual([report.revenue, report.expense, report.grossProfit, report.unclosedProfit], ['600.00', '400.00', '200.00', '0.00'])
assert.deepEqual([report.totalAssets, report.totalLiabilitiesEquity], ['1200.00', '1200.00'])
assert.deepEqual([subsequent.totalAssets, subsequent.totalLiabilitiesEquity, subsequent.grossProfit], ['1200.00', '1200.00', '0.00'])
assert.equal(trial.balanced, true)
assert.deepEqual(['6001', '6401'].map(code => trial.lines.find(row => row.accountCode === code)?.balance), ['0.00', '0.00'])
assert.equal(Number(sales.total), 1)
const sale = sales.records[0]
assert.equal(sale.credit, '600.00')
assert.equal(sale.sourceActionId, `AR:${invoice.invoiceNo}`)
assert.equal(sale.voucherId, invoice.voucherId)
assert.equal(Number(cash.total), 3)
assert.deepEqual(cash.records.map(row => row.voucherId), [openingVoucherId])
const cashPageTwo = await read(entriesPath('1002', 'BALANCE_SHEET', 2, 1))
assert.equal(cashPageTwo.records.length, 1)
assert.notEqual(cashPageTwo.records[0].voucherId, openingVoucherId)
assert.deepEqual(equity.records.map(row => [row.voucherId, row.credit]), [[closingVoucherId, '200.00']])
await read(reportPath(period), null, 401)
if (limited) await read(entriesPath('6001', 'INCOME_STATEMENT'), limited, 403)

const [voucher, balances, order] = await Promise.all([
  read(`${finance}/voucher/${sale.voucherId}`), read(`${finance}/ar/balances?partnerId=${invoice.partnerId}`),
  read(`/api/sales/order/${invoice.sourceOrderId}`),
])
assert.equal(voucher.id, sale.voucherId)
assert.ok(voucher.lines.some(row => row.accountCode === '6001' && row.credit === sale.credit))
const ar = balances.find(row => row.invoiceId === invoice.id)
assert.deepEqual([ar?.originalAmount, ar?.outstandingAmount, order.id, order.orderNo],
  ['600.00', '0.00', initialSale.id, initialSale.orderNo])
const apiProof = { report, subsequent, trial, sales, cash, cashPageTwo, equity, voucher, requests,
  source: { invoiceId: invoice.id, invoiceNo: invoice.invoiceNo, orderId: order.id, orderNo: order.orderNo },
  viewerPermissionChecked: Boolean(limited) }
const proofPath = `${evidence}/financial-statements-${batch}.json`
const save = value => writeFileSync(proofPath, JSON.stringify(value, null, 2) + '\n', { mode: 0o600 })
save({ ...apiProof, browserVerified: false })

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
  const statements = closing.getByRole('region', { name: '财务报表', exact: true })
  await statements.getByText('已关账', { exact: true }).waitFor()
  assert.equal(await statements.getByText('1200.00', { exact: true }).count(), 2)
  await statements.getByRole('tab', { name: '利润表', exact: true }).click()
  const revenue = statements.getByRole('row').filter({ has: page.getByRole('cell', { name: '6001', exact: true }) })
  await revenue.getByRole('cell', { name: '600.00', exact: true }).waitFor()
  await page.screenshot({ path: `${evidence}/financial-statements-${batch}.png`, fullPage: true })
  await revenue.getByRole('button').click()
  const entryLink = page.getByRole('button', { name: sale.voucherNo, exact: true })
  await entryLink.click()
  const detail = page.getByRole('dialog', { name: sale.voucherNo, exact: true })
  await detail.getByRole('cell', { name: '6001', exact: true }).waitFor()
  await page.screenshot({ path: `${evidence}/financial-statement-source-${batch}.png` })
} finally {
  await browser.close()
}

const grafanaAuth = 'Basic ' + Buffer.from(process.env.GRAFANA_PILOT_USER + ':' + process.env.GRAFANA_PILOT_PASSWORD).toString('base64')
async function query(expression) {
  const url = 'http://grafana:3000/api/datasources/proxy/uid/omni-prometheus/api/v1/query?query=' + encodeURIComponent(expression)
  const response = await fetch(url, { headers: { Authorization: grafanaAuth }, signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok, `Grafana HTTP ${response.status}`)
  return (await response.json()).data.result
}

const deadline = Date.now() + 90000
let monitoring
do {
  const [up, traffic] = await Promise.all([
    query('up{instance=~"omni-finance:[0-9]+"}'),
    query('sum by (uri) (http_server_requests_seconds_count{method="GET",uri=~"/api/finance/report|/api/finance/report/statement-entries"})'),
  ])
  if (up[0]?.value[1] === '1' && traffic.length === 2 && traffic.every(row => Number(row.value[1]) > 0)) {
    monitoring = { up, traffic }
    break
  }
  await delay(2500)
} while (Date.now() < deadline)
assert.ok(monitoring, 'Grafana 尚未取得报表及下钻的真实流量')

save({ ...apiProof, browserVerified: true, monitoring })
console.log('九月已关账财务报表、十月结转、分页凭证及浏览器下钻核对通过')
