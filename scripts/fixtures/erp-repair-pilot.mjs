import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, renameSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

const batch = 'ERP-FIX-R10-S02'
const period = '2026-09'
const entity = 'LE-PILOT-01'
const skuCode = 'SKU-PILOT-001'
const bankAccountCode = '1002'
const work = '/evidence/v1.0/WP-R10/S02/' + period
const statePath = work + '/pilot-state.json'
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === batch, '须在已核对的 Docker 试点窗口执行')
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const { pilot: token } = JSON.parse(readFileSync(tokenPath, 'utf8'))
assert.ok(token, '缺少既有夹具签发的试点 API 身份')

const state = existsSync(statePath) ? JSON.parse(readFileSync(statePath, 'utf8')) : { batch, period, steps: {} }
assert.equal(state.batch, batch)
assert.equal(state.period, period)
assert.ok(!state.inflight || ['opening', 'material', 'budget', 'purchase-confirm'].includes(state.inflight),
  `须先核对未确认写入 ${state.inflight} 的实际业务结果`)

function save() {
  writeFileSync(statePath + '.next', JSON.stringify(state, null, 2) + '\n', { mode: 0o600 })
  renameSync(statePath + '.next', statePath)
}

function evidence(event) {
  appendFileSync(work + '/pilot-http.jsonl', JSON.stringify({ at: new Date().toISOString(), ...event }) + '\n',
    { mode: 0o600 })
}

async function api(path, body, traceId, expected = 200) {
  const method = body === undefined ? 'GET' : 'POST'
  const response = await fetch('http://omni-frontend:3000' + path, {
    method,
    headers: {
      Authorization: 'Bearer ' + token,
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      ...(traceId ? { traceparent: `00-${traceId}-${randomBytes(8).toString('hex')}-01` } : {}),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(30000),
  })
  const payload = await response.json()
  evidence({ method, path, status: response.status, code: payload.code, traceId })
  assert.equal(payload.code, expected, `${method} ${path} HTTP ${response.status}，${payload.message ?? ''}`)
  return payload.data
}

async function write(name, path, body) {
  if (Object.hasOwn(state.steps, name)) return state.steps[name]
  state.inflight = name
  save()
  const result = await api(path, body, randomBytes(16).toString('hex'))
  state.steps[name] = result
  delete state.inflight
  save()
  console.log(name, result?.id ?? '', result?.status ?? '')
  return result
}

async function until(name, read, accept) {
  const deadline = Date.now() + 150000
  let last
  do {
    last = await read()
    if (accept(last)) return last
    await delay(3000)
  } while (Date.now() < deadline)
  evidence({ event: 'projection-timeout', name, last })
  throw new Error(name + ' 在期限内未见预期结果')
}

function amount(actual, expected, label) {
  assert.notEqual(actual, null, label)
  assert.notEqual(actual, undefined, label)
  assert.equal(Number(actual), expected, label)
}

function id(value) {
  assert.equal(typeof value, 'string', '服务须在线上传输字符串 ID')
  assert.match(value, /^[1-9][0-9]*$/)
  return value
}

function posted(row, movement) {
  return row?.postingResults?.find(result =>
    result.movementType === movement && result.financeStatus === 'POSTED' && result.voucherId)
}

function findActiveLeaf(categories) {
  for (const category of categories) {
    if (Number(category.status) !== 1) continue
    if (!category.children?.length) return category
    const leaf = findActiveLeaf(category.children)
    if (leaf) return leaf
  }
}

const balance = () => api('/api/inventory/balances?warehouseCode=WH-PILOT-01&skuCode=' + skuCode)
const purchase = '/api/procurement/purchase-order'
const goods = '/api/procurement/goods-receipt'
const finance = '/api/finance'
const sales = '/api/sales'
const key = suffix => batch + '-' + suffix
const date = day => period + '-' + day
const budgetPeriod = new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit',
}).format(new Date())
assert.match(budgetPeriod, /^\d{4}-\d{2}$/)
assert.ok(period < budgetPeriod, '试点关账必须选用已经过完的会计月份')

if (state.inflight === 'opening') {
  const openings = await api(finance + '/opening/batches')
  const prior = openings.find(row => row.batchKey === key('OPEN'))
  if (prior) {
    state.steps.opening = prior
  } else {
    const trial = await api(finance + '/report/trial-balance?periodCode=' + period)
    amount(trial.totalDebit, 0, '续跑前核对期初借方')
    amount(trial.totalCredit, 0, '续跑前核对期初贷方')
  }
  evidence({ event: 'opening-reconciled', batchKey: key('OPEN'), voucherId: prior?.voucherId ?? null })
  delete state.inflight
  save()
}

