import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B09-S02'
const directory = '/evidence/v1.0/WP-B09/S02/business'
const origin = 'http://omni-frontend:3000'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))
const batch = tokenPath.split('/').at(-1).slice('tokens-'.length, -'.json'.length)
const period = '2026-11'
const day = new Intl.DateTimeFormat('sv-SE', { dateStyle: 'short', timeZone: 'Asia/Shanghai' }).format(new Date())
const projects = '/api/project/projects'
const finance = '/api/finance'
const sales = '/api/sales'
const version = 'PROJECT-PROFIT-ACCRUAL:v2'
const viewerName = 'erp_b09_profit_viewer'
const [phase] = process.argv.slice(2)
assert.ok(['roles', 'business'].includes(phase))

function save(name, value) {
  writeFileSync(directory + '/' + name, JSON.stringify(value, null, 2) + '\n', { mode: 0o600 })
}

async function api(path, { body, actor = 'pilot', expected = 200 } = {}) {
  assert.ok(tokens[actor])
  const trace = randomBytes(16).toString('hex')
  const method = body === undefined ? 'GET' : 'POST'
  const response = await fetch(origin + path, {
    method, headers: {
      Authorization: 'Bearer ' + tokens[actor],
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      traceparent: '00-' + trace + '-' + randomBytes(8).toString('hex') + '-01',
    },
    body: body === undefined ? undefined : JSON.stringify(body), signal: AbortSignal.timeout(30000),
  })
  const payload = await response.json().catch(() => ({ code: response.status }))
  appendFileSync(directory + '/project-profit-http.jsonl',
    JSON.stringify({ path, method, actor, status: response.status, code: payload.code, trace }) + '\n', { mode: 0o600 })
  assert.equal(payload.code, expected, method + ' ' + path + ' ' + actor + ' ' + (payload.message ?? response.status))
  return expected === 200 ? payload.data : { message: payload.message, trace }
}

async function waitFor(label, read, accept) {
  const end = Date.now() + 150000
  do {
    const found = await read()
    if (accept(found)) return found
    await delay(2300)
  } while (Date.now() < end)
  throw new Error(label + ' 超时')
}

function flatten(nodes) {
  return nodes.flatMap(node => [node, ...flatten(node.children ?? [])])
}

async function prepareViewer() {
  const permissions = flatten(await api('/api/auth/permission/tree'))
  const permission = permissions.find(row => row.permissionCode === 'finance:project-profit:read')
  assert.ok(permission?.id)
  const roleCode = 'ERP_B09_PROFIT_VIEWER'
  const role = (await api('/api/auth/role/all')).find(row => row.roleCode === roleCode)
    ?? await api('/api/auth/role', { body: { roleCode, roleName: scope + ' 盈利摘要',
      dataScope: 'ALL', permissionIds: [permission.id] } })
  const users = async () => (await api('/api/auth/user/list?page=1&size=100')).records
  let viewer = (await users()).find(row => row.username === viewerName)
  if (!viewer) {
    await api('/api/auth/user', { body: { tenantId: '1', username: viewerName, nickname: scope,
      password: randomBytes(18).toString('hex') + 'Aa1!' } })
    viewer = (await users()).find(row => row.username === viewerName)
  }
  assert.ok(viewer?.id)
  await api('/api/auth/user/' + viewer.id + '/roles', { body: [role.id] })
  save('project-profit-viewer.json', { id: viewer.id })
}

async function findOrCreateProject(suffix) {
  const projectCode = scope + '-' + suffix
  return (await api(projects)).find(project => project.projectCode === projectCode)
    ?? api(projects, { body: { projectCode, projectName: '凭证试点项目 ' + suffix, legalEntityCode: 'LE-PILOT-01',
      startDate: '2026-11-01', currencyCode: 'CNY', requestId: projectCode } })
}

const report = (projectId, options, month = period) => api(finance + '/project-profit?period=' + month
  + '&projectId=' + projectId, options)

