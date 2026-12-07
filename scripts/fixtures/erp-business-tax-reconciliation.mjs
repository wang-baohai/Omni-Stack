import assert from 'node:assert/strict'
import { createHash, randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B02-S04'
const evidence = '/evidence/v1.0/'
const directory = evidence + 'WP-B02/S04/business'
const origin = 'http://omni-frontend:3000'
const finance = '/api/finance'
const endpoint = finance + '/tax/receipts/reconciliation/preview'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))
const stamp = tokenPath.split('/').at(-1).slice('tokens-'.length, -'.json'.length)
const startedAt = Date.now()
const source = 'WP-B02/S03/business/tax-posting-proof-20261123-083726.json'
const paidCreditSource = 'WP-B04/S03/business/paid-purchase-credit-proof-20261123-144202.json'
const { buy, sale } = JSON.parse(readFileSync(evidence + source, 'utf8'))
const paidCredits = JSON.parse(readFileSync(evidence + paidCreditSource, 'utf8')).proof

function record(path, method, code, trace) {
  appendFileSync(directory + '/tax-batch-http-' + stamp + '.jsonl',
    JSON.stringify({ path, method, code, trace }) + '\n', { mode: 0o600 })
}

async function api(path, { body, actor = 'pilot', expected = 200 } = {}) {
  assert.ok(tokens[actor])
  const trace = randomBytes(16).toString('hex')
  const method = body === undefined ? 'GET' : 'POST'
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
  return expected === 200 ? result.data : result
}

const canonical = (await api(finance + '/tax/receipts?size=100')).records
const originalBuy = canonical.find(row => row.id === buy.receiptId)
const originalSale = canonical.find(row => row.id === sale.receiptId)
const pendingRed = canonical.find(row => row.receipt.externalReceiptNo === 'ERP-B02-S02-CREDIT')
assert.deepEqual([originalBuy?.posting.voucherId, originalSale?.posting.voucherId, pendingRed?.status],
  [buy.voucher.id, sale.voucher.id, 'PENDING_CREDIT'])
const provider = originalSale.receipt.providerCode
const invoiceType = originalSale.receipt.invoiceType
const invoiceDate = originalSale.receipt.invoiceDate
assert.deepEqual([invoiceDate, originalSale.receipt.legalEntityCode, originalSale.receipt.currencyCode],
  ['2026-11-22', 'LE-PILOT-01', 'CNY'])

function manifestReceipt(receipt, netAmount, taxAmount, grossAmount) {
  const { externalReceiptNo, receiptVersion, direction, kind, invoiceType, invoiceDate, originalReceiptNo, originalSha256 } = receipt
  return { externalReceiptNo, receiptVersion, direction, kind, invoiceType, invoiceDate, originalReceiptNo, originalSha256,
    netAmount, taxAmount, grossAmount }
}

const cents = value => BigInt(value.replace('.', ''))
function money(value) {
  const digits = (value < 0n ? -value : value).toString().padStart(3, '0')
  return (value < 0n ? '-' : '') + digits.slice(0, -2) + '.' + digits.slice(-2)
}

function manifest(name, rows, selected = {}) {
  const groups = new Map()
  for (const row of rows) {
    const group = { direction: row.direction, kind: row.kind, invoiceType: row.invoiceType }
    const key = JSON.stringify(group)
    const current = groups.get(key) ?? { group, count: 0, netAmount: '0.00', taxAmount: '0.00', grossAmount: '0.00' }
    current.count += 1
    for (const field of ['netAmount', 'taxAmount', 'grossAmount']) current[field] = money(cents(current[field]) + cents(row[field]))
    groups.set(key, current)
  }
  return {
    scope: {
      batchKey: scope + '-' + name, providerCode: provider, legalEntityCode: 'LE-PILOT-01', currencyCode: 'CNY',
      accountingPeriod: '2026-11', invoiceFrom: invoiceDate, invoiceThrough: invoiceDate, invoiceTypes: [invoiceType],
      exportedAt: '2026-11-23 15:00:00', evidenceRef: scope + '-ISOLATED-' + name,
      sourceSha256: createHash('sha256').update(JSON.stringify(rows)).digest('hex'), ...selected,
    },
    receipts: rows,
    handoff: { reference: scope + '-TEST-HANDOFF-' + name, evidenceRef: scope + '-ISOLATED-HANDOFF',
      status: 'ACCEPTED', groups: [...groups.values()] },
  }
}

