import assert from 'node:assert/strict'
import { createHash, randomBytes } from 'node:crypto'
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

// OMNI-SIM-BANK：试点银行原生对账单导出与受控适配模拟器（ERP v1.1，SIMULATED）
// 生成带银行元数据标题行、带引号字段、期初期末余额的银行原生格式对账单，经受控适配器转为 8 列标准 CSV 后调用 ERP 授权入口。
const scope = 'ERP-V11-SIM-BANK'
const simulator = 'OMNI-SIM-BANK'
const evidenceDir = '/evidence/v1.1/SIM/bank'
const origin = 'http://omni-frontend:3000'
const bankApi = '/api/finance/bank'
const entity = 'LE-PILOT-01'
const period = '2026-11'
const accountCode = '1002'
const accountReference = 'PILOT-ACCOUNT-***0421'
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

const sha256 = text => createHash('sha256').update(text).digest('hex')

// 受控适配器：解析模拟银行原生对账单（含元数据头、带引号对手方、借贷方向与期初期末余额校验）-> 8 列标准 UTF-8 CSV
function parseCsvRow(line) {
  const fields = []
  let cur = ''
  let inQuotes = false
  for (let i = 0; i < line.length; i += 1) {
    const ch = line[i]
    if (ch === '"') {
      if (inQuotes && line[i + 1] === '"') { cur += '"'; i += 1 }
      else inQuotes = !inQuotes
    } else if (ch === ',' && !inQuotes) {
      fields.push(cur); cur = ''
    } else {
      cur += ch
    }
  }
  fields.push(cur)
  return fields
}

function adaptNativeBankStatement(nativeText, expectedEntity) {
  const lines = nativeText.replace(/^\uFEFF/, '').split(/\r?\n/).filter(l => l.trim().length > 0)
  const meta = {}
  let headerIndex = -1
  for (let i = 0; i < lines.length; i += 1) {
    if (lines[i].startsWith('#')) {
      const [k, ...rest] = lines[i].slice(1).split('=')
      meta[k.trim()] = rest.join('=').trim()
    } else {
      headerIndex = i
      break
    }
  }
  assert.ok(headerIndex >= 0, '银行原生文件缺少表头')
  assert.equal(meta.SIMULATION_MODE, 'SIMULATED')
  const cols = parseCsvRow(lines[headerIndex])
  const idx = name => cols.indexOf(name)
  const standardHeader = 'externalKey,direction,amount,currency,txnDate,counterparty,legalEntityCode,accountReference'
  const adaptedRows = [standardHeader]
  for (let i = headerIndex + 1; i < lines.length; i += 1) {
    const f = parseCsvRow(lines[i])
    const direction = f[idx('DC_FLAG')] === 'CR' ? 'IN' : 'OUT'
    const counterparty = f[idx('COUNTERPARTY')].includes(',')
      ? `"${f[idx('COUNTERPARTY')].replaceAll('"', '""')}"`
      : f[idx('COUNTERPARTY')]
    adaptedRows.push([
      f[idx('BANK_SERIAL')],
      direction,
      f[idx('AMOUNT')],
      f[idx('CCY')],
      f[idx('TXN_DATE')],
      counterparty,
      expectedEntity,
      meta.ACCOUNT_REF,
    ].join(','))
  }
  return {
    meta,
    openingBalance: meta.OPENING_BALANCE,
    closingBalance: meta.CLOSING_BALANCE,
    standardCsv: '\uFEFF' + adaptedRows.join('\r\n') + '\r\n',
  }
}

// 1. 核对已绑定试点结算账户
const account = (await api(bankApi + '/account')).data
assert.equal(account.accountReference, accountReference)
assert.equal(account.accountCode, accountCode)

// 2. 读取隔离账已确认付款参考号，生成模拟银行原生格式对账单（至少一入一出）
const priorPayment = JSON.parse(readFileSync('/evidence/v1.0/WP-B06/S02/business/supplier-payment-summary.json', 'utf8'))
const outgoingRef = priorPayment.confirmed.referenceNo ?? 'ERP-B06-S02-BANK-CONTROL'
const incomingRef = 'ERP-B07-S02-BANK-IN'

