import assert from 'node:assert/strict'
import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B04-S01'
const directory = '/evidence/v1.0/WP-B04/S01/business'
const origin = 'http://omni-frontend:3000'
const invoiceUrl = '/api/finance/supplier-invoice'
const attemptFile = directory + '/rematch-action.json'
const approvalRef = scope + '-ISOLATED-REVIEW'
const reason = '隔离试点按采购单核对未税单价'

assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const identities = JSON.parse(readFileSync(tokenPath, 'utf8'))
const receipt = JSON.parse(readFileSync(directory + '/invoice-source.json', 'utf8'))

function evidence(path, method, status, code, actor, traceId) {
  appendFileSync(directory + '/invoice-http.jsonl', JSON.stringify({
    at: new Date().toISOString(), path, method, status, code, actor, traceId,
  }) + '\n', { mode: 0o600 })
}

async function api(path, body, actor = 'pilot', expected = 200) {
  assert.ok(identities[actor])
  const method = body === undefined ? 'GET' : 'POST'
  const response = await fetch(origin + path, {
    method,
    headers: {
      Authorization: 'Bearer ' + identities[actor],
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(20000),
  })
  const result = await response.json()
  evidence(path, method, response.status, result.code, actor, response.headers.get('x-trace-id'))
  assert.equal(result.code, expected, `${method} ${path}: ${result.message ?? ''}`)
  return result.data
}

async function rematchInBrowser(invoice) {
  const browser = await chromium.launch({
    executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
  })
  const path = `${invoiceUrl}/${invoice.id}/rematch`
  try {
    const context = await browser.newContext({ viewport: { width: 1440, height: 980 }, locale: 'zh-CN' })
    await context.addInitScript(({ origin, token }) => {
      if (location.origin !== origin) return
      localStorage.setItem('token', token)
      localStorage.setItem('username', 'admin')
      localStorage.setItem('omni-lang', 'zh-CN')
    }, { origin, token: identities.pilot })
    const page = await context.newPage()
    page.setDefaultTimeout(18000)
    await page.goto(origin + '/admin/finance/invoice-match', { waitUntil: 'domcontentloaded' })
    const row = page.getByRole('row').filter({ hasText: invoice.id })
    if (invoice.status === 'EXCEPTION') {
      await row.getByText('单价不一致', { exact: false }).waitFor()
      await row.getByRole('button', { name: '更正账单' }).click()
      const dialog = page.getByRole('dialog', { name: '更正账单' })
      await dialog.getByLabel('复核依据编号').fill(approvalRef)
      await dialog.getByLabel('原因').fill(reason)
      await dialog.getByLabel('未税单价').fill('100.00')
      page.on('request', request => {
        if (new URL(request.url()).pathname === path && request.method() === 'POST') {
          writeFileSync(attemptFile, JSON.stringify(request.postDataJSON(), null, 2) + '\n', { mode: 0o600 })
        }
      })
      const response = page.waitForResponse(response => new URL(response.url()).pathname === path
        && response.request().method() === 'POST')
      await dialog.getByRole('button', { name: '保存并重新匹配' }).click()
      const received = await response
      const result = await received.json()
      evidence(path, 'POST', received.status(), result.code, 'pilot-browser', received.headers()['x-trace-id'])
      assert.equal(result.code, 200, result.message ?? path)
      assert.ok(result.data.voucherId)
      await page.getByRole('alert').filter({ hasText: result.data.voucherId }).waitFor()
    }
    await row.getByText('已解决', { exact: true }).waitFor()
    const screenshot = invoice.status === 'EXCEPTION' ? 'invoice-match-resolved.png' : 'invoice-match-resolved-recheck.png'
    await page.screenshot({ path: directory + '/' + screenshot })
    assert.ok(existsSync(attemptFile), '缺少本轮浏览器发出的实际更正动作')
    return JSON.parse(readFileSync(attemptFile, 'utf8'))
  } finally {
    await browser.close()
  }
}

async function monitoring() {
  const instance = 'omni-finance:19910'
  const route = '/api/finance/supplier-invoice/{id}/rematch'
  const expression = `sum(http_server_requests_seconds_count{instance="${instance}",method="POST",uri="${route}"})`
  const prometheus = 'http://prometheus:9090/api/v1/query?query='
  const getJson = async (url, options) => {
    const response = await fetch(url, { ...options, signal: AbortSignal.timeout(15000) })
    assert.ok(response.ok, new URL(url).pathname + ' HTTP ' + response.status)
    return response.json()
  }
  const auth = Buffer.from(process.env.GRAFANA_QUALITY_USER + ':' + process.env.GRAFANA_QUALITY_PASSWORD).toString('base64')
  const headers = { Authorization: 'Basic ' + auth, 'Content-Type': 'application/json' }
  const grafana = 'http://grafana:3000'
  const { dashboard } = await getJson(grafana + '/api/dashboards/uid/omni-red', { headers })
  const datasource = dashboard.panels.find(panel => panel.id === 1).datasource
  const end = Date.now() + 90000
  let values = []
  do {
    const up = await getJson(prometheus + encodeURIComponent(`up{instance="${instance}"}`))
    if (up.data.result.some(series => series.value[1] === '1')) {
      const query = { refId: 'A', datasource, expr: expression, instant: true, range: false, intervalMs: 15000 }
      const { results } = await getJson(grafana + '/api/ds/query', {
        method: 'POST', headers, body: JSON.stringify({ from: 'now-5m', to: 'now', queries: [query] }),
      })
      values = results.A.frames.flatMap(frame => {
        const index = frame.schema.fields.findIndex(field => field.type === 'number')
        return index < 0 ? [] : frame.data.values[index]
      })
      if (values.some(value => Number(value) >= 1)) break
    }
    await delay(2500)
  } while (Date.now() < end)
  assert.ok(values.some(value => Number(value) >= 1), 'Grafana 采购账单重匹配真实流量为空')
  return { dashboardUid: dashboard.uid, datasource: datasource.uid, instance, route, count: Math.max(...values) }
}

const submitted = {
  requestId: scope + '-INVOICE', poId: receipt.purchaseId, invoiceNo: scope + '-NET',
  invoiceDate: receipt.period + '-21', lines: [{ poLineId: receipt.purchaseLineId, quantity: '6', unitPrice: '100.01' }],
}
const voucherForSource = async () => (await api('/api/finance/voucher/list?size=100&periodCode=' + receipt.period
  + '&sourceDomain=SUPPLIER_INVOICE')).records.filter(row => row.sourceActionId === 'INVOICE:' + submitted.invoiceNo)
const original = await api(invoiceUrl, submitted)
const path = `${invoiceUrl}/${original.id}/rematch`
if (original.status === 'EXCEPTION') {
  assert.equal(original.totalAmount, '600.06')
  assert.equal(original.voucherId, null)
  assert.equal((await voucherForSource()).length, 0)
  await api(path, {
    requestId: scope + '-DENIED', version: original.version, approvalRef, reason,
    lines: [{ ...submitted.lines[0], unitPrice: '100.00' }],
  }, 'qa', 403)
}
const correction = await rematchInBrowser(original)
const posted = await api(path, correction)
assert.equal(posted.status, 'MATCHED')
assert.equal(posted.matchRevisionNo, 1)
assert.equal(posted.totalAmount, '600.00')
assert.equal((await api(invoiceUrl, submitted)).voucherId, posted.voucherId)
assert.deepEqual((await voucherForSource()).map(row => row.id), [posted.voucherId])
const ap = (await api('/api/finance/ap/list')).filter(row => row.invoiceId === posted.id)
assert.equal(ap.length, 1)
assert.equal(ap[0].outstandingAmount, '600.00')
const journal = await api('/api/finance/voucher/' + posted.voucherId)
assert.deepEqual(journal.lines.map(line => [line.accountCode, line.debit, line.credit]),
  [['2202.01', '600.00', '0.00'], ['2202', '0.00', '600.00']])
const observed = await monitoring()
const summary = { receipt, invoiceId: posted.id, invoiceNo: posted.invoiceNo, correction, journal, ap: ap[0], observed }
writeFileSync(directory + '/invoice-rematch-summary.json', JSON.stringify(summary, null, 2) + '\n', { mode: 0o600 })
console.log('供应商账单零容差、授权更正、应付、凭证和 Grafana 已核对', JSON.stringify(summary))
