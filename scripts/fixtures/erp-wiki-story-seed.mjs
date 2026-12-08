/**
 * ERP-WIKI-2026 统一实景业务剧本数据验证与种子脚本（WP-WIKI-02-S01）。
 * 仅在本地 Docker 容器内运行，通过真实 REST API 验证并准备全部 7 个 ERP 模块的真实演示数据，
 * 输出脱敏后的 story-manifest.json 供后续 Playwright 四语截图与 Wiki 正文引用。
 */
import assert from 'node:assert/strict'
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { dirname } from 'node:path'

assert.ok(existsSync('/.dockerenv'), 'erp-wiki-story-seed.mjs 必须在 Docker 容器内运行')

const BASE_URL = process.env.BASE_URL || 'http://omni-frontend:3000'
const TOKEN_PATH = process.env.TOKEN_PATH || '/evidence/token.json'
const STORY_OUT = process.env.STORY_OUT || '/evidence/story-manifest.json'

function extractToken(raw) {
  const parsed = JSON.parse(raw)
  if (typeof parsed === 'string' && parsed.split('.').length === 3) return parsed
  for (const key of ['accessToken', 'token', 'adminToken', 'pilot', 'jwt']) {
    if (typeof parsed[key] === 'string' && parsed[key].split('.').length === 3) return parsed[key]
  }
  for (const val of Object.values(parsed)) {
    if (typeof val === 'string' && val.split('.').length === 3) return val
    if (val && typeof val === 'object') {
      for (const inner of Object.values(val)) {
        if (typeof inner === 'string' && inner.split('.').length === 3) return inner
      }
    }
  }
  throw new Error('无法从 TOKEN_PATH 解析 JWT 令牌')
}

const TOKEN = extractToken(readFileSync(TOKEN_PATH, 'utf8'))

async function api(path, options = {}) {
  const { method = 'GET', body, allowError = false } = options
  const res = await fetch(`${BASE_URL}${path}`, {
    method,
    headers: {
      Authorization: `Bearer ${TOKEN}`,
      ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}),
    },
    body: body !== undefined ? JSON.stringify(body) : undefined,
    signal: AbortSignal.timeout(25000),
  })
  const text = await res.text()
  let json = null
  try {
    json = JSON.parse(text)
  } catch {
    json = { code: res.status, message: text.slice(0, 200) }
  }
  if (!allowError && (res.status >= 400 || (json && json.code !== 200))) {
    throw new Error(`${method} ${path} failed: HTTP ${res.status} code=${json?.code} msg=${json?.message}`)
  }
  return { http: res.status, code: json?.code, data: json?.data, message: json?.message }
}

const story = {
  generatedAt: new Date().toISOString(),
  baseUrl: BASE_URL,
  legalEntityCode: 'LE-PILOT-01',
  domains: {},
}

// 1. Master Data & Reference Data Governance
const legalEntities = (await api('/api/master/legal-entities/list?page=1&size=20')).data
const skus = (await api('/api/master/skus/list?page=1&size=20')).data
let wikiSku = (skus.records ?? []).find((s) => s.skuCode === 'SKU-WIKI-001')
if (!wikiSku) {
  const created = await api('/api/master/skus', {
    method: 'POST',
    body: {
      skuCode: 'SKU-WIKI-001',
      skuName: '智造精密传感模块',
      baseUnit: 'EA',
      categoryCode: 'RAW_MATERIAL',
    },
    allowError: true,
  })
  wikiSku = created.data ?? (skus.records ?? [])[0]
}
const partners = (await api('/api/master/partners/list?page=1&size=20')).data
const importRes = await api('/api/master/source-mappings/import', {
  method: 'POST',
  body: {
    records: [
      {
        sourceDomain: 'PROCUREMENT',
        sourceType: 'MATERIAL',
        sourceId: 'WIKI-MAT-001',
        sourceCode: 'SKU-WIKI-001',
        sourceName: '智造精密传感模块',
        unit: 'EA',
      },
    ],
  },
  allowError: true,
})
const reviews = (await api('/api/master/source-mappings/reviews')).data