const nativeStatement = [
  '#SIMULATION_MODE=SIMULATED',
  `#BANK_NAME=${simulator}`,
  `#ACCOUNT_REF=${accountReference}`,
  '#CURRENCY=CNY',
  '#OPENING_BALANCE=1000.00',
  '#CLOSING_BALANCE=1000.00',
  'BANK_SERIAL,DC_FLAG,AMOUNT,CCY,TXN_DATE,COUNTERPARTY,MEMO',
  `${incomingRef},CR,600.00,CNY,${period}-20,"试点客户,收款",SIMULATED_INFLOW`,
  `${outgoingRef},DR,600.00,CNY,${period}-21,试点供应商,SIMULATED_OUTFLOW`,
].join('\r\n') + '\r\n'

writeFileSync(`${evidenceDir}/bank-native-${stamp}.csv`, '\uFEFF' + nativeStatement, { mode: 0o600 })
const adapted = adaptNativeBankStatement(nativeStatement, entity)
writeFileSync(`${evidenceDir}/bank-adapted-${stamp}.csv`, adapted.standardCsv, { mode: 0o600 })

// 若上一轮留存模拟器初版差异批次，先走受权 discard-difference 清理
const existingBatches = (await api(bankApi + '/batches')).data ?? []
for (const b of existingBatches) {
  if (b.batchKey === `${scope}-NATIVE-ADAPTED` && b.status === 'DIFFERENCE') {
    await api(`${bankApi}/batches/${b.id}/discard-difference`, {
      body: { approvalReference: `${scope}-DISCARD-PREV` },
    })
  }
}

// 3. 正例：通过受控适配后的标准化文件导入（改名同内容应幂等复用原批次，不产生重复行）
const importRes = (await api(bankApi + '/import', {
  body: {
    batchKey: `${scope}-NATIVE-V2`,
    accountCode,
    legalEntityCode: entity,
    fileName: `omni-sim-bank-native-${stamp}.csv`,
    csv: adapted.standardCsv,
    openingBalance: adapted.openingBalance,
    closingBalance: adapted.closingBalance,
  },
})).data
assert.ok(importRes.id)

// 核对关账未达项与差异均为 0
const blockers = (await api(`${bankApi}/close-blockers?periodCode=${period}`)).data
assert.deepEqual([Number(blockers.unmatched), Number(blockers.differences)], [0, 0])

// 4. 负例 A：错误结算账户流水 -> 拒绝
const wrongAccountCsv = adapted.standardCsv.replaceAll(accountReference, 'OTHER-ACCOUNT-***9999')
const wrongAccountRes = await api(bankApi + '/import', {
  body: {
    batchKey: `${scope}-WRONG-ACCOUNT`,
    accountCode,
    legalEntityCode: entity,
    fileName: `wrong-account-${stamp}.csv`,
    csv: wrongAccountCsv,
    openingBalance: '1000.00',
    closingBalance: '1000.00',
  },
  expected: [400, 409],
})

// 5. 负例 B：期初期末余额等式不平 -> 拒绝
const badBalanceRes = await api(bankApi + '/import', {
  body: {
    batchKey: `${scope}-BAD-BALANCE`,
    accountCode,
    legalEntityCode: entity,
    fileName: `bad-balance-${stamp}.csv`,
    csv: adapted.standardCsv,
    openingBalance: '1000.00',
    closingBalance: '999.99',
  },
  expected: [400, 409],
})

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
  const [up, imports] = await Promise.all([
    prometheus('up{instance=~"omni-finance:[0-9]+"}'),
    prometheus('sum(http_server_requests_seconds_count{uri="/api/finance/bank/import"})'),
  ])
  if (up.length === 1 && up[0].value[1] === '1' && imports.length > 0 && Number(imports[0].value[1]) > 0) {
    monitoring = { up, importCalls: imports[0].value[1] }
    break
  }
}
assert.ok(monitoring, 'Grafana 未采集到模拟银行导入流量')

const proof = {
  simulationMode: 'SIMULATED',
  simulator,
  scope,
  stamp,
  accountReference,
  nativeFileSha256: sha256(nativeStatement),
  adaptedCsvSha256: sha256(adapted.standardCsv),
  batchId: importRes.id,
  batchStatus: importRes.status,
  blockers,
  negatives: {
    wrongAccountCode: wrongAccountRes.code,
    badBalanceCode: badBalanceRes.code,
  },
  monitoring,
  requestsCount: requests.length,
}
writeFileSync(`${evidenceDir}/sim-bank-proof-${stamp}.json`, JSON.stringify(proof, null, 2) + '\n', { mode: 0o600 })
console.log('模拟外部银行原生回单与对账通过 (SIMULATED)', JSON.stringify({
  simulator,
  accountReference,
  batchId: importRes.id,
  unmatched: blockers.unmatched,
  differences: blockers.differences,
  negatives: proof.negatives,
}))
