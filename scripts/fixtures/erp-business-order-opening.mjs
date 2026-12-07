import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { existsSync, readFileSync, renameSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

const scope = 'ERP-B11-S02-ORDER-OPENING'
const directory = '/evidence/v1.0/WP-B11/S02/business'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
const sku = process.env.ERP_ORDER_OPENING_SKU
const customer = process.env.ERP_OPENING_CUSTOMER
const internalToken = process.env.ERP_ORDER_OPENING_INTERNAL_TOKEN
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope && internalToken)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
assert.match(sku ?? '', /^[1-9][0-9]*$/)
assert.match(customer ?? '', /^[1-9][0-9]*$/)
const identities = JSON.parse(readFileSync(tokenPath, 'utf8'))
const stamp = tokenPath.split('/').at(-1).slice(7, -5)
const purchase = '/api/procurement/purchase-order'
const sales = '/api/sales/order'
const goods = '/api/procurement/goods-receipt'
const finance = '/api/finance'
const purchaseSku = 'SKU-PILOT-001'
const salesSku = 'SKU-AVG-001'
const statePath = directory + '/order-opening-checkpoint.json'
const state = existsSync(statePath) ? JSON.parse(readFileSync(statePath, 'utf8')) : {}
const proof = { scope, requests: [] }

function save() {
  writeFileSync(statePath + '.next', JSON.stringify(state, null, 2) + '\n', { mode: 0o600 })
  renameSync(statePath + '.next', statePath)
}

async function api(path, { body, actor = 'pilot', codes = [200], internal } = {}) {
  const method = body === undefined ? 'GET' : 'POST'
  const trace = randomBytes(16).toString('hex')
  assert.ok(internal || identities[actor])
  const host = internal ? 'http://' + internal + ':8080' : 'http://omni-frontend:3000'
  const response = await fetch(host + path, { method, headers: {
    ...(internal ? { 'X-Tenant-Id': '1', 'X-Internal-Token': internalToken } : { Authorization: 'Bearer ' + identities[actor] }),
    ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    traceparent: `00-${trace}-${randomBytes(8).toString('hex')}-01`,
  }, signal: AbortSignal.timeout(30000), body: body === undefined ? undefined : JSON.stringify(body) })
  const payload = await response.json().catch(() => ({ code: response.status }))
  proof.requests.push({ path, method, actor: internal || actor, http: response.status, code: payload.code,
    trace: response.headers.get('x-trace-id') ?? trace })
  assert.ok(codes.includes(payload.code), `${method} ${path}: ${payload.code} ${payload.message ?? ''}`)
  return payload.data
}

async function until(name, read, pass) {
  const deadline = Date.now() + 110000
  let result
  do {
    result = await read()
    if (pass(result)) return result
    await delay(2500)
  } while (Date.now() < deadline)
  assert.fail(name + '未就绪 ' + JSON.stringify(result))
}

function flatten(nodes) {
  return nodes.flatMap(row => [row, ...flatten(row.children ?? [])])
}

async function material(code = purchaseSku) {
  const page = await api('/api/procurement/material/list?keyword=' + code)
  const existing = page.records.find(row => row.materialCode === code)
  if (existing) return existing
  const categories = flatten(await api('/api/procurement/material/category/list'))
  const categoryId = categories.find(row => row.categoryCode === 'LAPTOP').id
  return api('/api/procurement/material', { body: {
    categoryId, materialCode: code, materialName: scope + '-' + code, unit: '件', assetManaged: false,
  } })
}

const meta = { batchKey: scope, sourceSystem: 'LEGACY-TRADE', legalEntityCode: 'LE-PILOT-01', currencyCode: 'CNY',
  cutoverDate: '2026-11-01', approvalRef: scope + '-隔离技术样例', expectedOrderCount: 1, expectedOpenLineCount: 1 }
