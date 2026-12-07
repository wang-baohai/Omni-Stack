import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B05-S03'
const directory = '/evidence/v1.0/WP-B05/S03/business'
const frontend = 'http://omni-frontend:3000'
const finance = '/api/finance'
const pendingPath = finance + '/stocktake-pending'
const postingDate = '2026-11-21'
const period = '2026-11'
const names = {
  pilot: 'admin',
  applicant: 'erp_b05_res_applicant',
  approver: 'erp_b05_res_approver',
  confirmer: 'erp_b05_res_confirmer',
}

assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))

async function api(path, { body, method = body === undefined ? 'GET' : 'POST', actor = 'pilot', code = 200 } = {}) {
  assert.ok(tokens[actor], '缺少隔离业务身份 ' + actor)
  const response = await fetch(frontend + path, {
    method,
    headers: {
      Authorization: 'Bearer ' + tokens[actor],
      'X-Tenant-Id': '1',
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(25000),
  })
  const result = await response.json()
  appendFileSync(directory + '/stocktake-resolution-http.jsonl', JSON.stringify({
    actor, path, method, status: response.status, code: result.code, traceId: response.headers.get('x-trace-id'),
  }) + '\n', { mode: 0o600 })
  assert.equal(result.code, code, method + ' ' + path + ' ' + (result.message ?? ''))
  return result.data
}

async function until(label, read, check, timeout = 120000) {
  const deadline = Date.now() + timeout
  let value
  do {
    value = await read()
    if (check(value)) return value
    await delay(2500)
  } while (Date.now() < deadline)
  throw new Error(label + ' 超时 ' + JSON.stringify(value))
}

const resolutionPath = pendingId => pendingPath + '/' + pendingId + '/resolution'
const latest = pendingId => api(resolutionPath(pendingId))
const waitReview = (pendingId, status) => until('盘点处置 ' + status,
  () => latest(pendingId), review => review?.status === status)
const todoPath = '/api/workflow/task/todo?page=1&size=50'
const fieldList = ['inventory', 'inventory:overview', 'inventory:stocktake:list', 'inventory:stocktake:confirm']

async function prepareRoles() {
  const roles = await api('/api/auth/role/all')
  const role = code => roles.find(row => row.roleCode === code)
  const applicant = role('ERP_STOCKTAKE_APPLICANT')
  const approver = role('ERP_STOCKTAKE_APPROVER')
  assert.ok(applicant?.id && approver?.id)
  let counter = role('ERP_B05_STOCKTAKE_COUNTER')
  if (!counter) {
    const flatten = nodes => nodes.flatMap(node => [node, ...flatten(node.children ?? [])])
    const tree = flatten(await api('/api/auth/permission/tree'))
    const permissionIds = fieldList.map(code => tree.find(row => row.permissionCode === code)?.id)
    assert.ok(permissionIds.every(Boolean))
    counter = await api('/api/auth/role', { body: {
      roleCode: 'ERP_B05_STOCKTAKE_COUNTER', roleName: '隔离盘点确认人', dataScope: 'DEPT', permissionIds,
    } })
  }
  const users = async () => (await api('/api/auth/user/list?page=1&size=100')).records
  const entries = [
    ['applicant', [applicant.id, approver.id]],
    ['approver', [approver.id]],
    ['confirmer', [counter.id, approver.id]],
  ]
  const identities = {}
  for (const [alias, roleIds] of entries) {
    const username = names[alias]
    let user = (await users()).find(row => row.username === username)
    if (!user) {
      await api('/api/auth/user', { body: {
        tenantId: 1, username, password: 'B05!' + randomBytes(18).toString('hex'),
      } })
      user = (await users()).find(row => row.username === username)
    }
    assert.ok(user?.id)
    await api('/api/auth/user/' + user.id, { method: 'PUT', body: { primaryUnitId: '100' } })
    await api('/api/auth/user/' + user.id + '/roles', { body: roleIds })
    identities[alias] = String(user.id)
  }
  save('stocktake-resolution-identities.json', identities)
  console.log('盘点处置申请、审批和确认岗位已核对')
}

function save(name, value) {
  writeFileSync(directory + '/' + name, JSON.stringify(value, null, 2) + '\n', { mode: 0o600 })
}

async function createCount(kind, skuCode, actualQty, batchNo) {
  const sourceDocumentId = scope + '-' + kind
  const count = await api('/api/inventory/stocktakes', { actor: 'confirmer', body: {
    warehouseCode: 'WH-PILOT-01', skuCode, actualQty, batchNo, businessDate: postingDate,
    sourceDocumentId, reason: sourceDocumentId + ' 实物复核',
  } })
  assert.equal(count.adjustmentValue, '10.00')
  return readPending(count.confirmationActionId)
}

async function readPending(actionId) {
  return until('盘点待处理子账 ' + actionId,
    async () => (await api(pendingPath + '?sourceActionId=' + encodeURIComponent(actionId))).records[0],
    row => Boolean(row))
}

function proposal(row, suffix) {
  return {
    actionId: scope + '-' + suffix,
    version: row.version,
    reasonCode: row.direction === 'GAIN' ? 'COUNTING_GAIN' : 'ORDINARY_LOSS',
    reason: '试点仓储复核正常收发差错',
    responsibility: '试点仓储复点并由财务独立复核',
    evidenceRef: scope + '-EVIDENCE-' + suffix,
    postingDate,
  }
}

async function submit(row, suffix) {
  const body = proposal(row, suffix)
  const known = await latest(row.id)
  if (known?.actionId === body.actionId) {
    if (known.status === 'START_FAILED' || known.status === 'STARTING') {
      return api(resolutionPath(row.id) + '/' + known.actionId + '/retry', { method: 'POST', actor: 'applicant' })
    }
    return known
  }
  return api(resolutionPath(row.id), { body, actor: 'applicant' })
}

async function taskFor(review) {
  assert.ok(review.processInstanceId)
  return until('独立审批待办', async () => (await api(todoPath, { actor: 'approver' })).records
    .find(row => row.processInstanceId === review.processInstanceId), task => Boolean(task))
}

async function decision(task, approved, actor = 'approver', code = 200) {
  return api('/api/workflow/approval/' + task.taskId + '/complete', {
    actor, code, body: { approved, comment: '盘点处置隔离验收' },
  })
}

async function session(browser, actor, path) {
  const context = await browser.newContext({ viewport: { width: 1520, height: 1000 }, locale: 'zh-CN' })
  await context.addInitScript(({ origin, token, username }) => {
    if (location.origin !== origin) return
    localStorage.setItem('token', token)
    localStorage.setItem('username', username)
    localStorage.setItem('omni-lang', 'zh-CN')
  }, { origin: frontend, token: tokens[actor], username: names[actor] })
  const page = await context.newPage()
  page.setDefaultTimeout(20000)
  await page.goto(frontend + path, { waitUntil: 'domcontentloaded' })
  return { page, context }
}

async function submitInBrowser(browser, count) {
  const prior = await latest(count.id)
  if (prior) {
    if (prior.status === 'START_FAILED' || prior.status === 'STARTING') {
      return api(resolutionPath(count.id) + '/' + prior.actionId + '/retry', { method: 'POST', actor: 'applicant' })
    }
    return prior
  }
  const { page, context } = await session(browser, 'applicant', '/admin/finance/stocktake')
  try {
    const row = page.getByRole('row').filter({ hasText: count.sourceDocumentId })
    await row.getByRole('button', { name: '盘点处置', exact: true }).click()
    const dialog = page.getByRole('dialog', { name: '盘点处置', exact: true })
    const date = dialog.getByLabel('拟过账日期')
    const loadedReasons = page.waitForResponse(result => new URL(result.url()).pathname
      === resolutionPath(count.id) + '/reasons')
    await date.fill(postingDate)
    await date.press('Enter')
    await date.press('Tab')
    const choices = await (await loadedReasons).json()
    assert.equal(choices.code, 200, choices.message)
    assert.ok(choices.data.some(item => item.code === 'COUNTING_GAIN' && item.accountCode === '6601'))
    await dialog.locator('.el-select').click()
    await page.getByText('计量或收发差错盘盈 · 6601', { exact: true }).click()
    const details = proposal(count, 'GAIN')
    await dialog.getByLabel('原因', { exact: true }).fill(details.reason)
    await dialog.getByLabel('责任说明').fill(details.responsibility)
    await dialog.getByLabel('证据引用').fill(details.evidenceRef)
    const response = page.waitForResponse(result => new URL(result.url()).pathname === resolutionPath(count.id)
      && result.request().method() === 'POST')
    await dialog.getByRole('button', { name: '提交盘点审批' }).click()
    const payload = await (await response).json()
    assert.equal(payload.code, 200, payload.message)
    assert.equal(payload.data.status, 'IN_REVIEW')
    await dialog.getByText(payload.data.processInstanceId, { exact: true }).waitFor()
    await dialog.screenshot({ path: directory + '/stocktake-application-workbench.png' })
    return payload.data
  } catch (error) {
    const dialog = await page.getByRole('dialog').first().ariaSnapshot({ timeout: 3000 }).catch(() => '')
    save('stocktake-application-diagnostic.json', { url: page.url(), dialog })
    await page.screenshot({ path: directory + '/stocktake-application-diagnostic.png', timeout: 3000 }).catch(() => {})
    throw error
  } finally {
    await context.close()
  }
}

async function approveInBrowser(browser, task, count, review) {
  const { page, context } = await session(browser, 'approver', '/workspace/overview#approvals')
  try {
    const row = page.getByRole('row').filter({ hasText: count.sourceDocumentId })
    await row.getByRole('button', { name: '通过', exact: true }).click()
    const dialog = page.getByRole('dialog', { name: '审批盘点处置' })
    for (const text of [count.voucherId, review.reason, review.responsibility, review.evidenceRef, '6601']) {
      await dialog.getByText(text, { exact: true }).waitFor()
    }
    await dialog.screenshot({ path: directory + '/stocktake-independent-approval.png' })
    const response = page.waitForResponse(result => new URL(result.url()).pathname
      === '/api/workflow/approval/' + task.taskId + '/complete' && result.request().method() === 'POST')
    await dialog.getByRole('button', { name: '确认', exact: true }).click()
    const payload = await (await response).json()
    assert.equal(payload.code, 200, payload.message)
  } catch (error) {
    const dialog = await page.getByRole('dialog').first().ariaSnapshot({ timeout: 3000 }).catch(() => '')
    const approvals = await page.locator('#approvals').ariaSnapshot({ timeout: 3000 }).catch(() => '')
    save('stocktake-approval-diagnostic.json', { url: page.url(), dialog, approvals })
    await page.screenshot({ path: directory + '/stocktake-approval-diagnostic.png', timeout: 3000 }).catch(() => {})
    throw error
  } finally {
    await context.close()
  }
}

async function posted(count, debit, credit, expectedActor) {
  const review = await waitReview(count.id, 'POSTED')
  assert.equal(review.firstVoucherId, count.voucherId)
  assert.equal(review.ruleVersion, 'STOCKTAKE-RESOLUTION-v1:v1')
  assert.equal(review.decisionUserId, expectedActor)
  const pending = await readPending(count.sourceActionId)
  assert.equal(pending.pendingAmount, '0.00')
  assert.equal(pending.resolutionVoucherId, review.voucherId)
  const voucher = await api(finance + '/voucher/' + review.voucherId)
  assert.equal(voucher.status, 'POSTED')
  assert.equal(voucher.postingType, 'STOCKTAKE_RESOLUTION')
  assert.ok(voucher.memo.includes(count.voucherId) && voucher.memo.includes(review.processInstanceId))
  assert.deepEqual(voucher.lines.map(line => [line.accountCode, line.debit, line.credit, line.sourceDocumentId]), [
    [debit, '10.00', '0.00', count.sourceDocumentId], [credit, '0.00', '10.00', count.sourceDocumentId],
  ])
  return { review, voucher, pending }
}

async function control() {
  const report = await api(finance + '/report/reconciliation?periodCode=' + period)
  const item = report.items.find(entry => entry.name === 'STOCKTAKE_CONTROL')
  assert.ok(item, '盘点待处理控制科目缺失')
  return item
}

async function cases() {
  await api(finance + '/opening/import', { body: {
    batchKey: scope + '-OPENING', openingDate: '2026-11-01', memo: '隔离验收两组库存期初',
    lines: [{ accountCode: '1405', debit: '100.00' }, { accountCode: '4103', credit: '100.00' }],
  } })
  const gain = await createCount('GAIN', 'SKU-PILOT-001', '5')
  const loss = await createCount('LOSS', 'SKU-PILOT-001', '0', 'ERP-B05-S02-LOT')
  const identities = JSON.parse(readFileSync(directory + '/stocktake-resolution-identities.json', 'utf8'))
  assert.equal(gain.confirmedByUserId, identities.confirmer)
  const browser = await chromium.launch({
    executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
  })
  try {
    if (gain.status === 'PENDING' && loss.status === 'PENDING' && !(await latest(gain.id))) {
      const before = await control()
      assert.deepEqual([before.glAmount, before.subledgerAmount, before.status], ['0.00', '0.00', 'BLOCKED'])
      assert.match(before.detail, /待处理=2/)
      save('stocktake-net-zero-pending.json', before)
    }
    const gainReview = await submitInBrowser(browser, gain)
    if (gainReview.status === 'IN_REVIEW') {
      const task = await taskFor(gainReview)
      for (const actor of ['applicant', 'confirmer']) {
        const todos = await api(todoPath, { actor })
        assert.ok(todos.records.every(row => row.processInstanceId !== gainReview.processInstanceId))
        await decision(task, true, actor, 403)
      }
      await approveInBrowser(browser, task, gain, gainReview)
    }
    const gainResult = await posted(gain, '1901', '6601', identities.approver)
    const lossReview = await submit(loss, 'LOSS')
    if (lossReview.status === 'IN_REVIEW') {
      const same = await submit(loss, 'LOSS')
      assert.equal(same.processInstanceId, lossReview.processInstanceId)
      await decision(await taskFor(lossReview), true)
    }
    const lossResult = await posted(loss, '6601', '1901', identities.approver)

    const remaining = await createCount('OPEN', 'SKU-AVG-001', '4')
    let active = await latest(remaining.id)
    if (!active || active.actionId === scope + '-REJECT') {
      const rejection = await submit(await readPending(remaining.sourceActionId), 'REJECT')
      if (rejection.status === 'IN_REVIEW') await decision(await taskFor(rejection), false)
      active = await waitReview(remaining.id, 'REJECTED')
      assert.ok(!active.voucherId)
    }
    if (active.actionId !== scope + '-LOCK') {
      const withdrawal = await submit(await readPending(remaining.sourceActionId), 'CANCEL')
      if (withdrawal.status === 'IN_REVIEW') {
        await api('/api/workflow/process-instance/' + withdrawal.processInstanceId + '/terminate?reason=fixture',
          { method: 'PUT', actor: 'applicant' })
      }
      active = await waitReview(remaining.id, 'CANCELLED')
      assert.ok(!active.voucherId)
    }
    const check = await control()
    assert.deepEqual([check.glAmount, check.subledgerAmount, check.difference, check.status],
      ['10.00', '10.00', '0.00', 'BLOCKED'])
    assert.ok(check.detail.includes(remaining.sourceActionId))
    const unresolved = (await api(pendingPath + '?throughPeriod=' + period)).records
    assert.deepEqual(unresolved.map(row => [row.sourceActionId, row.pendingAmount]), [[remaining.sourceActionId, '10.00']])
    const closeStatus = await api(finance + '/closing?periodCode=' + period)
    assert.equal(typeof closeStatus.periodEnded, 'boolean')
    const close = await api(finance + '/closing', {
      body: { periodCode: period, batchKey: scope + '-BLOCK-CLOSE' }, code: closeStatus.periodEnded ? 200 : 409,
    })
    if (closeStatus.periodEnded) {
      assert.equal(close.status, 'BLOCKED')
      assert.ok(!close.closingVoucherId && close.checkResult.includes('STOCKTAKE_CONTROL')
        && close.checkResult.includes(remaining.sourceActionId))
    } else {
      assert.deepEqual(await api(finance + '/closing?periodCode=' + period), closeStatus)
    }

    const reporting = await session(browser, 'pilot', '/admin/finance/closing')
    try {
      const controlRow = reporting.page.getByRole('row').filter({ hasText: 'STOCKTAKE_CONTROL' })
      await controlRow.getByRole('button', { name: '查看期末明细' }).click()
      await reporting.page.getByRole('row').filter({ hasText: remaining.sourceDocumentId }).waitFor()
      assert.equal(await reporting.page.getByRole('row').filter({ hasText: gain.sourceDocumentId }).count(), 0)
      await reporting.page.screenshot({ path: directory + '/stocktake-close-detail.png' })
    } finally {
      await reporting.context.close()
    }
    const lockReview = await submit(await readPending(remaining.sourceActionId), 'LOCK')
    assert.ok(['IN_REVIEW', 'POSTING_FAILED'].includes(lockReview.status))
    save('stocktake-resolution-cases.json', { gainResult, lossResult, remaining, check, closeStatus, close, lockReview })
    console.log('审批、驳回、撤回、次证、期末明细及关账阻断已核对')
  } finally {
    await browser.close()
  }
}

async function monitoring(failed) {
  const grafana = 'http://grafana:3000'
  const headers = {
    Authorization: 'Basic ' + Buffer.from([process.env.GRAFANA_PILOT_USER, process.env.GRAFANA_PILOT_PASSWORD].join(':')).toString('base64'),
    'Content-Type': 'application/json',
  }
  async function read(path, options) {
    const response = await fetch(grafana + path, { headers, signal: AbortSignal.timeout(15000), ...options })
    assert.ok(response.ok, path + ' HTTP ' + response.status)
    return response.json()
  }
  const { dashboard } = await read('/api/dashboards/uid/omni-red')
  const panel = dashboard.panels.find(item => item.id === 13)
  assert.ok(panel)
  const datasource = panel.datasource
  const targets = [
    { refId: 'A', expr: panel.targets[0].expr },
    { refId: 'B', expr: 'up{instance=~"omni-finance:19910|omni-workflow:19903"}' },
  ].map(item => ({ ...item, datasource, instant: false, range: true, intervalMs: 15000 }))
  const decision = Date.parse(failed.decisionAt.replace(' ', 'T') + '+08:00')
  assert.ok(Number.isFinite(decision), '缺少可定位真实审批的时间')
  const samples = await until('Grafana 盘点次证与锁期', async () => {
    const from = String(decision - 30000)
    const to = String(Math.min(Date.now(), decision + 120000))
    const { results } = await read('/api/ds/query', {
      method: 'POST', body: JSON.stringify({ from, to, queries: targets }),
    })
    return Object.fromEntries(Object.entries(results).map(([key, result]) => [key, result.frames.flatMap(frame => {
      const index = frame.schema.fields.findIndex(field => field.type === 'number')
      const timestamp = frame.schema.fields.findIndex(field => field.type === 'time')
      return index < 0 || timestamp < 0 ? [] : [{
        labels: frame.schema.fields[index].labels,
        samples: frame.data.values[index].flatMap((value, point) => value === null ? [] : [{
          at: frame.data.values[timestamp][point], value,
        }]),
      }]
    })]))
  }, value => value.A?.some(row => row.labels?.result === 'posted' && row.samples.some(point => point.value === 2))
    && value.A?.some(row => row.labels?.result === 'posting_failed' && row.samples.some(point => point.value === 1))
    && value.B?.filter(row => row.samples.some(point => point.value === 1)).length === 2)
  save('stocktake-resolution-grafana.json', { dashboard: dashboard.uid, panel: panel.id, samples })
  const logs = await until('Loki 盘点锁期异常', async () => {
    const query = '{service_name="omni-finance"} |= "盘点次证待处理" |= "' + failed.requestId + '"'
    const range = new URLSearchParams({ limit: '10', query, start: String((decision - 30000) / 1000),
      end: String((decision + 120000) / 1000) })
    const response = await fetch('http://loki:3100/loki/api/v1/query_range?' + range,
      { signal: AbortSignal.timeout(15000) })
    assert.ok(response.ok)
    return (await response.json()).data.result
  }, rows => rows.length > 0)
  return { dashboard: dashboard.uid, panel: panel.id, samples, logs }
}

async function locked() {
  const { remaining, lockReview } = JSON.parse(readFileSync(directory + '/stocktake-resolution-cases.json', 'utf8'))
  if (lockReview.status === 'IN_REVIEW') await decision(await taskFor(lockReview), true)
  const failed = await waitReview(remaining.id, 'POSTING_FAILED')
  assert.ok(!failed.voucherId && failed.failureMessage.includes('会计期间未开放或已锁定'))
  const current = await readPending(remaining.sourceActionId)
  assert.equal(current.pendingAmount, '10.00')
  assert.ok(!current.resolutionVoucherId)
  const retried = await api(resolutionPath(remaining.id) + '/' + failed.actionId + '/retry', {
    method: 'POST', actor: 'applicant',
  })
  assert.equal(retried.status, 'POSTING_FAILED')
  assert.ok(!retried.voucherId)
  save('stocktake-resolution-locked-state.json', { failed, current, retried })
  save('stocktake-resolution-locked.json', { failed, current, monitoring: await monitoring(failed) })
  console.log('已审批但锁期的次证被阻断，原余额、Grafana 与 Loki 已核对')
}

switch (process.argv[2]) {
  case 'roles': await prepareRoles(); break
  case 'cases': await cases(); break
  case 'locked': await locked(); break
  default: throw new Error('缺少盘点处置验收阶段')
}