const salesRow = manifestReceipt(originalSale.receipt, '540.00', '70.20', '610.20')
const sales = manifest('SALE', [salesRow], { direction: 'SALE' })
const aligned = await api(endpoint, { body: sales })
assert.deepEqual([aligned.status, aligned.issues, aligned.rows.map(row => row.issues)], ['ALIGNED', [], [[]]])
assert.deepEqual([aligned.rows[0].erp.receiptId, aligned.rows[0].erp.voucherId], [sale.receiptId, sale.voucher.id])
const salesAmounts = { count: 1, netAmount: '540.00', taxAmount: '70.20', grossAmount: '610.20' }
assert.deepEqual(aligned.summary, [{ group: { direction: 'SALE', kind: 'INVOICE', invoiceType },
  external: salesAmounts, erpPosted: salesAmounts, handoff: salesAmounts }])
const crossPeriod = await api(endpoint, { body: { ...sales, scope: { ...sales.scope, accountingPeriod: '2026-10' } } })
assert.equal(crossPeriod.status, 'REVIEW_REQUIRED')
assert.deepEqual(crossPeriod.rows[0].issues, ['CROSS_PERIOD'])
assert.equal(crossPeriod.rows[0].erp.voucherPeriod, '2026-11')
assert.equal(crossPeriod.summary[0].erpPosted.count, 0)
assert.deepEqual((await api(endpoint, { body: { ...sales, handoff: null } })).issues, ['HANDOFF_UNCONFIRMED'])
await api(endpoint, { body: sales, actor: 'qa', expected: 403 })
await api(endpoint, { body: { ...sales, scope: { ...sales.scope, legalEntityCode: 'LE-OUTSIDE' } }, expected: 409 })
await api(endpoint, { body: { ...sales, receipts: [salesRow, { ...salesRow, receiptVersion: 'other' }] }, expected: 400 })

const purchaseRow = manifestReceipt(originalBuy.receipt, '600.00', '78.01', '678.01')
purchaseRow.receiptVersion = 'external-v2'
const pending = manifestReceipt(pendingRed.receipt, '-100.00', '-13.00', '-113.00')
const credits = paidCredits.map(item => {
  const source = canonical.find(row => row.id === item.receiptId)
  assert.equal(source?.posting.voucherId, item.voucherId)
  return manifestReceipt(source.receipt, '-100.00', '-13.00', '-113.00')
})
const missing = { ...purchaseRow, externalReceiptNo: scope + '-EXTERNAL-ONLY' }
const unmatched = manifest('FULL', [salesRow, purchaseRow, pending, ...credits, missing], { invoiceThrough: '2026-11-23' })
unmatched.handoff.groups.find(row => row.group.direction === 'SALE').count = 2
assert.equal(unmatched.receipts.length, 6)
const full = await api(endpoint, { body: unmatched })
assert.deepEqual([full.status, full.issues], ['REVIEW_REQUIRED', ['HANDOFF_TOTAL_MISMATCH']])
const row = number => full.rows.find(row => row.externalReceiptNo === number)
assert.deepEqual(row(purchaseRow.externalReceiptNo).issues, ['VERSION_MISMATCH', 'AMOUNT_MISMATCH'])
assert.equal(row(purchaseRow.externalReceiptNo).erp.voucherId, buy.voucher.id)
assert.deepEqual(row(missing.externalReceiptNo).issues, ['ERP_MISSING'])
assert.ok(row(pending.externalReceiptNo).issues.includes('ERP_UNCONFIRMED'))
assert.ok(full.rows.some(row => row.issues.includes('EXTERNAL_MISSING')))
assert.deepEqual(credits.map(credit => row(credit.externalReceiptNo).issues), [[], []])
const red = full.summary.find(item => item.group.direction === 'PURCHASE' && item.group.kind === 'CREDIT')
assert.equal(red.external.count, 3)
assert.equal(red.external.grossAmount, '-339.00')
assert.equal(red.erpPosted.grossAmount, '-339.00')

