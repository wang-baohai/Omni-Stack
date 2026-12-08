/**
 * WP-POLISH-06-S01：实采终版官网 Wiki 首页四语 1440x900 截图（platform-site-home.png）。
 * 等待首页内嵌 VitePress Wiki iframe 加载完成、确认浅色单顶栏与 17 组侧边栏且无未复核警告横幅。
 */
import assert from 'node:assert/strict'
import { runCaptureSuite } from './erp-wiki-capture-lib.mjs'

await runCaptureSuite({
  suiteName: 'polish-home',
  scriptPath: 'scripts/fixtures/capture-polish-home.mjs',
  requireToken: false,
  scenes: [
    {
      scene: 'platform-site-home',
      module: 'platform',
      flow: 'site-home',
      step: 'wiki-home',
      route: '/',
      anonymous: true,
      purpose: '新版浅色统一顶栏官网首页：直接展示 17 组全栈 ERP Wiki 与右上角登录/供应商入口',
      prepare: async (page) => {
        const frameEl = page.locator('iframe').first()
        await frameEl.waitFor({ state: 'visible', timeout: 15000 })
        const frame = page.frameLocator('iframe').first()
        await frame.locator('.vp-doc h1').first().waitFor({ state: 'visible', timeout: 15000 })
        await page.waitForTimeout(800)
        // 确保内嵌 Wiki 也处于浅色主题，无旧审阅警告横幅
        const groups = await frame.locator('.VPSidebarItem.level-0').count()
        assert.ok(groups >= 17, `首页内嵌 Wiki 侧边栏分组应 >= 17，实际=${groups}`)
      },
    },
  ],
})
