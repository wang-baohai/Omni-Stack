import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

const scope = 'ERP-B11-S02-INVENTORY-OPENING'
const directory = '/evidence/v1.0/WP-B11/S02/business'
const origin = 'http://omni-frontend:3000'
const route = '/api/finance/opening/inventory'
const readerName = 'erp_b11_opening_reader'
const warehouseCode = 'WH-PILOT-01'
const openingDate = '2026-11-01'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
const internal = process.env.ERP_OPENING_INTERNAL_TOKEN
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const identities = JSON.parse(readFileSync(tokenPath, 'utf8'))
assert.ok(identities.pilot && internal)
const stamp = tokenPath.split('/').at(-1).slice('tokens-'.length, -'.json'.length)
const requests = []

async function api(path, { body, actor = 'pilot', code = 200, httpStatus } = {}) {
  const isInternal = actor === 'inventory-internal'
  const base = isInternal ? 'http://omni-inventory:8080' : origin
  const trace = randomBytes(16).toString('hex')
  const method = body ? 'POST' : 'GET'
  const response = await fetch(base + path, { method, headers: {
    ...(isInternal ? { 'X-Internal-Token': internal, 'X-Tenant-Id': '1' } : { Authorization: `Bearer ${identities[actor]}` }),
    ...(body ? { 'Content-Type': 'application/json' } : {}),
    traceparent: `00-${trace}-${randomBytes(8).toString('hex')}-01`,
  }, body: body ? JSON.stringify(body) : undefined, signal: AbortSignal.timeout(25000) })
  const result = await response.json()
  requests.push({ path, method, actor, status: response.status, code: result.code, trace: response.headers.get('x-trace-id') ?? trace })
  if (httpStatus !== undefined) assert.equal(response.status, httpStatus, `${method} ${path}`)
  assert.equal(result.code, code, `${method} ${path}: ${result.message ?? ''}`)
  return result.data
}

if (process.argv[2] === 'setup') {
  const users = await api('/api/auth/user/list?page=1&size=100')
  if (!users.records.some(user => user.username === readerName)) {
    await api('/api/auth/user', { body: { tenantId: 1, username: readerName, password: 'B11!' + randomBytes(18).toString('hex') } })
  }
  console.log('普通验收账号已准备')
  process.exit(0)
}
assert.equal(process.argv[2], 'verify')
assert.ok(identities.reader)
const lines = [
  { sourceDocumentId: 'LEGACY-STOCK', sourceLineId: '1', skuCode: 'SKU-PILOT-001', baseUnit: '件',
    quantity: '2', value: '20.50', batchNo: 'LEGACY-L01', expiryDate: '2027-11-30' },
  { sourceDocumentId: 'LEGACY-STOCK', sourceLineId: '2', skuCode: 'SKU-PILOT-001', baseUnit: '件',
    quantity: '1', value: '12.25', batchNo: 'LEGACY-L01', expiryDate: '2027-11-30' },
  { sourceDocumentId: 'LEGACY-STOCK', sourceLineId: '3', skuCode: 'SKU-AVG-001', baseUnit: '件',
    quantity: '5', value: '67.25' },
]
const batchKey = scope
const body = { batchKey, warehouseCode, lines }
const opening = { batchKey, openingDate, memo: '隔离试点库存期初',
  lines: [{ accountCode: '1405', debit: '100.00' }, { accountCode: '4001', credit: '100.00' }] }
const readOpening = () => api(`${route}?batchKey=${batchKey}`)
const valuation = date => api(`/api/internal/inventory/valuation?tenantId=1&warehouseCode=${warehouseCode}&asOfDate=${date}`,
  { actor: 'inventory-internal' })
