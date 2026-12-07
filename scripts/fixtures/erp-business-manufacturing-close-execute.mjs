import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

// WP-B08-S04 制造 2026-11 正式月结验收脚本（v1.1 维护者批准口径）
const scope = 'ERP-B08-S04-CLOSE'
const evidence = '/evidence/v1.0'
const period = '2026-11'
const endDate = '2026-11-30'
const batchKey = 'ERP-B08-S04-CLOSE-2026-11'
const entity = 'LE-PILOT-01'
const ledger = 'LEDGER-PILOT-01'
const warehouse = 'WH-PILOT-01'
const timeZone = 'Asia/Shanghai'
const today = new Intl.DateTimeFormat('sv-SE', { timeZone, year: 'numeric', month: '2-digit', day: '2-digit' }).format()
const origin = 'http://omni-frontend:3000'
const finance = '/api/finance'
const ledgerId = process.argv[2]
const tokenPath = process.env.ERP_REPAIR_API_TOKEN

assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(ledgerId ?? '', /^[1-9][0-9]*$/)
assert.ok(today > endDate, `正式月结须晚于账期截止日 ${endDate}，当前为 ${today}`)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)

const batch = tokenPath.split('/').at(-1).slice('tokens-'.length, -'.json'.length)
const { pilot } = JSON.parse(readFileSync(tokenPath, 'utf8'))
const internal = process.env.ERP_MFG_INTERNAL_TOKEN
assert.ok(pilot && internal)

const proofPath = `${evidence}/WP-B08/S04/business/manufacturing-close-execute-${batch}.json`
const requests = []

async function callApi(base, path, body, allowCodes = [200]) {
  const internalCall = base !== origin
  const method = body === undefined ? 'GET' : 'POST'
  const trace = randomBytes(16).toString('hex')
  const headers = {
    ...(internalCall ? { 'X-Tenant-Id': '1', 'X-Internal-Token': internal } : { Authorization: `Bearer ${pilot}` }),
    ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    traceparent: `00-${trace}-${randomBytes(8).toString('hex')}-01`,
  }
  const response = await fetch(base + path, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(30000),
  })
  const result = await response.json()
  requests.push({
    path,
    method,
    status: response.status,
    code: result.code,
    trace: response.headers.get('x-trace-id') ?? trace,
  })
  assert.ok(allowCodes.includes(result.code), `${method} ${path} HTTP=${response.status} code=${result.code} ${result.message ?? ''}`)
  return result
}

const getFinance = path => callApi(origin, finance + path).then(r => r.data)
const postFinance = (path, body, allowCodes = [200]) => callApi(origin, finance + path, body, allowCodes)

// 1. 关账前只读对账与 C-11/C-20 核对
const beforeClosing = await getFinance(`/closing?periodCode=${period}`)
const beforeReconciliation = await getFinance(`/report/reconciliation?periodCode=${period}`)
const stock = (await callApi('http://omni-inventory:8080',
  `/api/internal/inventory/valuation?tenantId=1&warehouseCode=${warehouse}&asOfDate=${endDate}`)).data
const wip = (await callApi('http://omni-manufacturing:8080',
  `/api/internal/manufacturing/wip-summary?tenantId=1&period=${period}&legalEntityCode=${entity}&asOfDate=${endDate}`)).data

assert.equal(beforeReconciliation.balanced, true, JSON.stringify(beforeReconciliation.items))
for (const name of ['AR_CONTROL', 'AP_CONTROL', 'RECEIPT_ACCRUAL', 'BANK_RECONCILIATION', 'INVENTORY_GL', 'WIP_CONTROL']) {
  const row = beforeReconciliation.items.find(item => item.name === name)
  assert.equal(row?.status, 'OK', `${name}: ${row?.detail}`)
}
assert.deepEqual([stock.totalValue, wip.totalEndingWip], ['100.00', '0.00'])

// 2. 授权执行正式月结 + 同键幂等重放
const closeCmd = { periodCode: period, batchKey }
const close = (await postFinance('/closing', closeCmd)).data
assert.equal(close.status, 'CLOSED', close.checkResult)
assert.match(close.closingVoucherId ?? '', /^[1-9][0-9]*$/)
assert.equal(close.reconciliationSnapshot?.balanced, true)