const openingUrl = (path, batch = scope) => `${path}/opening?batchKey=${batch}`
const balance = skuCode => api('/api/inventory/balances?warehouseCode=WH-PILOT-01&skuCode=' + skuCode)
const match = po => api(`/api/internal/procurement/purchase-orders/${po}/match-context?tenantId=1`, {
  internal: 'omni-procurement',
})

async function importPurchase(item) {
  assert.equal(item.assetManaged, false)
  const line = { sourceLineId: 'PO-LINE-1', lineNo: 1, itemId: item.id, unit: '件',
    orderedQty: '10', fulfilledQty: '6', waivedQty: '0', openQty: '4', legacyRef: 'LEGACY-GR-16',
    unitPrice: '100' }
  const order = { sourceOrderId: 'LEGACY-PO-01', sourceOrderNo: 'OLD-PO-001', orderDate: '2026-10-16', partnerId: '1',
    delivery: { title: scope, expectedDate: '2026-11-27', address: '隔离试点收货仓', contactName: '值班收货岗',
      contactPhone: '00000000000' }, lines: [line] }
  const command = { ...meta, expectedNetAmount: '400.0000', orders: [order] }
  await api(purchase + '/opening', { body: command, actor: 'reader', codes: [403] })
  const before = await api(openingUrl(purchase), { codes: [200, 404] })
  if (!before) {
    await api(purchase + '/opening', { body: { ...command, expectedNetAmount: '399.9999' }, codes: [409] })
    const unmapped = await material('B11-ORDER-MISSING-SKU')
    await api(purchase + '/opening', { body: { ...command, orders: [{ ...order, lines: [{ ...line, itemId: unmapped.id }] }] },
      codes: [409] })
    await api(openingUrl(purchase), { codes: [404] })
    state.purchaseMappingDenial = true
    save()
  }
  const receipt = await api(purchase + '/opening', { body: command })
  if (!before) {
    state.purchaseTrace = proof.requests.at(-1).trace
    save()
  }
  assert.deepEqual([receipt.status, receipt.netAmount, receipt.orderCount, receipt.openLineCount],
    ['MATCHED', '400.0000', 1, 1])
  assert.deepEqual(await api(openingUrl(purchase)), receipt)
  assert.deepEqual(await api(purchase + '/opening', { body: {
    ...command, expectedNetAmount: '400', orders: [{ ...order, lines: [{ ...line, openQty: '4.000000', unitPrice: '100.00' }] }],
  } }), receipt)
  const otherBatch = scope + '-DUP-PO'
  await api(purchase + '/opening', { body: { ...command, batchKey: otherBatch }, codes: [409] })
  await api(openingUrl(purchase, otherBatch), { codes: [404] })
  const imported = receipt.orders[0]
  const po = await api(purchase + '/' + imported.orderId)
  assert.equal(po.sourceType, 'OPENING')
  assert.equal(po.openingDate, '2026-11-01')
  assert.deepEqual(po.lines.map(row => [row.id, Number(row.quantity)]), [[imported.lines[0].orderLineId, 4]])
  return { receipt, po, lineId: imported.lines[0].orderLineId }
}