const browser = await chromium.launch({
  executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
})
try {
  const context = await browser.newContext({ viewport: { width: 1500, height: 1050 }, locale: 'zh-CN', acceptDownloads: true })
  await context.addInitScript(({ host, token }) => {
    if (location.origin !== host) return
    localStorage.setItem('token', token)
    localStorage.setItem('username', 'admin')
    localStorage.setItem('omni-lang', 'zh-CN')
  }, { host: origin, token: tokens.pilot })
  const page = await context.newPage()
  page.setDefaultTimeout(25000)
  await page.goto(origin + '/admin/finance/tax-receipt', { waitUntil: 'domcontentloaded' })
  await page.getByRole('button', { name: '批次对账', exact: true }).click()
  const dialog = page.getByRole('dialog', { name: '批次对账', exact: true })
  await dialog.getByRole('button', { name: '外部对账清单 JSON', exact: true }).setInputFiles({
    name: 'tax-reconciliation-fixture.json', mimeType: 'application/json', buffer: Buffer.from(JSON.stringify(unmatched)),
  })
  const [response] = await Promise.all([
    page.waitForResponse(res => new URL(res.url()).pathname === endpoint && res.request().method() === 'POST'),
    dialog.getByRole('button', { name: '核对批次', exact: true }).click(),
  ])
  const { code, data } = await response.json()
  record(endpoint, 'POST', code, response.headers()['x-trace-id'])
  assert.equal(code, 200)
  assert.equal(data.inputSha256, full.inputSha256)
  await dialog.getByText('外部交接张数或金额不一致', { exact: true }).waitFor()
  const detail = dialog.getByRole('row').filter({
    has: page.getByRole('cell', { name: purchaseRow.externalReceiptNo, exact: true }),
  })
  await detail.getByText('票据金额不一致', { exact: true }).waitFor()
  const [download] = await Promise.all([
    page.waitForEvent('download'), dialog.getByRole('button', { name: '下载对账结果', exact: true }).click(),
  ])
  const output = directory + '/tax-batch-export-' + stamp + '.json'
  await download.saveAs(output)
  const exported = JSON.parse(readFileSync(output, 'utf8'))
  assert.deepEqual(exported, data)
  await page.screenshot({ path: directory + '/tax-batch-review-' + stamp + '.png' })
  await detail.getByRole('button', { name: row(purchaseRow.externalReceiptNo).erp.voucherNo, exact: true }).click()
  await page.getByRole('cell', { name: '2202', exact: true }).waitFor()
} finally {
  await browser.close()
}

const headers = { Authorization: 'Basic ' + Buffer.from(process.env.GRAFANA_QUALITY_USER + ':'
  + process.env.GRAFANA_QUALITY_PASSWORD).toString('base64') }
async function grafana(path) {
  const response = await fetch('http://grafana:3000' + path, { headers, signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok)
  return response.json()
}

async function observe(description, read, accepted) {
  const deadline = Date.now() + 90000
  do {
    const sampled = await read()
    if (accepted(sampled)) return sampled
    await delay(2000)
  } while (Date.now() < deadline)
  throw new Error(description)
}

const { dashboard } = await grafana('/api/dashboards/uid/omni-red')
const panel = dashboard.panels.find(row => row.id === 18)
const target = panel.targets.find(row => row.refId === 'D')
assert.match(target.expr, /omni_finance_tax_reconciliation_total/)
const query = '/api/datasources/proxy/uid/' + panel.datasource.uid + '/api/v1/query?query='
const samples = async expression => (await grafana(query + encodeURIComponent(expression))).data.result
const metrics = await observe('Grafana 未采集一致与待复核的实际流量', () => samples(target.expr),
  data => ['aligned', 'review_required'].every(result => data.some(row => row.metric.result === result && Number(row.value[1]) > 0)))
const up = await samples('up{instance="omni-finance:19910"}')
assert.equal(up[0]?.value[1], '1')
const queryParams = new URLSearchParams({ query: '{service_name="omni-finance"} |= "' + full.inputSha256 + '"',
  limit: '10', start: String(BigInt(startedAt) * 1000000n) })
const logs = await observe('未在 Loki 定位到本次差异报告摘要', async () => {
  const response = await fetch('http://loki:3100/loki/api/v1/query_range?' + queryParams, { signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok)
  return (await response.json()).data.result.flatMap(item => item.values.map(([, line]) => line))
}, rows => rows.some(line => line.includes('REVIEW_REQUIRED')))

writeFileSync(directory + '/tax-batch-proof-' + stamp + '.json', JSON.stringify({
  source, paidCreditSource, aligned, crossPeriod, full, monitoring: { panel: panel.id, metrics, up, logs },
}, null, 2) + '\n', { mode: 0o600 })
console.log('销售批次 1 张、价税 610.20 元一致。全批差异及红字已定位，浏览器下载和 Grafana 数据经过核对。')
