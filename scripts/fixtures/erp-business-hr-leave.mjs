import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, renameSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '/opt/omni/node_modules/playwright/index.mjs'

const scope = 'ERP-B10-S01'
const directory = '/evidence/v1.0/WP-B10/S01/business'
const origin = 'http://omni-frontend:3000'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
const actorsPath = directory + '/hr-leave-actors.json'
const statePath = directory + '/hr-leave-checkpoint.json'
const leavesPath = '/api/hr/leaves'
const legacyId = '901000701'
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))

function id(value) {
  assert.equal(typeof value, 'string')
  assert.match(value, /^[1-9][0-9]*$/)
  return value
}

function save(path, value) {
  writeFileSync(path + '.next', JSON.stringify(value, null, 2) + '\n', { mode: 0o600 })
  renameSync(path + '.next', path)
}

function record(path, method, actor, status, result, trace) {
  appendFileSync(directory + '/hr-leave-http.jsonl', JSON.stringify({
    at: new Date().toISOString(), method, path, actor, status, code: result.code, trace,
  }) + '\n', { mode: 0o600 })
}

async function api(path, { actor = 'pilot', body, method = body === undefined ? 'GET' : 'POST', code = 200, internal = false } = {}) {
  const trace = randomBytes(16).toString('hex')
  const host = internal ? 'http://omni-workflow:8080' : origin
  const internalToken = process.env.ERP_LEAVE_WORKFLOW_TOKEN
  assert.ok(internal ? internalToken : tokens[actor])
  const response = await fetch(host + path, {
    method,
    headers: {
      ...(internal ? { 'X-Tenant-Id': '1', 'X-Internal-Token': internalToken }
        : { Authorization: 'Bearer ' + tokens[actor] }),
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      traceparent: `00-${trace}-${randomBytes(8).toString('hex')}-01`,
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(30000),
  })
  const result = await response.json().catch(() => ({ code: response.status }))
  record(path, method, internal ? 'workflow-internal' : actor, response.status, result, trace)
  assert.equal(result.code, code, `${method} ${path} ${actor}: ${result.message ?? response.status}`)
  return result.data
}

async function until(label, read, accept) {
  const deadline = Date.now() + 120000
  do {
    const value = await read()
    if (accept(value)) return value
    await delay(2000)
  } while (Date.now() < deadline)
  throw new Error(label + ' 超时')
}

async function prepareRoles() {
  const allRoles = await api('/api/auth/role/all')
  const roleId = code => id(allRoles.find(row => row.roleCode === code)?.id)
  const staff = [
    ['manager', '100', ['EMPLOYEE', 'ERP_LEAVE_MANAGER', 'PROCUREMENT_MANAGER']],
    ['employee', '100', ['EMPLOYEE', 'ERP_LEAVE_MANAGER']],
    ['recused', '100', ['EMPLOYEE', 'ERP_LEAVE_MANAGER', 'ERP_LEAVE_HR']],
    ['hr', '100', ['ERP_LEAVE_HR']],
    ['outside', '200', ['ERP_LEAVE_HR']],
    ['waiting', '200', ['EMPLOYEE']],
  ]
  const readUsers = async () => (await api('/api/auth/user/list?page=1&size=100')).records
  const actors = {}
  for (const [alias, primaryUnitId, roles] of staff) {
    const username = 'erp_b10_' + alias
    let user = (await readUsers()).find(row => row.username === username)
    if (!user) {
      await api('/api/auth/user', { body: {
        tenantId: '1', username, nickname: scope + '-' + alias, password: randomBytes(16).toString('hex') + 'Aa1!',
      } })
      user = (await readUsers()).find(row => row.username === username)
    }
    const path = '/api/auth/user/' + id(user?.id)
    await api(path, { method: 'PUT', body: { primaryUnitId } })
    await api(path + '/roles', { body: roles.map(roleId) })
    assert.equal(String((await api(path)).primaryUnitId), primaryUnitId)
    actors[alias] = { id: user.id, primaryUnitId, username }
  }
  save(actorsPath, actors)
}

function readLeaves(employee, actor) {
  return api(`${leavesPath}?employeeId=${id(employee)}`, { actor })
}

async function balance(employee, actor) {
  const rows = await api(`/api/hr/leave-balances?employeeId=${id(employee)}&year=2026`, { actor })
  return rows.find(row => row.leaveType === 'ANNUAL')
}

async function createEmployee(actors, alias, managerUserId) {
  const staff = actors[alias]
  const employeeNo = 'ERP-B10-' + alias.toUpperCase()
  const employee = await api('/api/hr/employees', { body: {
    employeeNo, employeeName: scope + '-' + alias, legalEntityCode: 'LE-PILOT-01', departmentId: staff.primaryUnitId,
    userId: staff.id, managerUserId, hireDate: '2026-01-01',
  } })
  id(employee.id)
  assert.equal(employee.departmentId, staff.primaryUnitId)
  assert.equal(employee.managerUserId, managerUserId ?? null)
  if (alias !== 'manager' && !(await balance(employee.id, 'pilot'))) {
    await api('/api/hr/leave-balances', { body: { employeeId: employee.id, leaveType: 'ANNUAL', balanceYear: 2026, totalDays: '10.00' } })
  }
  return employee.id
}

function submit(actor, employeeId, suffix, startDate, endDate = startDate) {
  return api(leavesPath, { actor, body: {
    actionId: `${scope}-${suffix}`, employeeId, leaveType: 'ANNUAL', startDate, endDate,
  } })
}

const todo = async actor => (await api('/api/workflow/task/todo?page=1&size=30', { actor })).records

async function approve(leave, employee, applicant, approver, denied) {
  const read = async () => (await readLeaves(employee, applicant)).find(row => row.id === leave.id)
  const ready = await until('正式休假审批待办或原回执 ' + approver, async () => {
    const current = await read()
    if (current?.status === 'APPROVED') return { current }
    const task = (await todo(approver)).find(row => row.processInstanceId === leave.approvalRef)
    return task ? { task } : null
  }, Boolean)
  if (ready.current) return ready.current
  const task = ready.task
  const path = `/api/workflow/approval/${task.taskId}/complete`
  for (const actor of denied) {
    assert.ok(!(await todo(actor)).some(row => row.processInstanceId === leave.approvalRef))
    await api(path, { actor, body: { approved: true }, code: 403 })
  }
  await api(path, { actor: approver, body: { approved: true } })
  return until('HR 应用原流程实际回执', read, row => row.status === 'APPROVED')
}

async function cases(actors, state) {
  await createEmployee(actors, 'manager')
  const employee = await createEmployee(actors, 'employee', actors.manager.id)
  const recused = await createEmployee(actors, 'recused', actors.recused.id)
  const waiting = await createEmployee(actors, 'waiting')
  const model = await api('/api/internal/workflow/model-version/current?category=ERP_HR_LEAVE', { internal: true })
  assert.equal(model.modelKey, 'erp-hr-leave-approval')
  assert.equal(model.status, 'PUBLISHED')
  await api('/api/workflow/process-instance/start', { body: { modelVersionId: id(model.id), title: scope }, code: 403 })

  const direct = await submit('employee', employee, 'DIRECT', '2026-11-23', '2026-11-24')
  assert.equal(direct.approvalModelVersionId, model.id)
  assert.ok(direct.approvalRef)
  assert.equal((await submit('employee', employee, 'DIRECT', '2026-11-23', '2026-11-24')).approvalRef, direct.approvalRef)
  await api(leavesPath, { actor: 'employee', body: {
    actionId: scope + '-DIRECT', employeeId: employee, leaveType: 'ANNUAL', startDate: '2026-11-23', endDate: '2026-11-25',
  }, code: 409 })
  await approve(direct, employee, 'employee', 'manager', ['employee', 'outside', 'hr'])
  if (!state.direct) {
    assert.equal((await balance(employee, 'employee')).remainingDays, '8.00')
    state.direct = { id: direct.id, instance: direct.approvalRef, remainingDays: '8.00' }
    save(statePath, state)
  }

  const conflict = await submit('recused', recused, 'RECUSED', '2026-11-25')
  assert.ok(conflict.approvalRef)
  await approve(conflict, recused, 'recused', 'hr', ['recused', 'outside', 'manager'])
  assert.equal((await balance(recused, 'recused')).remainingDays, '9.00')
  state.recused = { id: conflict.id, instance: conflict.approvalRef, remainingDays: '9.00' }
  save(statePath, state)

  const pending = state.waiting
    ? (await readLeaves(waiting, 'waiting')).find(row => row.id === state.waiting.id)
    : await submit('waiting', waiting, 'WAITING', '2026-11-26')
  assert.equal(pending.employeeId, waiting)
  if (!state.waiting) {
    assert.equal(pending.status, 'SUBMITTED')
    assert.equal(pending.approvalRef, null)
    assert.equal(pending.approvalStartErrorCode, 409)
    assert.equal(pending.approvalRetryable, true)
    assert.equal((await balance(waiting, 'waiting')).remainingDays, '10.00')
    state.waiting = { id: pending.id, employeeId: waiting, errorCode: pending.approvalStartErrorCode }
    save(statePath, state)
  }

  const oldModel = await api('/api/internal/workflow/model-version/current?category=purchase', { internal: true })
  const legacy = await api('/api/internal/workflow/process-instance/start', { internal: true, body: {
    requestId: scope + '-LEGACY', tenantId: '1', modelVersionId: id(oldModel.id), businessKey: legacyId,
    businessType: 'HR_LEAVE', title: '采购审批旧版本的在途休假夹具', startUserId: actors.employee.id,
  } })
  assert.ok(legacy.processInstanceId)
  state.legacy = { id: legacyId, approvalRef: legacy.processInstanceId, modelVersionId: oldModel.id, employeeId: employee }
  state.model = { id: model.id, key: model.modelKey, definition: model.processDefinitionId }
  save(statePath, state)
  console.log('直属主管和回避审批两案已扣减，缺岗原单及旧在途实例已保留', JSON.stringify(state))
}

async function retryInBrowser(state, actor) {
  const browser = await chromium.launch({
    executablePath: '/ms-playwright/chromium-1148/chrome-linux/chrome', headless: true, args: ['--no-sandbox'],
  })
  let page
  try {
    const context = await browser.newContext({ viewport: { width: 1450, height: 900 }, locale: 'zh-CN' })
    await context.addInitScript(({ server, username, token }) => {
      if (location.origin !== server) return
      localStorage.setItem('token', token)
      localStorage.setItem('username', username)
      localStorage.setItem('omni-lang', 'zh-CN')
    }, { server: origin, username: actor.username, token: tokens.waiting })
    page = await context.newPage()
    page.setDefaultTimeout(20000)
    await page.goto(origin + '/admin/hr/leave', { waitUntil: 'domcontentloaded' })
    const row = page.getByRole('row').filter({ hasText: '2026-11-26' })
    await row.waitFor()
    await row.getByText('待分派', { exact: true }).waitFor()
    const path = `${leavesPath}/${state.waiting.id}/retry-approval`
    const requested = page.waitForResponse(response =>
      new URL(response.url()).pathname === path && response.request().method() === 'POST')
    await row.getByRole('button', { name: '重试分派' }).click()
    const response = await requested
    const result = await response.json()
    const trace = response.headers()['x-trace-id']
    record(path, 'POST', 'employee-browser', response.status(), result, trace)
    assert.equal(result.code, 200, result.message)
    assert.equal(result.data.id, state.waiting.id)
    assert.ok(result.data.approvalRef)
    state.waiting.browser = { id: result.data.id, instance: result.data.approvalRef, trace }
    save(statePath, state)
    await row.getByText('审批中', { exact: true }).waitFor()
    await page.screenshot({ path: directory + '/hr-leave-resumed.png' })
  } catch (error) {
    if (page) save(directory + '/hr-leave-browser-error.json', {
      path: new URL(page.url()).pathname,
      tabs: await page.getByRole('tab').allTextContents().catch(() => []), error: String(error.message),
    })
    throw error
  } finally {
    await browser.close()
  }
}

async function monitoring() {
  const headers = { Authorization: 'Basic ' + Buffer.from(
    process.env.GRAFANA_QUALITY_USER + ':' + process.env.GRAFANA_QUALITY_PASSWORD).toString('base64') }
  const get = async path => {
    const response = await fetch('http://grafana:3000' + path, { headers, signal: AbortSignal.timeout(15000) })
    assert.ok(response.ok, 'Grafana HTTP ' + response.status)
    return response.json()
  }
  const { dashboard } = await get('/api/dashboards/uid/omni-red')
  const panel = dashboard.panels.find(item => item.title === '休假分派与审批')
  assert.ok(panel)
  const query = async expression => (await get('/api/datasources/proxy/uid/' + panel.datasource.uid
    + '/api/v1/query?query=' + encodeURIComponent(expression))).data.result
  const samples = await until('HR 休假 Grafana', () => query(`max_over_time((${panel.targets[0].expr})[30m:15s])`),
    rows => Object.entries({ started: 3, approved: 4, start_failed: 1 }).every(([result, count]) =>
      rows.some(row => row.metric.result === result && Number(row.value[1]) >= count)))
  assert.equal((await query('up{instance="omni-hr:19914"}'))[0]?.value[1], '1')
  return { uid: dashboard.uid, panelId: panel.id, up: 1,
    samples: Object.fromEntries(samples.map(row => [row.metric.result, Number(row.value[1])])) }
}

async function finish(actors, state) {
  const waiting = state.waiting.employeeId
  const read = async () => (await readLeaves(waiting, 'waiting')).find(row => row.id === state.waiting.id)
  if (!(await read()).approvalRef) await retryInBrowser(state, actors.waiting)
  const restored = await read()
  assert.equal(restored.id, state.waiting.id)
  assert.equal(restored.approvalStartErrorCode, null)
  assert.equal(restored.approvalRef, state.waiting.browser?.instance)
  await approve(restored, waiting, 'waiting', 'outside', ['hr', 'manager'])
  assert.equal((await balance(waiting, 'waiting')).remainingDays, '9.00')
  state.waiting.remainingDays = '9.00'

  const legacy = (await readLeaves(state.legacy.employeeId, 'employee')).find(row => row.id === state.legacy.id)
  assert.equal(legacy.approvalModelVersionId, null)
  assert.equal(legacy.approvalRef, state.legacy.approvalRef)
  await approve(legacy, state.legacy.employeeId, 'employee', 'manager', [])
  assert.equal((await balance(state.legacy.employeeId, 'employee')).remainingDays, '7.00')
  state.legacy.remainingDays = '7.00'
  state.monitoring = await monitoring()
  save(statePath, state)
  save(directory + '/hr-leave-summary.json', state)
  console.log('休假原单恢复、旧版本回执、余额和 Grafana 已核对', JSON.stringify(state))
}

const phase = process.argv[2]
if (phase === 'roles') {
  await prepareRoles()
} else {
  const actors = JSON.parse(readFileSync(actorsPath, 'utf8'))
  const state = existsSync(statePath) ? JSON.parse(readFileSync(statePath, 'utf8')) : {}
  if (phase === 'cases') await cases(actors, state)
  else if (phase === 'finish') await finish(actors, state)
  else throw new Error('未知休假验收阶段')
}
