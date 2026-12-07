import assert from 'node:assert/strict'
import { createHash, randomBytes } from 'node:crypto'
import { appendFileSync, existsSync, readFileSync, renameSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

const scope = process.env.ERP_REPAIR_SCOPE
const taxPosting = scope === 'ERP-B02-S03'
const subledgerOpening = scope === 'ERP-B11-S02-SUBLEDGER-OPENING'
const supplierPayment = scope === 'ERP-B06-S02' || taxPosting || subledgerOpening
const projectPayment = scope === 'ERP-B06-S03'
const payrollPayment = scope === 'ERP-B10-S03'
const step = projectPayment || payrollPayment || taxPosting ? 'S03' : supplierPayment ? 'S02' : 'S01'
const wp = subledgerOpening ? 'WP-B11' : taxPosting ? 'WP-B02' : payrollPayment ? 'WP-B10' : 'WP-B06'
const directory = `/evidence/v1.0/${wp}/${step}/business`
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
assert.ok(existsSync('/.dockerenv') && (scope === 'ERP-B06-S01' || supplierPayment || projectPayment || payrollPayment))
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))
const internalToken = process.env.ERP_PAYMENT_WORKFLOW_TOKEN
const ledgerId = process.env.ERP_PAYMENT_PILOT_LEDGER_ID
assert.ok(tokens.pilot && internalToken)
assert.match(ledgerId ?? '', /^[1-9][0-9]*$/)
const roleCode = 'ERP_PAYMENT_APPROVER'
const phase = process.argv[2]
assert.ok(['roles', 'approval'].includes(phase))
assert.ok(!(supplierPayment || projectPayment || payrollPayment) || phase === 'roles')

function id(value) {
  assert.equal(typeof value, 'string')
  assert.match(value, /^[1-9][0-9]*$/)
  return value
}

function save(name, value) {
  const path = directory + '/' + name
  writeFileSync(path + '.next', JSON.stringify(value, null, 2) + '\n', { mode: 0o600 })
  renameSync(path + '.next', path)
}

async function api(path, { method = 'GET', body, actor = 'pilot', code = 200, internal = false } = {}) {
  const trace = randomBytes(16).toString('hex')
  const host = internal ? 'http://omni-workflow:8080' : 'http://omni-frontend:3000'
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
  const payload = await response.json().catch(() => ({ code: response.status }))
  appendFileSync(directory + '/approval-http.jsonl', JSON.stringify({
    at: new Date().toISOString(), path, method, actor: internal ? 'workflow-internal' : actor,
    status: response.status, code: payload.code, trace,
  }) + '\n', { mode: 0o600 })
  assert.equal(payload.code, code, `${method} ${path}: ${payload.message ?? response.status}`)
  return payload.data
}

function flatten(nodes) {
  return nodes.flatMap(node => [node, ...flatten(node.children ?? [])])
}

