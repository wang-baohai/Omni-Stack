import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

const work = '/evidence/v1.0/WP-R10/S02/2026-09'
const entity = 'LE-PILOT-01'
const period = '2026-09'
const workingPeriod = '2026-11'
const scope = process.env.ERP_REPAIR_SCOPE
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.ok(existsSync('/.dockerenv') && scope === 'ERP-FIX-R10-S02')
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const { pilot: token } = JSON.parse(readFileSync(tokenPath, 'utf8'))
const closed = JSON.parse(readFileSync(work + '/pilot-state.json', 'utf8'))
assert.equal(closed.steps['month-close']?.status, 'CLOSED')
assert.ok(token)

async function api(path, body, expected = 200) {
  const method = body === undefined ? 'GET' : 'POST'
  const traceId = randomBytes(16).toString('hex')
  const response = await fetch('http://omni-frontend:3000' + path, {
    method,
    headers: {
      Authorization: 'Bearer ' + token,
      traceparent: `00-${traceId}-${randomBytes(8).toString('hex')}-01`,
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(30000),
  })
  const result = await response.json()
  appendFileSync(work + '/linked-http.jsonl',
    JSON.stringify({ at: new Date().toISOString(), method, path, status: response.status,
      code: result.code, traceId }) + '\n', { mode: 0o600 })
  assert.equal(result.code, expected, `${method} ${path} HTTP ${response.status}，${result.message ?? ''}`)
  return { data: result.data, traceId }
}

function exactId(value) {
  assert.match(typeof value === 'string' ? value : '', /^[1-9][0-9]{18}$/)
  return value
}

async function projectProfit() {
  const projectKey = 'ERP-FIX-R06-PROFIT'
  const { data: project } = await api('/api/project/projects', {
    requestId: projectKey, projectCode: projectKey, projectName: 'ERP 修复盈利夹具',
    legalEntityCode: entity, startDate: period + '-01', currencyCode: 'CNY',
  })
  const id = exactId(project.id)
  const tasksPath = '/api/project/projects/' + id + '/tasks'
  const { data: tasks } = await api(tasksPath)
  const task = tasks.find(item => item.taskCode === 'LABOR') ?? (await api(tasksPath, {
    taskCode: 'LABOR', taskName: '合成工时', plannedHours: '16',
  })).data
  const sourceIds = []
  let returnedId
  for (const row of [{ day: '10', hours: '8' }, { day: '11', hours: '4' }, { day: '12', hours: '2', sendBack: true }]) {
    const action = projectKey + '-' + row.day
    const { data: sheet } = await api('/api/project/timesheets', {
      actionId: action, projectId: id, taskId: exactId(task.id), workDate: period + '-' + row.day,
      hours: row.hours,
    })
    const sheetId = exactId(sheet.id)
    if (row.sendBack) {
      if (sheet.status !== 'RETURNED') {
        await api('/api/project/timesheets/' + sheetId + '/return', {
          actionId: action + '-RETURN', reason: '隔离验收退回样例',
        })
      }
      returnedId = sheetId
    } else {
      if (sheet.status !== 'CONFIRMED') {
        await api('/api/project/timesheets/' + sheetId + '/confirm', {
          actionId: action + '-CONFIRM', ratePerHour: '100.00',
        })
      }
      sourceIds.push(sheetId)
    }
  }
  const { data: profit, traceId } = await api('/api/finance/project-profit?projectId=' + id + '&period=' + period)
  assert.equal(profit.projectId, id)
  assert.equal(profit.timesheetCost, '1200.00')
  const lines = profit.lines.filter(line => line.sourceType === 'TIMESHEET')
  assert.deepEqual(lines.map(line => line.sourceActionId).sort(), sourceIds.map(id => 'TS:' + id).sort())
  assert.deepEqual(lines.map(line => Number(line.amount)).sort((a, b) => a - b), [400, 800])
  return { projectId: id, sourceIds, returnedId, timesheetCost: profit.timesheetCost, traceId }
}

async function payrollHandoff() {
  const employeeNo = 'ERP-FIX-R07-HR-01'
  const { data: employees } = await api('/api/hr/employees')
  if (!employees.some(row => row.employeeNo === employeeNo)) {
    await api('/api/hr/employees', {
      employeeNo, employeeName: 'ERP 合成员工', legalEntityCode: entity, hireDate: workingPeriod + '-01',
    })
  }
  const batchKey = 'ERP-FIX-R07-LINKED-HR'
  const { data: batch } = await api('/api/hr/payroll-batches', {
    batchKey, period: workingPeriod, legalEntityCode: entity, currencyCode: 'CNY',
    approvalRef: 'ERP-FIX-R07-APPROVED', lines: [{ employeeNo, amount: '3000.00' }],
  })
  const id = exactId(batch.id)
  const batchPath = '/api/hr/payroll-batches/' + id
  if (batch.status === 'IMPORTED') await api(batchPath + '/approve', {})
  const actionId = batchKey + '-ACTION'
  const { data: handed, traceId } = await api(batchPath + '/handoff', { actionId })
  const { data: replay } = await api(batchPath + '/handoff', { actionId })
  assert.equal(handed.status, 'POSTED')
  const voucherId = exactId(handed.voucherId)
  assert.equal(replay.voucherId, voucherId)
  const { data: voucher } = await api('/api/finance/voucher/' + voucherId)
  assert.equal(voucher.sourceActionId, 'PAYROLL:' + batchKey)
  assert.equal(voucher.periodCode, workingPeriod)
  assert.equal(voucher.totalDebit, '3000.00')
  assert.equal(voucher.totalCredit, '3000.00')
  assert.deepEqual(voucher.lines.map(({accountCode,debit,credit}) => [accountCode, Number(debit), Number(credit)]),
    [['6601', 3000, 0], ['2211', 0, 3000]])
  return { batchId: id, batchKey, actionId, voucherId, amount: voucher.totalDebit, traceId }
}

async function manufacturingFlow() {
  const warehouseCode = 'WH-FIX-R05-DATED'
  const componentSkuCode = 'SKU-AVG-001'
  const workOrderNo = 'ERP-FIX-R05-DATED-WO'
  const dateFile = work + '/manufacturing-business-date.txt'
  if (!existsSync(dateFile)) {
    const actualNow = new Intl.DateTimeFormat('sv-SE', {
      timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit',
      hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23',
    }).format(new Date())
    writeFileSync(dateFile, actualNow + '\n', { mode: 0o600, flag: 'wx' })
  }
  const businessDate = readFileSync(dateFile, 'utf8').trim()
  assert.match(businessDate, /^2026-11-\d{2} \d{2}:\d{2}:\d{2}$/)
  const basePath = '/api/manufacturing/work-orders'
  const { data: orders } = await api(basePath)
  const workOrder = orders.find(row => row.workOrderNo === workOrderNo)
  assert.match(workOrder?.id ?? '', /^[1-9][0-9]*$/)
  const path = basePath + '/' + workOrder.id
  const issueBody = {
    actionId: workOrderNo + '-ISSUE', warehouseCode, sourceDocumentId: workOrderNo, businessDate,
    lines: [{ componentSkuCode, quantity: '5' }],
  }
  const { data: issued, traceId: firstIssueTrace } = await api(path + '/issues', issueBody)
  let material = issued.materials.find(row => row.actionType === 'ISSUE')
  let issueTrace = firstIssueTrace
  if (material.status === 'FAILED' && !material.movementId) {
    const retried = await api(path + '/material-actions/' + material.id + '/retry', {})
    material = retried.data
    issueTrace = retried.traceId
  }
  assert.equal(material.status, 'APPLIED', material.failureMessage)
  const alloc = material.batchAllocations
  assert.deepEqual(alloc.map(row => [row.batchNo, Number(row.quantity)]),
    [['ERP-FIX-R05-DATED-A', 3], ['ERP-FIX-R05-DATED-B', 2]])
  const { data: issueReplay } = await api(path + '/issues', issueBody)
  assert.equal(issueReplay.materials.find(row => row.actionType === 'ISSUE').movementId, material.movementId)
  const returnBody = {
    actionId: workOrderNo + '-RETURN', warehouseCode, sourceDocumentId: workOrderNo, businessDate,
    lines: [{ materialActionId: material.id, quantity: '1', batchNo: 'ERP-FIX-R05-DATED-B' }],
  }
  const { data: returned, traceId: returnTrace } = await api(path + '/returns', returnBody)
  const restored = returned.materials.find(row => row.actionType === 'RETURN')
  assert.equal(restored.status, 'APPLIED', restored.failureMessage)
  assert.equal(restored.batchAllocations[0]?.originalIssueAllocationId, alloc[1].allocationId)
  assert.equal(Number(restored.batchAllocations[0].quantity), 1)
  const { data: returnReplay } = await api(path + '/returns', returnBody)
  assert.equal(returnReplay.materials.find(row => row.actionType === 'RETURN').movementId, restored.movementId)
  const batchNo = workOrderNo + '-FG'
  const { data: qc } = await api(path + '/qc-results', {
    actionId: workOrderNo + '-QC', inspectedQty: '2', passedQty: '2', failedQty: '0',
    batchNo, inspector: 'erp-r05-fixture',
  })
  const completionBody = {
    actionId: workOrderNo + '-COMPLETE', warehouseCode, businessDate,
    qcResultId: qc.id, unitCost: '15.00', fgBatchNo: batchNo,
  }
  const { data: completion, traceId: completionTrace } = await api(path + '/completions', completionBody)
  assert.equal(completion.value, '30.00')
  assert.equal(Number(completion.completedQty), 2)
  const { data: repeated } = await api(path + '/completions', completionBody)
  assert.equal(repeated.movementId, completion.movementId)
  const { data: genealogy } = await api(path + '/genealogy')
  const rows = genealogy.filter(row => row.completionId === completion.id)
  assert.deepEqual(rows.map(row => [row.componentBatchNo, Number(row.consumedQty)]).sort(),
    [['ERP-FIX-R05-DATED-A', 3], ['ERP-FIX-R05-DATED-B', 1]])
  assert.equal(rows.find(row => row.componentBatchNo === 'ERP-FIX-R05-DATED-B').returnSources.length, 1)
  const prefix = '/api/inventory/balances?warehouseCode=' + warehouseCode + '&skuCode='
  const { data: raw } = await api(prefix + componentSkuCode)
  const { data: finished } = await api(prefix + 'SKU-RET-001')
  assert.equal(Number(raw.availableQty), 3)
  assert.equal(Number(finished.availableQty), 2)
  assert.equal(finished.value, '30.00')
  const voucherPath = '/api/finance/voucher/list?periodCode=' + workingPeriod + '&sourceDomain=MANUFACTURING&size=50'
  let voucher
  const until = Date.now() + 140000
  do {
    const { data: page } = await api(voucherPath)
    voucher = page.records.find(row =>
      row.sourceActionId === completion.sourceActionId && row.postingType === 'FG_RECEIPT')
    if (!voucher) await delay(3500)
  } while (!voucher && Date.now() < until)
  assert.equal(voucher?.status, 'POSTED', '缺少 RocketMQ 的成品过账凭证')
  assert.equal(voucher.totalDebit, '30.00')
  assert.equal(voucher.totalCredit, '30.00')
  return { workOrderId: workOrder.id, workOrderNo, issueMovement: material.movementId,
    returnMovement: restored.movementId, finishedMovement: completion.movementId, postingVoucher: voucher.id, batchNo, rows,
    issueTrace, returnTrace, completionTrace }
}

const results = []
for (const [contract, validate] of [['C-18', projectProfit], ['C-19', payrollHandoff], ['C-15/C-16', manufacturingFlow]]) {
  try {
    const result = await validate()
    results.push({ contract, at: new Date().toISOString(), status: 'passed', ...result })
  } catch (error) {
    process.exitCode = 1
    results.push({ contract, at: new Date().toISOString(), status: 'failed', error: error.message })
  }
  appendFileSync(work + '/linked-results.jsonl', JSON.stringify(results.at(-1)) + '\n', { mode: 0o600 })
  console.log(JSON.stringify(results.at(-1)))
}
writeFileSync(work + '/linked-latest.json', JSON.stringify(results, null, 2) + '\n', { mode: 0o600 })
await delay(16000)
