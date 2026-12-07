import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B11-S02'
const directory = '/evidence/v1.0/WP-B11/S02/business'
const service = 'http://omni-frontend:3000'
const finance = '/api/finance'
const ledger = '/api/asset/asset'
const stocktake = '/api/asset/stocktake'
const readerName = 'erp_b11_asset_viewer'
const readerRole = 'ERP_B11_ASSET_VIEWER'
const assetName = scope + ' 隔离验收资产'
const note = scope + ' 实物缺失'

assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const identities = JSON.parse(readFileSync(tokenPath, 'utf8'))

function evidence(path, method, status, body, traceId, actor) {
  appendFileSync(directory + '/stocktake-http.jsonl',
    JSON.stringify({ at: new Date().toISOString(), path, method, status, code: body.code, traceId, actor }) + '\n',
    { mode: 0o600 })
}

async function api(path, body, actor = 'pilot', expected = 200) {
  assert.ok(identities[actor], '缺少 ' + actor + ' 的试点身份')
  const method = body === undefined ? 'GET' : 'POST'
  const response = await fetch(service + path, {
    method,
    headers: {
      Authorization: 'Bearer ' + identities[actor],
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(15000),
  })
  const result = await response.json()
  evidence(path, method, response.status, result, response.headers.get('x-trace-id'), actor)
  assert.equal(result.code, expected, method + ' ' + path + ' ' + (result.message ?? ''))
  return result.data
}

const flatten = nodes => nodes.flatMap(node => [node, ...flatten(node.children ?? [])])
const waitUntil = async (label, read, accepts) => {
  const end = Date.now() + 100000
  let result
  do {
    result = await read()
    if (accepts(result)) return result
    await delay(2500)
  } while (Date.now() < end)
  throw new Error(label + ' 超时 ' + JSON.stringify(result))
}

async function setupReader() {
  const permissionTree = flatten(await api('/api/auth/permission/tree'))
  const permissionIds = ['asset', 'asset:asset', 'asset:asset:list'].map(code => {
    const id = permissionTree.find(permission => permission.permissionCode === code)?.id
    assert.ok(id, '缺少资产权限 ' + code)
    return id
  })
  const rolesPath = '/api/auth/role'
  let role = (await api(rolesPath + '/all')).find(entry => entry.roleCode === readerRole)
  if (!role) {
    role = await api(rolesPath, { roleCode: readerRole, roleName: '资产台账只读验收', dataScope: 'ALL', permissionIds })
  }
  const users = async () => (await api('/api/auth/user/list?page=1&size=100')).records
  let reader = (await users()).find(entry => entry.username === readerName)
  if (!reader) {
    await api('/api/auth/user', { tenantId: 1, username: readerName, password: 'B11!' + randomBytes(18).toString('hex') })
    reader = (await users()).find(entry => entry.username === readerName)
  }
  assert.ok(reader?.id)
  await api('/api/auth/user/' + reader.id + '/roles', [role.id])
  const permissions = flatten(await api('/api/auth/permission/role/' + role.id))
  assert.deepEqual(permissions.filter(row => row.checked && row.type === 'API').map(row => row.permissionCode),
    ['asset:asset:list'])
  console.log('资产台账只读权限已核对')
}

async function prepareAsset() {
  const existing = (await api(ledger + '/list?keyword=' + encodeURIComponent(scope))).records.filter(row => row.name === assetName)
  assert.ok(existing.length <= 1, '该验收资产编码有重复')
  const administrator = (await api('/api/auth/user/list?page=1&size=100')).records.find(row => row.username === 'admin')
  assert.ok(administrator?.id && administrator.primaryUnitId, '缺少试点资产的管理员或管理部门')
  const asset = existing[0] ?? await api(ledger, {
    name: assetName, categoryCode: 'LAPTOP', currencyCode: 'CNY', purchaseAmount: '100.00',
    purchaseDate: '2026-11-21', locationCode: 'B11-FIXTURE',
    ownerUserId: administrator.id, ownerUnitId: administrator.primaryUnitId,
  })
  const capitalized = await api(finance + '/fixed-assets/capitalize', {
    sourceActionId: scope + '-CAP', sourceType: 'DIRECT', assetRefId: asset.id,
    assetNo: asset.assetNo, assetName, categoryCode: 'LAPTOP', originalCost: '100.00',
    residualValue: '0.00', usefulLifeMonths: 60, startDate: '2026-11-21', creditAccountCode: '1002',
  })
  assert.equal(capitalized.assetRefId, asset.id)
  assert.equal(capitalized.originalCost, '100.00')
  assert.ok(capitalized.voucherId)
  return { asset, capitalized }
}

async function openLedger(browser, identity, username, asset) {
  const context = await browser.newContext({ viewport: { width: 1440, height: 980 }, locale: 'zh-CN' })
  await context.addInitScript(({ origin, token, name }) => {
    if (location.origin !== origin) return
    localStorage.setItem('token', token)
    localStorage.setItem('username', name)
    localStorage.setItem('omni-lang', 'zh-CN')
  }, { origin: service, token: identities[identity], name: username })
  const page = await context.newPage()
  page.setDefaultTimeout(16000)
  await page.goto(service + '/admin/asset/asset', { waitUntil: 'domcontentloaded' })
  const row = page.getByRole('row').filter({ hasText: asset.assetNo })
  const loaded = page.waitForResponse(response => new URL(response.url()).pathname === stocktake + '/list'
    && response.request().method() === 'GET')
  await row.getByRole('button', { name: '资产盘点', exact: true }).click()
  const dialog = page.getByRole('dialog').filter({ hasText: asset.assetNo })
  await dialog.waitFor()
  assert.equal((await (await loaded).json()).code, 200)
  return { context, page, dialog, identity }
}

async function clickStocktake(session, action, path) {
  const response = session.page.waitForResponse(result => new URL(result.url()).pathname === path
    && result.request().method() === 'POST')
  await action.click()
  const received = await response
  const body = await received.json()
  evidence(path, 'POST', received.status(), body, received.headers()['x-trace-id'], session.identity)
  assert.equal(body.code, 200, body.message ?? path)
  return body.data
}

async function verifyGrafana() {
  const target = 'up{instance="omni-asset:19907"}'
  const expression = 'sum(http_server_requests_seconds_count{instance="omni-asset:19907",method="POST",uri="/api/asset/stocktake/{id}/confirm"})'
  const prometheus = 'http://prometheus:9090/api/v1/query?query='
  const fetchJson = async (url, options) => {
    const response = await fetch(url, { ...options, signal: AbortSignal.timeout(15000) })
    assert.ok(response.ok, new URL(url).pathname + ' HTTP ' + response.status)
    return response.json()
  }
  await waitUntil('资产 Prometheus 抓取', () => fetchJson(prometheus + encodeURIComponent(target)),
    response => response.data.result.some(series => series.value[1] === '1'))
  await waitUntil('资产盘点确认流量', () => fetchJson(prometheus + encodeURIComponent(expression)),
    response => response.data.result.some(series => Number(series.value[1]) >= 1))

  const auth = Buffer.from(process.env.GRAFANA_PILOT_USER + ':' + process.env.GRAFANA_PILOT_PASSWORD).toString('base64')
  const headers = { Authorization: 'Basic ' + auth, 'Content-Type': 'application/json' }
  const grafana = 'http://grafana:3000'
  const dashboard = (await fetchJson(grafana + '/api/dashboards/uid/omni-red', { headers })).dashboard
  const datasource = dashboard.panels.find(panel => panel.id === 1).datasource
  const query = { refId: 'A', datasource, expr: expression, instant: true, range: false, intervalMs: 15000 }
  const { results } = await fetchJson(grafana + '/api/ds/query', {
    method: 'POST', headers, body: JSON.stringify({ from: 'now-5m', to: 'now', queries: [query] }),
  })
  const values = results.A.frames.flatMap(frame => {
    const index = frame.schema.fields.findIndex(field => field.type === 'number')
    return index < 0 ? [] : frame.data.values[index]
  })
  assert.ok(values.some(value => Number(value) >= 1), 'Grafana 盘点确认请求量为空')
  return { datasource: datasource.uid, dashboard: dashboard.uid, route: '/api/asset/stocktake/{id}/confirm', count: Math.max(...values) }
}

async function verifyAssetStocktake() {
  const { asset, capitalized } = await prepareAsset()
  const browser = await chromium.launch({
    executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
  })
  try {
    const admin = await openLedger(browser, 'pilot', 'admin', asset)
    const matching = (await api(stocktake + '/list')).filter(row => row.assetId === asset.id && row.note === note)
    assert.ok(matching.length <= 1, '相同隔离样本已有多条盘点')
    let record = matching[0]
    if (!record) {
      await admin.dialog.getByText('实物缺失', { exact: true }).click()
      await admin.dialog.getByRole('textbox').fill(note)
      const register = admin.dialog.getByRole('button', { name: '登记盘点', exact: true })
      record = await clickStocktake(admin, register, stocktake)
      assert.equal(record.approvalStatus, 'PENDING')
    }
    assert.equal(record.actualFound, false)
    const path = stocktake + '/' + record.id
    const row = admin.dialog.getByRole('row').filter({ hasText: record.stocktakeNo })
    await row.waitFor()
    if (record.status !== 'CONFIRMED') {
      const reader = await openLedger(browser, 'reader', readerName, asset)
      const readOnlyRow = reader.dialog.getByRole('row').filter({ hasText: record.stocktakeNo })
      await readOnlyRow.waitFor()
      assert.equal(await reader.dialog.getByRole('button', { name: '登记盘点', exact: true }).count(), 0)
      assert.equal(await readOnlyRow.getByRole('button', { name: '批准', exact: true }).count(), 0)
      await api(path + '/approve', {}, 'reader', 403)
      await reader.context.close()
      if (record.approvalStatus === 'PENDING') {
        record = await clickStocktake(admin, row.getByRole('button', { name: '批准', exact: true }), path + '/approve')
        assert.equal(record.approvalStatus, 'APPROVED')
      }
      record = await clickStocktake(admin, row.getByRole('button', { name: '确认并核销', exact: true }), path + '/confirm')
    } else {
      await api(path + '/approve', {}, 'reader', 403)
    }
    assert.equal(record.status, 'CONFIRMED')
    assert.equal(record.confirmedActionId, 'ASSET-STOCKTAKE-' + record.id)
    assert.ok(record.writeOffVoucherId)
    await row.getByText(record.writeOffVoucherId, { exact: true }).waitFor()
    await admin.dialog.screenshot({ path: directory + '/workbench-stocktake.png' })

    const replay = await api(path + '/confirm', { actionId: record.confirmedActionId })
    assert.equal(replay.writeOffVoucherId, record.writeOffVoucherId)
    assert.equal((await api(ledger + '/' + asset.id)).status, 'SCRAPPED')
    const fixed = (await api(finance + '/fixed-assets')).find(row => row.assetRefId === asset.id)
    assert.equal(fixed.status, 'DISPOSED')
    assert.equal(fixed.netValue, '0.00')
    const voucher = await api(finance + '/voucher/' + record.writeOffVoucherId)
    assert.equal(voucher.status, 'POSTED')
    assert.equal(voucher.sourceActionId, 'DISPOSAL:STOCKTAKE:' + record.confirmedActionId)
    assert.equal(voucher.totalDebit, '100.00')
    assert.equal(voucher.totalCredit, '100.00')
    assert.deepEqual(voucher.lines.map(line => [line.accountCode, line.debit, line.credit]),
      [['4103', '100.00', '0.00'], ['1601', '0.00', '100.00']])
    const monitoring = await verifyGrafana()
    const result = {
      assetId: asset.id, assetNo: asset.assetNo, capitalizationVoucherId: capitalized.voucherId,
      fixedAssetId: fixed.id, readerDeniedApproval: true, record, voucher, monitoring,
    }
    writeFileSync(directory + '/stocktake-summary.json', JSON.stringify(result, null, 2) + '\n', { mode: 0o600 })
    console.log('资产台账盘点、只读权限与财务核销通过 ' + JSON.stringify(result))
  } finally {
    await browser.close()
  }
}

const [phase] = process.argv.slice(2)
assert.ok(phase === 'roles' || phase === 'browser')
if (phase === 'roles') await setupReader()
else await verifyAssetStocktake()
