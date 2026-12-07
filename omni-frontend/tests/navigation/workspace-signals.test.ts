/**
 * @module navigation/workspace-signals.test
 * @description WP-WS-03-S02 业务信号状态库真实行为测试（node:test + vm.SourceTextModule）。
 *
 * 在独立 vm 模块图中运行真实 `stores/workspaceSignals.ts`、`utils/workspace-signals.ts`、
 * `utils/jwt.ts`、`utils/errors.ts`、`vue` 与 `pinia`，验证：
 * - 无权限时不发任何 CRM summary 请求且落 unavailable；
 * - 对照组（rollout=0）不发任何请求且落 unavailable；
 * - 实验组 + 有权限时并发合并为 1 次请求、缺失字段保留 null、失败归一化不透传后端原文。
 */
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { test } from 'node:test'
import vm from 'node:vm'
import { createPinia, defineStore, setActivePinia } from 'pinia'
import ts from 'typescript'
import * as vue from 'vue'

function makeJwt(tenantId: number, userId: number): string {
  const header = Buffer.from(JSON.stringify({ alg: 'HS256', typ: 'JWT' })).toString('base64url')
  const payload = Buffer.from(JSON.stringify({ tenant_id: tenantId, sub: String(userId) })).toString('base64url')
  return `${header}.${payload}.sig`
}

interface HarnessOptions {
  token: string
  permissions: string[]
  rolloutPercent?: number
  crmSummaryImpl?: () => Promise<{ data: { data: unknown } }>
}

async function createSignalsHarness(options: HarnessOptions) {
  let crmCalls = 0
  let srmCalls = 0
  let procurementCalls = 0
  let assetCalls = 0
  const context = vm.createContext({
    Object, Array, String, Number, Boolean, Symbol, JSON, Reflect, Promise, TypeError, Error, Map, Set, Math,
    atob: globalThis.atob,
    URLSearchParams,
    console,
  })

  function synthetic(identifier: string, exportsObj: Record<string, unknown>): vm.SyntheticModule {
    const mod = new vm.SyntheticModule(
      Object.keys(exportsObj),
      function () {
        for (const [key, value] of Object.entries(exportsObj)) this.setExport(key, value)
      },
      { context, identifier },
    )
    return mod
  }

  function compileReal(relative: string, identifier: string): vm.SourceTextModule {
    const source = readFileSync(new URL(relative, import.meta.url), 'utf8')
    const transpiled = ts.transpileModule(source, {
      compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2022 },
    }).outputText
    return new vm.SourceTextModule(transpiled, { context, identifier })
  }

  const userRef = { token: options.token }
  const permRef = { permissions: options.permissions }

  const modules: Record<string, vm.Module> = {
    vue: synthetic('vue', vue as unknown as Record<string, unknown>),
    pinia: synthetic('pinia', { defineStore }),
    axios: synthetic('axios', {
      default: { isAxiosError: (err: unknown) => Boolean(err && typeof err === 'object' && ('response' in err || 'code' in err)) },
      isAxiosError: (err: unknown) => Boolean(err && typeof err === 'object' && ('response' in err || 'code' in err)),
    }),
    '@/i18n': synthetic('@/i18n', {
      default: { global: { t: (key: string) => key } },
      translate: (key: string) => key,
    }),
    '@/stores/user': synthetic('@/stores/user', { useUserStore: () => userRef }),
    '@/stores/permission': synthetic('@/stores/permission', { usePermissionStore: () => permRef }),
    '@/utils/deployment-modules': synthetic('@/utils/deployment-modules', {
      isDeploymentPermissionEnabled: () => true,
    }),
    '@/api/crm-overview': synthetic('@/api/crm-overview', {
      getCrmOverviewSummary: async () => {
        crmCalls += 1
        if (options.crmSummaryImpl) return options.crmSummaryImpl()
        return {
          data: {
            data: {
              overdueFollowupCount: 3,
              todayFollowupCount: 5,
              openOpportunityCount: 8,
            },
          },
        }
      },
    }),
    '@/api/srm-overview': synthetic('@/api/srm-overview', {
      getSrmOverviewSummary: async () => {
        srmCalls += 1
        return { data: { data: { pendingReviewCount: 2, suspendedCount: 1, totalSuppliers: 15 } } }
      },
    }),
    '@/api/procurement-overview': synthetic('@/api/procurement-overview', {
      getProcurementOverviewSummary: async () => {
        procurementCalls += 1
        return {
          data: {
            data: {
              pendingApprovalRequisitionCount: 4,
              waitingQuotationRfqCount: 2,
              draftGoodsReceiptCount: 1,
            },
          },
        }
      },
    }),
    '@/api/asset-overview': synthetic('@/api/asset-overview', {
      getAssetOverviewSummary: async () => {
        assetCalls += 1
        return { data: { data: { disposalPendingCount: 1, transferCount: 2, inStockCount: 30 } } }
      },
    }),
    '@/utils/jwt': compileReal('../../src/utils/jwt.ts', '@/utils/jwt'),
    '@/utils/error-display': compileReal('../../src/utils/error-display.ts', '@/utils/error-display'),
    '@/utils/errors': compileReal('../../src/utils/errors.ts', '@/utils/errors'),
    '@/utils/workspace-signals': compileReal('../../src/utils/workspace-signals.ts', '@/utils/workspace-signals'),
    '@/stores/workspaceSignals': compileReal('../../src/stores/workspaceSignals.ts', '@/stores/workspaceSignals'),
  }

  const linked = new Set<string>()
  async function linkAndEval(id: string): Promise<void> {
    if (linked.has(id)) return
    linked.add(id)
    const mod = modules[id]
    assert.ok(mod, `未注册模块：${id}`)
    if (mod instanceof vm.SourceTextModule) {
      await mod.link(async (specifier) => {
        const target = modules[specifier]
        assert.ok(target, `缺少依赖模块：${specifier}`)
        await linkAndEval(specifier)
        return target
      })
    }
    await mod.evaluate()
  }

  await linkAndEval('@/stores/workspaceSignals')
  setActivePinia(createPinia())
  const ns = (modules['@/stores/workspaceSignals'] as vm.SourceTextModule).namespace as {
    useWorkspaceSignalsStore: () => {
      cards: Record<string, { status: string; metrics: Array<{ id: string; value: number | null }>; display: { kind: string } | null }>
      experimentBucket: 'treatment' | 'control'
      visibleDefinitions: Array<{ id: string }>
      loadCard: (id: 'crm' | 'srm' | 'procurement' | 'asset') => Promise<void>
      setRolloutPercent: (p: number) => void
    }
  }
  const store = ns.useWorkspaceSignalsStore()
  if (options.rolloutPercent !== undefined) store.setRolloutPercent(options.rolloutPercent)
  return {
    store,
    getCrmCalls: () => crmCalls,
    getSrmCalls: () => srmCalls,
    getProcurementCalls: () => procurementCalls,
    getAssetCalls: () => assetCalls,
  }
}