async function importSales() {
  const line = { sourceLineId: 'SO-LINE-1', lineNo: 1, itemId: sku, unit: '件', orderedQty: '5',
    fulfilledQty: '2', waivedQty: '1', openQty: '2', legacyRef: 'LEGACY-SHIP-2-WAIVE-1',
    unitPrice: '30', discountRate: '0.10' }
  const closed = { ...line, sourceLineId: 'SO-LINE-2', lineNo: 2, orderedQty: '1', fulfilledQty: '1',
    waivedQty: '0', openQty: '0', legacyRef: 'LEGACY-SHIP-1' }
  const order = { sourceOrderId: 'LEGACY-SO-01', sourceOrderNo: 'OLD-SO-001', orderDate: '2026-10-18', partnerId: customer,
    lines: [line, closed] }
  const command = { ...meta, expectedNetAmount: '54.00', orders: [order] }
  await api(sales + '/opening', { body: command, actor: 'reader', codes: [403] })
  await api(openingUrl(sales), { actor: 'reader', codes: [403] })
  const before = await api(openingUrl(sales), { codes: [200, 404] })
  if (!before) {
    const other = { ...order, sourceOrderId: 'LEGACY-SO-02', lines: [{ ...line, unit: '箱' }] }
    await api(sales + '/opening', { body: {
      ...command, expectedNetAmount: '108.00', expectedOrderCount: 2, expectedOpenLineCount: 2, orders: [order, other],
    }, codes: [409] })
    await api(openingUrl(sales), { codes: [404] })
    state.salesRollback = true
    save()
  }
  const receipt = await api(sales + '/opening', { body: command })
  if (!before) {
    state.salesTrace = proof.requests.at(-1).trace
    save()
  }
  assert.deepEqual([receipt.status, receipt.netAmount, receipt.orderCount, receipt.openLineCount],
    ['MATCHED', '54.00', 1, 1])
  assert.deepEqual(await api(openingUrl(sales)), receipt)
  assert.deepEqual(await api(sales + '/opening', { body: { ...command, orders: [{ ...order, lines: [closed, line] }] } }), receipt)
  const imported = receipt.orders[0]
  const so = await api(sales + '/' + imported.orderId)
  assert.ok(so.quoteId == null && so.opportunityId == null && imported.lines[1].orderLineId == null)
  assert.deepEqual(so.lines.map(row => [row.id, Number(row.quantity)]), [[imported.lines[0].orderLineId, 2]])
  return { receipt, so, lineId: imported.lines[0].orderLineId }
}

async function receive(imported) {
  const { po, lineId } = imported
  const prepare = { poId: po.id, receiveTime: '2026-11-06 10:00:00', remark: scope,
    lines: [{ poLineId: lineId, receivedQuantity: '2', qualityStatus: 'PENDING' }] }
  if (!state.receiptId) {
    const before = await match(po.id)
    assert.deepEqual([Number(before.lines[0].remainingQty), Number(before.lines[0].invoiceEligibleQty)], [4, 0])
    await api(goods, { body: { ...prepare, receiveTime: '2026-10-31 10:00:00' }, codes: [409] })
    await api(goods, { body: { ...prepare, lines: [{ ...prepare.lines[0], receivedQuantity: '5' }] }, codes: [409] })
    const page = await api(`${goods}/list?page=1&size=100&poId=${po.id}`)
    const existing = page.records.find(row => row.remark === scope)
    state.receiptId = (existing ?? await api(goods, { body: prepare })).id
    save()
  }
  const path = goods + '/' + state.receiptId
  let receipt = await api(path)
  if (receipt.status === 'DRAFT') {
    receipt = await api(path + '/confirm', { body: { version: receipt.version } })
  }
  if (receipt.lines[0].qualityStatus === 'PENDING') {
    const quality = { version: receipt.version, lines: [{ goodsReceiptLineId: receipt.lines[0].id, qualityStatus: 'PASS' }] }
    await api(path + '/quality-result', { body: quality, codes: [403] })
    await until('独立质检的待检量', () => balance(purchaseSku), row => Number(row.pendingQty) === 2)
    await api(path + '/quality-result', { actor: 'qa', body: quality })
  }
  const actual = await until('收货放行财务回执', () => api(path), row =>
    row.lines[0].postingResults?.some(post => post.movementType === 'RELEASE' && post.financeStatus === 'POSTED'))
  const context = await match(po.id)
  assert.deepEqual([Number(context.lines[0].receivedQty), Number(context.lines[0].remainingQty),
    Number(context.lines[0].invoiceEligibleQty)], [2, 2, 2])
  const ap = { poId: po.id, requestId: scope + '-AP', invoiceNo: scope + '-PI', invoiceDate: '2026-11-06',
    lines: [{ poLineId: lineId, quantity: '2', unitPrice: '100.00' }] }
  await api(finance + '/supplier-invoice', { body: { ...ap, requestId: scope + '-AP-EARLY', invoiceDate: '2026-10-31' }, codes: [409] })
  const invoice = await api(finance + '/supplier-invoice', { body: ap })
  assert.deepEqual([invoice.status, invoice.totalAmount], ['MATCHED', '200.00'])
  return { receiptId: actual.id, receiptLineId: actual.lines[0].id, context, payableVoucher: invoice.voucherId }
}

