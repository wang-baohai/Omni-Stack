import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B04-S02'
const directory = '/evidence/v1.0/WP-B04/S02/business'
const origin = 'http://omni-frontend:3000'
const orders = '/api/procurement/purchase-order'
const receipts = '/api/procurement/goods-receipt'
const returns = '/api/procurement/purchase-return'
const balances = '/api/inventory/balances?warehouseCode=WH-PILOT-01&skuCode=SKU-PILOT-001'
const closeReason = scope + '-WAIVE-BALANCE'
const closedReturnReason = scope + '-CLOSED-REPLACEMENT'
const period = '2026-11'
const checkpoint = directory + '/return-checkpoints.json'
const browserAction = directory + '/closed-return-action.json'

assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))
const completed = existsSync(checkpoint) ? JSON.parse(readFileSync(checkpoint, 'utf8')) : {}

function save(name, value) {
  writeFileSync(directory + '/' + name, JSON.stringify(value, null, 2) + '\n', { mode: 0o600 })
}

function recordStep(name, value) {
  completed[name] = value
  save('return-checkpoints.json', completed)
}

async function api(path, body, { actor = 'pilot', expected = 200 } = {}) {
  assert.ok(tokens[actor])
  const method = body === undefined ? 'GET' : 'POST'
  const trace = randomBytes(16).toString('hex')
  const response = await fetch(origin + path, {
    method,
    headers: {
      Authorization: 'Bearer ' + tokens[actor],
      traceparent: `00-${trace}-${randomBytes(8).toString('hex')}-01`,
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(25000),
  })
  const result = await response.json()
  appendFileSync(directory + '/return-http.jsonl', JSON.stringify({
    at: new Date().toISOString(), path, method, code: result.code, status: response.status, actor, trace,
  }) + '\n', { mode: 0o600 })
  assert.equal(result.code, expected, `${method} ${path}: ${result.message ?? ''}`)
  return result.data
}

async function waitFor(label, read, matches, timeout = 150000) {
  const end = Date.now() + timeout
  do {
    const observed = await read()
    if (matches(observed)) return observed
    await delay(2500)
  } while (Date.now() < end)
  throw new Error(label + ' 超时')
}

function flatten(nodes) {
  return nodes.flatMap(node => [node, ...flatten(node.children ?? [])])
}

async function preparePrerequisites() {
  assert.equal(await api(receipts + '/quality-separation'), true)
  const budgetUrl = '/api/finance/budgets?periodCode=' + period
  if (!(await api(budgetUrl)).some(row => row.budgetCode === 'PROC-PILOT')) {
    await api('/api/finance/budgets', {
      budgetCode: 'PROC-PILOT', ledgerCode: 'LEDGER-PILOT-01', periodCode: period, budgetName: scope, amount: '2000.00',
    })
  }
  const materials = await api('/api/procurement/material/list?keyword=SKU-PILOT-001')
  const material = materials.records.find(row => row.materialCode === 'SKU-PILOT-001')
  if (material) return material
  const categories = flatten(await api('/api/procurement/material/category/list'))
  const category = categories.find(row => row.categoryCode === 'LAPTOP')
  assert.ok(category?.id)
  return api('/api/procurement/material', {
    categoryId: category.id, materialCode: 'SKU-PILOT-001', materialName: scope + ' 普通采购物料', unit: 'EA', assetManaged: false,
  })
}

async function sendAndConfirm(order) {
  const path = orders + '/' + order.id
  if (order.status === 'DRAFT') order = await api(path + '/send', { version: order.version })
  if (order.status === 'SENT') order = await api(path + '/confirm', { version: order.version })
  return order
}

async function purchase(material, label) {
  const order = await api(orders + '/direct', {
    requestId: scope + '-PO-' + label, legalEntityCode: 'LE-PILOT-01', supplierId: '1',
    title: scope + '-' + label, currencyCode: 'CNY', expectedDeliveryDate: period + '-21',
    deliveryAddress: '隔离验收仓', contactName: '试点收货岗', contactPhone: '00000000000',
    lines: [{ materialId: material.id, quantity: '10.000000', unitPrice: '100.00', unit: material.unit }],
  })
  return sendAndConfirm(order)
}

function receiptRequest(order, quantity, remark) {
  return {
    poId: order.id, receiveTime: period + '-21 09:30:00', remark,
    lines: [{ poLineId: order.lines[0].id, receivedQuantity: quantity, qualityStatus: 'PENDING' }],
  }
}

async function qualify(order, quantity, label) {
  const remark = scope + '-GR-' + label
  const existing = (await api(receipts + '/list?poId=' + order.id)).records.find(row => row.remark === remark)
  let receipt = existing ? await api(receipts + '/' + existing.id) : await api(receipts, receiptRequest(order, quantity, remark))
  const path = receipts + '/' + receipt.id
  if (receipt.status === 'DRAFT') receipt = await api(path + '/confirm', { version: receipt.version })
  if (receipt.lines[0].qualityStatus === 'PENDING') {
    await waitFor('待检库存入账 ' + label, () => api(balances), balance => Number(balance.pendingQty) >= Number(quantity))
    await api(path + '/quality-result', {
      version: receipt.version, lines: [{ goodsReceiptLineId: receipt.lines[0].id, qualityStatus: 'PASS' }],
    }, { actor: 'qa' })
  }
  return waitFor('原放行及暂估回写 ' + label, () => api(path), row => row.lines[0].qualityStatus === 'PASS'
    && row.lines[0].postingResults?.some(posting => posting.movementType === 'RELEASE' && posting.financeStatus === 'POSTED'))
}

async function numbers(orderId) {
  const context = await api(orders + '/' + orderId + '/quantities')
  assert.equal(context.lines.length, 1)
  return { status: context.status, ...context.lines[0] }
}

async function stockReturn(order, receipt, command) {
  const submitted = await api(returns, command)
  assert.equal(submitted.poId, order.id)
  const accepted = await waitFor('供应商退货库存回执', async () => (await api(returns + '/list?poId=' + order.id))
    .find(row => row.id === submitted.id), row => row?.status === 'CONFIRMED')
  const release = receipt.lines[0].postingResults.find(posting => posting.movementType === 'RELEASE')
  assert.equal(accepted.originalMovementId, release.movementId)
  assert.equal(accepted.originalReceiptActionId, receipt.lines[0].id + ':RELEASE')
  assert.ok(accepted.inventoryMovementId)
  assert.equal(accepted.quantity, '1.000000')
  assert.equal(Number(accepted.value), 100)
  assert.equal((await api(returns, command)).inventoryMovementId, accepted.inventoryMovementId)
  await api(returns, { ...command, quantity: '2' }, { expected: 409 })
  return accepted
}

async function withBrowser(run) {
  const browser = await chromium.launch({
    executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
  })
  try {
    const context = await browser.newContext({ viewport: { width: 1440, height: 980 }, locale: 'zh-CN' })
    await context.addInitScript(({ origin, token }) => {
      if (location.origin !== origin) return
      localStorage.setItem('token', token)
      localStorage.setItem('username', 'admin')
      localStorage.setItem('omni-lang', 'zh-CN')
    }, { origin, token: tokens.pilot })
    const page = await context.newPage()
    page.setDefaultTimeout(18000)
    return await run(page)
  } finally {
    await browser.close()
  }
}

async function closeAndRequestReplacement(orderId, receiptLineId) {
  let order = await api(orders + '/' + orderId)
  if (order.status !== 'CLOSED') {
    await api(orders + '/' + orderId + '/close', {
      version: order.version, reason: closeReason, waiveRemaining: true,
    }, { actor: 'qa', expected: 403 })
    await api(orders + '/' + orderId + '/close', {
      version: order.version, reason: closeReason, waiveRemaining: false,
    }, { expected: 409 })
  }
  return withBrowser(async page => {
    await page.goto(origin + '/admin/procurement/purchase-order?poId=' + orderId, { waitUntil: 'domcontentloaded' })
    const detail = page.getByRole('dialog', { name: '采购订单详情' })
    await detail.getByText(order.poNo, { exact: true }).waitFor()
    if (order.status !== 'CLOSED') {
      await detail.getByRole('button', { name: '关闭采购订单', exact: true }).click()
      const closing = page.getByRole('dialog', { name: '关闭采购订单' })
      await closing.getByLabel('原因').fill(closeReason)
      assert.equal(await closing.getByRole('button', { name: '确认', exact: true }).isDisabled(), true)
      await closing.getByText('确认核销未交余量', { exact: true }).click()
      assert.equal(await closing.getByRole('checkbox', { name: '确认核销未交余量' }).isChecked(), true)
      await closing.getByRole('button', { name: '确认', exact: true }).click()
    }
    await detail.getByText(closeReason, { exact: true }).waitFor()
    order = await api(orders + '/' + order.id)
    assert.equal(order.status, 'CLOSED')
    assert.ok(order.close.closedByUserId)
    assert.equal(order.close.lines[0].waivedQty, '4.000000')
    await detail.screenshot({ path: directory + '/close-snapshot.png' })
    if (!existsSync(browserAction)) {
      await detail.getByRole('link', { name: '采购退货' }).click()
      await page.getByRole('button', { name: '创建退货' }).click()
      const dialog = page.getByRole('dialog', { name: '创建退货' })
      await dialog.getByLabel('收货行 ID').fill(receiptLineId)
      await dialog.getByLabel('数量').fill('1')
      await dialog.locator('.el-select__wrapper').click()
      await page.getByRole('option', { name: '换货', exact: true }).click()
      await dialog.getByLabel('原因').fill(closedReturnReason)
      page.on('request', request => {
        if (new URL(request.url()).pathname === returns && request.method() === 'POST') {
          save('closed-return-action.json', request.postDataJSON())
        }
      })
      const response = page.waitForResponse(response => new URL(response.url()).pathname === returns
        && response.request().method() === 'POST')
      await dialog.getByRole('button', { name: '确认', exact: true }).click()
      assert.equal((await (await response).json()).code, 200)
      await dialog.waitFor({ state: 'hidden' })
    }
    return order
  })
}

async function verifyReplacementLink(orderId, replacement) {
  return withBrowser(async page => {
    await page.goto(origin + '/admin/procurement/overview?poId=' + orderId, { waitUntil: 'domcontentloaded' })
    await page.getByRole('link', { name: replacement.poNo, exact: true }).click()
    const drawer = page.getByRole('dialog', { name: '采购订单详情' })
    await drawer.getByText(replacement.replacementSource.returnNo, { exact: true }).waitFor()
    await drawer.screenshot({ path: directory + '/replacement-source.png' })
  })
}

async function verifyMonitoring() {
  const grafana = 'http://grafana:3000'
  const auth = Buffer.from(process.env.GRAFANA_QUALITY_USER + ':' + process.env.GRAFANA_QUALITY_PASSWORD).toString('base64')
  const headers = { Authorization: 'Basic ' + auth, 'Content-Type': 'application/json' }
  const fetchJson = async (url, options) => {
    const response = await fetch(url, { ...options, signal: AbortSignal.timeout(15000) })
    assert.ok(response.ok, new URL(url).pathname + ' HTTP ' + response.status)
    return response.json()
  }
  const prometheus = 'http://prometheus:9090/api/v1/query?query='
  const target = 'up{instance="omni-procurement:19906"}'
  await waitFor('Procurement 抓取', () => fetchJson(prometheus + encodeURIComponent(target)),
    body => body.data.result.some(series => series.value[1] === '1'))
  const { dashboard } = await fetchJson(grafana + '/api/dashboards/uid/omni-red', { headers })
  const panel = dashboard.panels.find(panel => panel.title === '采购退货分流')
  assert.ok(panel)
  const expr = 'max by (disposition) (max_over_time(omni_procurement_purchase_returns_total{instance="omni-procurement:19906"}[30m]))'
  const query = { refId: 'A', datasource: panel.datasource, expr, instant: true, range: false, intervalMs: 15000 }
  const kinds = ['refund', 'open_replacement', 'closed_replacement']
  const results = await waitFor('Grafana 三种退货分流', async () => {
    const body = await fetchJson(grafana + '/api/ds/query', {
      method: 'POST', headers, body: JSON.stringify({ from: 'now-15m', to: 'now', queries: [query] }),
    })
    return body.results.A.frames.flatMap(frame => {
      const index = frame.schema.fields.findIndex(field => field.type === 'number')
      if (index < 0) return []
      return [{ kind: frame.schema.fields[index].labels?.disposition, count: Number(frame.data.values[index].at(-1)) }]
    })
  }, rows => kinds.every(kind => rows.some(row => row.kind === kind && row.count === 1)), 90000)
  return { dashboard: dashboard.uid, panelId: panel.id, results }
}

const material = await preparePrerequisites()
const refundOrder = await purchase(material, 'REFUND')
const exchangeOrder = await purchase(material, 'OPEN-EXCHANGE')
const refundReceipt = await qualify(refundOrder, '6', 'REFUND')
const exchangeReceipt = await qualify(exchangeOrder, '6', 'OPEN-EXCHANGE')
if (!completed.refund) {
  const row = await stockReturn(refundOrder, refundReceipt, {
    requestId: scope + '-REFUND', receiptLineId: refundReceipt.lines[0].id, quantity: '1',
    reason: scope + '-REFUND', returnType: 'CREDIT',
  })
  const quantity = await numbers(refundOrder.id)
  assert.equal(quantity.remainingQty, '4.000000')
  assert.equal(quantity.invoiceEligibleQty, '5.000000')
  assert.equal(row.replacementPoId, null)
  recordStep('refund', { row, quantity })
}
if (!completed.exchange) {
  const row = await stockReturn(exchangeOrder, exchangeReceipt, {
    requestId: scope + '-OPEN-REPLACEMENT', receiptLineId: exchangeReceipt.lines[0].id, quantity: '1',
    reason: scope + '-OPEN-REPLACEMENT', returnType: 'REPLACEMENT',
  })
  const quantity = await numbers(exchangeOrder.id)
  assert.equal(quantity.remainingQty, '5.000000')
  assert.equal(quantity.invoiceEligibleQty, '5.000000')
  assert.equal(row.replacementPoId, null)
  await api(receipts, receiptRequest(exchangeOrder, '6', scope + '-OVER-RECEIPT'), { expected: 409 })
  recordStep('exchange', { row, quantity })
}
const madeGoodOpen = await qualify(exchangeOrder, '5', 'OPEN-MADE-GOOD')
assert.equal((await api(orders + '/' + exchangeOrder.id)).status, 'RECEIVED')
const originalClosed = await closeAndRequestReplacement(refundOrder.id, refundReceipt.lines[0].id)
const closedAction = JSON.parse(readFileSync(browserAction, 'utf8'))
const closedReturn = await stockReturn(refundOrder, refundReceipt, closedAction)
assert.ok(closedReturn.replacementPoId)
assert.equal((await numbers(refundOrder.id)).remainingQty, '0.000000')
assert.equal((await numbers(refundOrder.id)).invoiceEligibleQty, '4.000000')
const historicalClose = (await api(orders + '/' + refundOrder.id)).close
assert.deepEqual(historicalClose, originalClosed.close)
const replacement = await api(orders + '/' + closedReturn.replacementPoId)
assert.equal(replacement.sourceType, 'REPLACEMENT')
assert.equal(replacement.replacementSource.poId, refundOrder.id)
assert.equal(replacement.replacementSource.poLineId, refundOrder.lines[0].id)
assert.equal(replacement.replacementSource.returnId, closedReturn.id)
assert.equal(replacement.replacementSource.quantity, '1.000000')
await verifyReplacementLink(refundOrder.id, replacement)
const confirmedReplacement = await sendAndConfirm(replacement)
const replacementReceipt = await qualify(confirmedReplacement, '1', 'CLOSED-MADE-GOOD')
assert.equal((await api(orders + '/' + replacement.id)).status, 'RECEIVED')
const budget = (await api('/api/finance/budgets?periodCode=' + period)).find(row => row.budgetCode === 'PROC-PILOT')
assert.ok(budget)
assert.equal(Number(budget.occupiedAmount) + Number(budget.actualAmount), 2000)
const monitoring = await verifyMonitoring()
const summary = {
  ...completed, openReplacementReceiptId: madeGoodOpen.id, originalClosed: originalClosed.close,
  closedReturn, replacementId: replacement.id, replacementNo: replacement.poNo,
  replacementSource: replacement.replacementSource, replacementReceiptId: replacementReceipt.id, budget, monitoring,
}
save('purchase-return-summary.json', summary)
console.log('退款、开放单换货、关单核销及关联补货已核对 ' + JSON.stringify(summary))
