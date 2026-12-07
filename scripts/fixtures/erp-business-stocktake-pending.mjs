import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B05-S02'
const directory = '/evidence/v1.0/WP-B05/S02/business'
const frontend = 'http://omni-frontend:3000'
const warehouse = 'WH-PILOT-01'
const sku = 'SKU-PILOT-001'
const apiPath = '/api/inventory/stocktakes'
const finance = '/api/finance'
const readerName = 'erp_b05_inventory_reader'
const readerRole = 'ERP_B05_INVENTORY_READER'

assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const identities = JSON.parse(readFileSync(tokenPath, 'utf8'))

async function api(path, body, actor = 'pilot', expected = 200) {
  const method = body === undefined ? 'GET' : 'POST'
  const response = await fetch(frontend + path, {
    method,
    headers: {
      Authorization: 'Bearer ' + identities[actor],
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(15000),
  })
  const result = await response.json()
  appendFileSync(directory + '/inventory-stocktake-http.jsonl', JSON.stringify({
    path, actor, method, status: response.status, code: result.code, traceId: response.headers.get('x-trace-id'),
  }) + '\n', { mode: 0o600 })
  assert.equal(result.code, expected, method + ' ' + path + ' ' + (result.message ?? ''))
  return result.data
}

async function until(label, query, accept, timeout = 120000) {
  const expires = Date.now() + timeout
  let sample
  do {
    sample = await query()
    if (accept(sample)) return sample
    await delay(2500)
  } while (Date.now() < expires)
  throw new Error(label + ' 超时 ' + JSON.stringify(sample))
}

async function prepareReader() {
  const flatten = nodes => nodes.flatMap(node => [node, ...flatten(node.children ?? [])])
  const tree = flatten(await api('/api/auth/permission/tree'))
  const permissionIds = ['inventory', 'inventory:overview', 'inventory:stocktake', 'inventory:read', 'inventory:stocktake:list'].map(code => {
    const id = tree.find(permission => permission.permissionCode === code)?.id
    assert.ok(id, '缺少权限 ' + code)
    return id
  })
  const rolesPath = '/api/auth/role'
  const role = (await api(rolesPath + '/all')).find(entry => entry.roleCode === readerRole)
    ?? await api(rolesPath, { roleCode: readerRole, roleName: '仓库盘点只读验收', dataScope: 'ALL', permissionIds })
  const users = async () => (await api('/api/auth/user/list?page=1&size=100')).records
  let reader = (await users()).find(entry => entry.username === readerName)
  if (!reader) {
    await api('/api/auth/user', { tenantId: 1, username: readerName, password: 'B05!' + randomBytes(18).toString('hex') })
    reader = (await users()).find(entry => entry.username === readerName)
  }
  assert.ok(reader?.id && role.id)
  await api('/api/auth/user/' + reader.id + '/roles', [role.id])
  console.log('只读盘点身份初始化完成')
}

function stocktakeInput(direction, actualQty, skuCode = sku) {
  const sourceDocumentId = scope + '-' + direction
  return { warehouseCode: warehouse, skuCode, actualQty, sourceDocumentId, reason: sourceDocumentId + ' 隔离盘点核对' }
}

async function openPage(browser, actor, destination) {
  const context = await browser.newContext({ viewport: { width: 1560, height: 960 }, locale: 'zh-CN' })
  await context.addInitScript(({ origin, token, username }) => {
    if (location.origin !== origin) return
    localStorage.setItem('token', token)
    localStorage.setItem('username', username)
    localStorage.setItem('omni-lang', 'zh-CN')
  }, { origin: frontend, token: identities[actor], username: actor === 'pilot' ? 'admin' : readerName })
  const page = await context.newPage()
  page.setDefaultTimeout(18000)
  await page.goto(frontend + destination, { waitUntil: 'domcontentloaded' })
  return { context, page }
}

async function countInBrowser(page, request) {
  const matching = (await api(apiPath + '?warehouseCode=' + warehouse + '&skuCode=' + sku)).records
    .filter(row => row.sourceDocumentId === request.sourceDocumentId)
  assert.ok(matching.length <= 1)
  if (matching.length === 1) return matching[0]

  await page.getByRole('button', { name: '确认盘点', exact: true }).click()
  const dialog = page.getByRole('dialog', { name: '确认盘点' })
  await dialog.getByLabel('盘点单号').fill(request.sourceDocumentId)
  await dialog.getByLabel('SKU', { exact: true }).fill(request.skuCode)
  if (request.batchNo) await dialog.getByLabel('批次', { exact: true }).fill(request.batchNo)
  await dialog.getByLabel('实盘数量').fill(request.actualQty)
  await dialog.getByLabel('原因').fill(request.reason)
  const resultPromise = page.waitForResponse(response =>
    new URL(response.url()).pathname === apiPath && response.request().method() === 'POST')
  await dialog.getByRole('button', { name: '确认', exact: true }).click()
  const result = await (await resultPromise).json()
  assert.equal(result.code, 200, result.message)
  await page.getByRole('row').filter({ hasText: request.sourceDocumentId }).waitFor()
  return result.data
}

async function verifyPending(count, direction, debit, credit) {
  const path = finance + '/stocktake-pending?ledgerCode=LEDGER-PILOT-01&sourceActionId='
  const pending = await until('盘点待处理子账 ' + direction, async () => (
    await api(path + encodeURIComponent(count.confirmationActionId))
  ).records, rows => rows.length === 1)
  const [record] = pending
  assert.equal(record.stocktakeId, count.id)
  assert.equal(record.movementId, count.movementId)
  assert.equal(record.sourceDocumentId, count.sourceDocumentId)
  assert.equal(record.batchNo, count.batchNo)
  assert.equal(record.status, 'PENDING')
  assert.equal(record.direction, direction)
  assert.equal(record.pendingAmount, '10.00')
  assert.equal(record.ruleVersion, 'STOCKTAKE-PENDING-v1:v1')
  assert.equal(record.confirmedBy, 'admin')
  assert.match(record.voucherId, /^\d{15,19}$/)
  const voucher = await api(finance + '/voucher/' + record.voucherId)
  assert.equal(voucher.status, 'POSTED')
  assert.equal(voucher.totalDebit, '10.00')
  assert.equal(voucher.totalCredit, '10.00')
  assert.deepEqual(voucher.lines.map(line => [line.accountCode, line.debit, line.credit]), [
    [debit, '10.00', '0.00'], [credit, '0.00', '10.00'],
  ])
  for (const line of voucher.lines) {
    assert.equal(line.sourceDocumentId, count.sourceDocumentId)
    assert.equal(line.sourceLineId, count.id)
  }
  return { record, voucher }
}

async function verifyGrafana() {
  const base = 'http://grafana:3000'
  const headers = {
    Authorization: 'Basic ' + Buffer.from([process.env.GRAFANA_PILOT_USER, process.env.GRAFANA_PILOT_PASSWORD].join(':')).toString('base64'),
    'Content-Type': 'application/json',
  }
  async function query(path, options) {
    const response = await fetch(base + path, { headers, signal: AbortSignal.timeout(15000), ...options })
    assert.ok(response.ok, path + ' HTTP ' + response.status)
    return response.json()
  }
  const { dashboard } = await query('/api/dashboards/uid/omni-red')
  const panelIds = [11, 12]
  const panels = panelIds.map(id => dashboard.panels.find(panel => panel.id === id))
  assert.ok(panels.every(Boolean), '缺少实际盘点面板')
  const targets = panels.map((panel, index) => ({
    refId: String(panelIds[index]), datasource: panel.datasource, expr: panel.targets[0].expr,
    instant: true, range: false, intervalMs: 15000,
  }))
  targets.push({
    ...targets[0], refId: 'up', expr: 'up{instance="omni-finance:19910"}',
  })
  const values = await until('Grafana 盘点待处理向量', async () => {
    const { results } = await query('/api/ds/query', {
      method: 'POST', body: JSON.stringify({ from: 'now-5m', to: 'now', queries: targets }),
    })
    return Object.fromEntries(Object.entries(results).map(([key, result]) => [
      key, result.frames.flatMap(frame => {
        const index = frame.schema.fields.findIndex(field => field.type === 'number')
        return index < 0 ? [] : [{ labels: frame.schema.fields[index].labels, value: frame.data.values[index].at(-1) }]
      }),
    ]))
  }, sample => sample.up?.some(series => series.value === 1)
    && [11, 12].every(id => ['GAIN', 'LOSS'].every(direction => sample[id]?.some(series =>
      series.labels?.direction === direction && series.value === (id === 11 ? 1 : 10)))))
  return { dashboard: dashboard.uid, panelIds, values }
}

async function verifyStocktakes() {
  const browser = await chromium.launch({
    executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
  })
  try {
    const admin = await openPage(browser, 'pilot', '/admin/inventory/stocktake')
    const gain = stocktakeInput('GAIN', '5')
    const loss = { ...stocktakeInput('LOSS', '0'), batchNo: 'ERP-B05-S02-LOT' }
    const balances = () => api('/api/inventory/balances?warehouseCode=' + warehouse + '&skuCode=' + sku)
    const gainCount = await countInBrowser(admin.page, gain)
    assert.equal(gainCount.bookQty, '4.000000')
    assert.equal(gainCount.differenceQty, '1.000000')
    assert.equal(gainCount.adjustmentValue, '10.00')
    const lossCount = await countInBrowser(admin.page, loss)
    assert.equal(lossCount.bookQty, '1.000000')
    assert.equal(lossCount.batchNo, loss.batchNo)
    assert.equal(lossCount.differenceQty, '-1.000000')
    assert.equal(lossCount.adjustmentValue, '10.00')
    const balance = await balances()
    assert.equal(balance.availableQty, '5.000000')
    assert.equal(balance.value, '50.00')
    assert.equal((await api(apiPath, gain)).movementId, gainCount.movementId)
    await api(apiPath, { ...gain, actualQty: '7' }, 'pilot', 409)
    assert.equal((await balances()).value, '50.00')
    await admin.page.screenshot({ path: directory + '/inventory-stocktake-workbench.png' })

    const readable = await api(apiPath + '?warehouseCode=' + warehouse + '&skuCode=' + sku, undefined, 'reader')
    assert.ok(readable.records.some(row => row.id === gainCount.id))
    await api(apiPath, stocktakeInput('UNAUTHORIZED', '7'), 'reader', 403)
    await api(finance + '/stocktake-pending', undefined, 'reader', 403)
    const reader = await openPage(browser, 'reader', '/admin/inventory/stocktake')
    await reader.page.getByRole('row').filter({ hasText: gain.sourceDocumentId }).waitFor()
    assert.equal(await reader.page.getByRole('button', { name: '确认盘点', exact: true }).isVisible(), false)
    await reader.context.close()

    const gainPosting = await verifyPending(gainCount, 'GAIN', '1405', '1901')
    const lossPosting = await verifyPending(lossCount, 'LOSS', '1901', '1405')
    const locked = await api(apiPath, { ...stocktakeInput('LOCKED', '4', 'SKU-AVG-001'), businessDate: '2026-10-31' })
    const exception = await until('已关期迟到盘点异常', async () => (
      await api(finance + '/posting-exception/list')
    ).find(row => row.sourceActionId === locked.confirmationActionId), row => Boolean(row))
    assert.equal(exception.failureCode, 'POSTING_FAILED')
    assert.match(exception.failureMessage, /会计期间未开放或已锁定/)
    const posted = (await api(finance + '/stocktake-pending?sourceActionId=' + encodeURIComponent(locked.confirmationActionId))).records
    assert.equal(posted.length, 0)

    await admin.page.goto(frontend + '/admin/finance/stocktake', { waitUntil: 'domcontentloaded' })
    const postedRow = admin.page.getByRole('row').filter({ hasText: gain.sourceDocumentId })
    await postedRow.getByText(gainPosting.record.voucherId, { exact: true }).waitFor()
    await admin.page.screenshot({ path: directory + '/finance-stocktake-workbench.png' })
    const monitoring = await verifyGrafana()
    const summary = { gainCount, lossCount, balance, gainPosting, lossPosting, locked, exception, monitoring }
    writeFileSync(directory + '/stocktake-summary.json', JSON.stringify(summary, null, 2) + '\n', { mode: 0o600 })
    console.log('盘盈、盘亏、只读拒绝、断点重试、关账期异常及实际监控已核对')
  } finally {
    await browser.close()
  }
}

assert.ok(['roles', 'business'].includes(process.argv[2]))
if (process.argv[2] === 'roles') await prepareReader()
else await verifyStocktakes()