async function deliver(imported) {
  const path = sales + '/' + imported.so.id
  const invoice = { orderId: imported.so.id, requestId: scope + '-AR', invoiceNo: scope + '-SI', invoiceDate: '2026-11-07' }
  const orderLine = await api(path)
  if (Number(orderLine.lines[0].fulfilledQty) === 0) {
    await api(finance + '/ar/invoice', { body: { ...invoice, requestId: scope + '-AR-BEFORE' }, codes: [409] })
    await api(path + '/reserve', { body: { lineId: imported.lineId, actionId: scope + '-R-TOO-MANY', quantity: '3' }, codes: [409] })
  }
  const reservation = await api(path + '/reserve', { body: { lineId: imported.lineId, actionId: scope + '-R', quantity: '2' } })
  const command = { lineId: imported.lineId, actionId: scope + '-D1', quantity: '1', businessDate: '2026-11-07',
    reservationId: reservation.inventoryRefId }
  await api(path + '/deliver', { body: { ...command, actionId: scope + '-D-EARLY', businessDate: '2026-10-31' }, codes: [409] })
  const first = await api(path + '/deliver', { body: command })
  assert.equal((await api(path + '/deliver', { body: command })).inventoryRefId, first.inventoryRefId)
  const actions = await api(path + '/fulfillments')
  const hold = actions.find(row => row.actionId === scope + '-R')
  if (hold.status === 'ACTIVE') {
    assert.deepEqual([Number(hold.remainingQuantity), Number((await balance(salesSku)).reservedQty)], [1, 1])
    await api(path + '/reserve', { body: { lineId: imported.lineId, actionId: scope + '-R-OVERLAP', quantity: '1' }, codes: [409] })
    state.partialReservation = true
    save()
  }
  const replay = await api('/api/internal/inventory/issues?tenantId=1', { internal: 'omni-inventory', body: {
    warehouseCode: 'WH-PILOT-01', skuCode: salesSku, quantity: '1', sourceActionId: command.actionId,
    businessDate: command.businessDate, sourceDocumentId: 'SO-' + imported.so.id, reservationId: reservation.inventoryRefId,
  } })
  assert.equal(String(replay.movementId), String(first.inventoryRefId))
  const second = await api(path + '/deliver', { body: { ...command, actionId: scope + '-D2' } })
  assert.notEqual(second.inventoryRefId, first.inventoryRefId)
  await api(path + '/deliver', { body: { ...command, actionId: scope + '-D-TOO-MANY' }, codes: [409] })
  const finalHold = (await api(path + '/fulfillments')).find(row => row.id === reservation.id)
  assert.deepEqual([finalHold.status, Number(finalHold.remainingQuantity), Number((await balance(salesSku)).reservedQty)],
    ['CONSUMED', 0, 0])
  await api(finance + '/ar/invoice', { body: { ...invoice, requestId: scope + '-AR-EARLY', invoiceDate: '2026-10-31' }, codes: [409] })
  const ar = await api(finance + '/ar/invoice', { body: invoice })
  assert.deepEqual([ar.status, ar.totalAmount, ar.lines.map(row => Number(row.quantity))], ['POSTED', '54.00', [2]])
  return { first, second, finalHold, inventoryReplay: replay.movementId, receivableVoucher: ar.voucherId }
}

