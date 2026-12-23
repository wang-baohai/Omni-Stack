/** 门户入驻不能因默认 USER 同时拥有后台只读权限而被路由拒绝。 */
import assert from 'node:assert/strict'
import { test } from 'node:test'
import { hasManagementAccess, hasSupplierPortalAccess } from '../../src/utils/access.ts'

test('默认 USER 的后台只读权限与门户入驻权限可以并存', () => {
  const permissions = ['system:user:list', 'base:operlog:list', 'workflow:task:todo', 'srm:portal:enroll']
  assert.equal(hasManagementAccess(permissions, ['USER']), true)
  assert.equal(hasSupplierPortalAccess(permissions, ['USER']), true)
})

test('只有后台权限且没有入驻权限的 USER 不能进入门户', () => {
  assert.equal(hasSupplierPortalAccess(['system:user:list'], ['USER']), false)
})

test('已入驻的 USER 与 SUPPLIER 账号继续访问独立门户', () => {
  assert.equal(hasSupplierPortalAccess(['srm:portal:profile'], ['USER', 'SUPPLIER']), true)
  assert.equal(hasManagementAccess(['system:user:list'], ['USER', 'SUPPLIER']), false)
})

test('内部账号的显式入驻权限不因已有管理权限失效', () => {
  assert.equal(hasSupplierPortalAccess(['srm:portal:enroll', 'srm:supplier:list'], ['USER', 'SRM_ADMIN']), true)
})

test('独立出纳持有财务工作台菜单时可进入管理端', () => {
  const paymentPermissions = ['finance:read', 'finance:payment:list', 'finance:payment:confirm']
  assert.equal(hasManagementAccess(paymentPermissions, ['ERP_PAYMENT_CASHIER']), true)
  const withMenu = ['finance:overview', ...paymentPermissions]
  assert.equal(hasManagementAccess(withMenu, ['ERP_PAYMENT_CASHIER']), true)
  assert.equal(hasManagementAccess(withMenu, ['USER', 'SUPPLIER']), false)
})

test('只读仓储岗位持有库存工作台菜单时可进入管理端', () => {
  const inventoryPermissions = ['inventory:read', 'inventory:stocktake:list']
  assert.equal(hasManagementAccess(inventoryPermissions, ['ERP_B05_INVENTORY_READER']), true)
  const withMenu = ['inventory:overview', ...inventoryPermissions]
  assert.equal(hasManagementAccess(withMenu, ['ERP_B05_INVENTORY_READER']), true)
  assert.equal(hasManagementAccess(withMenu, ['USER', 'SUPPLIER']), false)
})

test('纯 ERP 专岗账号凭任一业务域前缀即可进入管理端（D1 路由准入修复）', () => {
  for (const permission of [
    'procurement:order:list',
    'master:partner:list',
    'sales:quote:list',
    'manufacturing:work-order:list',
    'project:read',
    'hr:employee:list',
    'inventory:stock:list',
    'finance:voucher:list',
  ]) {
    assert.equal(hasManagementAccess([permission], ['ERP_SPECIALIST']), true, `应放行 ${permission}`)
    assert.equal(hasManagementAccess([permission], ['USER', 'SUPPLIER']), false, `供应商双角色仍应被拒 ${permission}`)
  }
  assert.equal(hasManagementAccess(['srm:portal:enroll'], ['USER']), false, '门户入驻权限不等于管理端准入')
})
