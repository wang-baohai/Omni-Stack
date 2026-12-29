/**
 * @module navigation/workspace-domains.test
 * @description WP-UI-02-S01 工作台业务域分组纯函数的单元测试（node:test）。
 */
import assert from 'node:assert/strict'
import { test } from 'node:test'
import {
  groupWorkspaceModulesByDomain,
  resolveWorkspaceDomain,
  WORKSPACE_DOMAIN_DEFS,
} from '../../src/utils/workspace-domains.ts'

test('已知 ERP 与平台模块准确归入五大业务域，未知模块归入 other', () => {
  assert.equal(resolveWorkspaceDomain('finance'), 'finance-tax')
  assert.equal(resolveWorkspaceDomain('crm'), 'supply-sales')
  assert.equal(resolveWorkspaceDomain('procurement'), 'supply-sales')
  assert.equal(resolveWorkspaceDomain('inventory'), 'supply-sales')
  assert.equal(resolveWorkspaceDomain('sales'), 'supply-sales')
  assert.equal(resolveWorkspaceDomain('manufacturing'), 'mfg-project')
  assert.equal(resolveWorkspaceDomain('project'), 'mfg-project')
  assert.equal(resolveWorkspaceDomain('asset'), 'mfg-project')
  assert.equal(resolveWorkspaceDomain('hr'), 'hr-org')
  assert.equal(resolveWorkspaceDomain('booking'), 'cargo-ops')
  assert.equal(resolveWorkspaceDomain('flight'), 'cargo-ops')
  assert.equal(resolveWorkspaceDomain('pricing'), 'cargo-ops')
  assert.equal(resolveWorkspaceDomain('master'), 'platform-gov')
  assert.equal(resolveWorkspaceDomain('system'), 'platform-gov')
  assert.equal(resolveWorkspaceDomain('base'), 'platform-gov')
  assert.equal(resolveWorkspaceDomain('workflow'), 'platform-gov')
  assert.equal(resolveWorkspaceDomain('custom-module'), 'other')
})

test('分组结果自动过滤空域，不凭空合成未授权业务域或模块', () => {
  const input = [
    { id: '1', permissionCode: 'finance', title: '财务' },
    { id: '2', permissionCode: 'booking', title: '舱位与订舱' },
    { id: '3', permissionCode: 'flight', title: '运力与航班' },
    { id: '4', permissionCode: 'pricing', title: '产品与运价' },
    { id: '5', permissionCode: 'hr', title: 'HR' },
  ]
  const groups = groupWorkspaceModulesByDomain(input)
  assert.deepEqual(groups.map((g) => g.id), ['finance-tax', 'cargo-ops', 'hr-org'])
  assert.deepEqual(groups[0]?.items.map((i) => i.id), ['1'])
  assert.deepEqual(groups[1]?.items.map((i) => i.id), ['2', '3', '4'])
  assert.deepEqual(groups[2]?.items.map((i) => i.id), ['5'])
})

test('空模块集合返回空数组，域内顺序与输入一致且未知模块归入末尾 other', () => {
  assert.deepEqual(groupWorkspaceModulesByDomain([]), [])
  const input = [
    { id: '10', permissionCode: 'sales' },
    { id: '11', permissionCode: 'crm' },
    { id: '12', permissionCode: 'ext-lab' },
    { id: '13', permissionCode: 'system' },
  ]
  const groups = groupWorkspaceModulesByDomain(input)
  assert.deepEqual(groups.map((g) => g.id), ['supply-sales', 'platform-gov', 'other'])
  assert.deepEqual(groups[0]?.items.map((i) => i.id), ['10', '11'])
  assert.deepEqual(groups[2]?.items.map((i) => i.id), ['12'])
})

test('所有业务域定义均使用 workspace.domains 命名空间键', () => {
  for (const def of WORKSPACE_DOMAIN_DEFS) {
    assert.match(def.titleKey, /^workspace\.domains\.[a-zA-Z]+$/)
  }
})