async function monitoring() {
  const base = 'http://grafana:3000/api/datasources/proxy/uid/omni-prometheus/api/v1/query?query='
  const authorization = 'Basic ' + Buffer.from(`${process.env.GRAFANA_PILOT_USER}:${process.env.GRAFANA_PILOT_PASSWORD}`).toString('base64')
  async function series(query) {
    const response = await fetch(base + encodeURIComponent(query), { headers: { authorization }, signal: AbortSignal.timeout(15000) })
    assert.ok(response.ok, 'Grafana HTTP ' + response.status)
    return (await response.json()).data.result
  }
  async function traced(id) {
    assert.match(id ?? '', /^[0-9a-f]{32}$/)
    const response = await fetch('http://tempo:3200/api/traces/' + id, { signal: AbortSignal.timeout(15000) })
    const value = response.ok ? await response.json() : {}
    return [...new Set((value.batches ?? value.resourceSpans ?? []).flatMap(row => (row.resource?.attributes ?? [])
      .filter(attribute => attribute.key === 'service.name').map(attribute => attribute.value.stringValue)))].sort()
  }
  return until('订单期初监控', async () => {
    const [up, traffic, procTrace, salesTrace] = await Promise.all([
      series('up{job="omni-platform",instance=~"omni-(procurement|sales|inventory|finance):[0-9]+"}'),
      series('sum by (instance,uri) (http_server_requests_seconds_count{job="omni-platform",method="POST",status="200",uri=~"/api/procurement/purchase-order/opening|/api/sales/order/opening"})'),
      traced(state.purchaseTrace), traced(state.salesTrace),
    ])
    return { up, traffic, procTrace, salesTrace, purchaseTraceId: state.purchaseTrace, salesTraceId: state.salesTrace }
  }, value => value.up.filter(row => Number(row.value[1]) === 1).length === 4
    && value.traffic.filter(row => Number(row.value[1]) > 0).length === 2
    && ['omni-gateway', 'omni-procurement', 'omni-auth', 'omni-srm', 'omni-master'].every(name => value.procTrace.includes(name))
    && ['omni-gateway', 'omni-sales', 'omni-master'].every(name => value.salesTrace.includes(name)))
}

try {
  assert.equal(await api(goods + '/quality-separation'), true)
  proof.purchase = await importPurchase(await material())
  proof.sales = await importSales()
  proof.receive = await receive(proof.purchase)
  proof.deliver = await deliver(proof.sales)
  const readControl = () => api(finance + '/report/reconciliation?periodCode=2026-11')
  const controls = await until('库存与应收应付总账', readControl, report => {
    const items = Object.fromEntries(report.items.map(row => [row.name, row]))
    return items.INVENTORY_GL?.glAmount === '273.10' && [['AR_CONTROL', '99.00'], ['AP_CONTROL', '245.00']]
      .every(([key, amount]) => items[key]?.status === 'OK' && items[key].glAmount === amount
        && items[key].subledgerAmount === amount)
  })
  proof.controls = controls.items
  // 本轮联验截止到实际发生了全部动作的日期。正式月结仍核对真实期末。
  proof.valuation = await api('/api/internal/inventory/valuation?tenantId=1&warehouseCode=WH-PILOT-01&asOfDate=2026-11-07',
    { internal: 'omni-inventory' })
  assert.deepEqual([proof.valuation.effectiveAsOfDate, proof.valuation.valuationComplete, proof.valuation.totalValue],
    ['2026-11-07', true, '273.10'])
  proof.stock = await Promise.all([balance(purchaseSku), balance(salesSku)])
  assert.deepEqual(proof.stock.map(row => Number(row.availableQty)), [5, 3])
  assert.equal(state.salesRollback, true)
  assert.equal(state.purchaseMappingDenial, true)
  assert.equal(state.partialReservation, true)
  proof.monitoring = await monitoring()
  proof.passed = true
  console.log('未结采购和销售仅继续待履约量，质检、预留、账单及控制金额已核对')
} finally {
  writeFileSync(`${directory}/order-opening-${stamp}.json`, JSON.stringify(proof, null, 2) + '\n', { mode: 0o600 })
}