// Warehouse & Locations (WP-MDM-05 new endpoints return List<WarehouseView>)
let warehouses = (await api('/api/inventory/warehouses')).data ?? []
let wikiWh = warehouses.find((w) => w.warehouseCode === 'WH-WIKI-01')
if (!wikiWh) {
  const createdWh = await api('/api/inventory/warehouses', {
    method: 'POST',
    body: {
      warehouseCode: 'WH-WIKI-01',
      warehouseName: '智造华东主仓',
      legalEntityCode: 'LE-PILOT-01',
    },
    allowError: true,
  })
  wikiWh = createdWh.data
  warehouses = (await api('/api/inventory/warehouses')).data ?? []
}
let wikiLocations = []
if (wikiWh?.id) {
  wikiLocations = (await api(`/api/inventory/warehouses/${wikiWh.id}/locations`)).data ?? []
  if (!wikiLocations.some((l) => l.locationCode === 'LOC-A01')) {
    await api(`/api/inventory/warehouses/${wikiWh.id}/locations`, {
      method: 'POST',
      body: { locationCode: 'LOC-A01', locationName: '精密成品区' },
      allowError: true,
    })
  }
  if (!wikiLocations.some((l) => l.locationCode === 'LOC-QC1')) {
    await api(`/api/inventory/warehouses/${wikiWh.id}/locations`, {
      method: 'POST',
      body: { locationCode: 'LOC-QC1', locationName: '入库待检区' },
      allowError: true,
    })
  }
  wikiLocations = (await api(`/api/inventory/warehouses/${wikiWh.id}/locations`)).data ?? []
}

// Finance Accounts, Exchange Rates, Tax Configs (WP-MDM-05 new endpoints return List<AccountView>)
let accounts = (await api('/api/finance/accounts')).data ?? []
if (!accounts.some((a) => a.accountCode === '1405.WIKI')) {
  await api('/api/finance/accounts', {
    method: 'POST',
    body: { accountCode: '1405.WIKI', accountName: '智造产成品', accountType: 'ASSET' },
    allowError: true,
  })
  accounts = (await api('/api/finance/accounts')).data ?? []
}
const books = (await api('/api/finance/multibook/books')).data ?? []
const defaultLedger = books[0]?.ledgerCode || undefined
await api('/api/finance/multibook/rates', {
  method: 'POST',
  body: {
    ledgerCode: defaultLedger,
    fromCurrency: 'USD',
    toCurrency: 'CNY',
    rateDate: '2026-12-07',
    rateValue: '7.245000',
  },
  allowError: true,
})
const rates = (await api('/api/finance/multibook/rates')).data ?? []
let taxConfigs = (await api('/api/finance/tax/configurations')).data ?? []
if (taxConfigs.length === 0) {
  await api('/api/finance/tax/configurations', {
    method: 'POST',
    body: {
      legalEntityCode: 'LE-PILOT-01',
      currencyCode: 'CNY',
      direction: 'SALE',
      providerCode: 'TAX-CN-VAT',
      externalConfigCode: 'VAT-STD-2026',
      externalVersion: 'v1.0',
      invoiceType: 'VAT_SPECIAL',
      taxCode: 'VAT13',
      rate: '0.130000',
      effectiveFrom: '2026-01-01',
      effectiveThrough: '2026-12-31',
      approvalRef: 'APR-WIKI-TAX-2026-01',
    },
    allowError: true,
  })
  taxConfigs = (await api('/api/finance/tax/configurations')).data ?? []
}

story.domains.master = {
  legalEntityCount: legalEntities.total ?? (legalEntities.records ?? []).length,
  skuCount: skus.total ?? (skus.records ?? []).length,
  wikiSkuCode: wikiSku?.skuCode ?? null,
  partnerCount: partners.total ?? (partners.records ?? []).length,
  mappingImportStatus: importRes.code,
  reviewCount: Array.isArray(reviews) ? reviews.length : 0,
  warehouseCount: Array.isArray(warehouses) ? warehouses.length : 0,
  wikiWarehouseCode: wikiWh?.warehouseCode ?? null,
  wikiLocationCount: wikiLocations.length,
  accountCount: Array.isArray(accounts) ? accounts.length : 0,
  rateCount: rates.length,
  taxConfigCount: taxConfigs.length,
}

