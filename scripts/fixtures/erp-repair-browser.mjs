import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { existsSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const base = 'http://omni-frontend:3000'
const privateDir = '/run/erp-repair/pilots'
const work = '/evidence/v1.0/WP-R10/S02/2026-09'
const proof = '/evidence/v1.0/WP-R10/S01/browser-' + Date.now()
const captchaImage = privateDir + '/browser-captcha.png'
const captchaAnswer = privateDir + '/browser-captcha-answer'
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === 'ERP-FIX-R10-S02')
assert.match(process.env.ERP_REPAIR_API_TOKEN ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const { pilot: token } = JSON.parse(readFileSync(process.env.ERP_REPAIR_API_TOKEN, 'utf8'))
const state = JSON.parse(readFileSync(work + '/pilot-state.json', 'utf8'))
assert.equal(state.steps['month-close']?.status, 'CLOSED')
const linked = JSON.parse(readFileSync(work + '/linked-latest.json', 'utf8'))
const passed = id => linked.find(row => row.contract === id && row.status === 'passed')
const project = passed('C-18')
const payroll = passed('C-19')
const selectedAreas = new Set((process.env.ERP_REPAIR_BROWSER_AREAS ?? '').split(',').filter(Boolean))
const username = 'erp_r10_ui_' + randomBytes(5).toString('hex')
const password = 'R10!' + randomBytes(16).toString('base64url')

async function identity(path, method = 'GET', body) {
  const route = path.startsWith('/api/') ? path : '/api/auth/' + path
  const response = await fetch(base + route, {
    method,
    headers: { Authorization: 'Bearer ' + token,
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }) },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(15000),
  })
  const result = await response.json()
  assert.equal(result.code, 200, path.split('?')[0] + ' HTTP ' + response.status)
  return result.data
}

