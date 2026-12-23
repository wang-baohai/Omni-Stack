/**
 * Wiki 截图全面焕新 — 终版补采（2 组 × 4 语 = 8 张 1440x900 实景图）：
 * 1. xxl-job-create-form：修复 append-to-body 后完整展示个人任务创建弹窗，无底部截断与 Toast 遮挡；
 * 2. platform-site-home：重建嵌入最新 5 频道 4 分组 Wiki 后的浅色官网首页。
 */
import assert from 'node:assert/strict'
import { runCaptureSuite } from './erp-wiki-capture-lib.mjs'

await runCaptureSuite({
  suiteName: 'wiki-refresh-final',
  scriptPath: 'scripts/fixtures/capture-wiki-refresh-final.mjs',
  scenes: [
    {
      scene: 'xxl-job-create-form',
      module: 'scheduling-workspace',
      flow: 'personal-create',
      step: 'create-dialog',
      route: '/workspace/overview#my-tasks',
      purpose: '个人任务创建对话框（修复 append-to-body 后完整显示，无底部截断）',
      prepare: async (page) => {
        const tabs = page.locator('button.ws-subnav__tab[role="tab"]')
        const jobsTab = tabs.nth((await tabs.count()) - 1)
        await jobsTab.waitFor({ state: 'visible', timeout: 10000 })
        if ((await jobsTab.getAttribute('aria-selected')) !== 'true') {
          await jobsTab.click()
          await page.waitForTimeout(500)
        }
        assert.equal(await jobsTab.getAttribute('aria-selected'), 'true', '未能切换至个人任务视角')
        const createBtn = page.locator('main .el-button--primary').first()
        await createBtn.waitFor({ state: 'visible', timeout: 10000 })
        await createBtn.click()
        const dialog = page.locator('.el-dialog:visible').first()
        await dialog.waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(500)
      },
    },
    {
      scene: 'platform-site-home',
      module: 'platform-tutorial',
      flow: 'site-home',
      step: 'entry',
      route: '/',
      anonymous: true,
      role: 'anonymous',
      purpose: '官网首页（浅色单顶栏 + 嵌入最新 5 频道 4 分组 Wiki 侧栏）',
      prepare: async (page) => {
        // 等待内嵌 Wiki iframe 加载完成
        const frame = page.locator('iframe').first()
        if (await frame.isVisible().catch(() => false)) {
          await page.waitForTimeout(1500)
        }
      },
    },
  ],
})
