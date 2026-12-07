/**
 * @module navigation/erp-menu-ia.test
 * @description WP-UI-03-S03 ERP 七大模块菜单规范化（含财务三级目录树）的导航派生与四语映射单元测试。
 */
import assert from 'node:assert/strict'
import { existsSync, readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { menuI18nMap } from '../../src/constants/menu.ts'
import { buildApplicationNavigation, decorateNavigation } from '../../src/utils/application-navigation.ts'
import type { MenuNode } from '../../src/api/menu.ts'

const ERP_NEW_DIRECTORIES = ['finance:gl', 'finance:ap-ar', 'finance:treasury-tax'] as const

const ERP_NEW_MENUS = [
  'master:sku',
  'master:partner',
  'master:source-mapping',
  'inventory:balance',
  'inventory:stocktake',
  'inventory:receipt-status',
  'sales:quote',
  'sales:order',
  'finance:voucher',
  'finance:exception',
  'finance:closing',
  'finance:stocktake',
  'finance:invoice-match',
  'finance:supplier-payment',
  'finance:ar',
  'finance:payroll-payment',
  'finance:project-finance',
  'finance:bank-statement',
  'finance:tax-receipt',
  'manufacturing:plan',
  'manufacturing:work-order',
  'manufacturing:cost',
  'manufacturing:rate',
  'project:list',
  'project:timesheet',
  'project:profit',
  'hr:employee',
  'hr:attendance',
  'hr:leave',
  'hr:payroll',
] as const

test('全部 33 个新增 ERP 目录与菜单编码均已在 menuI18nMap 登记', () => {
  for (const code of [...ERP_NEW_DIRECTORIES, ...ERP_NEW_MENUS]) {
    assert.ok(menuI18nMap[code], `menuI18nMap 缺少 ${code}`)
  }
})

test('财务三级目录树经 buildApplicationNavigation 与 decorateNavigation 正确派生分组与路由', () => {
  const financeTree: MenuNode[] = [
    {
      id: 9000,
      parentId: 0,
      permissionCode: 'finance',
      permissionName: '财务管理',
      type: 'DIRECTORY',
      path: '/9000/',
      sort: 50,
      children: [
        { id: 9001, parentId: 9000, permissionCode: 'finance:overview', permissionName: '财务概览', type: 'MENU', path: '/9000/9001/', sort: 1, children: [] },
        {
          id: 9010,
          parentId: 9000,
          permissionCode: 'finance:gl',
          permissionName: '总账与核算',
          type: 'DIRECTORY',
          path: '/9000/9010/',
          sort: 10,
          children: [
            { id: 9011, parentId: 9010, permissionCode: 'finance:voucher', permissionName: '凭证管理', type: 'MENU', path: '/9000/9010/9011/', sort: 10, children: [] },
            { id: 9012, parentId: 9010, permissionCode: 'finance:closing', permissionName: '期末关账与报表', type: 'MENU', path: '/9000/9010/9012/', sort: 30, children: [] },
          ],
        },
        {
          id: 9020,
          parentId: 9000,
          permissionCode: 'finance:treasury-tax',
          permissionName: '资金与税务',
          type: 'DIRECTORY',
          path: '/9000/9020/',
          sort: 30,
          children: [
            { id: 9021, parentId: 9020, permissionCode: 'finance:tax-receipt', permissionName: '税务回执与对账', type: 'MENU', path: '/9000/9020/9021/', sort: 20, children: [] },
          ],
        },
      ],
    },
  ]

  const nav = buildApplicationNavigation(financeTree, () => true, { titleMap: menuI18nMap })
  assert.equal(nav.modules.length, 1)
  assert.equal(nav.modules[0]?.leafCount, 4)
  assert.deepEqual(nav.modules[0]?.groups.map((g) => g.permissionCode), ['finance:gl', 'finance:treasury-tax'])

  const decorated = decorateNavigation(nav)
  assert.equal(decorated.modules[0]?.routePath, '/admin/finance/overview')
  const voucher = decorated.pages.find((p) => p.permissionCode === 'finance:voucher')
  assert.equal(voucher?.routePath, '/admin/finance/voucher')
  assert.equal(voucher?.titleKey, 'common.financeVoucher')
  const tax = decorated.pages.find((p) => p.permissionCode === 'finance:tax-receipt')
  assert.equal(tax?.routePath, '/admin/finance/tax-receipt')
})

test('全部 38 个 ERP 菜单叶子对应的 index.vue 页面均已落地，且 7 个概览页不再堆叠 el-tabs', () => {
  const viewsRoot = resolve(dirname(fileURLToPath(import.meta.url)), '../../src/views')
  const overviewMenus = [
    'master:overview',
    'master:legal-entity',
    'inventory:overview',
    'sales:overview',
    'finance:overview',
    'manufacturing:overview',
    'project:overview',
    'hr:overview',
  ] as const

  for (const code of [...overviewMenus, ...ERP_NEW_MENUS]) {
    const viewFile = resolve(viewsRoot, `${code.replace(/:/g, '/')}/index.vue`)
    assert.ok(existsSync(viewFile), `缺少独立路由页面：${viewFile}`)
  }

  for (const moduleKey of ['master', 'inventory', 'sales', 'finance', 'manufacturing', 'project', 'hr']) {
    const overviewSource = readFileSync(resolve(viewsRoot, `${moduleKey}/overview/index.vue`), 'utf8')
    assert.equal(overviewSource.includes('<el-tabs'), false, `${moduleKey}/overview/index.vue 不应继续堆叠 el-tabs`)
  }
})

test('所有 router iconMap 与工作台业务域图标均已在 plugins/element-plus.ts 显式注册，且 ERP 视图不含 menu.* 悬空键', () => {
  const srcRoot = resolve(dirname(fileURLToPath(import.meta.url)), '../../src')
  const elementPluginSource = readFileSync(resolve(srcRoot, 'plugins/element-plus.ts'), 'utf8')
  const routerSource = readFileSync(resolve(srcRoot, 'router/index.ts'), 'utf8')
  const domainsSource = readFileSync(resolve(srcRoot, 'utils/workspace-domains.ts'), 'utf8')

  const iconBlockStart = routerSource.indexOf('export const iconMap')
  const iconBlockEnd = routerSource.indexOf('}', iconBlockStart)
  const iconMapBlock = routerSource.slice(iconBlockStart, iconBlockEnd)
  const routerIcons = [...iconMapBlock.matchAll(/:\s*'([A-Za-z0-9]+)'/g)].map((m) => m[1])
  const domainIcons = [...domainsSource.matchAll(/icon:\s*'([A-Za-z0-9]+)'/g)].map((m) => m[1])

  const iconsObjStart = elementPluginSource.indexOf('const icons:')
  const iconsObjEnd = elementPluginSource.indexOf('}', iconsObjStart)
  const registeredBlock = elementPluginSource.slice(iconsObjStart, iconsObjEnd)

  for (const icon of new Set([...routerIcons, ...domainIcons])) {
    assert.ok(
      new RegExp(`\\b${icon}\\b`).test(registeredBlock) || elementPluginSource.includes(`icons.${icon} =`),
      `图标 ${icon} 未在 src/plugins/element-plus.ts 注册`,
    )
  }

  for (const code of [
    'master:overview', 'master:legal-entity', 'inventory:overview', 'sales:overview',
    'finance:overview', 'manufacturing:overview', 'project:overview', 'hr:overview',
    ...ERP_NEW_MENUS,
  ]) {
    const viewSource = readFileSync(resolve(srcRoot, `views/${code.replace(/:/g, '/')}/index.vue`), 'utf8')
    assert.equal(/['"]menu\./.test(viewSource), false, `${code} 视图不应引用未定义的 menu.* 键`)
  }
})
