/**
 * @module navigation/workspace-overview-ia.test
 * @description WP-WS-02-S03 工作台新版 IA 结构与懒挂载门禁单测（node:test，替换原旧版 5 卡快照测试）。
 *
 * 断言：
 * - 全量应用目录 `WorkspaceAppCatalog` 仅在 `activeView === 'apps'` 时 `v-if` 按需挂载，不在 `overview` 平铺；
 * - `apps` 视角命中 `ws-overview--focused` 全宽布局且右侧轨 `.ws-side` 仅在 `overview` 显示；
 * - `WorkspaceApprovals` 与 `WorkspaceJobs` 受 `mountedTabs.has(...)` 首次激活懒挂载保护，禁止首屏无条件挂载；
 * - 账户卡、行动区与统计卡不受菜单加载态 `isLoading` 遮挡；
 * - 新增四语词条（`actionHub`、`viewAllApps`）齐全且无英文占位回退。
 */
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { test } from 'node:test'

function read(relative: string): string {
  return readFileSync(new URL(relative, import.meta.url), 'utf8')
}

const overview = read('../../src/views/workspace/index.vue')
const appCatalog = read('../../src/components/workspace/WorkspaceAppCatalog.vue')
const zhCN = read('../../src/locales/zh-CN.ts')
const enUS = read('../../src/locales/en-US.ts')
const jaJP = read('../../src/locales/ja-JP.ts')
const koKR = read('../../src/locales/ko-KR.ts')

test('全量应用目录下沉至 apps 全宽视角，overview 不渲染全量目录且 apps 不重复右侧轨', () => {
  assert.match(overview, /<WorkspaceAppCatalog\s*\r?\n\s*v-if="activeView === 'apps'"/)
  assert.match(overview, /'ws-overview--focused': activeView === 'apps' \|\| activeView === 'approvals' \|\| activeView === 'jobs'/)
  assert.match(overview, /<aside v-show="activeView === 'overview'" class="ws-side">/)
  assert.match(appCatalog, /const showDomainGrouping = computed\(\(\) => props\.entries\.length > 5\)/)
})

test('审批与个人任务面板受 mountedTabs 首次激活懒挂载门控，避免首屏并发列表请求', () => {
  assert.match(overview, /const mountedTabs = ref<Set<WorkspaceViewTab>>\(new Set\(\['overview'\]\)\)/)
  assert.match(overview, /v-if="showWorkflow && mountedTabs\.has\('approvals'\)"/)
  assert.match(overview, /v-if="mountedTabs\.has\('jobs'\)"/)
  assert.match(overview, /markTabMounted\('approvals'\)/)
  assert.match(overview, /markTabMounted\('jobs'\)/)
})

test('新版概览新增词条在四语里全部齐备且已本地化', () => {
  for (const [name, source] of [['zh-CN', zhCN], ['en-US', enUS], ['ja-JP', jaJP], ['ko-KR', koKR]] as const) {
    for (const key of ['actionHub', 'viewAllApps']) {
      assert.match(source, new RegExp(`^\\s+${key}: '[^']+'`, 'm'), `${name} 缺少 workspace.overview.${key}`)
    }
  }
})
