/**
 * Wiki 截图全面焕新 — 阶段 2.3：资产全功能教程（方案 A 精简 14 组 × 4 语 = 56 张 1440x900 新壳实景图；
 * 另有 procurement-assets 由采购脚本共享产出，合计 15 组覆盖全部 asset-tutorial 9 项必检流程与 7 项状态）。
 */
import { runCaptureSuite } from './erp-wiki-capture-lib.mjs'

await runCaptureSuite({
  suiteName: 'wiki-refresh-asset',
  scriptPath: 'scripts/fixtures/capture-wiki-refresh-asset.mjs',
  scenes: [
    {
      scene: 'asset-overview',
      module: 'asset-tutorial',
      flow: 'asset-overview',
      step: 'entry',
      route: '/admin/asset/overview',
      purpose: '资产概览看板（各状态资产数、按币种原值与分布）',
    },
    {
      scene: 'asset-ledger',
      module: 'asset-tutorial',
      flow: 'asset-ledger',
      step: 'list',
      route: '/admin/asset/asset',
      purpose: '资产台账列表（含采购来源卡与手工演示卡）',
    },
    {
      scene: 'asset-category-dict-select',
      module: 'asset-tutorial',
      flow: 'asset-ledger',
      step: 'key-action',
      route: '/admin/asset/asset',
      purpose: '资产台账受控品类字典筛选下拉（消费 asset_category 字典）',
      prepare: async (page) => {
        // 打开品类筛选下拉（筛选栏第 2 个 el-select）
        const selects = page.locator('.el-form .el-select')
        const cnt = await selects.count()
        const target = selects.nth(cnt >= 2 ? 1 : 0)
        await target.waitFor({ state: 'visible', timeout: 10000 })
        await target.click()
        await page.waitForTimeout(400)
      },
    },
    {
      scene: 'asset-detail',
      module: 'asset-tutorial',
      flow: 'asset-detail',
      step: 'detail',
      route: '/admin/asset/asset',
      purpose: '手工资产详情抽屉（ThinkPad X1 Carbon 使用中状态与完整变更历史）',
      prepare: async (page) => {
        const row = page.locator('.el-table__body tr', { hasText: 'ThinkPad X1 Carbon' }).first()
        await row.waitFor({ state: 'visible', timeout: 10000 })
        await row.locator('button').first().click()
        await page.locator('.el-drawer:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(500)
      },
    },
    {
      scene: 'asset-create-dialog',
      module: 'asset-tutorial',
      flow: 'asset-create-dialog',
      step: 'create-or-edit',
      route: '/admin/asset/asset',
      purpose: '手动入库弹窗（资产资料、受控品类、金额与管理员归属）',
      prepare: async (page) => {
        const btn = page.locator('main .el-button--primary').first()
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        await btn.click()
        await page.locator('.el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(400)
      },
    },
    {
      scene: 'asset-allocate-dialog',
      module: 'asset-tutorial',
      flow: 'asset-ledger',
      step: 'create-or-edit',
      route: '/admin/asset/asset',
      purpose: '资产分配弹窗（在库资产分配给使用人并自动带出部门）',
      prepare: async (page) => {
        const row = page.locator('.el-table__body tr', { hasText: 'AST-2122204600849444865' }).first()
        await row.waitFor({ state: 'visible', timeout: 10000 })
        const btns = row.locator('button')
        // 在库行按钮顺序：详情、资产盘点、编辑、分配、删除 -> 选带 success 样式的分配按钮
        const allocBtn = row.locator('button.el-button--success').first()
        if (await allocBtn.isVisible().catch(() => false)) {
          await allocBtn.click()
        } else {
          await btns.nth(3).click()
        }
        await page.locator('.el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(400)
      },
    },
    {
      scene: 'asset-my-in-use',
      module: 'asset-tutorial',
      flow: 'asset-my-in-use',
      step: 'success',
      route: '/admin/asset/asset',
      purpose: '我的资产页签（本人确认领用后展示 ThinkPad X1 Carbon 使用中）',
      prepare: async (page) => {
        const tabs = page.locator('.el-tabs__item')
        await tabs.nth(1).waitFor({ state: 'visible', timeout: 10000 })
        await tabs.nth(1).click()
        await page.waitForTimeout(600)
      },
    },
    {
      scene: 'asset-my-returned',
      module: 'asset-tutorial',
      flow: 'asset-my-returned',
      step: 'list',
      route: '/admin/asset/asset',
      purpose: '我的资产页签筛选待领用状态（归还/无待领用后的清爽空列表态）',
      prepare: async (page) => {
        const tabs = page.locator('.el-tabs__item')
        await tabs.nth(1).waitFor({ state: 'visible', timeout: 10000 })
        await tabs.nth(1).click()
        await page.waitForTimeout(500)
        // 在「我的资产」中切换状态下拉到待领用（第 2 项）并搜索，展示空态
        const pane = page.locator('.el-tab-pane:visible').first()
        const select = pane.locator('.el-select').first()
        if (await select.isVisible().catch(() => false)) {
          await select.click()
          await page.waitForTimeout(300)
          const opts = page.locator('.el-select-dropdown:visible .el-select-dropdown__item')
          if ((await opts.count()) >= 2) {
            await opts.nth(1).click()
            await page.waitForTimeout(200)
            await pane.locator('button.el-button--primary').first().click()
            await page.waitForTimeout(500)
          }
        }
      },
    },
    {
      scene: 'asset-transfer-approval',
      module: 'asset-tutorial',
      flow: 'asset-transfer-completed',
      step: 'list',
      route: '/admin/asset/transfer',
      purpose: '资产调拨申请列表（含 AT-1-1 已完成与 AT-1-2 已驳回真实记录）',
    },
    {
      scene: 'asset-transfer-completed',
      module: 'asset-tutorial',
      flow: 'asset-transfer-completed',
      step: 'success',
      route: '/admin/asset/transfer',
      purpose: '调拨完成详情（AT-1-1 审批通过并完成实物交接）',
      prepare: async (page) => {
        const row = page.locator('.el-table__body tr', { hasText: 'AT-1-1' }).first()
        await row.waitFor({ state: 'visible', timeout: 10000 })
        await row.locator('button').first().click()
        await page.locator('.el-drawer:visible, .el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(400)
      },
    },
    {
      scene: 'asset-transfer-rejected',
      module: 'asset-tutorial',
      flow: 'asset-transfer-rejected',
      step: 'failure-or-forbidden',
      route: '/admin/asset/transfer',
      purpose: '调拨驳回详情（AT-1-2 审批驳回后资产恢复原态）',
      prepare: async (page) => {
        const row = page.locator('.el-table__body tr', { hasText: 'AT-1-2' }).first()
        await row.waitFor({ state: 'visible', timeout: 10000 })
        await row.locator('button').first().click()
        await page.locator('.el-drawer:visible, .el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(400)
      },
    },
    {
      scene: 'asset-disposal-approval',
      module: 'asset-tutorial',
      flow: 'asset-disposal-completed',
      step: 'list',
      route: '/admin/asset/disposal',
      purpose: '资产处置申请列表（含 AD-1-1 报废处置真实记录）',
    },
    {
      scene: 'asset-disposal-completed',
      module: 'asset-tutorial',
      flow: 'asset-disposal-completed',
      step: 'success',
      route: '/admin/asset/disposal',
      purpose: '报废处置完成详情（AD-1-1 审批通过并完成实物处置）',
      prepare: async (page) => {
        const row = page.locator('.el-table__body tr', { hasText: 'AD-1-1' }).first()
        await row.waitFor({ state: 'visible', timeout: 10000 })
        await row.locator('button').first().click()
        await page.locator('.el-drawer:visible, .el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(400)
      },
    },
    {
      scene: 'asset-management-forbidden',
      module: 'asset-tutorial',
      flow: 'asset-overview',
      step: 'failure-or-forbidden',
      route: '/admin/asset/transfer',
      tokenKey: 'employeeToken',
      username: 'zhangsan',
      role: 'employee',
      allowApi4xx: true,
      purpose: '无权访问：普通员工访问资产调拨管理触发 403',
    },
  ],
})
