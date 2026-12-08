/**
 * WP-POLISH-04-S01：修复工作台 3 误落图 + 个人任务弹窗 + 资产审批/台账（7 组 × 4 语 = 28 PNG）。
 * 所有交互场景均附带显式 DOM 状态断言，绝不允许再误拍回概览页。
 */
import assert from 'node:assert/strict'
import { runCaptureSuite } from './erp-wiki-capture-lib.mjs'

await runCaptureSuite({
  suiteName: 'polish-workspace-asset',
  scriptPath: 'scripts/fixtures/capture-polish-workspace-asset.mjs',
  scenes: [
    {
      scene: 'platform-approvals',
      module: 'platform',
      flow: 'workspace-overview-ia',
      step: 'approvals-view',
      route: '/workspace/overview#approvals',
      purpose: '工作台独立全宽「待办审批」视角面板',
      prepare: async (page) => {
        const tabs = page.locator('button.ws-subnav__tab[role="tab"]')
        await tabs.nth(2).waitFor({ state: 'visible', timeout: 10000 })
        if ((await tabs.nth(2).getAttribute('aria-selected')) !== 'true') {
          await tabs.nth(2).click()
          await page.waitForTimeout(400)
        }
        assert.equal(await tabs.nth(2).getAttribute('aria-selected'), 'true', '未能切换至待办审批视角')
      },
    },
    {
      scene: 'asset-transfer-approval',
      module: 'asset',
      flow: 'asset-transfer-approval',
      step: 'workspace-approvals',
      route: '/workspace/overview#approvals',
      purpose: '新 4 视角工作台「待办审批」面板中的资产调拨审批处理入口',
      prepare: async (page) => {
        const tabs = page.locator('button.ws-subnav__tab[role="tab"]')
        await tabs.nth(2).waitFor({ state: 'visible', timeout: 10000 })
        if ((await tabs.nth(2).getAttribute('aria-selected')) !== 'true') {
          await tabs.nth(2).click()
          await page.waitForTimeout(400)
        }
        assert.equal(await tabs.nth(2).getAttribute('aria-selected'), 'true', '未切换至待办审批视角')
      },
    },
    {
      scene: 'asset-disposal-approval',
      module: 'asset',
      flow: 'asset-disposal-approval',
      step: 'workspace-approvals',
      route: '/workspace/overview#approvals',
      purpose: '新 4 视角工作台「待办审批」面板中的资产处置审批处理入口',
      prepare: async (page) => {
        const tabs = page.locator('button.ws-subnav__tab[role="tab"]')
        await tabs.nth(2).waitFor({ state: 'visible', timeout: 10000 })
        if ((await tabs.nth(2).getAttribute('aria-selected')) !== 'true') {
          await tabs.nth(2).click()
          await page.waitForTimeout(400)
        }
        assert.equal(await tabs.nth(2).getAttribute('aria-selected'), 'true', '未切换至待办审批视角')
      },
    },
    {
      scene: 'platform-jobs',
      module: 'platform',
      flow: 'workspace-overview-ia',
      step: 'jobs-view',
      route: '/workspace/overview#my-tasks',
      purpose: '工作台独立全宽「个人任务」视角面板',
      prepare: async (page) => {
        const tabs = page.locator('button.ws-subnav__tab[role="tab"]')
        const jobsTab = tabs.nth((await tabs.count()) - 1)
        await jobsTab.waitFor({ state: 'visible', timeout: 10000 })
        if ((await jobsTab.getAttribute('aria-selected')) !== 'true') {
          await jobsTab.click()
          await page.waitForTimeout(400)
        }
        assert.equal(await jobsTab.getAttribute('aria-selected'), 'true', '未能切换至个人任务视角')
      },
    },
    {
      scene: 'xxl-job-create-form',
      module: 'job',
      flow: 'personal-job-create',
      step: 'create-dialog',
      route: '/workspace/overview#my-tasks',
      purpose: '新 4 视角工作台「个人任务」面板中打开的创建任务对话框',
      prepare: async (page) => {
        const tabs = page.locator('button.ws-subnav__tab[role="tab"]')
        const jobsTab = tabs.nth((await tabs.count()) - 1)
        await jobsTab.waitFor({ state: 'visible', timeout: 10000 })
        if ((await jobsTab.getAttribute('aria-selected')) !== 'true') {
          await jobsTab.click()
          await page.waitForTimeout(500)
        }
        assert.equal(await jobsTab.getAttribute('aria-selected'), 'true', '未进入个人任务视角')
        const createBtn = page.locator('.ws-content .el-button--primary, main .el-button--primary').first()
        await createBtn.waitFor({ state: 'visible', timeout: 10000 })
        await createBtn.click()
        await page.locator('.el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
      },
    },
    {
      scene: 'platform-app-drawer',
      module: 'platform',
      flow: 'workspace-overview-ia',
      step: 'app-drawer',
      route: '/workspace/overview',
      purpose: '工作台顶栏展开全局应用抽屉，同源展示 5 大业务域与 16 个应用模块',
      prepare: async (page) => {
        // 先关掉上一场景弹窗并切回概览页，再打开顶部应用抽屉
        await page.keyboard.press('Escape')
        await page.waitForTimeout(250)
        const tabs = page.locator('button.ws-subnav__tab[role="tab"]')
        if ((await tabs.nth(0).getAttribute('aria-selected')) !== 'true') {
          await tabs.nth(0).click()
          await page.waitForTimeout(300)
        }
        const trigger = page.locator('button.console-header__apps').first()
        await trigger.waitFor({ state: 'visible', timeout: 10000 })
        await trigger.click()
        await page.waitForTimeout(400)
        assert.equal(await trigger.getAttribute('aria-expanded'), 'true', '应用抽屉按钮 aria-expanded 未切换为 true')
        assert.ok(await page.locator('.el-drawer:visible, .app-drawer:visible, [role="dialog"]:visible').first().isVisible(), '全局应用抽屉面板未展开显示')
      },
    },
    {
      scene: 'asset-ledger',
      module: 'asset',
      flow: 'asset-ledger',
      step: 'ledger-list',
      route: '/admin/asset/asset',
      purpose: '新版浅色靛蓝云控制台资产台账列表（含受控品类字典筛选与盘点入口）',
      prepare: async (page) => {
        await page.locator('.el-table').first().waitFor({ state: 'visible', timeout: 10000 })
      },
    },
  ],
})