async function business() {
  assert.equal(day.slice(0, 7), period)
  const a = await findOrCreateProject('A')
  const b = await findOrCreateProject('B')
  assert.match(a.id, /^[1-9][0-9]{18}$/)
  const { id: viewerId } = JSON.parse(readFileSync(directory + '/project-profit-viewer.json', 'utf8'))
  await api(projects + '/' + a.id + '/members', { body: { userId: viewerId, memberRole: 'MEMBER' } })
  const deny = await report(b.id, { actor: 'viewer', expected: 403 })
  assert.equal((await report(a.id, {}, '2026-09')).accountingVersion ?? null, null)

  const sku = (await api('/api/master/skus/list')).records.find(row => row.skuCode === 'SKU-PILOT-001')
  assert.ok(sku?.id)
  const quote = await api(sales + '/quote', { body: { requestId: scope + '-QUOTE', opportunityId: '1',
    legalEntityCode: 'LE-PILOT-01', currencyCode: 'CNY', lines: [
      { skuId: sku.id, quantity: '2', unitPrice: '300.00', projectId: a.id },
      { skuId: sku.id, quantity: '1', unitPrice: '150.00', projectId: b.id },
      { skuId: sku.id, quantity: '1', unitPrice: '75.00' },
    ] } })
  const order = await api(sales + '/quote/' + quote.id + '/confirm', { body: { confirmRequestId: scope + '-SO' } })
  assert.deepEqual(order.lines.map(row => row.projectId ?? null), [a.id, b.id, null])
  const deliveryActions = []
  const orderUrl = sales + '/order/' + order.id
  for (const [i, line] of order.lines.entries()) {
    const result = await api(orderUrl + '/deliver', { body: { lineId: line.id, quantity: i === 0 ? '2' : '1',
      actionId: scope + '-DEL-' + i, businessDate: day } })
    deliveryActions.push(result)
  }
  const fulfillment = () => api(orderUrl + '/fulfillments')
  const posted = await waitFor('实际出库成本过账', fulfillment, rows => deliveryActions.every(delivery => rows.some(
    row => row.actionId === delivery.actionId && row.postingResults?.some(item => item.financeStatus === 'POSTED'))))
  const issue = posted.find(row => row.id === deliveryActions[0].id).postingResults
    .find(row => row.financeStatus === 'POSTED')
  const issueVoucher = await api(finance + '/voucher/' + issue.voucherId)
  assert.ok(issueVoucher.lines.some(line => line.accountCode === '6401' && line.debit === '200.00'))
  const invoiceEntry = { requestId: scope + '-AR', orderId: order.id, invoiceNo: scope + '-AR', invoiceDate: day }
  const invoice = await api(finance + '/ar/invoice', { body: invoiceEntry })
  assert.equal(invoice.totalAmount, '825.00')
  const invoiceLedger = await api(finance + '/voucher/' + invoice.voucherId)
  assert.ok(invoiceLedger.lines.some(line => line.accountCode === '6001' && line.credit === '825.00'))
  const projectLine = invoice.lines.find(row => row.projectId === a.id)
  assert.ok(projectLine?.id && projectLine.orderLineId === order.lines[0].id)
  assert.deepEqual(await api(finance + '/ar/invoice', { body: invoiceEntry }), invoice)

  const beforePath = 'project-profit-before-credit.json'
  let before
  if (existsSync(directory + '/' + beforePath)) {
    before = JSON.parse(readFileSync(directory + '/' + beforePath, 'utf8'))
  } else {
    before = { a: await report(a.id), b: await report(b.id) }
    assert.equal(before.a.accountingVersion, version)
    assert.equal(before.a.reconciliationStatus, 'READY')
    assert.equal(before.a.revenue, '600.00')
    assert.equal(before.a.inventoryCost, '200.00')
    assert.equal(before.a.procurementCost, '0.00')
    assert.equal(before.a.profit, '400.00')
    assert.equal(before.b.revenue, '150.00')
    assert.equal(before.b.inventoryCost, '100.00')
    assert.ok(before.a.lines.every(row => row.sourceLineId === projectLine.orderLineId))
    save(beforePath, before)
  }
  const blockedCash = await api(finance + '/project-revenues', { expected: 409, body: {
    actionId: scope + '-DUPLICATE-CASH', projectId: a.id, period, amount: '600.00', memo: scope,
  } })
  assert.match(blockedCash.message, /生效凭证归集/)
  const missingLine = await api(finance + '/ar/credit', { expected: 409, body: {
    requestId: scope + '-UNASSIGNED', invoiceId: invoice.id, amount: '100.00', reason: scope,
  } })
  assert.match(missingLine.message, /指定原应收账单行/)
  const returned = await api(orderUrl + '/return', { body: { lineId: order.lines[0].id,
    deliverActionId: deliveryActions[0].actionId, actionId: scope + '-RETURN-A', quantity: '0.333333', businessDate: day } })
  const returnPosted = await waitFor('实际销退成本冲回', fulfillment, rows => rows.some(row => row.id === returned.id
    && row.postingResults?.some(item => item.financeStatus === 'POSTED')))
  const returnVoucherId = returnPosted.find(row => row.id === returned.id).postingResults
    .find(row => row.financeStatus === 'POSTED').voucherId
  const returnVoucher = await api(finance + '/voucher/' + returnVoucherId)
  assert.ok(returnVoucher.lines.some(line => line.accountCode === '6401' && line.credit === '33.33'))
  const creditBody = { requestId: scope + '-CREDIT-A', invoiceId: invoice.id, invoiceLineId: projectLine.id,
    amount: '100.00', reason: scope }
  const credited = await api(finance + '/ar/credit', { body: creditBody })
  assert.equal(credited.creditedAmount, '100.00')
  assert.deepEqual(await api(finance + '/ar/credit', { body: creditBody }), credited)
  const after = { a: await report(a.id), b: await report(b.id) }
  assert.equal(after.a.revenue, '500.00')
  assert.equal(after.a.inventoryCost, '166.67')
  assert.equal(after.a.profit, '333.33')
  assert.deepEqual(after.b, before.b)
  const credit = after.a.lines.find(row => row.sourceType === 'SALES_CREDIT')
  assert.equal(credit.amount, '-100.00')
  assert.equal(credit.sourceLineId, projectLine.orderLineId)
  const creditVoucher = await api(finance + '/voucher/' + credit.voucherId)
  assert.ok(creditVoucher.lines.some(line => line.accountCode === '6001' && line.debit === '100.00'))
  assert.ok(after.a.lines.some(row => row.sourceActionId === returned.actionId && row.amount === '-33.33'))

  const restricted = await report(a.id, { actor: 'viewer' })
  assert.equal(restricted.revenue, '500.00')
  for (const field of ['expenseCost', 'inventoryCost', 'procurementCost', 'profit', 'lines']) {
    assert.equal(restricted[field] ?? null, null)
  }
  const tax = JSON.parse(readFileSync('/evidence/v1.0/WP-B02/S03/business/tax-posting-proof-20261123-083726.json', 'utf8'))
  const previous = JSON.parse(readFileSync('/evidence/v1.0/WP-B09/S01/business/order-projects-checkpoint.json', 'utf8'))
  const linked = await report(previous.accepted.projects[0])
  const taxRevenue = linked.lines.find(row => row.voucherId === tax.sale.voucher.id)
  assert.equal(taxRevenue.amount, '540.00')
  assert.equal(linked.procurementCost, '0.00')
  const evidence = { a, b, ordered: order.id, posted, issueVoucher, invoice, invoiceLedger,
    returnPosted, returnVoucher, creditVoucher, before, after, restricted, taxRevenue, deny, blockedCash, missingLine }
  save('project-profit-business-' + batch + '.json', evidence)
  await browserProof(a, after.a, credit.voucherId)
  const metrics = await observe()
  save('project-profit-proof-' + batch + '.json', { ...evidence, metrics })
  console.log('项目 A 已归集 600.00 元收入和 200.00 元出库成本，沿原销售行销退及贷项后归集 500.00 元收入')
}

