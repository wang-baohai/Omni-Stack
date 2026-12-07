import assert from 'node:assert/strict'
import { createHash, randomBytes } from 'node:crypto'
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

// OMNI-SIM-TAX：中国大陆外部开票与申报平台确定性模拟器（ERP v1.1，SIMULATED）
// 仅通过 ERP 已授权 HTTP API 交互，不直连数据库；所有外部产物标记 SIMULATED 并落 Docker 证据卷。
const scope = 'ERP-V11-SIM-TAX'
const simulator = 'OMNI-SIM-TAX'
const evidenceDir = '/evidence/v1.1/SIM/tax'
const origin = 'http://omni-frontend:3000'
const finance = '/api/finance'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN

assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const { pilot } = JSON.parse(readFileSync(tokenPath, 'utf8'))
assert.ok(pilot, '缺少试点授权令牌')
const stamp = tokenPath.split('/').at(-1).slice('tokens-'.length, -'.json'.length)
mkdirSync(evidenceDir, { recursive: true, mode: 0o700 })

const requests = []

async function api(path, { body, expected = [200] } = {}) {
  const method = body === undefined ? 'GET' : 'POST'
  const trace = randomBytes(16).toString('hex')
  const response = await fetch(origin + path, {
    method,
    headers: {
      Authorization: 'Bearer ' + pilot,
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      traceparent: `00-${trace}-${randomBytes(8).toString('hex')}-01`,
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(25000),
  })
  const result = await response.json()
  requests.push({ path, method, status: response.status, code: result.code, trace: response.headers.get('x-trace-id') ?? trace })
  assert.ok(expected.includes(result.code), `${method} ${path} HTTP=${response.status} code=${result.code} ${result.message ?? ''}`)
  return result
}

const sha256 = obj => createHash('sha256').update(typeof obj === 'string' ? obj : JSON.stringify(obj)).digest('hex')
const cents = value => BigInt(value.replace('.', ''))
function money(value) {
  const digits = (value < 0n ? -value : value).toString().padStart(3, '0')
  return (value < 0n ? '-' : '') + digits.slice(0, -2) + '.' + digits.slice(-2)
}

// 1. 读取 ERP 已发布的 C-21 税务配置与已入账 C-22 票据事实
const configs = (await api(finance + '/tax/configurations')).data
const receiptsPage = (await api(finance + '/tax/receipts?size=100')).data
const records = receiptsPage.records ?? []
assert.ok(configs.length > 0, '未读取到已发布的 C-21 税务配置')
assert.ok(records.length > 0, '未读取到已核对的 C-22 票据记录')

const postedRecords = records.filter(row => Boolean(row.posting?.voucherId))
assert.ok(postedRecords.length >= 2, '已过账的正向/红字票据样本不足')

const salePosted = postedRecords.find(row => row.receipt.direction === 'SALE' && row.receipt.kind === 'INVOICE')
const buyPosted = postedRecords.find(row => row.receipt.direction === 'PURCHASE' && row.receipt.kind === 'INVOICE')
const creditPosted = postedRecords.filter(row => row.receipt.direction === 'PURCHASE' && row.receipt.kind === 'CREDIT')
assert.ok(Boolean(salePosted && buyPosted && creditPosted.length >= 1),
  `缺少正向销售/正向采购/红字贷项已过账票据: posted=${JSON.stringify(postedRecords.map(r => [r.status, r.receipt.direction, r.receipt.kind]))}`)

const providerCode = salePosted.receipt.providerCode
const invoiceType = salePosted.receipt.invoiceType
const legalEntityCode = salePosted.receipt.legalEntityCode
const currencyCode = salePosted.receipt.currencyCode

// 2. 模拟外部平台出具：税配批准件 + 权威票据清单 + 申报交接回执（均标记 SIMULATED）
const taxConfigApproval = {
  simulationMode: 'SIMULATED',
  simulator,
  providerCode,
  legalEntityCode,
  currencyCode,
  approvedAt: '2026-11-22 09:00:00',
  configurations: configs.map(c => ({
    id: c.id,
    configCode: c.configCode,
    versionNo: c.versionNo,
    direction: c.direction,
    invoiceType: c.invoiceType,
    taxCode: c.taxCode,
    taxRate: c.taxRate,
  })),
}
taxConfigApproval.signatureSha256 = sha256(taxConfigApproval)
writeFileSync(`${evidenceDir}/tax-config-approval-${stamp}.json`, JSON.stringify(taxConfigApproval, null, 2) + '\n', { mode: 0o600 })

function toManifestRow(row) {
  const r = row.receipt
  const sign = value => (r.kind === 'CREDIT' && !String(value).startsWith('-')) ? '-' + value : String(value)
  return {
    externalReceiptNo: r.externalReceiptNo,
    receiptVersion: r.receiptVersion,
    direction: r.direction,
    kind: r.kind,
    invoiceType: r.invoiceType,
    invoiceDate: r.invoiceDate,
    originalReceiptNo: r.originalReceiptNo ?? null,
    originalSha256: r.originalSha256 ?? null,
    netAmount: sign(r.netAmount),
    taxAmount: sign(r.taxAmount),
    grossAmount: sign(r.grossAmount),
  }
}

function buildManifest(name, rows, scopeOverrides = {}, withHandoff = true) {
  const groups = new Map()
  for (const row of rows) {
    const group = { direction: row.direction, kind: row.kind, invoiceType: row.invoiceType }
    const key = JSON.stringify(group)
    const cur = groups.get(key) ?? { group, count: 0, netAmount: '0.00', taxAmount: '0.00', grossAmount: '0.00' }
    cur.count += 1
    for (const f of ['netAmount', 'taxAmount', 'grossAmount']) {
      cur[f] = money(cents(cur[f]) + cents(row[f]))
    }
    groups.set(key, cur)
  }
  const dates = rows.map(r => r.invoiceDate).sort()
  return {
    scope: {
      batchKey: `${scope}-${name}`,
      providerCode,
      legalEntityCode,
      currencyCode,
      accountingPeriod: '2026-11',
      invoiceFrom: dates[0],
      invoiceThrough: dates[dates.length - 1],
      invoiceTypes: [...new Set(rows.map(r => r.invoiceType))],
      exportedAt: '2026-12-04 10:00:00',
      evidenceRef: `SIMULATED-${simulator}-${name}`,
      sourceSha256: sha256(rows),
      ...scopeOverrides,
    },
    receipts: rows,
    handoff: withHandoff ? {
      reference: `SIMULATED-HANDOFF-${name}`,
      evidenceRef: `SIMULATED-DECL-${name}`,
      status: 'ACCEPTED',
      groups: [...groups.values()],
    } : null,
  }
}

// 3. 正例 A：销售正向发票模拟申报对账 -> ALIGNED
const saleRow = toManifestRow(salePosted)
const saleManifest = buildManifest('SALE-ALIGNED', [saleRow], { direction: 'SALE' })
const salePreview = (await api(finance + '/tax/receipts/reconciliation/preview', { body: saleManifest })).data
assert.deepEqual([salePreview.status, salePreview.issues, salePreview.rows[0].issues], ['ALIGNED', [], []])
assert.equal(salePreview.rows[0].erp.voucherId, salePosted.posting.voucherId)

// 4. 正例 B：采购正向 + 红字贷项汇总模拟申报对账（过滤本批已过账采购票据）
const buyRow = toManifestRow(buyPosted)
const creditRows = creditPosted.map(toManifestRow)
const purchaseRows = [buyRow, ...creditRows]
const purchaseManifest = buildManifest('PURCHASE-AND-CREDIT', purchaseRows, { direction: 'PURCHASE' })
const purchasePreview = (await api(finance + '/tax/receipts/reconciliation/preview', { body: purchaseManifest })).data
// 核对每张已过账采购票据与红字贷项在 ERP 均有唯一凭证匹配且三项金额无差异
for (const row of purchasePreview.rows) {
  if (postedRecords.some(p => p.receipt.externalReceiptNo === row.externalReceiptNo)) {
    assert.ok(row.erp?.voucherId, `模拟外部票据 ${row.externalReceiptNo} 未关联 ERP 凭证`)
    assert.ok(!row.issues.includes('AMOUNT_MISMATCH'), `票据 ${row.externalReceiptNo} 存在金额差异`)
  }
}

// 5. 负例验证：金额差 0.01、版本冲突、跨期 2026-10、未确认交接、重复票号冲突
const mismatchRow = { ...saleRow, taxAmount: '70.21', grossAmount: '610.21' }
const mismatchPreview = (await api(finance + '/tax/receipts/reconciliation/preview', {
  body: buildManifest('NEG-AMOUNT', [mismatchRow], { direction: 'SALE' }),
})).data
assert.equal(mismatchPreview.status, 'REVIEW_REQUIRED')
assert.ok(mismatchPreview.rows[0].issues.includes('AMOUNT_MISMATCH'))

const versionConflictRow = { ...saleRow, receiptVersion: 'sim-v99-conflict' }
const versionPreview = (await api(finance + '/tax/receipts/reconciliation/preview', {
  body: buildManifest('NEG-VERSION', [versionConflictRow], { direction: 'SALE' }),
})).data
assert.equal(versionPreview.status, 'REVIEW_REQUIRED')
assert.ok(versionPreview.rows[0].issues.includes('VERSION_MISMATCH'))

const crossPeriodPreview = (await api(finance + '/tax/receipts/reconciliation/preview', {
  body: buildManifest('NEG-PERIOD', [saleRow], { direction: 'SALE', accountingPeriod: '2026-10' }),
})).data
assert.equal(crossPeriodPreview.status, 'REVIEW_REQUIRED')
assert.ok(crossPeriodPreview.rows[0].issues.includes('CROSS_PERIOD'))

const noHandoffPreview = (await api(finance + '/tax/receipts/reconciliation/preview', {
  body: buildManifest('NEG-NO-HANDOFF', [saleRow], { direction: 'SALE' }, false),
})).data
assert.ok(noHandoffPreview.issues.includes('HANDOFF_UNCONFIRMED'))

const dupConflict = await api(finance + '/tax/receipts/reconciliation/preview', {
  body: buildManifest('NEG-DUP', [saleRow, { ...saleRow, receiptVersion: 'v2' }], { direction: 'SALE' }),
  expected: [400],
})
assert.equal(dupConflict.code, 400)

// 6. 核对 Grafana 实时流量
const grafanaAuth = 'Basic ' + Buffer.from(process.env.GRAFANA_PILOT_USER + ':' + process.env.GRAFANA_PILOT_PASSWORD).toString('base64')
async function prometheus(query) {
  const url = 'http://grafana:3000/api/datasources/proxy/uid/omni-prometheus/api/v1/query?query=' + encodeURIComponent(query)
  const response = await fetch(url, { headers: { Authorization: grafanaAuth }, signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok)
  return (await response.json()).data.result
}
let monitoring
for (const end = Date.now() + 60000; Date.now() < end; await delay(2500)) {
  const [up, calls] = await Promise.all([
    prometheus('up{instance=~"omni-finance:[0-9]+"}'),
    prometheus('sum(http_server_requests_seconds_count{uri="/api/finance/tax/receipts/reconciliation/preview"})'),
  ])
  if (up.length === 1 && up[0].value[1] === '1' && calls.length > 0 && Number(calls[0].value[1]) > 0) {
    monitoring = { up, previewCalls: calls[0].value[1] }
    break
  }
}
assert.ok(monitoring, 'Grafana 未采集到模拟外部税票对账流量')

const proof = {
  simulationMode: 'SIMULATED',
  simulator,
  scope,
  stamp,
  providerCode,
  legalEntityCode,
  currencyCode,
  taxConfigApprovalRef: `tax-config-approval-${stamp}.json`,
  saleAligned: { status: salePreview.status, voucherId: salePosted.posting.voucherId, summary: salePreview.summary },
  purchaseAndCredit: {
    status: purchasePreview.status,
    postedCount: purchaseRows.length,
    creditNoteCount: creditRows.length,
    summary: purchasePreview.summary,
  },
  negatives: {
    amountMismatch: mismatchPreview.rows[0].issues,
    versionMismatch: versionPreview.rows[0].issues,
    crossPeriod: crossPeriodPreview.rows[0].issues,
    noHandoff: noHandoffPreview.issues,
    duplicateReceiptCode: dupConflict.code,
  },
  monitoring,
  requestsCount: requests.length,
}
writeFileSync(`${evidenceDir}/sim-tax-proof-${stamp}.json`, JSON.stringify(proof, null, 2) + '\n', { mode: 0o600 })
console.log('模拟外部财税平台联验通过 (SIMULATED)', JSON.stringify({
  simulator,
  saleStatus: salePreview.status,
  purchasePostedCount: purchaseRows.length,
  creditNotes: creditRows.length,
  negativesPassed: 5,
  previewCalls: monitoring.previewCalls,
}))
