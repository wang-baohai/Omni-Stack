import assert from 'node:assert/strict'
import { existsSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

const key = 'ERP-B05-S01'
assert.ok(existsSync('/.dockerenv') && process.env.ERP_ROUNDING_SCOPE === key)
assert.ok(process.env.OMNI_INTERNAL_API_TOKEN)
const directory = '/evidence/v1.0/WP-B05/S01/business'
const warehouseCode = 'WH-PILOT-01'
const inventory = 'http://omni-inventory:8080/api/internal/inventory'
const finance = 'http://omni-finance:8080/api/internal/finance'
const baseHeaders = {
  'X-Tenant-Id': '1',
  'X-Internal-Token': process.env.OMNI_INTERNAL_API_TOKEN,
}

async function fetchJson(url, options) {
  const response = await fetch(url, { ...options, signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok, new URL(url).pathname + ' HTTP ' + response.status)
  return response.json()
}

async function api(url, body, expected = 200) {
  const query = url.includes('?') ? '&tenantId=1' : '?tenantId=1'
  const result = await fetchJson(url + query, {
    method: body === undefined ? 'GET' : 'POST',
    headers: body === undefined ? baseHeaders : { ...baseHeaders, 'Content-Type': 'application/json' },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
  })
  assert.equal(result.code, expected, new URL(url).pathname + ' ' + (result.message ?? ''))
  return expected === 200 ? result.data : result.message
}

async function until(name, query, accept) {
  const deadline = Date.now() + 150000
  let result
  do {
    result = await query()
    if (accept(result)) return result
    await delay(3000)
  } while (Date.now() < deadline)
  throw new Error(name + ' 未得到预期结果: ' + JSON.stringify(result))
}

const balances = skuCode => api(inventory + '/balances?warehouseCode=' + warehouseCode + '&skuCode=' + skuCode)
const movements = skuCode => api(inventory + '/movements?warehouseCode=' + warehouseCode + '&skuCode=' + skuCode)
const voucher = (sourceDomain, sourceActionId, postingType) => api(finance + '/vouchers/by-source?'
  + new URLSearchParams({ ledgerCode: 'LEDGER-PILOT-01', sourceDomain, sourceActionId, postingType }))
const issue = (skuCode, sourceActionId, quantity) => ({
  warehouseCode, skuCode, sourceActionId, quantity,
  sourceDocumentId: key, businessDate: '2026-11-20 10:00:00',
})

async function salesIssue(sku, suffix, quantity, amount) {
  const action = key + '-' + suffix
  if (!(await movements(sku)).some(row => row.sourceActionId === action)) {
    const result = await api(inventory + '/issues', issue(sku, action, quantity))
    assert.equal(result.value, amount)
  }
  const posted = await until(action + ' 销售成本凭证', () => voucher('SALES', action, 'SALES_COGS'),
    result => result?.status === 'POSTED')
  assert.equal(Number(posted.totalDebit), Number(amount))
  assert.equal(Number(posted.totalCredit), Number(amount))
  assert.equal((await movements(sku)).filter(row => row.sourceActionId === action).length, 1)
  return { action, voucherId: posted.id, amount }
}

const first = await salesIssue('SKU-PILOT-001', 'V04-FIRST', '1.000000', '33.33')
const last = await salesIssue('SKU-PILOT-001', 'V04-LAST', '2.000000', '66.67')
const absorbed = await salesIssue('SKU-AVG-001', 'ONE-CENT', '1.000000', '33.34')
const cleared = await Promise.all(['SKU-PILOT-001', 'SKU-AVG-001'].map(balances))
for (const balance of cleared) {
  assert.equal(balance.availableQty, '0.000000')
  assert.equal(balance.value, '0.00')
}

const deniedAction = key + '-EXCESS'
const deniedSku = 'SKU-RET-001'
const denial = await api(inventory + '/production-issues', issue(deniedSku, deniedAction, '1.000000'), 409)
assert.match(denial, /估值异常/)
const deniedBalance = await balances(deniedSku)
assert.equal(deniedBalance.availableQty, '1.000000')
assert.equal(deniedBalance.value, '33.35')
assert.ok(!(await movements(deniedSku)).some(row => row.sourceActionId === deniedAction))
assert.equal((await voucher('MANUFACTURING', deniedAction, 'PROD_MATERIAL_ISSUE')) ?? null, null)

const scrape = 'http://prometheus:9090/api/v1/query?query='
await until('库存 Prometheus 抓取', () => fetchJson(scrape + encodeURIComponent('up{instance="omni-inventory:19909"}')),
  response => response.data.result.some(series => series.value[1] === '1'))
const grafana = 'http://grafana:3000'
const auth = Buffer.from(process.env.GRAFANA_PILOT_USER + ':' + process.env.GRAFANA_PILOT_PASSWORD).toString('base64')
const headers = { Authorization: 'Basic ' + auth, 'Content-Type': 'application/json' }
const { dashboard } = await fetchJson(grafana + '/api/dashboards/uid/omni-red', { headers })
const panel = dashboard.panels.find(row => row.title === '库存归零出库尾差')
assert.ok(panel)
const [query] = panel.targets
const series = await until('库存尾差 Grafana 实际数据', async () => {
  const response = await fetchJson(grafana + '/api/ds/query', {
    method: 'POST', headers, body: JSON.stringify({
      from: 'now-15m', to: 'now',
      queries: [{ ...query, datasource: panel.datasource, instant: false, range: true, intervalMs: 15000 }],
    }),
  })
  return (response.results[query.refId]?.frames ?? []).flatMap(frame => {
    const valueIndex = frame.schema.fields.findIndex(field => field.type === 'number')
    const result = frame.schema.fields[valueIndex]?.labels?.result
    if (!result) return []
    const valid = frame.data.values[valueIndex].filter(value => typeof value === 'number')
    return valid.length ? [{ result, value: Math.max(...valid) }] : []
  })
}, results => ['absorbed', 'rejected'].every(status => results.some(row => row.result === status && row.value >= 1)))

const summary = {
  warehouseCode, period: '2026-11', first, last, absorbed, cleared, deniedAction, denial, deniedBalance,
  monitoring: { dashboard: dashboard.uid, panel: panel.id, prometheusUp: true, series },
}
writeFileSync(directory + '/issue-summary.json', JSON.stringify(summary, null, 2) + '\n', { mode: 0o600 })
console.log('V-04、0.01 归零、0.02 拒绝及尾差面板通过', JSON.stringify(summary))
