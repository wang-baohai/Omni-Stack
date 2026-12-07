import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { existsSync, readFileSync, renameSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

const scope = 'ERP-B11-S02-CUTOVER'
const approvalRef = scope + '-APPROVED-PILOT'
const cutover = '/api/finance/opening/cutover'
const windowPath = cutover + '/' + scope
const finance = '/api/finance'
const glKey = scope + '-GL'
const openingDate = '2026-11-01'
const directory = '/evidence/v1.0/WP-B11/S02/business'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
const { ERP_CUTOVER_LEGAL_ID: entityId, ERP_CUTOVER_SKU: sku, ERP_CUTOVER_CUSTOMER: customer } = process.env
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
for (const value of [entityId, sku, customer]) assert.match(value ?? '', /^[1-9][0-9]*$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))
const stamp = tokenPath.split('/').at(-1).slice(7, -5)
const proof = { scope, requests: [] }
const checkpoint = `${directory}/opening-cutover-checkpoint.json`
const state = existsSync(checkpoint) ? JSON.parse(readFileSync(checkpoint, 'utf8')) : {}

function save() {
  writeFileSync(checkpoint + '.next', JSON.stringify(state) + '\n', { mode: 0o600 })
  renameSync(checkpoint + '.next', checkpoint)
}

async function api(path, { body, actor = 'pilot', code = 200, httpCode } = {}) {
  assert.ok(tokens[actor])
  const method = body === undefined ? 'GET' : 'POST'
  const trace = randomBytes(16).toString('hex')
  const response = await fetch('http://omni-frontend:3000' + path, { method, headers: {
    Authorization: 'Bearer ' + tokens[actor],
    ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    traceparent: `00-${trace}-${randomBytes(8).toString('hex')}-01`,
  }, body: body === undefined ? undefined : JSON.stringify(body), signal: AbortSignal.timeout(45000) })
  const reply = await response.json().catch(() => ({ code: response.status }))
  proof.requests.push({ method, path, actor, code: reply.code, http: response.status,
    trace: response.headers.get('x-trace-id') ?? trace })
  if (httpCode !== undefined) assert.equal(response.status, httpCode)
  assert.equal(reply.code, code, `${method} ${path}: ${reply.code} ${reply.message ?? ''}`)
  return reply.data
}

async function staff() {
  return (await api('/api/auth/user/list?page=1&size=100')).records
}

if (process.argv[2] === 'setup') {
  if (!(await staff()).some(row => row.username === 'erp_b11_cutover_reader')) {
    await api('/api/auth/user', { body: { tenantId: 1, username: 'erp_b11_cutover_reader',
      password: 'B11!' + randomBytes(18).toString('hex') } })
  }
  console.log('切换隔离账普通岗位已就绪')
  process.exit(0)
}
assert.equal(process.argv[2], 'verify')

const registration = { cutoverKey: scope, openingDate, freezeRef: scope + '-FROZEN-SOURCE' }
const manifest = { approvalRef, ledgerBatchKeys: [glKey], totalDebit: '320.00',
  inventory: { batchKey: glKey, lineCount: 1, quantity: '5.000000', value: '50.00' },
  subledger: { batchKey: glKey, receivableCount: 1, receivable: '30.00', payableCount: 1, payable: '20.00' },
  assets: { batchKey: glKey, assetCount: 1, originalCost: '120.00', accumulated: '36.00' },
  procurement: { orderCount: 1, openLineCount: 1, netAmount: '25.0000' },
  sales: { orderCount: 1, openLineCount: 1, netAmount: '30.00' } }
const glLines = [{ accountCode: '1405', debit: '50.00' }, { accountCode: '1122', debit: '30.00' },
  { accountCode: '1601', debit: '120.00' }, { accountCode: '1002', debit: '120.00' },
  { accountCode: '2202', credit: '20.00' }, { accountCode: '1602', credit: '36.00' },
  { accountCode: '4001', credit: '264.00' }]
const stock = { batchKey: glKey, warehouseCode: 'WH-PILOT-01', lines: [{ sourceDocumentId: 'CUTOVER-STOCK',
  sourceLineId: '1', skuCode: 'SKU-PILOT-001', baseUnit: '件', quantity: '5', value: '50.00' }] }
const normal = { sourceActionId: scope + '-CAP', sourceType: 'DIRECT', assetNo: 'CUTOVER-APPROVED-ASSET',
  assetName: '隔离切换首笔正常过账', originalCost: '10.00', residualValue: '0', usefulLifeMonths: 12,
  startDate: '2026-11-03', creditAccountCode: '1002' }