const opening = await write('opening', finance + '/opening/import', {
  batchKey: key('OPEN'), openingDate: date('01'),
  lines: [{ accountCode: '1002', debit: '1000.00' }, { accountCode: '4001', credit: '1000.00' }],
})
assert.equal(opening.status, 'IMPORTED')
amount(opening.totalDebit, 1000, '期初借方')
amount(opening.totalCredit, 1000, '期初贷方')
id(opening.voucherId)

const materials = await api('/api/procurement/material/list?keyword=' + skuCode)
let material = materials.records.find(row => row.materialCode === skuCode)
if (state.inflight === 'material') {
  if (material) state.steps.material = material
  evidence({ event: 'material-reconciled', materialCode: skuCode, materialId: material?.id ?? null })
  delete state.inflight
  save()
}
if (!material) {
  const categories = await api('/api/procurement/material/category/list')
  const leaf = findActiveLeaf(categories)
  assert.ok(leaf, '试点卷缺启用的末级物料品类')
  material = await write('material', '/api/procurement/material', {
    categoryId: id(leaf.id),
    materialCode: skuCode, materialName: key('普通物料'), unit: '件', assetManaged: false,
  })
}

const po = await write('purchase', purchase + '/direct', {
  requestId: key('PO'), legalEntityCode: entity, supplierId: '1', title: key('PO'), currencyCode: 'CNY',
  expectedDeliveryDate: date('15'), deliveryAddress: '隔离验收仓', contactName: '验收收货岗', contactPhone: '00000000000',
  lines: [{ materialId: id(material.id), quantity: '10.0000', unitPrice: '100.00', unit: '件' }],
})
const poPath = purchase + '/' + id(po.id)
const poLineId = id(po.lines[0].id)
const sent = await write('purchase-send', poPath + '/send', { version: po.version })
if (state.inflight === 'purchase-confirm') {
  const current = await api(poPath)
  if (current.status === 'CONFIRMED') {
    state.steps['purchase-confirm'] = current
  } else {
    assert.equal(current.status, 'SENT', '核对未确认采购单状态')
    assert.equal(current.version, sent.version, '核对未确认采购单版本')
  }
  evidence({ event: 'purchase-confirm-reconciled', poId: po.id, state: current.status, version: current.version })
  delete state.inflight
  save()
}
if (!state.steps['purchase-confirm']) {
  const budgets = await api(finance + '/budgets?periodCode=' + budgetPeriod)
  let budget = budgets.find(row => row.budgetCode === 'PROC-PILOT' && row.ledgerCode === 'LEDGER-PILOT-01')
  if (state.inflight === 'budget') {
    if (budget) state.steps.budget = budget
    evidence({ event: 'budget-reconciled', period: budgetPeriod, budgetId: budget?.id ?? null })
    delete state.inflight
    save()
  }
  if (!budget) {
    budget = await write('budget', finance + '/budgets', {
      ledgerCode: 'LEDGER-PILOT-01', periodCode: budgetPeriod, budgetCode: 'PROC-PILOT',
      budgetName: key('采购预算'), amount: '1000.00',
    })
  }
  assert.equal(budget.periodCode, budgetPeriod)
  assert.ok(Number(budget.amount) >= Number(po.totalAmount), '试点预算总额须覆盖采购单')
}
const confirmed = await write('purchase-confirm', poPath + '/confirm', { version: sent.version })
assert.equal(confirmed.status, 'CONFIRMED')
const receipt = await write('goods-receipt', goods, {
  poId: po.id, receiveTime: date('02') + ' 10:00:00', remark: key('RECEIPT'),
  lines: [{ poLineId, receivedQuantity: '6.0000', qualityStatus: 'PASS' }],
})
const receiptPath = goods + '/' + id(receipt.id)
const receiptLineId = id(receipt.lines[0].id)
await write('receipt-confirm', receiptPath + '/confirm', { version: receipt.version })
const receiptDetail = await until('收货凭证回写', () => api(receiptPath),
  row => posted(row.lines[0], 'RECEIPT_AVAILABLE'))
