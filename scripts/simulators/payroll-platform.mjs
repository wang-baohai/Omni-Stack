import assert from 'node:assert/strict'
import { createHash, randomBytes } from 'node:crypto'
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

// OMNI-SIM-PAYROLL：外部薪资计算平台确定性模拟器（ERP v1.1，SIMULATED）
// 读取 HR 封存的考勤/休假输入批次及 sourceSha256，按简化规则（默认代扣 0，计提 = 实发）计算并回传 ERP HR。
const scope = 'ERP-V11-SIM-PAYROLL'
const simulator = 'OMNI-SIM-PAYROLL'
const evidenceDir = '/evidence/v1.1/SIM/payroll'
const origin = 'http://omni-frontend:3000'
const legalEntityCode = 'LE-PILOT-01'
const period = '2026-11'
const inputKey = 'ERP-B10-S02-IN'
const resultKey = 'ERP-B10-S02-OUT'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN

assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
const { pilot } = JSON.parse(readFileSync(tokenPath, 'utf8'))
assert.ok(pilot, '缺少试点授权令牌')
const stamp = tokenPath.split('/').at(-1).slice('tokens-'.length, -'.json'.length)
mkdirSync(evidenceDir, { recursive: true, mode: 0o700 })

const requests = []
async function api(path, { body, expected = [200] } = {}) {
  const method = body === undefined ? 'GET' : 'POST'
  const trace = randomBytes(16).toString('hex')
  const response = await fetch(origin + path, {
    method,
    headers: {
      Authorization: 'Bearer ' + pilot,
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      traceparent: `00-${trace}-${randomBytes(8).toString('hex')}-01`,
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(25000),
  })
  const result = await response.json()
  requests.push({ path, method, status: response.status, code: result.code, trace: response.headers.get('x-trace-id') ?? trace })
  assert.ok(expected.includes(result.code), `${method} ${path} HTTP=${response.status} code=${result.code} ${result.message ?? ''}`)
  return result
}

const sha256 = obj => createHash('sha256').update(typeof obj === 'string' ? obj : JSON.stringify(obj)).digest('hex')

// 1. 读取 HR 已封存的工资输入批次
const query = new URLSearchParams({ legalEntityCode, period })
const sealedBatches = (await api('/api/hr/payroll-inputs?' + query)).data
const sealed = sealedBatches.find(b => b.batchKey === inputKey)
assert.ok(sealed && sealed.summary?.sourceSha256, `未找到已封存输入批次 ${inputKey}`)

// 2. 模拟外部平台按公开简化规则（默认代扣 0.00，应发 = 实发 3000.00）计算工资结果
const employeeRow = sealed.summary.employees.find(e => e.employeeNo === 'ERP-B10-EMPLOYEE')
assert.ok(employeeRow, '封存输入中缺少试点员工 ERP-B10-EMPLOYEE')

const calculationReceipt = {
  simulationMode: 'SIMULATED',
  simulator,
  legalEntityCode,
  period,
  currencyCode: 'CNY',
  inputBatchKey: sealed.batchKey,
  inputSourceSha256: sealed.summary.sourceSha256,
  withholdingRule: 'SIMULATED_ZERO_WITHHOLDING_V11',
  lines: [
    {
      employeeNo: employeeRow.employeeNo,
      workedHours: employeeRow.workedHours,
      grossAmount: '3000.00',
      withholdingAmount: '0.00',
      netAmount: '3000.00',
    },
  ],
  totalGross: '3000.00',
  totalWithholding: '0.00',
  totalNet: '3000.00',
}
calculationReceipt.receiptSha256 = sha256(calculationReceipt)
writeFileSync(`${evidenceDir}/payroll-calc-receipt-${stamp}.json`, JSON.stringify(calculationReceipt, null, 2) + '\n', { mode: 0o600 })

// 3. 负例 A：篡改 inputSourceSha256 回传 -> 拒绝 409
const basePayload = {
  batchKey: resultKey,
  legalEntityCode,
  period,
  currencyCode: 'CNY',
  approvalRef: 'ERP-B10-S02-RETURN-APPROVAL',
  approvedNetAmount: calculationReceipt.totalNet,
  inputBatchKey: calculationReceipt.inputBatchKey,
  inputSourceSha256: calculationReceipt.inputSourceSha256,
  lines: calculationReceipt.lines.map(l => ({ employeeNo: l.employeeNo, amount: l.grossAmount })),
}
const staleRes = await api('/api/hr/payroll-batches', {
  body: { ...basePayload, batchKey: `${scope}-STALE`, inputSourceSha256: '0'.repeat(64) },
  expected: [409],
})

// 4. 负例 B：重复员工明细 -> 拒绝 409
const dupRes = await api('/api/hr/payroll-batches', {
  body: { ...basePayload, batchKey: `${scope}-DUP`, lines: [...basePayload.lines, ...basePayload.lines] },
  expected: [409],
})

// 5. 正例：同源摘要回传并核对已批准工资批次（幂等复用原结果批次）
const imported = (await api('/api/hr/payroll-batches', { body: basePayload })).data
assert.equal(imported.batchKey, resultKey)
assert.equal(imported.totalAmount, '3000.00')
assert.equal(imported.approvedNetAmount, '3000.00')
assert.equal(imported.inputSourceSha256, sealed.summary.sourceSha256)

// 6. Grafana 流量核对
const grafanaAuth = 'Basic ' + Buffer.from(process.env.GRAFANA_PILOT_USER + ':' + process.env.GRAFANA_PILOT_PASSWORD).toString('base64')
async function prometheus(query) {
  const url = 'http://grafana:3000/api/datasources/proxy/uid/omni-prometheus/api/v1/query?query=' + encodeURIComponent(query)
  const response = await fetch(url, { headers: { Authorization: grafanaAuth }, signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok)
  return (await response.json()).data.result
}
let monitoring
for (const end = Date.now() + 60000; Date.now() < end; await delay(2500)) {
  const [up, calls] = await Promise.all([
    prometheus('up{instance=~"omni-hr:[0-9]+"}'),
    prometheus('sum(http_server_requests_seconds_count{uri="/api/hr/payroll-batches"})'),
  ])
  if (up.length === 1 && up[0].value[1] === '1' && calls.length > 0 && Number(calls[0].value[1]) > 0) {
    monitoring = { up, batchCalls: calls[0].value[1] }
    break
  }
}
assert.ok(monitoring, 'Grafana 未采集到模拟薪资回传流量')

const proof = {
  simulationMode: 'SIMULATED',
  simulator,
  scope,
  stamp,
  inputBatchKey: sealed.batchKey,
  inputSourceSha256: sealed.summary.sourceSha256,
  resultBatchId: imported.id,
  resultBatchKey: imported.batchKey,
  status: imported.status,
  totalAmount: imported.totalAmount,
  approvedNetAmount: imported.approvedNetAmount,
  negatives: { staleShaCode: staleRes.code, duplicateEmployeeCode: dupRes.code },
  monitoring,
  requestsCount: requests.length,
}
writeFileSync(`${evidenceDir}/sim-payroll-proof-${stamp}.json`, JSON.stringify(proof, null, 2) + '\n', { mode: 0o600 })
console.log('模拟外部薪资平台联验通过 (SIMULATED)', JSON.stringify({
  simulator,
  resultBatchId: imported.id,
  totalAmount: imported.totalAmount,
  approvedNetAmount: imported.approvedNetAmount,
  negatives: proof.negatives,
}))
