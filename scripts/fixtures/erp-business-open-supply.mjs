import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, renameSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

const scope = 'ERP-B11-S03'
const directory = '/evidence/v1.0/WP-B11/S03/business'
const checkpoint = directory + '/open-supply-checkpoint.json'
const tokenFile = process.env.ERP_REPAIR_API_TOKEN
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenFile ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const token = JSON.parse(readFileSync(tokenFile, 'utf8')).pilot
const internalToken = process.env.ERP_MRP_INTERNAL_TOKEN
assert.ok(token && internalToken)

const purchase = '/api/procurement/purchase-order'
const plans = '/api/manufacturing/plans'
const entity = 'LE-PILOT-01'
const skuCode = 'SKU-PILOT-001'
const aliasCode = 'B11-MRP-ALIAS'
const source = JSON.parse(readFileSync(directory + '/procurement-source.json', 'utf8'))
const state = existsSync(checkpoint) ? JSON.parse(readFileSync(checkpoint, 'utf8')) : {
  date: new Date().toLocaleDateString('sv-SE', { timeZone: 'Asia/Shanghai' }), steps: {},
}

function save() {
  writeFileSync(checkpoint + '.next', JSON.stringify(state, null, 2) + '\n', { mode: 0o600 })
  renameSync(checkpoint + '.next', checkpoint)
}

function id(value) {
  assert.equal(typeof value, 'string')
  assert.match(value, /^[1-9][0-9]*$/)
  return value
}

