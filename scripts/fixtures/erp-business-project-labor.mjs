import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

const scope = 'ERP-B09-S03'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const { pilot } = JSON.parse(readFileSync(tokenPath, 'utf8'))
const prior = JSON.parse(readFileSync('/evidence/v1.0/WP-B06/S03/business/project-payment-summary.json', 'utf8'))
const period = '2026-11'
const origin = 'http://omni-frontend:3000'
const directory = '/evidence/v1.0/WP-B09/S03/business'
const traces = []

async function api(path, body, expected = 200) {
  const trace = randomBytes(16).toString('hex')
  const method = body === undefined ? 'GET' : 'POST'
  const response = await fetch(origin + path, {
    method,
    headers: {
      Authorization: 'Bearer ' + pilot,
      traceparent: `00-${trace}-${randomBytes(8).toString('hex')}-01`,
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(25000),
  })
  const result = await response.json().catch(() => ({ code: response.status }))
  traces.push({ path, method, trace, code: result.code })
  assert.equal(result.code, expected, `${method} ${path}: ${result.message ?? response.status}`)
  return result.data
}

const projects = await api('/api/project/projects')
const project = projects.find(row => row.projectCode === 'ERP-B06-S03')
assert.equal(project.id, prior.projectId)
assert.match(project.id, /^[1-9][0-9]{18}$/)
const tasksPath = `/api/project/projects/${project.id}/tasks`
const task = (await api(tasksPath)).find(row => row.taskCode === scope) ?? await api(tasksPath, {
  taskCode: scope, taskName: '项目人工成本隔离对照', plannedHours: '16',
})
const sourceIds = []
let returnedId
for (const item of [{ day: '10', hours: '8' }, { day: '11', hours: '4' }, { day: '12', hours: '2', returned: true }]) {
  const actionId = `${scope}-${item.day}`
  const sheet = await api('/api/project/timesheets', { actionId, projectId: project.id, taskId: task.id,
    workDate: `${period}-${item.day}`, hours: item.hours })
  assert.match(sheet.id, /^[1-9][0-9]{18}$/)
  const path = '/api/project/timesheets/' + sheet.id
  if (item.returned) {
    if (sheet.status !== 'RETURNED') await api(path + '/return', { actionId: actionId + '-RETURN', reason: '试点退回对照' })
    returnedId = sheet.id
    continue
  }
  const request = { actionId: actionId + '-CONFIRM', ratePerHour: '100.00' }
  if (item.day === '11' && sheet.status !== 'CONFIRMED') {
    await api(path + '/confirm', { ...request, actionId: scope + '-10-CONFIRM' }, 409)
  }
  const first = await api(path + '/confirm', request)
  assert.equal(first.status, 'CONFIRMED')
  assert.equal((await api(path + '/confirm', request)).id, first.id)
  if (item.day === '10') await api(path + '/confirm', { ...request, ratePerHour: '110.00' }, 409)
  sourceIds.push(first.id)
}

const profit = await api(`/api/finance/project-profit?projectId=${project.id}&period=${period}`)
assert.equal(profit.timesheetCost, '1200.00')
assert.equal(profit.expenseCost, '400.00')
assert.equal(profit.totalCost, '1600.00')
const hours = profit.lines.filter(row => row.sourceType === 'TIMESHEET')
assert.deepEqual(hours.map(row => row.sourceActionId).sort(), sourceIds.map(id => 'TS:' + id).sort())
assert.deepEqual(hours.map(row => row.amount).sort(), ['400.00', '800.00'])
assert.ok(hours.every(row => !row.voucherId))
assert.ok(!profit.lines.some(row => row.sourceActionId === 'TS:' + returnedId))
const expenses = profit.lines.filter(row => row.sourceType === 'REIMBURSEMENT')
assert.equal(expenses.length, 1)
assert.equal(expenses[0].amount, '400.00')
const voucher = await api(`/api/finance/voucher/${expenses[0].voucherId}`)
assert.equal(voucher.id, prior.accrualVoucherId)
assert.equal(voucher.totalDebit, '400.00')
assert.equal(voucher.totalCredit, '400.00')
const payments = await api(`/api/finance/project-payments?projectId=${project.id}`)
assert.equal(payments.length, 2)
assert.deepEqual(payments.map(row => row.cashVoucherId).sort(),
  [prior.advance.cashVoucherId, prior.reimbursement.cashVoucherId].sort())

const headers = { Authorization: 'Basic ' + Buffer.from(
  process.env.GRAFANA_QUALITY_USER + ':' + process.env.GRAFANA_QUALITY_PASSWORD).toString('base64') }
const query = async expression => {
  const response = await fetch('http://grafana:3000/api/datasources/proxy/uid/omni-prometheus/api/v1/query?query='
    + encodeURIComponent(expression), { headers, signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok)
  return (await response.json()).data.result
}
const deadline = Date.now() + 90000
let observed
do {
  observed = await query('sum by (uri) (http_server_requests_seconds_count{uri=~".*/(confirmed-timesheets|project-profit)"})')
  if (['confirmed-timesheets', 'project-profit'].every(route => observed.some(row =>
    row.metric.uri.endsWith('/' + route) && Number(row.value[1]) >= 1))) break
  await delay(2500)
} while (Date.now() < deadline)
assert.ok(Date.now() < deadline, 'Grafana 未采到项目财务两端的实际请求')
writeFileSync(directory + '/project-labor-proof.json', JSON.stringify({ projectId: project.id, hours, returnedId,
  timesheetCost: profit.timesheetCost, expenseCost: profit.expenseCost, totalCost: profit.totalCost,
  voucherId: voucher.id, payments: payments.map(row => row.cashVoucherId), observed, traces }, null, 2) + '\n', { mode: 0o600 })
console.log(`项目 ${project.id} 管理人工 1200.00 元，已过账费用 400.00 元，合计 1600.00 元。`)