const future = { ...normal, sourceActionId: scope + '-CAP-FUTURE', assetNo: 'CUTOVER-FUTURE-ASSET', startDate: '2026-12-01' }
const normalPath = finance + '/fixed-assets/capitalize'
const voucherPath = finance + '/voucher'
const check = (value, domain) => value.review.checks.find(row => row.domain === domain)

async function freeze(gl, window) {
  if (window.status !== 'FROZEN') {
    assert.equal(window.status, 'ACTIVE')
    assert.equal(state.frozenVerified, true)
    return
  }
  await api(normalPath, { body: normal, code: 423 })
  await api(normalPath, { body: future, code: 423 })
  await api(finance + '/closing', { body: { periodCode: '2026-11', batchKey: scope + '-PREMATURE-CLOSE' }, code: 423 })
  assert.equal((await api(finance + '/closing?periodCode=2026-11')).periodStatus, 'OPEN')
  const extra = { batchKey: scope + '-ERROR', openingDate, lines: [{ accountCode: '1002', debit: '1.00' },
    { accountCode: '4001', credit: '1.00' }] }
  await api(finance + '/multibook/opening', { body: { ...extra, batchKey: scope + '-BYPASS', ledgerCode: 'LEDGER-PILOT-01' }, code: 423 })
  if (!state.correction) {
    const surplus = await api(finance + '/opening/import', { body: extra })
    const original = await api(`${voucherPath}/${surplus.voucherId}`)
    if (original.status === 'POSTED') {
      const blocked = await api(windowPath + '/activate', { body: manifest })
      assert.deepEqual([blocked.status, blocked.review.status, check(blocked, 'GL').status], ['FROZEN', 'BLOCKED', 'MISMATCH'])
      proof.extraVoucher = blocked.review.checks
      const reverse = await api(`${voucherPath}/${surplus.voucherId}/reverse`, {
        body: { actionId: scope + '-CORRECT', reason: '隔离验收更正清单以外的总账期初' },
      })
      assert.equal(reverse.businessDate, openingDate)
      state.correction = { original: surplus.voucherId, reverse: reverse.id }
    } else {
      assert.equal(original.status, 'REVERSED')
      const { records } = await api(voucherPath + '/list?sourceDomain=OPENING&page=1&size=10')
      const correction = records.find(row => row.sourceActionId === scope + '-CORRECT')
      assert.ok(correction?.id)
      state.correction = { original: surplus.voucherId, reverse: correction.id }
    }
    save()
  }
  if (!state.missingProven) {
    const result = await api(windowPath + '/activate', { body: manifest })
    assert.equal(result.status, 'FROZEN')
    assert.equal(result.review.status, 'BLOCKED')
    assert.equal(check(result, 'GL').status, 'MATCHED')
    assert.ok(['INVENTORY', 'AR_AP', 'ASSET', 'PROCUREMENT', 'SALES'].every(domain => check(result, domain).status === 'MISSING'))
    assert.deepEqual((await api(windowPath)).review, result.review)
    proof.withoutReceipts = result
    state.missingProven = true
    save()
  }
  const general = await api(`${voucherPath}/${gl.voucherId}`)
  assert.equal(general.status, 'POSTED')
  state.frozenVerified = true
  save()
}