async function request(host, path, headers, body, code) {
  const traceId = randomBytes(16).toString('hex')
  const method = body === undefined ? 'GET' : 'POST'
  const response = await fetch(host + path, {
    method, headers: {
      ...headers,
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      traceparent: `00-${traceId}-${randomBytes(8).toString('hex')}-01`,
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(30000),
  })
  const result = response.status === 401 ? { code: 401 } : await response.json()
  appendFileSync(directory + '/open-supply-http.jsonl', JSON.stringify({
    at: new Date().toISOString(), host, path, method, status: response.status, code: result.code, traceId,
  }) + '\n', { mode: 0o600 })
  assert.equal(result.code, code, `${method} ${path}: ${result.message ?? response.status}`)
  return result.data
}

function api(path, body) {
  return request('http://omni-frontend:3000', path, { Authorization: 'Bearer ' + token }, body, 200)
}

function internal(host, path, tenant = 1, code = 200, authenticated = true) {
  return request(`http://${host}:8080`, path, {
    'X-Tenant-Id': String(tenant), ...(authenticated ? { 'X-Internal-Token': internalToken } : {}),
  }, undefined, code)
}

async function write(name, path, body) {
  if (Object.hasOwn(state.steps, name)) return state.steps[name]
  assert.ok(!state.inflight, `先核对 ${state.inflight} 已写状态再接续试点`)
  state.inflight = name
  save()
  state.steps[name] = await api(path, body)
  delete state.inflight
  save()
  return state.steps[name]
}

function flatten(nodes) {
  return nodes.flatMap(node => [node, ...flatten(node.children ?? [])])
}

async function runPlan(key, transit, shortage) {
  const plan = await write(key, plans, {
    requestId: scope + '-' + key, legalEntityCode: entity, warehouseCode: 'WH-PILOT-01',
    demandFrom: state.date, demandTo: state.date,
  })
  assert.equal(plan.status, 'COMPLETED')
  assert.match(plan.inputWatermark, /^salesDemand=1,/)
  const matching = plan.lines.filter(line => line.skuCode === skuCode)
  assert.equal(matching.length, 1)
  const line = matching[0]
  assert.deepEqual([line.demandQty, line.availableQty, line.inTransitQty, line.shortageQty].map(Number),
    [15, 6, transit, shortage])
  return { planId: id(plan.id), inputWatermark: plan.inputWatermark, line }
}

async function verifyMonitoring() {
  const grafana = 'http://grafana:3000'
  const credential = Buffer.from(process.env.GRAFANA_QUALITY_USER + ':' + process.env.GRAFANA_QUALITY_PASSWORD)
  const headers = { Authorization: 'Basic ' + credential.toString('base64') }
  const hud = await fetch(grafana + '/api/dashboards/uid/omni-red', {
    headers, signal: AbortSignal.timeout(15000),
  })
  assert.ok(hud.ok, '读取 Grafana 公共 HTTP 看板')
  const { dashboard } = await hud.json()
  assert.ok(dashboard.panels.some(panel => panel.targets?.some(target =>
    target.expr?.includes('http_server_requests_seconds_count'))))
  const observations = []
  for (const [instance, method, uri] of [
    ['omni-procurement:19906', 'GET', '/api/internal/procurement/open-supply'],
    ['omni-manufacturing:19912', 'POST', plans],
  ]) {
    const selector = `instance="${instance}"`
    const query = `sum(http_server_requests_seconds_count{${selector},method="${method}",uri="${uri}"})`
    const end = Date.now() + 120000
    const results = []
    for (const expr of [`up{${selector}}`, query]) {
      let amount = 0
      do {
        const reply = await fetch(grafana + '/api/datasources/proxy/uid/omni-prometheus/api/v1/query?query='
          + encodeURIComponent(expr), { headers, signal: AbortSignal.timeout(15000) })
        assert.ok(reply.ok, 'Grafana Prometheus 数据源 HTTP ' + reply.status)
        const payload = await reply.json()
        amount = Number(payload.data.result[0]?.value[1] ?? 0)
        if (amount > 0) break
        await delay(3000)
      } while (Date.now() < end)
      assert.ok(amount > 0, `缺少请求观测 ${expr}`)
      results.push(amount)
    }
    observations.push({ instance, method, uri, up: results[0], requests: results[1] })
  }
  return { dashboardUid: dashboard.uid, observations }
}

const sku = (await api('/api/master/skus/list?keyword=' + skuCode)).records.find(row => row.skuCode === skuCode)
assert.ok(sku?.baseUnit)
const po = await api(purchase + '/' + id(source.purchaseId))
assert.equal(po.status, 'PARTIAL_RECEIVED')
const poLine = po.lines.find(line => line.id === source.purchaseLineId)
assert.deepEqual([poLine.quantity, poLine.receivedQuantity, poLine.remainingQuantity].map(Number), [10, 6, 4])

const categories = flatten(await api('/api/procurement/material/category/list'))
const material = await write('alias-material', '/api/procurement/material', {
  categoryId: id(categories.find(row => row.categoryCode === 'LAPTOP')?.id),
  materialCode: aliasCode, materialName: scope + ' 来源物料', unit: sku.baseUnit, assetManaged: false,
})
const draft = await write('alias-order', purchase + '/direct', {
  requestId: scope + '-ALIAS', legalEntityCode: entity, supplierId: '1', title: scope + ' 映射采购',
  currencyCode: 'CNY', expectedDeliveryDate: state.date, deliveryAddress: '隔离试点仓',
  contactName: '试点收货岗', contactPhone: '00000000000',
  lines: [{ materialId: id(material.id), quantity: '3.000000', unitPrice: '100.00', unit: sku.baseUnit }],
})
const aliasPath = purchase + '/' + id(draft.id)
const sent = await write('alias-send', aliasPath + '/send', { version: draft.version })
const alias = await write('alias-confirm', aliasPath + '/confirm', { version: sent.version })
assert.equal(alias.status, 'CONFIRMED')

const supply = '/api/internal/procurement/open-supply'
const query = (tenant, legalEntity) => `${supply}?tenantId=${tenant}&legalEntityCode=${legalEntity}`
const own = await internal('omni-procurement', query(1, entity))
assert.ok(own.every(row => row.legalEntityCode === entity))
assert.deepEqual(own.filter(row => row.materialCode === skuCode && row.unit === sku.baseUnit)
  .map(row => Number(row.remainingQty)), [4])
assert.equal(own.find(row => row.materialCode === skuCode && row.unit === 'BOX')?.remainingQty, '31.000000')
assert.equal(own.find(row => row.materialCode === aliasCode)?.remainingQty, '3.000000')
const otherEntity = await internal('omni-procurement', query(1, 'LE-PILOT-02'))
assert.deepEqual(otherEntity.map(row => Number(row.remainingQty)), [17])
const otherTenant = await internal('omni-procurement', query(2, entity), 2)
assert.deepEqual(otherTenant.map(row => Number(row.remainingQty)), [23])
await internal('omni-procurement', query(2, entity), 1, 403)
await internal('omni-procurement', query(1, entity), 1, 401, false)
const legacy = await internal('omni-procurement', supply + '?tenantId=1')
assert.deepEqual(legacy.map(row => row.materialId).sort(), own.map(row => row.materialId).sort())

const quote = await write('quote', '/api/sales/quote', {
  requestId: scope + '-QUOTE', opportunityId: '1', legalEntityCode: entity, currencyCode: 'CNY',
  lines: [{ skuId: id(sku.id), quantity: '15.000000', unitPrice: '150.00', discountRate: '0' }],
})
const sales = await write('order', '/api/sales/quote/' + id(quote.id) + '/confirm', { confirmRequestId: scope + '-SO' })
assert.equal(sales.status, 'CONFIRMED')
const before = await runPlan('BEFORE-MAPPING', 4, 5)
const mapping = await write('mapping', '/api/master/source-mappings/import', {
  records: [{ sourceDomain: 'PROCUREMENT', sourceType: 'MATERIAL', sourceId: aliasCode,
    sourceCode: skuCode, sourceName: material.materialName, unit: sku.baseUnit }],
})
assert.equal(mapping.items[0].targetType, 'SKU')
assert.equal(id(mapping.items[0].targetId), id(sku.id))
const after = await runPlan('AFTER-MAPPING', 7, 2)
const persisted = (await api(plans)).find(row => row.id === after.planId)
assert.deepEqual(persisted?.lines.find(line => line.id === after.line.id), after.line)

const result = {
  entity, sku: { id: sku.id, code: skuCode, unit: sku.baseUnit }, source,
  aliasPurchaseId: alias.id, aliasMaterialId: material.id, aliasCode, salesOrderId: sales.id,
  before, after, otherEntity, otherTenant, own, monitoring: await verifyMonitoring(),
}
writeFileSync(directory + '/open-supply-summary.json', JSON.stringify(result, null, 2) + '\n', { mode: 0o600 })
console.log('同法人同 SKU 在途、受控映射及 Grafana 已核对', JSON.stringify(result))