test('无 crm:overview:list 权限时不发任何 CRM 请求并落 unavailable', async () => {
  const h = await createSignalsHarness({
    token: makeJwt(1, 100),
    permissions: ['workflow'],
    rolloutPercent: 100,
  })
  assert.equal(h.store.visibleDefinitions.length, 0)
  await h.store.loadCard('crm')
  assert.equal(h.store.cards.crm.status, 'unavailable')
  assert.equal(h.getCrmCalls(), 0)
})

test('同期 A/B 对照组（rollout=0）不展示 CRM 卡且不发请求', async () => {
  const h = await createSignalsHarness({
    token: makeJwt(1, 100),
    permissions: ['crm:overview:list'],
    rolloutPercent: 0,
  })
  assert.equal(h.store.experimentBucket, 'control')
  assert.equal(h.store.visibleDefinitions.length, 0)
  await h.store.loadCard('crm')
  assert.equal(h.store.cards.crm.status, 'unavailable')
  assert.equal(h.getCrmCalls(), 0)
})

test('实验组且持权时并发去重只发 1 次请求，缺失字段保留 null 不补 0', async () => {
  const h = await createSignalsHarness({
    token: makeJwt(1, 100),
    permissions: ['crm:overview:list'],
    rolloutPercent: 100,
    crmSummaryImpl: async () => ({
      data: { data: { overdueFollowupCount: 2, todayFollowupCount: undefined, openOpportunityCount: 4 } },
    }),
  })
  assert.equal(h.store.experimentBucket, 'treatment')
  assert.equal(h.store.visibleDefinitions.length, 1)
  await Promise.all([h.store.loadCard('crm'), h.store.loadCard('crm')])
  assert.equal(h.getCrmCalls(), 1)
  assert.equal(h.store.cards.crm.status, 'loaded')
  assert.deepEqual(
    JSON.parse(JSON.stringify(h.store.cards.crm.metrics.map((m) => [m.id, m.value]))),
    [
      ['overdueFollowupCount', 2],
      ['todayFollowupCount', null],
      ['openOpportunityCount', 4],
    ],
  )
})

test('接口 403/失败时落 failed 并返回归一化错误描述符', async () => {
  const h = await createSignalsHarness({
    token: makeJwt(1, 100),
    permissions: ['crm:overview:list'],
    rolloutPercent: 100,
    crmSummaryImpl: async () => {
      throw { response: { status: 403, data: { code: 403, message: 'INTERNAL_SECRET_SQL' } } }
    },
  })
  await h.store.loadCard('crm')
  assert.equal(h.store.cards.crm.status, 'failed')
  assert.equal(h.store.cards.crm.display?.kind, 'permissionDenied')
})

test('单模块权限隔离：仅持 procurement:overview:list 账号只调采购接口，其余 3 模块零请求', async () => {
  const h = await createSignalsHarness({
    token: makeJwt(1, 200),
    permissions: ['procurement:overview:list'],
    rolloutPercent: 100,
  })
  assert.deepEqual(JSON.parse(JSON.stringify(h.store.visibleDefinitions.map((d) => d.id))), ['procurement'])
  await Promise.all([
    h.store.loadCard('crm'),
    h.store.loadCard('srm'),
    h.store.loadCard('procurement'),
    h.store.loadCard('asset'),
  ])
  assert.equal(h.getProcurementCalls(), 1)
  assert.equal(h.getCrmCalls(), 0)
  assert.equal(h.getSrmCalls(), 0)
  assert.equal(h.getAssetCalls(), 0)
  assert.equal(h.store.cards.procurement.status, 'loaded')
  assert.equal(h.store.cards.crm.status, 'unavailable')
  assert.equal(h.store.cards.srm.status, 'unavailable')
  assert.equal(h.store.cards.asset.status, 'unavailable')
})