async function importDomains(gl) {
  const inventory = await api(finance + '/opening/inventory', { body: stock })
  assert.deepEqual([inventory.status, inventory.voucherId, inventory.inventory.totalQuantity, inventory.stockControlAmount],
    ['MATCHED', gl.voucherId, '5.000000', '50.00'])
  const subledger = await api(finance + '/opening/subledger', { body: { batchKey: glKey, sourceSystem: 'CUTOVER-LEGACY',
    receivables: [{ sourceDocumentId: 'CUTOVER-AR', invoiceNo: 'CUTOVER-OLD-AR', partnerId: customer,
      invoiceDate: '2026-10-05', dueDate: '2026-11-07', originalAmount: '45.00', settledAmount: '15.00',
      settlementRef: 'CUTOVER-AR-RECEIPT' }],
    payables: [{ sourceDocumentId: 'CUTOVER-AP', invoiceNo: 'CUTOVER-OLD-AP', partnerId: '1', invoiceDate: '2026-10-08',
      dueDate: '2026-11-08', originalAmount: '25.00', settledAmount: '5.00', settlementRef: 'CUTOVER-AP-PAYMENT' }],
  } })
  assert.deepEqual([subledger.status, subledger.voucherId, subledger.arControlAmount, subledger.apControlAmount],
    ['MATCHED', gl.voucherId, '30.00', '20.00'])
  const administrator = (await staff()).find(row => row.username === 'admin')
  assert.ok(administrator.primaryUnitId)
  const asset = await api('/api/asset/asset/opening', { body: { legalEntityId: entityId, openingDate, sourceSystem: 'CUTOVER-OLD',
    sourceCardId: 'CUTOVER-ASSET-1', sourceCardNo: 'CUTOVER-CARD-001', legacyRef: 'CUTOVER-ASSETS/1', status: 'IN_STOCK',
    asset: { name: '隔离切换旧卡', categoryCode: 'LAPTOP', currencyCode: 'CNY', purchaseAmount: '120.00',
      purchaseDate: '2026-02-23', ownerUserId: administrator.id, ownerUnitId: administrator.primaryUnitId },
  } })
  const fixed = await api(finance + '/fixed-assets/opening', { body: { batchKey: glKey, assets: [{ assetId: asset.id,
    originalCost: '120.00', accumulatedDepreciation: '36.00', accumulatedImpairment: '0', residualValue: '12', netValue: '84.00',
    usefulLifeMonths: 24, remainingMonths: 16, legacyCapitalizedDate: '2026-02-23', depreciationStartDate: '2026-03-01',
    legacyThroughPeriod: '2026-10', depreciationPolicyRef: 'PILOT-ASSET-SL-v1', legacyDepreciationRef: 'CUTOVER-DEP/1',
  }] } })
  assert.deepEqual([fixed.status, fixed.openingVoucherId, fixed.originalCost, fixed.accumulatedDepreciation],
    ['MATCHED', gl.voucherId, '120.00', '36.00'])
  const items = (await api('/api/procurement/material/list?keyword=SKU-PILOT-001')).records
  const flatten = nodes => nodes.flatMap(node => [node, ...flatten(node.children ?? [])])
  const categories = flatten(await api('/api/procurement/material/category/list'))
  const item = items.find(row => row.materialCode === 'SKU-PILOT-001') ?? await api('/api/procurement/material', { body: {
    categoryId: categories.find(row => row.categoryCode === 'LAPTOP').id,
    materialCode: 'SKU-PILOT-001', materialName: '隔离切换商品', unit: '件', assetManaged: false,
  } })
  const orderInput = { sourceSystem: 'CUTOVER-OLD', legalEntityCode: 'LE-PILOT-01', currencyCode: 'CNY', cutoverDate: openingDate,
    approvalRef, expectedOrderCount: 1, expectedOpenLineCount: 1 }
  const line = { sourceLineId: '1', lineNo: 1, itemId: item.id, unit: '件', orderedQty: '5', fulfilledQty: '3',
    waivedQty: '0', openQty: '2', legacyRef: 'CUTOVER-OLD-ACTIONS/1', unitPrice: '12.50' }
  const buy = await api('/api/procurement/purchase-order/opening', { body: { ...orderInput, batchKey: scope + '-PO',
    expectedNetAmount: '25.0000', orders: [{ sourceOrderId: 'CUTOVER-PO', sourceOrderNo: 'CUTOVER-OLD-PO',
      orderDate: '2026-10-08', partnerId: '1', lines: [line], delivery: { title: '隔离试点切换采购', expectedDate: '2026-11-20',
        address: '隔离试点仓', contactName: '值班收货岗', contactPhone: '00000000000' } }] } })
  const sell = await api('/api/sales/order/opening', { body: { ...orderInput, batchKey: scope + '-SO',
    expectedNetAmount: '30.00', orders: [{ sourceOrderId: 'CUTOVER-SO', sourceOrderNo: 'CUTOVER-OLD-SO',
      orderDate: '2026-10-09', partnerId: customer, lines: [{ ...line, itemId: sku, unitPrice: '15.00' }] }] } })
  assert.deepEqual([buy.status, buy.netAmount, sell.status, sell.netAmount], ['MATCHED', '25.0000', 'MATCHED', '30.00'])
  return { inventory, subledger, fixed, buy, sell }
}