async function roles() {
  const allRoles = await api('/api/auth/role/all')
  const payment = allRoles.find(role => role.roleCode === roleCode)
  assert.ok(payment, '正式种子中的付款审批角色')
  const shortcut = async (code, name, permissions) => {
    const existing = allRoles.find(role => role.roleCode === code)
    if (existing) return existing
    const tree = flatten(await api('/api/auth/permission/tree'))
    return api('/api/auth/role', { method: 'POST', body: {
      roleCode: code, roleName: name, dataScope: 'DEPT',
      permissionIds: permissions.map(key => id(tree.find(permission => permission.permissionCode === key)?.id)),
    } })
  }
  const seededRole = code => allRoles.find(role => role.roleCode === code)
  const applicantExtra = payrollPayment ? seededRole('ERP_PAYROLL_PAYMENT_APPLICANT')
    : projectPayment ? seededRole('ERP_PROJECT_PAYMENT_APPLICANT')
    : supplierPayment ? seededRole('ERP_PAYMENT_APPLICANT')
    : await shortcut('ERP_B06_APPLICANT', '试点付款申请', ['workflow:instance:terminate'])
  const cashier = payrollPayment ? seededRole('ERP_PAYROLL_PAYMENT_CASHIER')
    : projectPayment ? seededRole('ERP_PROJECT_PAYMENT_CASHIER')
    : supplierPayment ? seededRole('ERP_PAYMENT_CASHIER')
    : await shortcut('ERP_B06_CASHIER', '试点付款出纳', ['finance:payment:confirm'])
  assert.ok(applicantExtra && cashier)
  // 同人和异法人对照持有真实出纳权限，从而验证业务校验确实生效。
  const executionControl = supplierPayment || projectPayment || payrollPayment ? [id(cashier.id)] : []
  const businessApprover = projectPayment ? [id(seededRole('PROCUREMENT_MANAGER')?.id)] : []
  const prefix = payrollPayment ? 'erp_b10_pay' : 'erp_b06'
  const accounts = [
    ['applicant', `${prefix}_applicant`, '100', [id(payment.id), id(applicantExtra.id), ...executionControl]],
    ['approver', `${prefix}_approver`, '100', [id(payment.id), ...executionControl, ...businessApprover]],
    ['outside', `${prefix}_outside`, '200', [id(payment.id), ...executionControl]],
    ['cashier', `${prefix}_cashier`, '100', [id(cashier.id)]],
  ]
  const control = {}
  const users = async () => (await api('/api/auth/user/list?page=1&size=100')).records
  for (const [alias, username, primaryUnitId, roleIds] of accounts) {
    let user = (await users()).find(row => row.username === username)
    if (!user) {
      await api('/api/auth/user', { method: 'POST', body: {
        tenantId: '1', username, nickname: scope + '-' + alias, password: randomBytes(16).toString('hex') + 'Aa1!',
      } })
      user = (await users()).find(row => row.username === username)
    }
    const path = '/api/auth/user/' + id(user?.id)
    await api(path, { method: 'PUT', body: { primaryUnitId } })
    await api(path + '/roles', { method: 'POST', body: roleIds })
    const updated = await api(path)
    assert.equal(String(updated.primaryUnitId), primaryUnitId)
    control[alias] = { id: user.id, primaryUnitId, roleIds }
  }
  const auth = flatten(await api('/api/auth/permission/role/' + payment.id))
  assert.deepEqual(auth.filter(row => row.checked && row.type === 'API').map(row => row.permissionCode).sort(),
    ['workflow:approval:complete', 'workflow:task:todo'])
  save('approval-actors.json', control)
  console.log('付款试点的申请人、独立审批人、异组织审批岗和出纳已分配')
}

async function until(name, read, verified) {
  const end = Date.now() + 90000
  let value
  do {
    value = await read()
    if (verified(value)) return value
    await delay(2000)
  } while (Date.now() < end)
  throw new Error(name + ' 流程状态读取超时')
}

async function monitoring() {
  const host = 'http://grafana:3000'
  const headers = { Authorization: 'Basic ' + Buffer.from(
    process.env.GRAFANA_QUALITY_USER + ':' + process.env.GRAFANA_QUALITY_PASSWORD).toString('base64') }
  const get = async path => {
    const response = await fetch(host + path, { headers, signal: AbortSignal.timeout(15000) })
    assert.ok(response.ok, 'Grafana HTTP ' + response.status)
    return response.json()
  }
  const { dashboard } = await get('/api/dashboards/uid/omni-workflow')
  assert.ok(dashboard.panels.some(panel => panel.targets?.some(target =>
    target.expr?.includes('omni_workflow_approval_operations_total'))))
  const read = async expr => (await get('/api/datasources/proxy/uid/omni-prometheus/api/v1/query?query='
    + encodeURIComponent(expr))).data.result
  const instance = 'instance="omni-workflow:19903"'
  const sample = async (expr, expected) => until('Workflow 指标 ' + expr,
    async () => Number((await read(expr))[0]?.value[1] ?? 0), count => count >= expected)
  return {
    uid: dashboard.uid, up: await sample(`up{${instance}}`, 1),
    starts: await sample(`sum(omni_workflow_start_operations_total{${instance},result="success"})`, 3),
    approvals: await sample(`sum(omni_workflow_approval_operations_total{${instance},result="success"})`, 2),
    denials: await sample(`sum(omni_workflow_approval_operations_total{${instance},result="failure"})`, 2),
  }
}