const receiptPosting = posted(receiptDetail.lines[0], 'RECEIPT_AVAILABLE')
id(receiptPosting.movementId)
id(receiptPosting.voucherId)
if (!state.afterReceipt) {
  const afterReceipt = await balance()
  amount(afterReceipt.availableQty, 6, '合格收货可用')
  amount(afterReceipt.value, 600, '合格收货价值')
  state.afterReceipt = afterReceipt
  save()
}
const buy = (suffix, quantity) => ({
  requestId: key(suffix), poId: po.id, invoiceNo: key(suffix), invoiceDate: date('03'),
  lines: [{ poLineId, quantity, unitPrice: '100.00' }],
})
const excess = await write('invoice-excess', finance + '/supplier-invoice', buy('AP-EXCESS', '8.0000'))
assert.equal(excess.status, 'EXCEPTION')
assert.ok(!excess.voucherId, '超收匹配必须留在差异队列')
const invoice = await write('supplier-invoice', finance + '/supplier-invoice', buy('AP', '6.0000'))
assert.equal(invoice.status, 'MATCHED')
amount(invoice.totalAmount, 600, '应付金额')
id(invoice.voucherId)
const payment = await write('supplier-payment', finance + '/payment', {
  requestId: key('PAY'), invoiceId: id(invoice.id), amount: '600.00',
})
const paid = await write('payment-confirm', finance + '/payment/' + id(payment.id) + '/confirm', {
  bankAccountCode, referenceNo: key('BANK-OUT'), paymentDate: date('04'),
})
assert.equal(paid.status, 'CONFIRMED')
id(paid.voucherId)

const { records: skus } = await api('/api/master/skus/list')
const sku = skus.find(item => item.skuCode === skuCode)
assert.ok(sku, '试点 SKU 缺失')
const quote = await write('sales-quote', sales + '/quote', {
  requestId: key('QUOTE'), opportunityId: '1', legalEntityCode: entity, currencyCode: 'CNY',
  lines: [{ skuId: id(sku.id), quantity: '4.0000', unitPrice: '150.00', discountRate: '0' }],
})
const order = await write('sales-order', sales + '/quote/' + id(quote.id) + '/confirm', { confirmRequestId: key('SO') })
const orderPath = sales + '/order/' + id(order.id)
const lineId = id(order.lines[0].id)
const reserve = await write('sales-reserve', orderPath + '/reserve', {
  lineId, quantity: '4.0000', actionId: key('RESERVE'),
})
if (!state.afterReserve) {
  const reserved = await balance()
  amount(reserved.availableQty, 6, '预留后的合格实存')
  amount(reserved.reservedQty, 4, '销售预留')
  amount(Number(reserved.availableQty) - Number(reserved.reservedQty), 2, '预留后的可分配量')
  amount(reserved.value, 600, '预留后六件的实存价值')
  state.afterReserve = reserved
  save()
}
const delivery = await write('sales-deliver', orderPath + '/deliver', {
  lineId, reservationId: id(reserve.inventoryRefId), quantity: '4.0000', actionId: key('DELIVER'), businessDate: date('05'),
})
const deliveredRow = rows => rows.find(row => row.actionId === delivery.actionId)
const fulfillments = await until('销售凭证回写', () => api(orderPath + '/fulfillments'),
  rows => posted(deliveredRow(rows), 'ISSUE'))
const deliveryPosting = posted(deliveredRow(fulfillments), 'ISSUE')
id(deliveryPosting.movementId)
id(deliveryPosting.voucherId)
amount(delivery.value, 400, '销售出库成本')

const ar = await write('customer-invoice', finance + '/ar/invoice', {
  requestId: key('AR'), orderId: order.id, invoiceNo: key('AR'), invoiceDate: date('06'),
})
amount(ar.totalAmount, 600, '应收开票')
id(ar.voucherId)
const cash = await write('customer-receipt', finance + '/ar/receive', {
  requestId: key('CASH'), partnerId: id(ar.partnerId), amount: '600.00',
  bankAccountCode, referenceNo: key('BANK-IN'), receiptDate: date('07'),
})
id(cash.voucherId)
const bank = await write('bank-import', finance + '/bank/import', {
  batchKey: key('BANK'), accountCode: bankAccountCode, legalEntityCode: entity,
  csv: [
    'externalKey,direction,amount,currency,txnDate,counterparty,legalEntityCode',
    [key('BANK-OUT'), 'OUT', '600.00', 'CNY', date('04'), '试点供应商', entity].join(','),
    [key('BANK-IN'), 'IN', '600.00', 'CNY', date('07'), '试点客户', entity].join(','),
  ].join('\n'),
})
for (const [direction, matchType, matchedId] of [
  ['OUT', 'SUPPLIER_PAYMENT', id(paid.id)], ['IN', 'CUSTOMER_RECEIPT', id(cash.id)],
]) {
  const bankLine = bank.lines.find(line => line.direction === direction)
  const matched = await write('bank-match-' + direction, finance + '/bank/lines/' + id(bankLine.id) + '/match', {
    actionId: key('MATCH-' + direction), matchType, matchedId,
  })
  assert.equal(matched.status, 'MATCHED')
}

