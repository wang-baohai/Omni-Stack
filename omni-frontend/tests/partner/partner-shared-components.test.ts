/**
 * @module partner/partner-shared-components.test
 * 防分裂静态门禁：主数据、财务客商、审核台必须复用 components/partner 共享组件，且客商相关列表 pageKey 唯一。
 */
import assert from 'node:assert/strict'
import { existsSync, readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { test } from 'node:test'
import { fileURLToPath } from 'node:url'

const srcRoot = resolve(dirname(fileURLToPath(import.meta.url)), '../../src')

/** 客商列表/工作台页面（相对 src/views）。 */
const partnerPages = [
  'master/partner/index.vue',
  'master/partner-review/index.vue',
  'master/partner-policy/index.vue',
  'master/partner-group/index.vue',
  'finance/partner-finance/index.vue',
  'finance/credit-pool/index.vue',
] as const

/** 判断页面是否存在（兼容未启用 master/finance 的精简预设）。 */
function exists(relative: string): boolean {
  return existsSync(resolve(srcRoot, 'views', relative))
}

/** 读取页面源码。 */
function source(relative: string): string {
  return readFileSync(resolve(srcRoot, 'views', relative), 'utf8')
}

test('主数据列表与财务客商页必须复用统一 PartnerOverviewDrawer（禁止复制旧抽屉）', (t) => {
  const presentPages = (['master/partner/index.vue', 'finance/partner-finance/index.vue'] as const).filter(exists)
  if (presentPages.length === 0) {
    t.skip('当前预设未包含 master/finance 客商页面')
    return
  }
  for (const page of presentPages) {
    const view = source(page)
    assert.match(view, /components\/partner\/PartnerOverviewDrawer\.vue/, `${page} 未引入共享抽屉`)
    assert.match(view, /<PartnerOverviewDrawer/, `${page} 未使用共享抽屉组件`)
  }
  if (exists('master/partner/index.vue')) {
    const master = source('master/partner/index.vue')
    assert.match(master, /components\/partner\/PartnerCreateWizard\.vue/, '主数据列表未使用建档向导')
  }
  if (exists('master/partner-review/index.vue')) {
    const review = source('master/partner-review/index.vue')
    assert.match(review, /components\/partner\/PartnerFieldDiffViewer\.vue/, '审核台未使用字段 Diff 组件')
  }
})

test('客商相关列表页 pageKey 必须全部唯一', (t) => {
  const present = partnerPages.filter(exists)
  if (present.length === 0) {
    t.skip('当前预设未包含客商页面')
    return
  }
  const seen = new Set<string>()
  for (const page of present) {
    const view = source(page)
    const matched = view.match(/const pageKey = '([^']+)'/)
    assert.ok(matched, `${page} 缺少 pageKey 声明`)
    const pageKey = matched[1]
    assert.equal(seen.has(pageKey), false, `pageKey 重复: ${pageKey}`)
    seen.add(pageKey)
    assert.match(view, /:data-page-key="pageKey"/, `${page} 未将 pageKey 绑定到页面容器`)
  }
  assert.equal(seen.size, present.length)
})