// 2. Inventory & Sales & Manufacturing live reads
const balanceRes = await api('/api/inventory/balances?warehouseCode=WH-PILOT-01&skuCode=SKU-PILOT-001', { allowError: true })
const stocktakesRes = await api('/api/inventory/stocktakes?warehouseCode=WH-PILOT-01&page=1&size=10', { allowError: true })
story.domains.inventory = {
  pilotBalanceHttp: balanceRes.http,
  pilotAvailableQty: balanceRes.data?.availableQty ?? null,
  stocktakeCount: stocktakesRes.data?.total ?? 0,
}

const quotesRes = await api('/api/sales/quote/list?page=1&size=10', { allowError: true })
const ordersRes = await api('/api/sales/order/list?page=1&size=10', { allowError: true })
story.domains.sales = {
  quoteCount: quotesRes.data?.total ?? 0,
  orderCount: ordersRes.data?.total ?? 0,
}

const wcRes = await api('/api/manufacturing/work-centers', { allowError: true })
const plansRes = await api('/api/manufacturing/plans', { allowError: true })
const woRes = await api('/api/manufacturing/work-orders', { allowError: true })
story.domains.manufacturing = {
  workCenterCount: Array.isArray(wcRes.data) ? wcRes.data.length : 0,
  planCount: Array.isArray(plansRes.data) ? plansRes.data.length : 0,
  workOrderCount: Array.isArray(woRes.data) ? woRes.data.length : 0,
}

// 3. Finance live reads
const vouchersRes = await api('/api/finance/voucher/list?page=1&size=10', { allowError: true })
const exceptionsRes = await api('/api/finance/posting-exception/list', { allowError: true })
const arRes = await api('/api/finance/ar/balances', { allowError: true })
const paymentsRes = await api('/api/finance/payment/list?page=1&size=10', { allowError: true })
const bankRes = await api('/api/finance/bank/batches', { allowError: true })
story.domains.finance = {
  voucherCount: vouchersRes.data?.total ?? 0,
  exceptionCount: Array.isArray(exceptionsRes.data) ? exceptionsRes.data.length : 0,
  arCount: Array.isArray(arRes.data) ? arRes.data.length : 0,
  supplierPaymentCount: paymentsRes.data?.total ?? 0,
  bankBatchCount: Array.isArray(bankRes.data) ? bankRes.data.length : 0,
}

// 4. Project & HR live reads + seed if empty
let projects = (await api('/api/project/projects', { allowError: true })).data ?? []
if (Array.isArray(projects) && projects.length === 0) {
  const createdPrj = await api('/api/project/projects', {
    method: 'POST',
    body: {
      projectCode: 'PRJ-WIKI-01',
      projectName: '智造精密产线交付项目',
      legalEntityCode: 'LE-PILOT-01',
      startDate: '2026-12-01',
      endDate: '2027-03-31',
      requestId: 'wiki-seed-prj-01',
    },
    allowError: true,
  })
  if (createdPrj.data?.id) {
    await api(`/api/project/projects/${createdPrj.data.id}/tasks`, {
      method: 'POST',
      body: { taskCode: 'TASK-01', taskName: '产线传感器联调', plannedHours: '40.00' },
      allowError: true,
    })
  }
  projects = (await api('/api/project/projects', { allowError: true })).data ?? []
}
story.domains.project = {
  projectCount: Array.isArray(projects) ? projects.length : 0,
  firstProjectCode: Array.isArray(projects) && projects[0] ? projects[0].projectCode : null,
}

let employees = (await api('/api/hr/employees', { allowError: true })).data ?? []
if (Array.isArray(employees) && employees.length === 0) {
  await api('/api/hr/employees', {
    method: 'POST',
    body: {
      employeeNo: 'EMP-WIKI-01',
      employeeName: '林工（智造工程师）',
      legalEntityCode: 'LE-PILOT-01',
      positionName: '制造工艺工程师',
      hireDate: '2026-01-15',
      baseSalary: '18000.00',
    },
    allowError: true,
  })
  employees = (await api('/api/hr/employees', { allowError: true })).data ?? []
}
story.domains.hr = {
  employeeCount: Array.isArray(employees) ? employees.length : 0,
  firstEmployeeNo: Array.isArray(employees) && employees[0] ? employees[0].employeeNo : null,
}

mkdirSync(dirname(STORY_OUT), { recursive: true })
writeFileSync(STORY_OUT, JSON.stringify(story, null, 2) + '\n')
console.log('STORY_SEED_OK', JSON.stringify(story.domains))
