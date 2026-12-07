import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { existsSync, readFileSync, renameSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

const scope = 'ERP-B11-S02-ASSET-OPENING'
const directory = '/evidence/v1.0/WP-B11/S02/business'
const sourceSystem = 'ERP-ASSET-OPENING-PILOT'
const openingDate = '2026-11-01'
const origin = 'http://omni-frontend:3000'
const asset = '/api/asset/asset'
const finance = '/api/finance/fixed-assets'
const tokenPath = process.env.ERP_REPAIR_API_TOKEN
const legalEntityId = process.env.ERP_ASSET_OPENING_LEGAL_ID
const internalToken = process.env.ERP_ASSET_OPENING_INTERNAL_TOKEN
assert.ok(existsSync('/.dockerenv') && process.env.ERP_REPAIR_SCOPE === scope && internalToken)
assert.match(tokenPath ?? '', /^\/run\/erp-repair\/pilots\/tokens-[0-9-]+\.json$/)
assert.match(legalEntityId ?? '', /^[1-9][0-9]*$/)
const tokens = JSON.parse(readFileSync(tokenPath, 'utf8'))
const stamp = tokenPath.split('/').at(-1).slice(7, -5)
const proof = { scope, requests: [] }
const checkpoint = `${directory}/asset-opening-checkpoint.json`
const state = existsSync(checkpoint) ? JSON.parse(readFileSync(checkpoint, 'utf8')) : {}

function save() {
  writeFileSync(checkpoint + '.next', JSON.stringify(state) + '\n', { mode: 0o600 })
  renameSync(checkpoint + '.next', checkpoint)
}

async function api(path, { method, body, actor = 'pilot', code = 200, httpCode } = {}) {
  assert.ok(tokens[actor])
  method ??= body === undefined ? 'GET' : 'POST'
  const trace = randomBytes(16).toString('hex')
  const response = await fetch(origin + path, { method, headers: {
    Authorization: 'Bearer ' + tokens[actor],
    ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    traceparent: `00-${trace}-${randomBytes(8).toString('hex')}-01`,
  }, body: body === undefined ? undefined : JSON.stringify(body), signal: AbortSignal.timeout(30000) })
  const result = await response.json().catch(() => ({ code: response.status }))
  proof.requests.push({ path, method, actor, status: response.status, code: result.code,
    trace: response.headers.get('x-trace-id') ?? trace })
  if (httpCode !== undefined) assert.equal(response.status, httpCode)
  assert.equal(result.code, code, `${method} ${path}: ${result.code} ${result.message ?? ''}`)
  return result.data
}

async function importCards() {
  const admin = (await api('/api/auth/user/list?page=1&size=100')).records.find(row => row.username === 'admin')
  assert.ok(admin?.id && admin.primaryUnitId)
  const baseCard = { name: '资产期初待折旧设备', categoryCode: 'LAPTOP', currencyCode: 'CNY', purchaseAmount: '1200.00',
    purchaseDate: '2025-10-25', locationCode: 'B11-FIXTURE', ownerUserId: admin.id, ownerUnitId: admin.primaryUnitId }
  const inputA = { legalEntityId, openingDate, sourceSystem, sourceCardId: 'LEGACY-ASSET-A', sourceCardNo: 'OLD-ASSET-003',
    legacyRef: 'LEGACY-ASSET-REGISTER/3', status: 'IN_STOCK', asset: baseCard }
  const inputB = { ...inputA, sourceCardId: 'LEGACY-ASSET-B', sourceCardNo: 'OLD-ASSET-004',
    legacyRef: 'LEGACY-ASSET-REGISTER/4', status: 'IN_USE', currentUserId: admin.id, currentUnitId: admin.primaryUnitId,
    allocatedTime: '2022-05-02 09:00:00',
    asset: { ...baseCard, name: '资产期初已提足设备', purchaseDate: '2022-03-07', purchaseAmount: '220.00' } }

  await api(asset + '/opening', { body: inputA, actor: 'reader', code: 403, httpCode: 403 })
  await api(asset + '/opening', { body: { ...inputA, asset: { ...inputA.asset, currencyCode: 'USD' } }, code: 409 })
  const a = await api(asset + '/opening', { body: inputA })
  state.firstAssetTrace ??= state.assetTrace ?? proof.requests.at(-1).trace
  state.assetTrace = proof.requests.at(-1).trace
  save()
  await api(asset + '/opening', { body: { ...inputB, currentUnitId: null }, code: 409 })
  const b = await api(asset + '/opening', { body: inputB })
  assert.deepEqual([a.status, b.status, String(b.currentUserId)], ['IN_STOCK', 'IN_USE', String(admin.id)])
  for (const [card, input] of [[a, inputA], [b, inputB]]) {
    assert.deepEqual([card.openingDate, card.openingLegalEntityCode, card.openingSourceCardNo, card.openingLegacyRef,
      card.purchaseAmount, card.sourceGrId ?? null],
    [openingDate, 'LE-PILOT-01', input.sourceCardNo, input.legacyRef, input.asset.purchaseAmount, null])
  }
  const storedCard = await api(`${asset}/${a.id}`)
  const replay = await api(asset + '/opening', { body: { ...inputA, asset: { ...inputA.asset, purchaseAmount: '1200' } } })
  assert.deepEqual(replay, storedCard)
  await api(asset + '/opening', { body: { ...inputA, legacyRef: 'UNAPPROVED' }, code: 409 })
  await api(`${asset}/${a.id}?version=${a.version}`, { method: 'DELETE', code: 409 })
  const { locationCode, ...update } = inputA.asset
  await api(`${asset}/${a.id}`, { method: 'PUT', body: { ...update, version: a.version, purchaseAmount: '1200.01' }, code: 409 })

  const internal = `http://omni-asset:8080/api/internal/asset/opening-cards/${a.id}?tenantId=1`
  const response = await fetch(internal, { headers: { 'X-Tenant-Id': '2', 'X-Internal-Token': internalToken },
    signal: AbortSignal.timeout(15000) })
  const mismatch = await response.json()
  proof.requests.push({ path: new URL(internal).pathname, method: 'GET', actor: 'internal',
    status: response.status, code: mismatch.code })
  assert.equal(mismatch.code, 403)
  return [a, b]
}

async function importFinance(a, b) {
  const gl = await api('/api/finance/opening/import', { body: { batchKey: scope, openingDate, memo: '隔离试点固定资产开账',
    lines: [{ accountCode: '1601', debit: '1420.00' }, { accountCode: '1602', credit: '620.00' },
      { accountCode: '4001', credit: '800.00' }] } })
  const base = { accumulatedImpairment: '0', legacyThroughPeriod: '2026-10', depreciationPolicyRef: 'PILOT-ASSET-SL-v1' }
  const rowA = { ...base, assetId: a.id, originalCost: '1200.00', accumulatedDepreciation: '420.00', residualValue: '60.00',
    netValue: '780.00', usefulLifeMonths: 24, remainingMonths: 12, legacyCapitalizedDate: '2025-10-25',
    depreciationStartDate: '2025-11-01', legacyDepreciationRef: 'LEGACY-DEPRECIATION/3' }
  const rowB = { ...base, assetId: b.id, originalCost: '220.00', accumulatedDepreciation: '200.00', residualValue: '20.00',
    netValue: '20.00', usefulLifeMonths: 48, remainingMonths: 0, legacyCapitalizedDate: '2022-03-07',
    depreciationStartDate: '2022-04-01', legacyDepreciationRef: 'LEGACY-DEPRECIATION/4' }
  const input = { batchKey: scope, assets: [rowA, rowB] }
  const receiptPath = `${finance}/opening?batchKey=${scope}`
  const before = await api(receiptPath)
  await api(receiptPath, { actor: 'reader', code: 403, httpCode: 403 })
  await api(finance + '/opening', { body: input, actor: 'reader', code: 403, httpCode: 403 })
  if (before.status === 'PENDING') {
    assert.equal((await api(finance + '/reconciliation')).balanced, false)
    await api(finance + '/opening', { body: { ...input, assets: [rowA, { ...rowB, netValue: '20.01' }] }, code: 409 })
    await api(finance + '/opening', { body: { ...input, assets: [rowA, { ...rowB,
      accumulatedDepreciation: '199.99', netValue: '20.01', residualValue: '20.01' }] }, code: 409 })
    await api(finance + '/opening', { body: { ...input, assets: [rowA, { ...rowB, accumulatedImpairment: '0.01' }] }, code: 409 })
    await api(finance + '/opening', { body: { ...input, assets: [{ ...rowA, legacyThroughPeriod: '2026-11' }, rowB] }, code: 409 })
    await api(finance + '/opening', { body: { ...input, assets: [rowA, { ...rowB, assetId: '99999999' }] }, code: 409 })
    assert.deepEqual(await api(receiptPath), before)
    assert.ok(!(await api(finance)).some(row => row.assetRefId === a.id || row.assetRefId === b.id))
    state.failedImportPreservesOpening = true
    save()
  }
  const result = await api(finance + '/opening', { body: input })
  if (!state.financeTrace) {
    state.financeTrace = proof.requests.at(-1).trace
    save()
  }
  assert.deepEqual([result.status, result.openingVoucherId, result.originalCost, result.accumulatedDepreciation, result.netValue],
    ['MATCHED', gl.voucherId, '1420.00', '620.00', '800.00'])
  assert.deepEqual(result.assets.map(row => [row.assetId, row.sourceCardNo, row.remainingMonths,
    row.firstDepreciationPeriod ?? null]), [[a.id, 'OLD-ASSET-003', 12, '2026-11'], [b.id, 'OLD-ASSET-004', 0, null]])
  assert.deepEqual(await api(receiptPath), result)
  assert.deepEqual(await api(finance + '/opening', { body: { ...input, assets: [rowB, { ...rowA, originalCost: '1200' }] } }), result)
  await api(finance + '/opening', { body: { ...input, assets: [{ ...rowA, legacyDepreciationRef: 'ALTERED' }, rowB] }, code: 409 })
  await api(`/api/finance/voucher/${gl.voucherId}/reverse`, {
    body: { actionId: scope + '-REVERSE', reason: '隔离验收核对原凭证的资产依赖' }, code: 409,
  })
  await api(finance + '/capitalize', { body: { sourceActionId: scope + '-CAP', sourceType: 'DIRECT', assetRefId: a.id,
    assetNo: a.assetNo, assetName: a.name, originalCost: '1200.00', residualValue: '60.00', usefulLifeMonths: 24,
    startDate: openingDate, creditAccountCode: '1002' }, code: 409 })
  await api(finance + '/disposals', { body: { disposalActionId: scope + '-OLD-DISPOSAL', fixedAssetId: result.assets[0].fixedAssetId,
    proceeds: '0', disposalDate: '2026-10-31' }, code: 409 })
  return result
}

async function depreciation(opening) {
  const references = opening.assets.map(row => row.fixedAssetId)
  const list = async () => (await api(finance + '/depreciation/plans')).filter(row => references.includes(row.fixedAssetId))
  const plans = await list()
  assert.deepEqual([plans.length, plans[0].periodCode, plans.at(-1).periodCode], [12, '2026-11', '2027-10'])
  assert.ok(plans.every(row => row.fixedAssetId === opening.assets[0].fixedAssetId && row.amount === '60.00'))
  const before = await api(finance + '/reconciliation')
  assert.equal(before.balanced, true)
  if (plans[0].status === 'PLANNED') {
    assert.deepEqual([before.glOriginalCost, before.subledgerOriginalCost,
      before.glAccumulatedDepreciation, before.subledgerAccumulatedDepreciation], ['1420.00', '1420.00', '620.00', '620.00'])
    proof.beforeDepreciation = before
  }
  const old = await api(finance + '/depreciation/post', { body: { periodCode: '2026-10' } })
  assert.deepEqual([old.posted, old.totalAmount], [0, '0.00'])
  const current = await api(finance + '/depreciation/post', { body: { periodCode: '2026-11' } })
  assert.deepEqual([current.posted, current.totalAmount], plans[0].status === 'PLANNED' ? [1, '60.00'] : [0, '0.00'])
  const replay = await api(finance + '/depreciation/post', { body: { periodCode: '2026-11' } })
  assert.deepEqual([replay.posted, replay.totalAmount], [0, '0.00'])
  const updated = await list()
  assert.equal(updated[0].status, 'POSTED')
  assert.ok(updated[0].voucherId)
  assert.equal(updated.filter(row => row.status === 'POSTED').length, 1)
  const active = (await api(finance)).filter(row => references.includes(row.id))
  assert.deepEqual(active.map(row => [row.netValue, row.openingDate, row.voucherId]), [
    ['720.00', openingDate, opening.openingVoucherId], ['20.00', openingDate, opening.openingVoucherId],
  ])
  const after = await api(finance + '/reconciliation')
  assert.deepEqual([after.glOriginalCost, after.subledgerOriginalCost, after.glAccumulatedDepreciation,
    after.subledgerAccumulatedDepreciation, after.balanced], ['1420.00', '1420.00', '680.00', '680.00', true])
  return { after, plans: updated, active, voucherId: updated[0].voucherId }
}

async function monitoring() {
  const url = 'http://grafana:3000/api/datasources/proxy/uid/omni-prometheus/api/v1/query?query='
  const authorization = 'Basic ' + Buffer.from(`${process.env.GRAFANA_PILOT_USER}:${process.env.GRAFANA_PILOT_PASSWORD}`).toString('base64')
  async function series(query) {
    const response = await fetch(url + encodeURIComponent(query), { headers: { authorization }, signal: AbortSignal.timeout(15000) })
    assert.ok(response.ok, 'Grafana HTTP ' + response.status)
    return (await response.json()).data.result
  }
  async function traced(id) {
    assert.match(id ?? '', /^[0-9a-f]{32}$/)
    const response = await fetch('http://tempo:3200/api/traces/' + id, { signal: AbortSignal.timeout(15000) })
    const data = response.ok ? await response.json() : {}
    return [...new Set((data.batches ?? data.resourceSpans ?? []).flatMap(row => (row.resource?.attributes ?? [])
      .filter(item => item.key === 'service.name').map(item => item.value.stringValue)))].sort()
  }
  const deadline = Date.now() + 110000
  let result
  do {
    const [up, traffic, assetTrace, financeTrace] = await Promise.all([
      series('up{job="omni-platform",instance=~"omni-(asset|finance|master|auth):[0-9]+"}'),
      series('sum by (instance,uri) (http_server_requests_seconds_count{job="omni-platform",method="POST",status="200",uri=~"/api/asset/asset/opening|/api/finance/fixed-assets/opening"})'),
      traced(state.assetTrace), traced(state.financeTrace),
    ])
    result = { up, traffic, assetTrace, financeTrace, firstAssetTraceId: state.firstAssetTrace,
      assetTraceId: state.assetTrace, financeTraceId: state.financeTrace }
    if (up.filter(row => Number(row.value[1]) === 1).length === 4 && traffic.filter(row => Number(row.value[1]) > 0).length === 2
      && ['omni-gateway', 'omni-asset', 'omni-master'].every(name => assetTrace.includes(name))
      && ['omni-gateway', 'omni-finance', 'omni-asset', 'omni-master'].every(name => financeTrace.includes(name))) return result
    await delay(2500)
  } while (Date.now() < deadline)
  assert.fail('固定资产期初监控未就绪 ' + JSON.stringify(result))
}

try {
  proof.cards = await importCards()
  proof.opening = await importFinance(...proof.cards)
  assert.equal(state.failedImportPreservesOpening, true)
  proof.depreciation = await depreciation(proof.opening)
  proof.monitoring = await monitoring()
  proof.passed = true
  console.log('两张旧资产卡、原总账期初、切换后折旧及子账余额已核对')
} finally {
  writeFileSync(`${directory}/asset-opening-${stamp}.json`, JSON.stringify(proof, null, 2) + '\n', { mode: 0o600 })
}
