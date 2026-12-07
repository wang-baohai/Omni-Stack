import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, renameSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

const key = process.env.ERP_REPAIR_SCOPE
assert.ok(existsSync('/.dockerenv') && ['ERP-B03-S01', 'ERP-B03-S02', 'ERP-B04-S01', 'ERP-B04-S02', 'ERP-B06-S02', 'ERP-B08-S03', 'ERP-B11-S03', 'ERP-B11-S02-ORDER-OPENING'].includes(key))
const manufacturing = key === 'ERP-B03-S02' || key === 'ERP-B08-S03'
const invoiceRematch = key === 'ERP-B04-S01'
const purchaseReturns = key === 'ERP-B04-S02'
const supplierPayment = key === 'ERP-B06-S02'
const openSupply = key === 'ERP-B11-S03'
const orderOpening = key === 'ERP-B11-S02-ORDER-OPENING'
const orderingWindow = process.env.ERP_RECEIPT_ORDERING_WINDOW
const receiptOrdering = key === 'ERP-B03-S01' && Boolean(orderingWindow)
if (receiptOrdering) assert.match(orderingWindow, /^[a-z0-9][a-z0-9-]{0,31}$/)
const singleReceipt = invoiceRematch || openSupply || supplierPayment || receiptOrdering
const businessStep = orderOpening ? 'WP-B11/S02' : key.replace(/^ERP-/, 'WP-').replace(/-S0/, '/S0')
const directory = '/evidence/v1.0/' + businessStep + '/business' +
  (receiptOrdering && orderingWindow !== 'receipt-ordering' ? '/' + orderingWindow : '')
const checkpoint = orderOpening ? 'order-opening-quality-checkpoint.json'
  : receiptOrdering ? 'receipt-ordering-checkpoint.json' : 'quality-checkpoint.json'
const statePath = directory + '/' + checkpoint
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const identities = JSON.parse(readFileSync(tokenPath, 'utf8'))
const [phase] = process.argv.slice(2)
assert.ok(['roles', 'quality'].includes(phase) || receiptOrdering && phase === 'quality-release')
assert.ok(!purchaseReturns || phase === 'roles')
assert.ok(!orderOpening || phase === 'roles')
assert.ok(key !== 'ERP-B08-S03' || phase === 'roles')
assert.ok(identities.pilot && (phase === 'roles' || identities.qa))

const roleCode = orderOpening ? 'ERP_B11_OPENING_QA' : purchaseReturns ? 'ERP_B04_RETURN_QA'
  : openSupply ? 'ERP_B11_MRP_QA' : supplierPayment ? 'ERP_B06_RECEIPT_QA'
  : invoiceRematch ? 'ERP_B04_RECEIPT_QA' : manufacturing ? 'ERP_B03_MFG_QA' : 'ERP_B03_QA'
const username = orderOpening ? 'erp_b11_opening_qa' : purchaseReturns ? 'erp_b04_return_qa'
  : openSupply ? 'erp_b11_mrp_qa' : supplierPayment ? 'erp_b06_receipt_qa'
  : invoiceRematch ? 'erp_b04_receipt_qa' : manufacturing ? 'erp_b03_mfg_qa' : 'erp_b03_qa'
const rolePermissions = manufacturing
  ? ['manufacturing:read', 'manufacturing:qc:judge']
  : ['procurement:goods-receipt:list', 'procurement:goods-receipt:quality']
const period = '2026-11'
const purchase = '/api/procurement/purchase-order'
const goods = '/api/procurement/goods-receipt'
const finance = '/api/finance'
const state = existsSync(statePath) ? JSON.parse(readFileSync(statePath, 'utf8')) : { steps: {} }

function save() {
  writeFileSync(statePath + '.next', JSON.stringify(state, null, 2) + '\n', { mode: 0o600 })
  renameSync(statePath + '.next', statePath)
}