async function approval() {
  const actors = JSON.parse(readFileSync(directory + '/approval-actors.json', 'utf8'))
  assert.ok(tokens.applicant && tokens.approver && tokens.outside && tokens.cashier)
  const entity = (await api('/api/master/legal-entities/authorized')).find(row => row.entityCode === 'LE-PILOT-01')
  assert.ok(entity?.scopes.some(row => row.scopeCode === 'FINANCE'))
  const first = '/api/internal/workflow/model-version/current?category='
  const model = await api(first + 'ERP_PAYMENT', { internal: true })
  assert.equal(model.modelKey, 'erp-payment-approval')
  assert.equal(model.status, 'PUBLISHED')
  const purchaseModel = await api(first + 'purchase', { internal: true })
  const startPath = '/api/internal/workflow/process-instance/start'
  const start = (body, code = 200) => api(startPath, { internal: true, method: 'POST', body, code })
  const snapshot = (suffix, businessType, documentType, documentId, amount) => ({
    tenantId: '1', requestId: scope + '-' + suffix, modelVersionId: id(model.id),
    businessType, businessKey: `${documentType}:${documentId}:${scope}-${suffix}`, startUserId: id(actors.applicant.id),
    title: scope + ' ' + suffix,
    paymentApproval: { documentType, documentId, actionId: scope + '-' + suffix, documentVersion: 4,
      legalEntityId: id(entity.id), legalEntityCode: entity.entityCode, ledgerId, currencyCode: 'CNY', amount },
  })
  const sample = snapshot('SUPPLIER', 'ERP_SUPPLIER_PAYMENT', 'SUPPLIER_PAYMENT', '801', '600.00')
  const invalidScope = snapshot('SCOPE', 'ERP_SUPPLIER_PAYMENT', 'SUPPLIER_PAYMENT', '804', '600.00')
  const invalidModel = snapshot('MODEL', 'ERP_SUPPLIER_PAYMENT', 'SUPPLIER_PAYMENT', '805', '600.00')
  await start({ ...invalidScope, startUserId: actors.outside.id }, 403)
  await start({ ...invalidModel, modelVersionId: id(purchaseModel.id) }, 409)
  await api('/api/workflow/process-instance/start', {
    method: 'POST', body: { title: scope + ' direct', modelVersionId: id(model.id) }, code: 403,
  })
  const stage = [
    [sample, 'APPROVED', actors.approver.id],
    [snapshot('PROJECT', 'ERP_PROJECT_PAYMENT', 'PROJECT_ADVANCE', '802', '300.00'), 'REJECTED', actors.approver.id],
    [snapshot('PAYROLL', 'ERP_PAYROLL_PAYMENT', 'PAYROLL_BATCH', '803', '3000.00'), 'CANCELLED', actors.applicant.id],
  ]
  const existing = directory + '/approval-checkpoint.json'
  const records = existsSync(existing) ? JSON.parse(readFileSync(existing, 'utf8')) : {}
  const todo = async actor => (await api('/api/workflow/task/todo?page=1&size=20', { actor })).records
  for (const [body, result, actorUserId] of stage) {
    const { processInstanceId } = await start(body)
    assert.ok(processInstanceId)
    const replay = await start({ ...body, paymentApproval: {
      ...body.paymentApproval, amount: String(Number(body.paymentApproval.amount)),
    } })
    assert.equal(replay.replayed, true)
    assert.equal(replay.processInstanceId, processInstanceId)
    if (!records[body.requestId]?.result) {
      const candidates = await until('独立审批岗待办', () => todo('approver'), rows => rows.some(
        task => task.processInstanceId === processInstanceId))
      const task = candidates.find(row => row.processInstanceId === processInstanceId)
      const completePath = '/api/workflow/approval/' + task.taskId + '/complete'
      if (result === 'APPROVED') {
        await start({ ...body, paymentApproval: { ...body.paymentApproval, amount: '601.00' } }, 409)
        await start({ ...body, requestId: scope + '-ALTERED-REQUEST' }, 409)
        assert.ok(!(await todo('applicant')).some(row => row.processInstanceId === processInstanceId))
        assert.ok(!(await todo('outside')).some(row => row.processInstanceId === processInstanceId))
        for (const actor of ['applicant', 'outside', 'cashier']) {
          await api(completePath, { method: 'POST', actor, body: { approved: true }, code: 403 })
        }
        await api(completePath, { method: 'POST', actor: 'approver',
          body: { approved: true, variables: { paymentAmount: '999.00' } }, code: 400 })
      }
      if (result === 'CANCELLED') {
        await api('/api/workflow/process-instance/' + processInstanceId + '/terminate?reason=ERP-B06-S01', {
          method: 'PUT', actor: 'applicant',
        })
      } else {
        await api(completePath, { method: 'POST', actor: 'approver', body: { approved: result === 'APPROVED' } })
      }
      const p = body.paymentApproval
      const hash = createHash('sha256').update([body.businessType, body.businessKey, p.documentVersion,
        p.legalEntityId, p.legalEntityCode, p.ledgerId, p.currencyCode, p.amount].join('\n'), 'utf8').digest('hex')
      records[body.requestId] = { requestId: body.requestId, processInstanceId, result, actorUserId, hash }
      save('approval-checkpoint.json', records)
    }
  }
  const result = { model: { id: model.id, version: model.version, definition: model.processDefinitionId },
    actors, attempts: Object.values(records), monitoring: await monitoring() }
  save('approval-summary.json', result)
  console.log('固定付款模型的角色、幂等、三类完成结果与观测已核对', JSON.stringify(result))
}

if (phase === 'roles') await roles()
else await approval()