const roles = await identity('role/all')
const role = roles.find(row => row.roleCode === 'SUPER_ADMIN' && Number(row.tenantId) === 1)
assert.ok(role?.id)
await identity('user', 'POST', { username, password, tenantId: 1, nickname: 'ERP 验收' })
const users = await identity('user/list?page=1&size=100')
const actor = users.records.find(row => row.username === username)
assert.ok(actor?.id)
let browser
try {
  await identity('user/' + actor.id + '/roles', 'POST', [role.id])
  if (project) {
    await identity('/api/project/projects/' + project.projectId + '/members', 'POST', {
      userId: actor.id, memberRole: 'MEMBER',
    })
  }
  mkdirSync(proof, { recursive: true, mode: 0o700 })
  rmSync(captchaAnswer, { force: true })
  rmSync(captchaImage, { force: true })
  browser = await chromium.launch({
    executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
  })
  const page = await browser.newPage({ viewport: { width: 1440, height: 1000 }, timezoneId: 'Asia/Shanghai' })
  page.setDefaultTimeout(9000)
  await page.goto(base + '/login', { waitUntil: 'domcontentloaded' })
  await page.getByPlaceholder('用户名', { exact: false }).fill(username)
  await page.locator('input[type="password"]').fill(password)
  const challenge = page.locator('.captcha-image img')
  let loginResult
  for (let attempt = 1; attempt <= 2; attempt++) {
    const source = await challenge.getAttribute('src')
    await challenge.screenshot({ path: captchaImage })
    console.log('ERP_BROWSER_CAPTCHA_READY')
    const expiry = Date.now() + 230000
    while (!existsSync(captchaAnswer) && Date.now() < expiry) await delay(350)
    assert.ok(existsSync(captchaAnswer), '本窗口的验证码输入未收到')
    const answer = readFileSync(captchaAnswer, 'utf8').trim()
    rmSync(captchaAnswer, { force: true })
    rmSync(captchaImage, { force: true })
    assert.match(answer, /^[0-9a-zA-Z]{4}$/)
    await page.locator('.captcha-input input').fill(answer)
    const login = page.waitForResponse(response =>
      response.request().method() === 'POST' && new URL(response.url()).pathname === '/api/auth/login')
    await page.locator('button.login-btn').click()
    loginResult = await (await login).json()
    if (loginResult.code === 200 || attempt === 2 || !/验证码|captcha/i.test(loginResult.message ?? '')) break
    await page.waitForFunction(previous => {
      const current = document.querySelector('.captcha-image img')?.getAttribute('src')
      return current && current !== previous
    }, source)
  }
  assert.equal(loginResult.code, 200, '正常登录没有通过')
  await page.waitForURL(url => url.pathname !== '/login')
  console.log('ERP_BROWSER_NORMAL_LOGIN_OK')

  const tab = label => page.getByRole('tab', { name: label, exact: true }).click()
  const panel = () => page.locator('[role="tabpanel"]:visible')
  const button = (scope, name) => scope.getByRole('button', { name, exact: true })
  const row = value => page.getByRole('row').filter({ hasText: value }).first()
  const watch = (path, key, value) => {
    const waiting = page.waitForResponse(response => {
      const url = new URL(response.url())
      return (typeof path === 'string' ? url.pathname === path : path.test(url.pathname))
        && response.request().method() === 'GET'
        && (key === undefined || url.searchParams.get(key) === value)
    })
    waiting.catch(() => undefined)
    return waiting
  }
  const data = async pending => {
    const response = await pending
    assert.equal(response.status(), 200, new URL(response.url()).pathname)
    const result = await response.json()
    assert.equal(result.code, 200)
    return result.data
  }
  const menuRequest = watch('/api/auth/menus')
  await page.goto(base + '/admin/finance/overview', { waitUntil: 'domcontentloaded' })
  const menuTree = await data(menuRequest)
  const codes = nodes => nodes.flatMap(node => [node.permissionCode, ...codes(node.children ?? [])])
  const visibleMenus = new Set(codes(menuTree))
  const neededMenus = ['finance:overview', 'sales:overview', 'procurement:goods-receipt',
    'manufacturing:overview', 'project:overview', 'hr:overview']
  for (const entry of neededMenus) assert.ok(visibleMenus.has(entry), '授权菜单缺失 ' + entry)
  writeFileSync(proof + '/menu-result.json', JSON.stringify({
    route: '/api/auth/menus', http: 200, code: 200, required: neededMenus, total: visibleMenus.size,
  }, null, 2) + '\n', { mode: 0o600 })
  console.log('ERP_BROWSER_PERMISSION_MENUS_OK')
  const steps = [
    ['finance', '/admin/finance/closing', '选择九月并加载对账', async () => {
      const scope = page.locator('.finance-page')
      await scope.getByRole('textbox').first().fill('2026-09')
      const result = watch('/api/finance/report/reconciliation', 'periodCode', '2026-09')
      await button(scope, '加载').click()
      const report = await data(result)
      const inventory = report.items.find(item => item.name === 'INVENTORY_GL')
      const wip = report.items.find(item => item.name === 'WIP_CONTROL')
      assert.ok(state.beforeClose.reconciliation.balanced, '原九月关账证据缺失')
      assert.equal(inventory?.glAmount, '200.00')
      assert.equal(inventory.status, 'BLOCKED')
      assert.equal(wip?.status, 'BLOCKED')
      assert.match(wip.detail, /已登记待过账=3/)
      await row('WIP_CONTROL').getByText('BLOCKED', { exact: true }).waitFor()
      if (project) {
        await page.screenshot({ path: proof + '/finance.png', fullPage: true })
        await page.goto(base + '/admin/finance/project-finance', { waitUntil: 'domcontentloaded' })
        const projectScope = page.locator('.finance-page')
        await projectScope.getByRole('textbox').first().fill('2026-09')
        const source = watch('/api/finance/project-profit', 'period', '2026-09')
        await button(projectScope, '加载').click()
        const detail = await data(source)
        assert.equal(detail.projectId, project.projectId)
        assert.equal(detail.timesheetCost, '1200.00')
        for (const id of project.sourceIds) await projectScope.getByText('TS:' + id, { exact: true }).waitFor()
        await page.screenshot({ path: proof + '/finance-project.png', fullPage: true })
      }
      return report.items.map(item => [item.name, item.status, item.difference])
    }],
    ['sales', '/admin/sales/order', '打开同一订单的履约与过账回执', async () => {
      const order = state.steps['sales-order']
      const result = watch('/api/sales/order/' + order.id + '/fulfillments')
      await button(row(order.orderNo), '详情').click()
      const delivery = (await data(result)).find(item => item.actionId === state.steps['sales-deliver'].actionId)
      const voucherId = state.beforeClose.deliveryPosting.voucherId
      assert.ok(delivery.postingResults.some(item => item.voucherId === voucherId))
      await page.getByText(delivery.actionId, { exact: true }).waitFor()
      return { orderId: order.id, actionId: delivery.actionId, voucherId }
    }],
    ['procurement', '/admin/procurement/goods-receipt', '打开同一收货单和库存过账回执', async () => {
      const receipt = state.steps['receipt-confirm']
      const result = watch('/api/procurement/goods-receipt/' + receipt.id)
      await button(row(receipt.grNo), '详情').click()
      const detail = await data(result)
      const voucherId = state.beforeClose.receiptPosting.voucherId
      assert.ok(detail.lines.some(line => line.postingResults.some(item => item.voucherId === voucherId)))
      await page.getByRole('dialog').getByText('凭证 ' + voucherId, { exact: true }).first().waitFor()
      return { receiptId: receipt.id, voucherId }
    }],
    ['manufacturing', '/admin/manufacturing/work-order', '打开工单的领退料批次追溯', async () => {
      const result = watch(/^\/api\/manufacturing\/work-orders\/[0-9]+\/genealogy$/)
      await button(row('ERP-FIX-R05-DATED-WO'), '批次追溯').click()
      const genealogy = await data(result)
      assert.ok(genealogy.some(item => item.componentBatchNo === 'ERP-FIX-R05-DATED-A'))
      assert.ok(genealogy.some(item => item.componentBatchNo === 'ERP-FIX-R05-DATED-B' && item.returnSources.length === 1))
      await page.getByRole('dialog').getByText('ERP-FIX-R05-DATED-B', { exact: true }).first().waitFor()
      return { workOrderId: new URL((await result).url()).pathname.split('/').at(-2),
        batches: genealogy.map(item => item.componentBatchNo) }
    }],
    ['project', '/admin/project/timesheet', '选择项目并打开工时来源', async () => {
      assert.ok(project, '缺少通过的项目链路')
      const result = watch('/api/project/timesheets', 'projectId', project.projectId)
      const select = page.locator('.project-page .el-select')
      await select.click()
      await page.getByRole('option', { name: 'ERP-FIX-R06-PROFIT', exact: true }).click()
      const sheets = await data(result)
      for (const id of project.sourceIds) assert.ok(sheets.some(item => item.id === id && item.status === 'CONFIRMED'))
      await page.locator('.project-page').getByText('2026-09-10', { exact: true }).first().waitFor()
      return { projectId: project.projectId, sourceIds: project.sourceIds }
    }],
    ['hr', '/admin/hr/payroll', '刷新工资交接并查看凭证', async () => {
      assert.ok(payroll, '缺少通过的薪资链路')
      const result = watch('/api/hr/payroll-batches')
      await button(page.locator('.hr-page'), '刷新').click()
      const batch = (await data(result)).find(item => item.id === payroll.batchId)
      assert.equal(batch.voucherId, payroll.voucherId)
      assert.equal(batch.status, 'HANDED_OFF')
      await row(payroll.batchKey).getByText(payroll.voucherId, { exact: true }).waitFor()
      return { batchId: batch.id, actionId: batch.handoffActionId, voucherId: batch.voucherId, status: batch.status }
    }],
  ]
  const reports = []
  for (const [service, route, action, run] of steps) {
    if (selectedAreas.size && !selectedAreas.has(service)) continue
    try {
      await page.goto(base + route, { waitUntil: 'domcontentloaded' })
      await page.waitForURL(url => url.pathname === route)
      const actual = await run()
      await page.screenshot({ path: proof + '/' + service + '.png', fullPage: true })
      reports.push({ service, route, action, status: 'passed', actual })
    } catch (error) {
      process.exitCode = 1
      reports.push({ service, route, action, status: 'failed', error: error.message.slice(0, 600) })
      await page.screenshot({ path: proof + '/' + service + '-failed.png', fullPage: true }).catch(() => {})
    }
    writeFileSync(proof + '/browser-result.json',
      JSON.stringify({ login: 'normal-password-with-ui-captcha', captchaInput: 'authorized-local-automation',
        actorRole: 'SUPER_ADMIN', reports }, null, 2) + '\n',
      { mode: 0o600 })
    console.log(JSON.stringify(reports.at(-1)))
  }
  console.log('ERP_BROWSER_EVIDENCE ' + proof)
} finally {
  rmSync(captchaAnswer, { force: true })
  rmSync(captchaImage, { force: true })
  await browser?.close()
  await identity('user/' + actor.id + '/status?status=0', 'PUT')
}