async function api(path, body, identity = 'pilot', code = 200) {
  const traceId = randomBytes(16).toString('hex')
  const method = body === undefined ? 'GET' : 'POST'
  const response = await fetch('http://omni-frontend:3000' + path, {
    method,
    headers: {
      Authorization: 'Bearer ' + identities[identity],
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      traceparent: `00-${traceId}-${randomBytes(8).toString('hex')}-01`,
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(30000),
  })
  const result = await response.json()
  appendFileSync(directory + (receiptOrdering ? '/receipt-ordering-http.jsonl' : '/quality-http.jsonl'),
    JSON.stringify({ at: new Date().toISOString(), path, method, identity, status: response.status, code: result.code, traceId }) + '\n',
    { mode: 0o600 })
  assert.equal(result.code, code, `${method} ${path}: ${result.message ?? response.status}`)
  if (code !== 200) return { message: result.message, traceId }
  return result.data
}

async function write(name, path, body, identity) {
  if (Object.hasOwn(state.steps, name)) return state.steps[name]
  assert.ok(!state.inflight, `先核对 ${state.inflight} 实际写入，再接续相同单据`)
  state.inflight = name
  save()
  const result = await api(path, body, identity)
  state.steps[name] = result
  delete state.inflight
  save()
  return result
}

async function until(name, read, accept) {
  const end = Date.now() + 150000
  let last
  do {
    last = await read()
    if (accept(last)) return last
    await delay(3000)
  } while (Date.now() < end)
  throw new Error(name + ' 读取超时: ' + JSON.stringify(last))
}

function id(value) {
  assert.equal(typeof value, 'string')
  assert.match(value, /^[1-9][0-9]*$/)
  return value
}

function number(value, expected, label) {
  assert.ok(value !== null && value !== undefined, label)
  assert.equal(Number(value), expected, label)
}

function flatten(nodes) {
  return nodes.flatMap(node => [node, ...flatten(node.children ?? [])])
}

async function setupRoles() {
  const roleOptions = () => api('/api/auth/role/all')
  const permissions = flatten(await api('/api/auth/permission/tree'))
  const permissionIds = rolePermissions.map(
    code => id(permissions.find(permission => permission.permissionCode === code)?.id))
  let role = (await roleOptions()).find(row => row.roleCode === roleCode)
  if (!role) {
    role = await api('/api/auth/role', { roleCode, roleName: key + ' 独立试点质检', dataScope: 'ALL', permissionIds })
  }
  const users = () => api('/api/auth/user/list?page=1&size=100')
  let user = (await users()).records.find(row => row.username === username)
  if (!user) {
    await api('/api/auth/user', {
      tenantId: '1', username, nickname: key + ' 试点质检员', password: randomBytes(18).toString('hex') + 'Aa1!',
    })
    user = (await users()).records.find(row => row.username === username)
  }
  await api('/api/auth/user/' + id(user.id) + '/roles', [id(role.id)])
  const assigned = flatten(await api('/api/auth/permission/role/' + role.id))
  const checked = assigned.filter(permission => permission.checked && permission.type === 'API').map(row => row.id).sort()
  assert.deepEqual(checked, permissionIds.filter(permId => assigned.some(row => row.id === permId && row.type === 'API')).sort())
  state.inspectorId = user.id
  save()
  console.log('独立试点角色、用户和权限已核对')
}

async function verifyMonitoring(denialTraceId, instance, panelTitle, expectations, dashboardUid = 'omni-red') {
  const fetchJson = async (url, options) => {
    const response = await fetch(url, { ...options, signal: AbortSignal.timeout(15000) })
    assert.ok(response.ok, new URL(url).pathname + ' HTTP ' + response.status)
    return response.json()
  }
  const prometheus = 'http://prometheus:9090/api/v1/query?query='
  const up = await until('Prometheus 质检服务抓取',
    () => fetchJson(prometheus + encodeURIComponent(`up{instance="${instance}"}`)),
    payload => payload.data.result.some(series => series.value[1] === '1'))
  const grafana = 'http://grafana:3000'
  const basic = Buffer.from(process.env.GRAFANA_QUALITY_USER + ':' + process.env.GRAFANA_QUALITY_PASSWORD).toString('base64')
  const headers = { Authorization: 'Basic ' + basic, 'Content-Type': 'application/json' }
  const { dashboard } = await fetchJson(grafana + '/api/dashboards/uid/' + dashboardUid, { headers })
  const panel = dashboard.panels.find(row => row.title === panelTitle)
  assert.ok(panel?.targets?.length > 0)
  const queries = panel.targets.map(target => ({
    refId: target.refId, expr: target.expr, datasource: panel.datasource, instant: true, range: false, intervalMs: 15000,
  }))
  const metrics = result => Object.values(result.results).flatMap(query => query.frames ?? []).map(frame => {
    const valueIndex = frame.schema.fields.findIndex(field => field.type === 'number')
    return {
      ...frame.schema.fields[valueIndex].labels,
      value: Number(frame.data.values[valueIndex].at(-1)),
    }
  })
  const series = await until('Grafana 质检非空数据',
    async () => metrics(await fetchJson(grafana + '/api/ds/query', {
      method: 'POST', headers, body: JSON.stringify({ from: 'now-5m', to: 'now', queries }),
    })),
    rows => expectations.every(([label, expected, count]) => rows.some(row => row[label] === expected && row.value >= count)))
  if (denialTraceId) {
    const traceQuery = 'http://tempo:3200/api/traces/' + denialTraceId
    await until('质检拒绝 Trace',
      async () => (await fetch(traceQuery, { signal: AbortSignal.timeout(15000) })).status,
      status => status === 200)
  }
  return { prometheusUp: up.data.result[0].value[1], dashboardUid: dashboard.uid, panelId: panel.id, series, denialTraceId }
}

async function verifyReceipt() {
  assert.equal(await api(goods + '/quality-separation'), true, '独立质检租户开关')
  const categories = flatten(await api('/api/procurement/material/category/list'))
  const categoryId = id(categories.find(row => row.categoryCode === 'LAPTOP')?.id)
  const skuCodes = singleReceipt ? ['SKU-PILOT-001'] : ['SKU-PILOT-001', 'SKU-AVG-001']
  const materials = []
  for (const [index, skuCode] of skuCodes.entries()) {
    const existing = await api('/api/procurement/material/list?keyword=' + skuCode)
    const found = existing.records.find(row => row.materialCode === skuCode)
    const step = 'material-' + skuCode
    if (state.inflight === step) {
      if (found) state.steps[step] = found
      delete state.inflight
      save()
    }
    const material = found
      ?? await write(step, '/api/procurement/material', {
        categoryId, materialCode: skuCode, materialName: key + '-' + skuCode,
        unit: index === 0 ? '件' : 'EA', assetManaged: index === 1,
      })
    assert.equal(material.assetManaged, index === 1)
    materials.push(material)
  }
  const po = await write('purchase', purchase + '/direct', {
    requestId: key + '-PO', legalEntityCode: 'LE-PILOT-01', supplierId: '1', title: key, currencyCode: 'CNY',
    expectedDeliveryDate: period + '-20', deliveryAddress: '隔离验收仓', contactName: '试点收货岗', contactPhone: '00000000000',
    lines: materials.map((material, index) => ({
      materialId: id(material.id), quantity: singleReceipt ? '10.0000' : index === 0 ? '6.0000' : '1.0000',
      unitPrice: '100.00', unit: material.unit,
    })),
  })
  const purchasePath = purchase + '/' + id(po.id)
  const sent = await write('purchase-send', purchasePath + '/send', { version: po.version })
  const budgetCode = 'PROC-PILOT'
  const budgets = await api(finance + '/budgets?periodCode=' + period)
  if (!budgets.some(row => row.budgetCode === budgetCode && row.ledgerCode === 'LEDGER-PILOT-01')) {
    await write('budget', finance + '/budgets', {
      ledgerCode: 'LEDGER-PILOT-01', periodCode: period, budgetCode, budgetName: key + ' 采购预算', amount: openSupply ? '1300.00' : '1000.00',
    })
  }
  const confirmed = await write('purchase-confirm', purchasePath + '/confirm', { version: sent.version })
  assert.equal(confirmed.status, 'CONFIRMED')
  const receipt = await write('receipt', goods, {
    poId: po.id, receiveTime: period + '-20 10:00:00', remark: key,
    lines: po.lines.map(line => ({
      poLineId: id(line.id), receivedQuantity: singleReceipt ? '6.0000' : String(line.quantity), qualityStatus: 'PENDING',
    })),
  })
  const receiptPath = goods + '/' + id(receipt.id)
  const confirmedReceipt = await write('receipt-confirm', receiptPath + '/confirm', { version: receipt.version })
  assert.ok(confirmedReceipt.lines.every(line => line.qualityStatus === 'PENDING'))
  const skuBalance = sku => api('/api/inventory/balances?warehouseCode=WH-PILOT-01&skuCode=' + sku)
  const assets = async sku => (await api('/api/asset/asset/list?keyword=' + key + '-' + sku))
    .records.filter(row => row.sourceGrId === receipt.id)
  const quality = {
    version: confirmedReceipt.version,
    lines: confirmedReceipt.lines.map(line => ({ goodsReceiptLineId: id(line.id), qualityStatus: 'PASS' })),
  }
  if (!state.beforeRelease) {
    const pending = receiptOrdering ? await skuBalance(skuCodes[0])
      : await until('待检库存入账', () => skuBalance(skuCodes[0]), row => Number(row.pendingQty) === 6)
    if (receiptOrdering) number(pending.pendingQty, 0, '仓储到货事件尚未投递')
    number(pending.availableQty, 0, '质检前可用量')
    number(pending.value, 0, '质检前库存价值')
    state.beforeRelease = { pending }
    if (!singleReceipt) {
      const denied = await api(receiptPath + '/quality-result', quality, 'pilot', 403)
      assert.match(denied.message, /收货操作人不能/)
      const afterDenial = await api(receiptPath)
      assert.equal(afterDenial.version, confirmedReceipt.version)
      assert.ok(afterDenial.lines.every(line => line.qualityStatus === 'PENDING'
        && !line.postingResults?.some(posting => posting.voucherId)))
      assert.equal((await assets(skuCodes[1])).length, 0)
      Object.assign(state.beforeRelease, { denialTrace: denied.traceId, lines: afterDenial.lines.map(line => line.id) })
    }
    save()
  }
  const released = await write('receipt-release', receiptPath + '/quality-result', quality, 'qa')
  assert.ok(released.lines.every(line => line.qualityStatus === 'PASS'))
  if (phase === 'quality-release') return
  const after = await until('放行凭证回写', () => api(receiptPath), row => row.lines.every(
    line => line.postingResults?.some(posting => posting.movementType === 'RELEASE' && posting.financeStatus === 'POSTED')))
  const ordinary = after.lines.find(line => line.materialCode === skuCodes[0])
  const postings = ordinary.postingResults.filter(posting => posting.movementType === 'RELEASE')
  assert.equal(postings.length, 1)
  const voucher = await api(finance + '/voucher/' + id(postings[0].voucherId))
  number(voucher.totalDebit, 600, '收货暂估借方')
  number(voucher.totalCredit, 600, '收货暂估贷方')
  number(voucher.lines.find(line => line.accountCode === '1405')?.debit, 600, '库存商品分录')
  number(voucher.lines.find(line => line.accountCode === '2202.01')?.credit, 600, '收货暂估分录')
  assert.ok(voucher.lines.every(line => line.sourceDocumentId === receipt.id && line.sourceLineId === ordinary.id))
  const available = await skuBalance(skuCodes[0])
  number(available.pendingQty, 0, '放行后待检量')
  number(available.availableQty, 6, '放行后可用量')
  number(available.value, 600, '放行后库存价值')
  if (singleReceipt) {
    const source = { purchaseId: po.id, purchaseLineId: po.lines[0].id, receiptId: receipt.id, voucherId: voucher.id, period }
    if (receiptOrdering) {
      source.available = available
      source.monitoring = await verifyMonitoring(null, 'omni-inventory:19909', 'Inventory receipt processing',
        [['result', 'waiting_receipt', 1], ['result', 'recovered', 1], ['result', 'success', 2]], 'omni-mq')
    }
    const filename = receiptOrdering ? '/receipt-ordering-source.json'
      : openSupply ? '/procurement-source.json' : '/invoice-source.json'
    writeFileSync(directory + filename, JSON.stringify(source, null, 2) + '\n', { mode: 0o600 })
    console.log('采购样本的合格收货和暂估可核对', JSON.stringify(source))
    return
  }
  assert.equal((await assets(skuCodes[0])).length, 0)
  const cards = await until('合格资产候选', () => assets(skuCodes[1]), rows => rows.length === 1)
  assert.equal(cards[0].sourceGrLineId, after.lines.find(line => line.materialCode === skuCodes[1]).id)
  assert.equal(cards[0].sourceUnitSequence, 1)
  const monitoring = await verifyMonitoring(state.beforeRelease.denialTrace, 'omni-procurement:19906', '采购收货质检',
    [['status', 'pending', 2], ['status', 'released', 2], ['result', 'same_actor', 1]])
  const summary = {
    purchaseId: po.id, receiptId: receipt.id, inspectorId: state.inspectorId, period, beforeRelease: state.beforeRelease,
    available, voucher, asset: { id: cards[0].id, sourceGrLineId: cards[0].sourceGrLineId }, monitoring,
  }
  writeFileSync(directory + '/quality-summary.json', JSON.stringify(summary, null, 2) + '\n', { mode: 0o600 })
  console.log('采购独立质检、放行暂估、资产候选及 Grafana 通过', JSON.stringify(summary))
}

async function verifyManufacturing() {
  const base = '/api/manufacturing/work-orders'
  const warehouseCode = 'WH-FIX-R05-DATED'
  const componentSkuCode = 'SKU-AVG-001'
  const businessDate = period + '-20 10:00:00'
  const order = (await api(base)).find(row => row.workOrderNo === 'ERP-FIX-R05-DATED-WO')
  const orderPath = base + '/' + id(order.id)
  const operation = order.operations.find(row => row.operationNo === 10)
  const operationResult = await write('operation', orderPath + '/operations/' + id(operation.id) + '/confirm', {
    actionId: key + '-OPERATION', confirmedQty: '2', confirmedMinutes: '0',
  })
  assert.equal(operationResult.status, 'CONFIRMED')
  const materialRequest = {
    actionId: key + '-ISSUE', warehouseCode, sourceDocumentId: order.workOrderNo, businessDate,
    lines: [{ componentSkuCode, quantity: '5' }],
  }
  const issued = await write('production-issue', orderPath + '/issues', materialRequest)
  let material = issued.materials.find(row => row.actionType === 'ISSUE')
  if (material.status === 'FAILED' && !material.movementId) {
    material = await api(orderPath + '/material-actions/' + id(material.id) + '/retry', {})
  }
  assert.equal(material.status, 'APPLIED', material.failureMessage)
  assert.deepEqual(material.batchAllocations.map(row => [row.batchNo, Number(row.quantity)]),
    [['ERP-FIX-R05-DATED-A', 3], ['ERP-FIX-R05-DATED-B', 2]])
  const qaRequest = {
    actionId: key + '-QC', inspectedQty: '2', passedQty: '2', failedQty: '0', batchNo: key + '-FG',
    inspector: '请求中的非认证标签',
  }
  if (!state.productionDenialTrace) {
    const denied = await api(orderPath + '/qc-results', qaRequest, 'pilot', 403)
    assert.match(denied.message, /生产操作人不能/)
    assert.equal((await api(orderPath)).qcResults.length, 0)
    state.productionDenialTrace = denied.traceId
    save()
  }
  const qa = await write('production-quality', orderPath + '/qc-results', qaRequest, 'qa')
  assert.equal(qa.inspector, username)
  number(qa.passedQty, 2, '独立质检合格数量')
  const completionRequest = {
    actionId: key + '-COMPLETE', qcResultId: id(qa.id), warehouseCode, businessDate, fgBatchNo: qaRequest.batchNo,
  }
  const completion = await write('production-completion', orderPath + '/completions', completionRequest)
  const replay = await api(orderPath + '/completions', completionRequest)
  assert.equal(completion.movementId, replay.movementId)
  assert.equal((await api(orderPath)).qcResults.length, 1)
  const lots = (await api(orderPath + '/genealogy')).filter(row => row.completionId === completion.id)
  assert.deepEqual(lots.map(row => [row.componentBatchNo, Number(row.consumedQty)]).sort(),
    [['ERP-FIX-R05-DATED-A', 3], ['ERP-FIX-R05-DATED-B', 2]])
  const fg = await api('/api/inventory/balances?warehouseCode=' + warehouseCode + '&skuCode=SKU-RET-001')
  number(fg.availableQty, 2, '成品可用数量')
  number(fg.value, 37.5, '成品价值')
  const voucherQuery = finance + '/voucher/list?periodCode=' + period + '&sourceDomain=MANUFACTURING&size=50'
  const posted = await until('成品入库过账', async () => (await api(voucherQuery)).records.filter(
    row => row.sourceActionId === completion.sourceActionId && row.postingType === 'FG_RECEIPT'),
  rows => rows.length === 1 && rows[0].status === 'POSTED')
  number(posted[0].totalDebit, 37.5, '成品借方')
  number(posted[0].totalCredit, 37.5, '成品贷方')
  const monitoring = await verifyMonitoring(state.productionDenialTrace, 'omni-manufacturing:19912', '制造工单独立质检',
    [['result', 'recorded', 1], ['result', 'same_actor', 1]])
  const summary = {
    orderId: order.id, operationId: operation.id, inspectorId: state.inspectorId, qa, completion,
    finishedVoucherId: posted[0].id, fg, lots, monitoring,
  }
  writeFileSync(directory + '/quality-summary.json', JSON.stringify(summary, null, 2) + '\n', { mode: 0o600 })
  console.log('制造独立质检、成品入库、原批次谱系及 Grafana 通过', JSON.stringify(summary))
}

if (phase === 'roles') await setupRoles()
else if (manufacturing) await verifyManufacturing()
else await verifyReceipt()