const replay = (await postFinance('/closing', closeCmd)).data
assert.deepEqual([replay.id, replay.status, replay.closingVoucherId], [close.id, 'CLOSED', close.closingVoucherId])

// 3. 核对结转后试算平衡与损益科目归零、本年利润 4103 结转分录
const afterClosing = await getFinance(`/closing?periodCode=${period}`)
assert.deepEqual([afterClosing.periodStatus, afterClosing.batch?.id, afterClosing.batch?.closingVoucherId],
  ['CLOSED', close.id, close.closingVoucherId])

const trialAfter = await getFinance(`/report/trial-balance?periodCode=${period}`)
assert.equal(trialAfter.balanced, true)
const gl = code => trialAfter.lines.find(row => row.accountCode === code)?.balance ?? '0.00'
assert.deepEqual([gl('1405'), gl('5001'), gl('5101'), gl('6711')], ['100.00', '0.00', '0.00', '0.00'])

const drillProfit = await getFinance(`/report/drill?periodCode=${period}&accountCode=4103`)
const carryLine = drillProfit.lines.find(row => row.voucherId === close.closingVoucherId)
assert.ok(carryLine, '本年利润 4103 未找到结转凭证')
assert.equal(carryLine.debit, '35.00')

// 4. 锁期验证：向已关账期间 2026-11 尝试新期初/凭证过账必须被拒绝
const lockTest = await postFinance('/opening/import', {
  batchKey: `${scope}-LOCK-PROBE`,
  openingDate: endDate,
  lines: [
    { accountCode: '1002', debit: '1.00' },
    { accountCode: '4001', credit: '1.00' },
  ],
}, [409, 423, 400])
assert.notEqual(lockTest.code, 200, '已关账期间不应允许新过账')

// 5. Grafana 实际流量与抓取验证
const grafanaAuth = 'Basic ' + Buffer.from(process.env.GRAFANA_PILOT_USER + ':' + process.env.GRAFANA_PILOT_PASSWORD).toString('base64')
async function prometheus(query) {
  const url = 'http://grafana:3000/api/datasources/proxy/uid/omni-prometheus/api/v1/query?query=' + encodeURIComponent(query)
  const response = await fetch(url, { headers: { Authorization: grafanaAuth }, signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok, `Grafana HTTP ${response.status}`)
  return (await response.json()).data.result
}

const deadline = Date.now() + 90000
let monitoring
do {
  const [up, closingPost] = await Promise.all([
    prometheus('up{instance=~"omni-(finance|inventory|manufacturing):[0-9]+"}'),
    prometheus('sum by (uri,method) (http_server_requests_seconds_count{uri="/api/finance/closing",method="POST"})'),
  ])
  if (up.length === 3 && up.every(row => row.value[1] === '1')
      && closingPost.some(row => Number(row.value[1]) > 0)) {
    monitoring = { dataSource: 'omni-prometheus', up, closingPost }
    break
  }
  await delay(2500)
} while (Date.now() < deadline)
assert.ok(monitoring, 'Grafana 未采集到制造正式月结的 POST /api/finance/closing 流量')

const proof = {
  mode: 'FORMAL_CLOSE_V1_1',
  today,
  period,
  endDate,
  entity,
  ledger,
  ledgerId,
  warehouse,
  batchKey,
  beforeClosingStatus: beforeClosing.periodStatus,
  close,
  replayMatched: replay.id === close.id && replay.closingVoucherId === close.closingVoucherId,
  balancesAfter: {
    inventory1405: gl('1405'),
    wip5001: gl('5001'),
    overhead5101: gl('5101'),
    scrap6711: gl('6711'),
    profitCarryLine: carryLine,
  },
  lockProbe: { code: lockTest.code, message: lockTest.message },
  monitoring,
  requests,
}
writeFileSync(proofPath, JSON.stringify(proof, null, 2) + '\n', { mode: 0o600 })
console.log('制造 2026-11 正式月结通过', JSON.stringify({
  today,
  period,
  batchId: close.id,
  closingVoucherId: close.closingVoucherId,
  status: close.status,
  balancesAfter: {
    '1405': gl('1405'),
    '5001': gl('5001'),
    '5101': gl('5101'),
    '6711': gl('6711'),
    '4103_carry_debit': carryLine.debit,
  },
  lockProbeCode: lockTest.code,
}))