async function activate(window) {
  if (window.status === 'FROZEN') {
    const wrong = await api(windowPath + '/activate', { body: {
      ...manifest, inventory: { ...manifest.inventory, value: '50.01' },
    } })
    assert.deepEqual([wrong.status, wrong.review.status, check(wrong, 'INVENTORY').status], ['FROZEN', 'BLOCKED', 'MISMATCH'])
    await api(normalPath, { body: normal, code: 423 })
    const ready = await api(windowPath + '/verify', { body: manifest })
    assert.deepEqual([ready.status, ready.review.status, ready.review.checks.length], ['FROZEN', 'READY', 6])
    assert.ok(ready.review.checks.every(row => row.status === 'MATCHED' && row.evidence.length > 0))
    await api(normalPath, { body: normal, code: 423 })
    state.differenceProven = true
    save()
  }
  const approved = await api(windowPath + '/activate', { body: manifest })
  if (window.status === 'FROZEN') {
    state.activationTrace = proof.requests.at(-1).trace
    save()
  }
  assert.equal(state.differenceProven, true)
  assert.deepEqual([approved.status, approved.review.status, approved.review.checks.length], ['ACTIVE', 'READY', 6])
  assert.ok(approved.activatedBy && approved.activatedAt && /^3:[0-9]+$/.test(approved.review.voucherWatermark))
  assert.deepEqual(await api(windowPath), approved)
  assert.deepEqual(await api(windowPath + '/activate', { body: { ...manifest, totalDebit: '320',
    inventory: { ...manifest.inventory, quantity: '5', value: '50' } } }), approved)
  await api(windowPath + '/activate', { body: { ...manifest, approvalRef: approvalRef + '-OTHER' }, code: 409 })
  await api(finance + '/opening/import', { body: { batchKey: scope + '-LATE', openingDate, lines: [
    { accountCode: '1002', debit: '1' }, { accountCode: '4001', credit: '1' },
  ] }, code: 409 })
  assert.equal((await api(finance + '/opening/inventory', { body: stock })).status, 'MATCHED')
  const first = await api(normalPath, { body: normal })
  assert.ok(first.voucherId)
  assert.equal((await api(normalPath, { body: normal })).voucherId, first.voucherId)
  return { approved, first }
}

async function monitoring() {
  const endpoint = 'http://grafana:3000/api/datasources/proxy/uid/omni-prometheus/api/v1/query?query='
  const authorization = 'Basic ' + Buffer.from(`${process.env.GRAFANA_PILOT_USER}:${process.env.GRAFANA_PILOT_PASSWORD}`).toString('base64')
  const traceId = state.activationTrace
  assert.match(traceId ?? '', /^[0-9a-f]{32}$/)
  async function series(query) {
    const response = await fetch(endpoint + encodeURIComponent(query), { headers: { authorization }, signal: AbortSignal.timeout(15000) })
    assert.ok(response.ok, 'Grafana HTTP ' + response.status)
    return (await response.json()).data.result
  }
  async function trace() {
    const response = await fetch('http://tempo:3200/api/traces/' + traceId, { signal: AbortSignal.timeout(15000) })
    const value = response.ok ? await response.json() : {}
    return [...new Set((value.batches ?? value.resourceSpans ?? []).flatMap(batch => (batch.resource?.attributes ?? [])
      .filter(attribute => attribute.key === 'service.name').map(attribute => attribute.value.stringValue)))].sort()
  }
  const deadline = Date.now() + 110000
  do {
    const [up, traffic, traced] = await Promise.all([
      series('up{job="omni-platform",instance=~"omni-(finance|inventory|procurement|sales):[0-9]+"}'),
      series('sum by (uri) (http_server_requests_seconds_count{job="omni-platform",method="POST",uri=~"/api/finance/opening/cutover/.*/(verify|activate)"})'),
      trace(),
    ])
    proof.monitoring = { up, traffic, traced, traceId }
    if (up.filter(row => Number(row.value[1]) === 1).length === 4 && traffic.some(row =>
      row.metric.uri.endsWith('/activate') && Number(row.value[1]) > 0) &&
      ['omni-gateway', 'omni-finance', 'omni-inventory', 'omni-procurement', 'omni-sales'].every(name => traced.includes(name))) return
    await delay(2500)
  } while (Date.now() < deadline)
  assert.fail('期初切换观测未就绪 ' + JSON.stringify(proof.monitoring))
}

try {
  await api(cutover, { body: registration, actor: 'reader', code: 403, httpCode: 403 })
  await api(windowPath, { actor: 'reader', code: 403, httpCode: 403 })
  await api(windowPath + '/activate', { body: manifest, actor: 'reader', code: 403, httpCode: 403 })
  const window = await api(cutover, { body: registration })
  assert.deepEqual(await api(windowPath), window)
  await api(cutover, { body: { ...registration, freezeRef: scope + '-OTHER' }, code: 409 })
  const gl = await api(finance + '/opening/import', { body: { batchKey: glKey, openingDate, lines: glLines } })
  assert.deepEqual([gl.totalDebit, gl.totalCredit], ['320.00', '320.00'])
  proof.gl = gl
  await freeze(gl, window)
  proof.domains = await importDomains(gl)
  proof.correction = state.correction
  proof.activation = await activate(window)
  await monitoring()
  proof.passed = true
  console.log('期初六项核对、缺回执和差异阻断、同日更正及启用后首笔过账均已核对')
} finally {
  writeFileSync(`${directory}/opening-cutover-${stamp}.json`, JSON.stringify(proof, null, 2) + '\n', { mode: 0o600 })
}
