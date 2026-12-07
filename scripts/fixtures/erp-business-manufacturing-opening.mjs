import assert from 'node:assert/strict'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'

const scope = 'ERP-B08-S01'
const date = '2026-11-01'
const period = '2026-11'
const legalEntity = 'LE-PILOT-01'
const frontend = 'http://omni-frontend:3000'
const finance = frontend + '/api/finance'

assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const pilot = JSON.parse(readFileSync(tokenPath, 'utf8')).pilot
const internal = process.env.ERP_MFG_INTERNAL_TOKEN
assert.ok(pilot && internal)

const requests = []
async function api(url, { body, internalCall = false } = {}) {
  const response = await fetch(url, {
    method: body ? 'POST' : 'GET',
    headers: {
      'X-Tenant-Id': '1',
      ...(internalCall ? { 'X-Internal-Token': internal } : { Authorization: 'Bearer ' + pilot }),
      ...(body ? { 'Content-Type': 'application/json' } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
    signal: AbortSignal.timeout(25000),
  })
  const result = await response.json()
  requests.push({ url, method: body ? 'POST' : 'GET', status: response.status,
    code: result.code, traceId: response.headers.get('x-trace-id') })
  assert.equal(result.code, 200, url + ' ' + (result.message ?? ''))
  return result.data
}

const entities = await api(frontend + '/api/master/legal-entities/authorized')
const entity = entities.find(value => value.entityCode === legalEntity)
assert.equal(entity?.baseCurrency, 'CNY')

const stock = await api('http://omni-inventory:8080/api/internal/inventory/valuation'
  + '?tenantId=1&warehouseCode=WH-PILOT-01&asOfDate=' + date, { internalCall: true })
assert.deepEqual([stock.legalEntityCode, stock.effectiveAsOfDate, stock.valuationComplete, stock.totalValue],
  [legalEntity, date, true, '100.00'])
assert.equal(Number(stock.totalQty), 10)
assert.ok(stock.lines.some(line => line.skuCode === 'SKU-AVG-001' && line.value === '100.00'))

const wip = await api('http://omni-manufacturing:8080/api/internal/manufacturing/wip-summary'
  + '?tenantId=1&period=' + period + '&legalEntityCode=' + legalEntity + '&asOfDate=' + date, { internalCall: true })
assert.deepEqual([wip.scope, wip.legalEntityCode, wip.asOfDate, wip.totalEndingWip, wip.pendingCostCount, wip.sourceGapCount],
  ['LEGAL_ENTITY', legalEntity, date, '0.00', 0, 0])

const opening = { batchKey: scope + '-OPENING', openingDate: date, memo: '制造成本隔离试点期初',
  lines: [{ accountCode: '1405', debit: '100.00' }, { accountCode: '4001', credit: '100.00' }] }
const first = await api(finance + '/opening/import', { body: opening })
const repeated = await api(finance + '/opening/import', { body: opening })
assert.ok(first.voucherId)
assert.deepEqual([repeated.id, repeated.voucherId, first.totalDebit, first.totalCredit],
  [first.id, first.voucherId, '100.00', '100.00'])
const ledger = await api(finance + '/report/trial-balance?periodCode=' + period)
const balance = code => ledger.lines.find(line => line.accountCode === code)?.balance ?? '0.00'
assert.deepEqual([ledger.periodCode, ledger.balanced, balance('1405'), balance('5001'),
  balance('1002'), balance('1122'), balance('2202')], [period, true, '100.00', '0.00', '0.00', '0.00', '0.00'])

const evidence = { entity: { id: entity.id, code: legalEntity, currency: entity.baseCurrency }, stock, wip,
  opening: first, repeated, trialBalance: ledger, requests }
writeFileSync('/evidence/v1.0/WP-B08/S01/business/manufacturing-opening.json', JSON.stringify(evidence, null, 2), { mode: 0o600 })
console.log('制造期初库存 100.00 元、在制 0.00 元、总账期初及重复导入已核对')
