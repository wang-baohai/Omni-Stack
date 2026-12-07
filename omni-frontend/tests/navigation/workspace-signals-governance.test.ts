/**
 * @module navigation/workspace-signals-governance.test
 * @description WP-WS-01-S02 工作台业务信号卡治理门禁单测（node:test，零新依赖）。
 *
 * 强制校验：
 * - A3 唯一容量上限：WORKSPACE_SIGNAL_CARD_CAPACITY === 4 且注册表不得超限，第 5 张必拦截；
 * - A4 痛点准入：每张已注册卡片必须带具体可观测痛点、责任人与证据引用，空泛套话必拦截；
 * - A1 同期 A/B 分桶：同一身份结果确定、0% 恒 false、100% 恒 true、50% 分布无偏斜。
 */
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { test } from 'node:test'
import {
  WORKSPACE_SIGNAL_CARD_CAPACITY,
  WORKSPACE_SIGNAL_REGISTRY,
  isSignalCardBucketed,
  validateSignalRegistry,
  type WorkspaceSignalCardDefinition,
} from '../../src/utils/workspace-signals.ts'

function sampleCard(
  overrides: Partial<WorkspaceSignalCardDefinition> = {},
): WorkspaceSignalCardDefinition {
  return {
    id: 'crm',
    moduleCode: 'crm',
    permissionCode: 'crm:overview:list',
    titleKey: 'workspace.signals.crm.title',
    icon: 'Briefcase',
    actionRoute: '/admin/crm/overview',
    actionLabelKey: 'workspace.signals.openAction',
    painPointStatement: 'Sales rep opens CRM daily to check overdue and due-today customer follow-ups',
    painPointOwner: 'workspace-ia-owner',
    painPointEvidenceRef: 'docs/plans/workspace-ia-refactor/entry-audit.md',
    maxMetrics: 3,
    apiModule: 'api/crm-overview',
    ...overrides,
  }
}

test('唯一容量上限锁定为 4，当前注册表满编 4/4 且通过全量治理校验', () => {
  assert.equal(WORKSPACE_SIGNAL_CARD_CAPACITY, 4)
  assert.equal(WORKSPACE_SIGNAL_REGISTRY.length, 4)
  assert.doesNotThrow(() => validateSignalRegistry(WORKSPACE_SIGNAL_REGISTRY))
  assert.throws(
    () => validateSignalRegistry([...WORKSPACE_SIGNAL_REGISTRY, sampleCard()]),
    /exceeds unique capacity limit 4/,
  )
})

test('全部 4 张信号卡词条在四语中齐备', () => {
  const localeFiles = ['zh-CN.ts', 'en-US.ts', 'ja-JP.ts', 'ko-KR.ts']
  const requiredKeys = [
    'openAction',
    'overdueFollowup',
    'todayFollowup',
    'openOpportunity',
    'pendingReview',
    'suspended',
    'totalSuppliers',
    'pendingRequisition',
    'waitingRfq',
    'draftReceipt',
    'disposalPending',
    'transferCount',
    'inStockCount',
  ]
  for (const file of localeFiles) {
    const content = readFileSync(new URL(`../../src/locales/${file}`, import.meta.url), 'utf8')
    for (const key of requiredKeys) {
      assert.match(content, new RegExp(`^\\s+${key}: '[^']+'`, 'm'), `${file} 缺少信号卡词条 ${key}`)
    }
  }
})

test('A3 反例：注册第 5 张卡必须抛错拦截，强制先移除旧卡再新增', () => {
  const fiveCards: WorkspaceSignalCardDefinition[] = [
    sampleCard({ id: 'crm', moduleCode: 'crm', permissionCode: 'crm:overview:list' }),
    sampleCard({ id: 'srm', moduleCode: 'srm', permissionCode: 'srm:overview:list' }),
    sampleCard({ id: 'procurement', moduleCode: 'procurement', permissionCode: 'procurement:overview:list' }),
    sampleCard({ id: 'asset', moduleCode: 'asset', permissionCode: 'asset:overview:list' }),
    sampleCard({ id: 'crm', moduleCode: 'crm', permissionCode: 'crm:overview:list' }),
  ]
  assert.throws(() => validateSignalRegistry(fiveCards), /exceeds unique capacity limit 4/)
})

test('A4 反例：痛点含空泛套话、缺少可观测动作或证据引用非法时必须拦截', () => {
  assert.throws(
    () => validateSignalRegistry([sampleCard({ painPointStatement: 'Easy to view sales numbers to improve efficiency at a glance' })]),
    /vague wording/,
  )
  assert.throws(
    () => validateSignalRegistry([sampleCard({ painPointStatement: '方便查看销售数据并提升效率让管理一目了然' })]),
    /vague wording/,
  )
  assert.throws(
    () => validateSignalRegistry([sampleCard({ painPointStatement: 'Sales team wants a customer metrics card on workspace' })]),
    /lacks observable action or frequency/,
  )
  assert.throws(
    () => validateSignalRegistry([sampleCard({ painPointEvidenceRef: 'verbal agreement' })]),
    /invalid painPointEvidenceRef/,
  )
  assert.throws(
    () => validateSignalRegistry([sampleCard({ actionRoute: '/workspace/overview' })]),
    /must start with \/admin\//,
  )
  assert.throws(
    () => validateSignalRegistry([sampleCard({ permissionCode: 'crm:lead:list' })]),
    /must end with :overview:list/,
  )
})

test('A1 同期 A/B 分桶：确定性稳定，0/100 边界准确，50% 分布均衡', () => {
  assert.equal(isSignalCardBucketed(1, 1001, 0), false)
  assert.equal(isSignalCardBucketed(1, 1001, 100), true)
  assert.equal(isSignalCardBucketed(Number.NaN, 1001, 50), false)

  const first = isSignalCardBucketed(1, 2048, 50)
  for (let i = 0; i < 10; i += 1) {
    assert.equal(isSignalCardBucketed(1, 2048, 50), first)
  }

  let treatmentCount = 0
  for (let uid = 1; uid <= 1000; uid += 1) {
    if (isSignalCardBucketed(1, uid, 50)) treatmentCount += 1
  }
  assert.ok(treatmentCount >= 440 && treatmentCount <= 560, `50% 分桶严重偏斜：${treatmentCount}/1000`)
})
