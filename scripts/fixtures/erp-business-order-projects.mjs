import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, renameSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B09-S01'
const evidence = '/evidence/v1.0/WP-B09/S01/business'
const checkpoint = evidence + '/order-projects-checkpoint.json'
const origin = 'http://omni-frontend:3000'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
const day = '2026-11-21'
const entity = 'LE-PILOT-01'
const sale = '/api/sales'
const purchase = '/api/procurement/purchase-order'
const goods = '/api/procurement/goods-receipt'
const finance = '/api/finance'
const projectPath = '/api/project/projects'
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))
const state = existsSync(checkpoint) ? JSON.parse(readFileSync(checkpoint, 'utf8')) : {}

function save(key, value) {
  state[key] = value
  writeFileSync(checkpoint + '.next', JSON.stringify(state, null, 2) + '\n', { mode: 0o600 })
  renameSync(checkpoint + '.next', checkpoint)
  return value
}

function id(value) {
  assert.equal(typeof value, 'string', 'ID 必须按字符串传输')
  assert.match(value, /^[1-9][0-9]{0,18}$/)
  return value
}

async function api(path, body, actor = 'pilot', expected = 200) {
  assert.ok(tokens[actor], actor)
  const trace = randomBytes(16).toString('hex')
  const method = body === undefined ? 'GET' : 'POST'
  const response = await fetch(origin + path, {
    method,
    headers: {
      Authorization: 'Bearer ' + tokens[actor],
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      traceparent: `00-${trace}-${randomBytes(8).toString('hex')}-01`,
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(30000),
  })
  const result = await response.json().catch(() => ({ code: response.status }))
  appendFileSync(evidence + '/order-projects-http.jsonl',
    JSON.stringify({ method, path, actor, status: response.status, code: result.code, trace }) + '\n', { mode: 0o600 })
  assert.equal(result.code, expected, `${method} ${path}: ${result.message ?? response.status}`)
  return expected === 200 ? result.data : { trace, message: result.message }
}

async function waitFor(label, read, accept) {
  const deadline = Date.now() + 180000
  do {
    const result = await read()
    if (accept(result)) return result
    await delay(2300)
  } while (Date.now() < deadline)
  throw new Error(label + ' 在期限内未达到预期')
}

function flatten(nodes) {
  return nodes.flatMap(node => [node, ...flatten(node.children ?? [])])
}

async function setupRoles() {
  const permissions = flatten(await api('/api/auth/permission/tree'))
  const ready = {}
  for (const [roleCode, username, codes] of [
    ['ERP_B09_QA', 'erp_b09_qa', ['procurement:goods-receipt:list', 'procurement:goods-receipt:quality']],
    ['ERP_B09_SALES', 'erp_b09_outside', ['sales:quote:create', 'project:read']],
  ]) {
    const permissionIds = codes.map(code => id(permissions.find(row => row.permissionCode === code)?.id))
    const role = (await api('/api/auth/role/all')).find(row => row.roleCode === roleCode)
      ?? await api('/api/auth/role', { roleCode, roleName: scope + ' ' + roleCode, dataScope: 'ALL', permissionIds })
    const users = async () => (await api('/api/auth/user/list?page=1&size=100')).records
    let user = (await users()).find(row => row.username === username)
    if (!user) {
      await api('/api/auth/user', {
        tenantId: '1', username, nickname: scope + ' ' + roleCode, password: randomBytes(18).toString('hex') + 'Aa1!',
      })
      user = (await users()).find(row => row.username === username)
    }
    await api('/api/auth/user/' + id(user.id) + '/roles', [id(role.id)])
    ready[username] = user.id
  }
  save('actors', ready)
}

async function createProject(suffix, legalEntityCode) {
  const projectCode = scope + '-' + suffix
  const project = (await api(projectPath)).find(row => row.projectCode === projectCode)
    ?? await api(projectPath, { projectCode, projectName: '试点项目 ' + suffix, legalEntityCode,
      startDate: '2026-11-01', currencyCode: 'CNY', requestId: projectCode })
  assert.equal(id(project.id).length, 19, '试点必须覆盖 19 位项目 ID')
  return project
}

function assertProjects(lines, expected) {
  assert.deepEqual(lines.map(line => line.projectId ?? null), expected)
}

async function selectedProject(page, row, project) {
  const select = row.locator('.el-select')
  await select.click()
  const listId = await select.getByRole('combobox').getAttribute('aria-controls')
  assert.ok(listId)
  const list = page.locator('[id="' + listId + '"]')
  await list.getByRole('option', { name: project.projectCode + ' · ' + project.projectName, exact: true }).click()
  await list.waitFor({ state: 'hidden' })
}

async function submitBrowser(page, dialog, name, path, projects) {
  const matches = request => request.method() === 'POST' && new URL(request.url()).pathname === path
  const request = page.waitForRequest(matches)
  const reply = page.waitForResponse(result => matches(result.request()))
  await dialog.getByRole('button', { name: '保存', exact: true }).click()
  const body = save(name + 'Input', (await request).postDataJSON())
  assertProjects(body.lines, projects)
  const response = await (await reply).json()
  assert.equal(response.code, 200, JSON.stringify({ code: response.code, message: response.message }))
  assertProjects(response.data.lines, projects)
  return save(name, response.data)
}

async function createInBrowser(sku, material, a, b) {
  const projects = [a.id, b.id, null]
  if (state.quote && state.po) return
  const browser = await chromium.launch({
    executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
  })
  let page
  try {
    const context = await browser.newContext({ viewport: { width: 1440, height: 960 }, locale: 'zh-CN' })
    await context.addInitScript(({ host, token }) => {
      if (location.origin !== host) return
      localStorage.setItem('token', token)
      localStorage.setItem('username', 'admin')
      localStorage.setItem('omni-lang', 'zh-CN')
    }, { host: origin, token: tokens.pilot })
    page = await context.newPage()
    page.setDefaultTimeout(30000)
    if (state.quoteInput && !state.quote) {
      save('quote', await api(sale + '/quote', state.quoteInput))
    } else if (!state.quote) {
      await page.goto(origin + '/admin/sales/quote', { waitUntil: 'domcontentloaded' })
      await page.getByRole('button', { name: '新建报价' }).click()
      const dialog = page.getByRole('dialog', { name: '新建报价' })
      await dialog.getByLabel('商机 ID').fill('1')
      for (let index = 1; index < 3; index++) await dialog.getByRole('button', { name: '添加报价行' }).click()
      for (const [index, project] of [a, b, null].entries()) {
        const row = dialog.locator('tbody tr').nth(index)
        await row.getByRole('textbox', { name: 'SKU ID' }).fill(id(sku.id))
        await row.getByRole('textbox', { name: '数量' }).fill(index === 2 ? '1' : '2')
        await row.getByRole('textbox', { name: '单价' }).fill('150.00')
        if (project) await selectedProject(page, row, project)
      }
      await page.screenshot({ path: evidence + '/sales-project-quote.png' })
      await submitBrowser(page, dialog, 'quote', sale + '/quote', projects)
    }
    if (state.poInput && !state.po) {
      save('po', await api(purchase + '/direct', state.poInput))
    } else if (!state.po) {
      await page.goto(origin + '/admin/procurement/purchase-order', { waitUntil: 'domcontentloaded' })
      await page.getByRole('button', { name: '直接下单' }).click()
      const dialog = page.getByRole('dialog', { name: '直接采购下单' })
      await dialog.getByLabel('订单标题').fill(scope)
      await dialog.getByLabel('供应商 ID').fill('1')
      await dialog.getByLabel('联系人', { exact: true }).fill('隔离试点')
      await dialog.getByLabel('联系电话').fill('00000000000')
      await dialog.getByLabel('收货地址').fill('隔离验收仓')
      for (let index = 1; index < 3; index++) await dialog.getByRole('button', { name: '添加采购行' }).click()
      for (const [index, project] of [a, b, null].entries()) {
        const row = dialog.locator('.direct-line').nth(index)
        await row.getByPlaceholder('物料 ID').fill(id(material.id))
        await row.getByPlaceholder('数量', { exact: true }).fill('4')
        await row.getByPlaceholder('单价', { exact: true }).fill('100.00')
        if (project) await selectedProject(page, row, project)
      }
      await page.screenshot({ path: evidence + '/purchase-project-order.png' })
      await submitBrowser(page, dialog, 'po', purchase + '/direct', projects)
    }
  } catch (error) {
    if (page) {
      const dialog = page.getByRole('dialog').last()
      console.log('当前对话框', (await dialog.innerText({ timeout: 2000 }).catch(() => '')).slice(0, 650))
      await page.screenshot({ path: evidence + '/browser-last-failure.png', timeout: 5000 }).catch(() => {})
    }
    throw error
  } finally {
    await browser.close()
  }
}

async function checkMonitoring(deniedTrace) {
  const headers = { Authorization: 'Basic ' + Buffer.from(
    process.env.GRAFANA_QUALITY_USER + ':' + process.env.GRAFANA_QUALITY_PASSWORD).toString('base64') }
  const read = async path => {
    const response = await fetch('http://grafana:3000' + path, { headers, signal: AbortSignal.timeout(15000) })
    assert.ok(response.ok, 'Grafana HTTP ' + response.status)
    return response.json()
  }
  const { dashboard } = await read('/api/dashboards/uid/omni-red')
  const panel = dashboard.panels.find(row => row.title === 'Requests / second')
  const query = async expr => (await read('/api/datasources/proxy/uid/' + panel.datasource.uid
    + '/api/v1/query?query=' + encodeURIComponent(expr))).data.result
  const expected = [
    ['omni-project', '19913', '/api/internal/project/order-access'],
    ['omni-sales', '19911', '/api/sales/quote'],
    ['omni-procurement', '19906', '/api/procurement/purchase-order/direct'],
    ['omni-finance', '19910', '/api/finance/supplier-invoice'],
  ]
  const counts = await waitFor('单据行归属实际流量', () => query(
    'sum by (service_name,uri) (max_over_time(http_server_requests_seconds_count{uri=~"/api/internal/project/order-access|/api/sales/quote|/api/procurement/purchase-order/direct|/api/finance/supplier-invoice"}[20m]))'
  ), series => expected.every(([service, , uri]) => series.some(row =>
    row.metric.service_name === service && row.metric.uri === uri && Number(row.value[1]) > 0)))
  const up = await query('up{instance=~"omni-(sales|project|procurement|finance):[0-9]+"}')
  for (const [service, port] of expected) {
    assert.equal(up.find(row => row.metric.instance === service + ':' + port)?.value[1], '1')
  }
  await waitFor('项目越权拒绝 Trace', async () => (await fetch(
    'http://tempo:3200/api/traces/' + deniedTrace, { signal: AbortSignal.timeout(15000) })).status,
  status => status === 200)
  return { dashboard: dashboard.uid, panel: panel.id, counts, up, deniedTrace }
}

async function business() {
  assert.ok(tokens.qa && tokens.outside)
  const a = await createProject('A', entity)
  const b = await createProject('B', entity)
  const foreign = await createProject('OTHER', 'LE-ERP-B09-OTHER')
  const sku = (await api('/api/master/skus/list')).records.find(row => row.skuCode === 'SKU-PILOT-001')
  assert.ok(sku)
  const materials = '/api/procurement/material'
  const category = flatten(await api(materials + '/category/list')).find(row => row.categoryCode === 'LAPTOP')
  const material = (await api(materials + '/list?keyword=' + sku.skuCode)).records.find(row => row.materialCode === sku.skuCode)
    ?? await api(materials, { categoryId: id(category.id), materialCode: sku.skuCode, materialName: scope,
      unit: '件', assetManaged: false })
  assert.equal(material.assetManaged, false)
  const quoteInput = (suffix, projectId) => ({
    requestId: scope + '-' + suffix, opportunityId: '1', legalEntityCode: entity, currencyCode: 'CNY',
    lines: [{ skuId: id(sku.id), quantity: '1', unitPrice: '150.00', projectId }],
  })
  const outside = await api(sale + '/quote', quoteInput('OUTSIDE', a.id), 'outside', 403)
  assert.match(outside.message, /无权为该项目/)
  const crossEntity = await api(sale + '/quote', quoteInput('OTHER', foreign.id), 'pilot', 403)
  assert.match(crossEntity.message, /项目不属于单据法人/)
  await createInBrowser(sku, material, a, b)
  const expected = [a.id, b.id, null]
  assertProjects(state.po.lines, expected)
  assertProjects(state.quote.lines, expected)
  assert.equal((await api(sale + '/quote', state.quoteInput)).id, state.quote.id)
  assert.equal((await api(purchase + '/direct', state.poInput)).id, state.po.id)
  for (const [path, input] of [[sale + '/quote', state.quoteInput], [purchase + '/direct', state.poInput]]) {
    await api(path, { ...input, lines: input.lines.map((line, i) => i === 0 ? { ...line, projectId: b.id } : line) }, 'pilot', 409)
  }

  const poUrl = purchase + '/' + id(state.po.id)
  let po = await api(poUrl)
  const budgets = await api(finance + '/budgets?periodCode=2026-11')
  if (!budgets.some(row => row.budgetCode === 'PROC-PILOT' && row.ledgerCode === 'LEDGER-PILOT-01')) {
    await api(finance + '/budgets', { ledgerCode: 'LEDGER-PILOT-01', periodCode: '2026-11',
      budgetCode: 'PROC-PILOT', budgetName: scope, amount: '2000.00' })
  }
  if (po.status === 'DRAFT') po = await api(poUrl + '/send', { version: po.version })
  if (po.status === 'SENT') po = await api(poUrl + '/confirm', { version: po.version })
  assert.ok(['CONFIRMED', 'PARTIAL_RECEIVED'].includes(po.status))
  const poLines = po.lines.map(line => id(line.id))
  const receiptRows = (await api(goods + '/list?poId=' + po.id)).records
  let receipt = receiptRows.length ? await api(goods + '/' + id(receiptRows[0].id))
    : await api(goods, { poId: po.id, receiveTime: day + ' 09:00:00', remark: scope,
      lines: poLines.map(poLineId => ({ poLineId, receivedQuantity: '2', qualityStatus: 'PENDING' })) })
  assertProjects(receipt.lines, expected)
  assert.deepEqual(receipt.lines.map(row => row.poLineId), poLines)
  const receiptUrl = goods + '/' + id(receipt.id)
  if (receipt.status === 'DRAFT') receipt = await api(receiptUrl + '/confirm', { version: receipt.version })
  if (receipt.lines.some(line => line.qualityStatus === 'PENDING')) {
    receipt = await waitFor('三条收货均已进入待检库存', () => api(receiptUrl), record =>
      record.lines.every(line => line.postingResults?.some(p => p.movementType === 'RECEIPT_PENDING' && p.movementId)))
    await api(receiptUrl + '/quality-result', { version: receipt.version, lines: receipt.lines.map(line => ({
      goodsReceiptLineId: id(line.id), qualityStatus: 'PASS',
    })) }, 'qa')
  }
  receipt = await waitFor('三条收货均完成质检并过账', () => api(receiptUrl), record =>
    record.lines.every(line => line.postingResults?.some(p => p.movementType === 'RELEASE' && p.financeStatus === 'POSTED')))
  assertProjects(receipt.lines, expected)
  assertProjects((await api(poUrl + '/quantities')).lines, expected)
  const ap = []
  for (const [index, indices] of [[1, [0, 1]], [2, [2]]]) {
    const requestId = scope + '-AP-' + index
    const matched = await api(finance + '/supplier-invoice', { requestId, poId: po.id, invoiceNo: requestId,
      invoiceDate: day, lines: indices.map(i => ({ poLineId: poLines[i], quantity: '1', unitPrice: '100.00' })) })
    assert.equal(matched.status, 'MATCHED')
    assert.deepEqual(matched.lines.map(row => row.poLineId), indices.map(i => poLines[i]))
    assertProjects(matched.lines, indices.map(i => expected[i]))
    assert.equal(Number(matched.totalAmount), indices.length * 100)
    ap.push(matched)
  }
  const returnPath = '/api/procurement/purchase-return'
  const purchaseReturn = await api(returnPath, { requestId: scope + '-PURCHASE-RETURN',
    receiptLineId: id(receipt.lines[1].id), quantity: '1', returnType: 'CREDIT', reason: scope })
  const acceptedReturn = await waitFor('采购退货确认', async () => (await api(returnPath + '/list?poId=' + po.id))
    .find(row => row.id === purchaseReturn.id), row => row?.status === 'CONFIRMED')
  assert.equal(acceptedReturn.poLineId, poLines[1])
  assert.equal(acceptedReturn.projectId, b.id)
  assert.equal(acceptedReturn.originalMovementId,
    receipt.lines[1].postingResults.find(row => row.movementType === 'RELEASE').movementId)

  const order = await api(sale + '/quote/' + id(state.quote.id) + '/confirm', { confirmRequestId: scope + '-SO' })
  assertProjects(order.lines, expected)
  assert.ok(order.lines.every(line => id(line.quoteLineId) && line.quoteVersion === 0))
  const saleUrl = sale + '/order/' + id(order.id)
  const deliveries = []
  for (const [index, lineIndex] of [0, 0, 1, 2].entries()) {
    const line = order.lines[lineIndex]
    const delivery = await api(saleUrl + '/deliver', { lineId: id(line.id), quantity: '1',
      actionId: scope + '-DEL-' + index, businessDate: day })
    assert.equal(delivery.orderLineId, line.id)
    assert.equal(delivery.projectId ?? null, expected[lineIndex])
    deliveries.push(delivery)
  }
  const ar = await api(finance + '/ar/invoice', { requestId: scope + '-AR', orderId: order.id,
    invoiceNo: scope + '-AR', invoiceDate: day })
  assert.equal(Number(ar.totalAmount), 600)
  assertProjects(ar.lines, expected)
  assert.deepEqual(ar.lines.map(row => row.orderLineId), order.lines.map(line => line.id))
  const returnInput = { lineId: id(order.lines[1].id), actionId: scope + '-SALES-RETURN', quantity: '1', businessDate: day }
  const wrongLine = await api(saleUrl + '/return', { ...returnInput, deliverActionId: deliveries[0].actionId }, 'pilot', 409)
  assert.match(wrongLine.message, /源交付不属于/)
  const saleReturn = await api(saleUrl + '/return', { ...returnInput, deliverActionId: deliveries[2].actionId })
  assert.equal(saleReturn.projectId, b.id)
  assert.equal(saleReturn.orderLineId, order.lines[1].id)
  assert.equal(saleReturn.originalActionId, deliveries[2].actionId)
  save('accepted', { projects: expected, po, receipt, ap, order, ar, deliveries, acceptedReturn, saleReturn,
    deniedTraces: [outside.trace, crossEntity.trace, wrongLine.trace] })
  save('monitoring', await checkMonitoring(outside.trace))
  console.log(JSON.stringify({ projects: expected, po: po.id, receipt: receipt.id, ap: ap.map(row => row.id),
    purchaseReturn: acceptedReturn.id, sales: order.id, ar: ar.id, saleReturn: saleReturn.id, dashboard: 'omni-red' }))
}

const [phase] = process.argv.slice(2)
assert.ok(['roles', 'business'].includes(phase))
await (phase === 'roles' ? setupRoles() : business())