const change = (index, values) => lines.map((line, i) => i === index ? { ...line, ...values } : line)
const proof = { batchKey, requests }
try {
  const gl = await api('/api/finance/opening/import', { body: opening })
  assert.ok(gl.voucherId)
  await api(route, { body, actor: 'reader', code: 403, httpStatus: 403 })
  await api(route, { body: { ...body, lines: change(0, { value: '20.49' }) }, code: 409 })

  const before = await readOpening()
  proof.initialStatus = before.status
  if (before.status === 'PENDING') {
    await api(route, { body: { ...body, lines: change(0, { baseUnit: '箱' }) }, code: 409 })
    await api(route, { body: { ...body, lines: change(1, { expiryDate: '2027-10-31' }) }, code: 409 })
    const untouched = await valuation(openingDate)
    assert.deepEqual([(await readOpening()).status, untouched.totalValue, Number(untouched.totalQty)], ['PENDING', '0.00', 0])
    proof.invalidInputLeavesOpeningPending = true
  } else {
    assert.equal(before.status, 'MATCHED')
  }

  const imported = await api(route, { body })
  const importTrace = requests.at(-1).trace
  assert.deepEqual([imported.status, imported.voucherId, imported.stockControlAmount, imported.inventory.openingDate,
    imported.inventory.totalQuantity, imported.inventory.totalValue], ['MATCHED', gl.voucherId, '100.00', openingDate, '8.000000', '100.00'])
  assert.deepEqual(imported.inventory.lines.map(row => row.sourceLineId).sort(), ['1', '2', '3'])
  assert.equal(new Set(imported.inventory.lines.map(row => row.movementId)).size, 3)
  const reordered = [...lines].reverse().map(line => ({ ...line, quantity: Number(line.quantity).toFixed(6) }))
  assert.deepEqual(await api(route, { body: { ...body, lines: reordered } }), imported)
  await api(route, { body: { ...body, lines: change(0, { batchNo: 'LEGACY-L02' }) }, code: 409 })
  assert.deepEqual(await readOpening(), imported)

  const [trial, stock, earlier] = await Promise.all([api('/api/finance/report/trial-balance?periodCode=2026-11'),
    valuation(openingDate), valuation('2026-10-31')])
  const stockAccount = trial.lines.find(row => row.accountCode === '1405')
  assert.deepEqual([trial.balanced, stockAccount?.balance, stock.valuationComplete, stock.effectiveAsOfDate,
    stock.totalQty, stock.totalValue, earlier.totalValue, Number(earlier.totalQty)],
  [true, '100.00', true, openingDate, '8.000000', '100.00', '0.00', 0])
  proof.imported = imported
  proof.valuation = { ledgerValue: stockAccount.balance, totalValue: stock.totalValue, totalQty: stock.totalQty,
    earlierValue: earlier.totalValue }

  const grafana = 'http://grafana:3000/api/datasources/proxy/uid/omni-prometheus/api/v1/query?query='
  const authorization = 'Basic ' + Buffer.from(`${process.env.GRAFANA_PILOT_USER}:${process.env.GRAFANA_PILOT_PASSWORD}`).toString('base64')
  async function series(query) {
    const response = await fetch(grafana + encodeURIComponent(query), { headers: { authorization }, signal: AbortSignal.timeout(15000) })
    assert.ok(response.ok, `Grafana HTTP ${response.status}`)
    const data = await response.json()
    assert.equal(data.status, 'success')
    return data.data.result
  }
  const deadline = Date.now() + 90000
  const expectedTraceServices = ['omni-finance', 'omni-inventory']
  if (before.status === 'PENDING') expectedTraceServices.push('omni-master')
  do {
    const [up, traffic, trace] = await Promise.all([
      series('up{job="omni-platform",instance=~"omni-(finance|inventory|master):[0-9]+"}'),
      series('sum by (instance,uri) (http_server_requests_seconds_count{job="omni-platform",method="POST",status="200",uri=~"/api/finance/opening/inventory|/api/internal/inventory/openings"})'),
      fetch(`http://tempo:3200/api/traces/${importTrace}`, { signal: AbortSignal.timeout(15000) }),
    ])
    const traceData = trace.ok ? await trace.json() : {}
    const traced = [...new Set((traceData.batches ?? traceData.resourceSpans ?? []).flatMap(batch => (batch.resource?.attributes ?? [])
      .filter(attribute => attribute.key === 'service.name').map(attribute => attribute.value.stringValue)))].sort()
    proof.monitoring = { up, traffic, importTrace, traced }
    if (up.filter(row => Number(row.value[1]) === 1).length === 3 && traffic.filter(row => Number(row.value[1]) > 0).length === 2
        && expectedTraceServices.every(service => traced.includes(service))) break
    if (Date.now() >= deadline) assert.fail('Grafana 或 Tempo 未取得本轮库存期初证据')
    await delay(5000)
  } while (true)
  proof.passed = true
  console.log('库存期初、原源行、重放、越权和总账控制额已核对')
} finally {
  writeFileSync(`${directory}/inventory-opening-${stamp}.json`, JSON.stringify(proof, null, 2) + '\n', { mode: 0o600 })
}