const ending = await balance()
amount(ending.availableQty, 2, '期末库存')
amount(ending.reservedQty, 0, '期末预留')
amount(ending.value, 200, '期末库存价值')
const poDetail = await api(poPath)
amount(poDetail.lines[0].remainingQuantity, 4, '采购待交')
const apRows = await api(finance + '/ap/list')
const arRows = await api(finance + '/ar/balances')
const apOutstanding = apRows.find(item => item.invoiceId === invoice.id)?.outstandingAmount
const arOutstanding = arRows.find(item => item.invoiceId === ar.id)?.outstandingAmount
amount(apOutstanding, 0, '应付未清')
amount(arOutstanding, 0, '应收未清')

if (!state.beforeClose) {
  const trial = await api(finance + '/report/trial-balance?periodCode=' + period)
  const report = await api(finance + '/report?periodCode=' + period)
  const traceId = randomBytes(16).toString('hex')
  const reconciliation = await api(finance + '/report/reconciliation?periodCode=' + period, undefined, traceId)
  const lines = Object.fromEntries(trial.lines.map(line => [line.accountCode, Number(line.balance)]))
  // API 总借贷是期间发生额。验收账的 1600.00 对应损益结转前各科目净余额合计。
  const netDebit = Object.values(lines).reduce((sum, value) => sum + Math.max(value, 0), 0)
  const netCredit = Object.values(lines).reduce((sum, value) => sum + Math.max(-value, 0), 0)
  assert.ok(trial.balanced)
  assert.equal(netDebit, 1600)
  assert.equal(netCredit, 1600)
  amount(lines['1002'], 1000, '期末银行存款')
  amount(lines['1405'], 200, '存货总账')
  amount(lines['2202'], 0, '应付总账')
  amount(lines['2202.01'], 0, '采购暂估总账')
  amount(lines['1122'], 0, '应收总账')
  amount(report.grossProfit, 200, '毛利')
  amount(report.totalAssets, 1200, '资产合计')
  amount(Number(report.totalLiabilitiesEquity) + Number(report.grossProfit), 1200, '结转后负债及权益预期')
  evidence({ event: 'preclosing-reconciliation', period, netDebit, netCredit,
    stockValue: ending.value, bankAmount: lines['1002'], grossProfit: report.grossProfit, apOutstanding, arOutstanding,
    items: reconciliation.items, traceId })
  assert.ok(reconciliation.balanced, JSON.stringify(reconciliation.items))
  const drill = await api(finance + '/report/drill?periodCode=' + period + '&accountCode=1405')
  for (const posting of [receiptPosting, deliveryPosting]) {
    assert.ok(drill.lines.some(line => line.voucherId === posting.voucherId
      && line.sourceActionId === posting.sourceActionId), '存货下钻缺来源动作')
  }
  state.beforeClose = { trial, report, reconciliation, netDebit, netCredit, drill, traceId, ending,
    receiptLineId, receiptPosting, deliveryPosting, poRemaining: poDetail.lines[0].remainingQuantity,
    apOutstanding, arOutstanding }
  save()
}

if (state.steps['month-close']?.status !== 'CLOSED') delete state.steps['month-close']
const close = await write('month-close', finance + '/closing', { periodCode: period, batchKey: key('CLOSE') })
assert.equal(close.status, 'CLOSED', close.checkResult)
id(close.closingVoucherId)
assert.ok(close.wipSnapshot, '缺少实际在制对账快照')
const closedReport = await api(finance + '/report?periodCode=' + period)
amount(closedReport.totalAssets, 1200, '关账后资产')
amount(closedReport.totalLiabilitiesEquity, 1200, '关账后负债及权益')
const repeatedClose = await api(finance + '/closing', { periodCode: period, batchKey: key('CLOSE') })
assert.equal(repeatedClose.closingVoucherId, close.closingVoucherId)
await api(finance + '/opening/import', {
  batchKey: key('OPEN-LOCKED'), openingDate: date('08'),
  lines: [{ accountCode: '1002', debit: '1.00' }, { accountCode: '4001', credit: '1.00' }],
}, randomBytes(16).toString('hex'), 409)
const openings = await api(finance + '/opening/batches')
assert.ok(!openings.some(row => row.batchKey === key('OPEN-LOCKED')), '锁期请求产生了新期初批次')
state.closedReport = closedReport
save()
evidence({ event: 'pilot-closed', batch, period, closingId: close.id, closingVoucherId: close.closingVoucherId,
  traceId: state.beforeClose.traceId })
console.log('CLOSED', period, close.id, close.closingVoucherId)
// 让同一部署的 Prometheus 在切回原业务卷前至少抓取一次关账请求。
await delay(16000)