async function browserProof(project, current, voucherId) {
  const browser = await chromium.launch({
    executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
  })
  try {
    const context = await browser.newContext({ viewport: { width: 1440, height: 960 }, locale: 'zh-CN' })
    await context.addInitScript(({ host, token }) => {
      if (location.origin !== host) return
      localStorage.setItem('token', token)
      localStorage.setItem('username', 'admin')
      localStorage.setItem('omni-lang', 'zh-CN')
    }, { host: origin, token: tokens.pilot })
    const page = await context.newPage()
    page.setDefaultTimeout(25000)
    await page.goto(origin + '/admin/project/profit', { waitUntil: 'domcontentloaded' })
    const select = page.locator('.project-page .el-select')
    await select.click()
    const listId = await select.getByRole('combobox').getAttribute('aria-controls')
    assert.ok(listId)
    await page.locator('[id="' + listId + '"]').getByRole('option', { name: project.projectName, exact: true }).click()
    await page.getByRole('button', { name: '查询盈利', exact: true }).click()
    await page.locator('.project-profit-report').getByText(current.profit, { exact: true }).waitFor()
    await page.getByRole('button', { name: voucherId, exact: true }).click()
    await page.getByRole('dialog').getByRole('cell', { name: '6001', exact: true }).waitFor()
    await page.screenshot({ path: directory + '/project-profit-' + batch + '.png', fullPage: true })
  } finally {
    await browser.close()
  }
}

async function observe() {
  const authorization = 'Basic ' + Buffer.from(process.env.GRAFANA_QUALITY_USER + ':'
    + process.env.GRAFANA_QUALITY_PASSWORD).toString('base64')
  async function grafana(path) {
    const response = await fetch('http://grafana:3000' + path,
      { headers: { Authorization: authorization }, signal: AbortSignal.timeout(15000) })
    assert.ok(response.ok, 'Grafana HTTP ' + response.status)
    return response.json()
  }
  const { dashboard } = await grafana('/api/dashboards/uid/omni-red')
  const panel = dashboard.panels.find(item => item.title === '项目盈利归集')
  assert.ok(panel)
  const query = async expression => (await grafana('/api/datasources/proxy/uid/' + panel.datasource.uid
    + '/api/v1/query?query=' + encodeURIComponent(expression))).data.result
  const values = await waitFor('项目盈利指标', () => query(panel.targets[0].expr),
    rows => rows.some(row => row.metric.result === 'read' && Number(row.value[1]) > 0))
  const up = await query('up{instance=~"omni-(finance|sales|project):[0-9]+"}')
  assert.equal(up.length, 3)
  assert.ok(up.every(item => item.value[1] === '1'))
  return { panel: panel.id, values, up }
}

await (phase === 'roles' ? prepareViewer() : business())
