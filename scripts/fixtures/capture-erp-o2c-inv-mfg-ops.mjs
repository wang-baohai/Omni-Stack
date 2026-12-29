/**
 * WP-3 Step 3.2：采集 ERP「销售 + 库存 + 制造」12 个交互与异常恢复场景四语 1440x900 真实截图。
 */
import assert from 'node:assert/strict'
import { runCaptureSuite } from './erp-wiki-capture-lib.mjs'

await runCaptureSuite({
  suiteName: 'erp-o2c-inv-mfg-ops',
  scriptPath: 'scripts/fixtures/capture-erp-o2c-inv-mfg-ops.mjs',
  scenes: [
    // --- 销售（5 场景）---
    {
      scene: 'sales-quote-create-dialog',
      module: 'sales',
      flow: 'sales-lifecycle',
      step: 'quote-create',
      route: '/admin/sales/quote',
      purpose: '新建含税与项目归属销售报价单弹窗',
      prepare: async (page) => {
        await page.locator('.header-actions .el-button--primary').first().click()
        const dialog = page.locator('.el-dialog:visible').first()
        await dialog.waitFor({ state: 'visible', timeout: 8000 })
        await dialog.locator('.quote-header input.el-input__inner').nth(0).fill('7')
        const firstRow = dialog.locator('.el-table__body tr').first()
        await firstRow.locator('input[inputmode="numeric"]').first().fill('1')
        await firstRow.locator('input[inputmode="decimal"]').nth(0).fill('2')
        await firstRow.locator('input[inputmode="decimal"]').nth(1).fill('300.00')
        await page.waitForTimeout(300)
      },
    },
    {
      scene: 'sales-quote-409-mapping-guide',
      module: 'sales',
      flow: 'sales-lifecycle',
      step: 'quote-409-guide',
      route: '/admin/sales/quote',
      allowPostPaths: ['/api/sales/quote'],
      allowApi4xx: true,
      purpose: '创建报价单时客户缺少主数据映射触发 HTTP 409 拦截与一键补齐映射引导弹窗',
      prepare: async (page) => {
        await page.locator('.header-actions .el-button--primary').first().click()
        const dialog = page.locator('.el-dialog:visible').first()
        await dialog.waitFor({ state: 'visible', timeout: 8000 })
        // 商机 5 对应尚未建立主数据映射的 CRM 客户 5，触发真实 409 拦截（不落库）
        await dialog.locator('.quote-header input.el-input__inner').nth(0).fill('5')
        const firstRow = dialog.locator('.el-table__body tr').first()
        await firstRow.locator('input[inputmode="numeric"]').first().fill('1')
        await firstRow.locator('input[inputmode="decimal"]').nth(0).fill('2')
        await firstRow.locator('input[inputmode="decimal"]').nth(1).fill('300.00')
        await dialog.locator('.el-dialog__footer .el-button--primary').first().click()
        await page.locator('.el-message-box, .el-message--error, .el-message--warning').first().waitFor({ state: 'visible', timeout: 10000 })
        await page.waitForTimeout(300)
      },
    },
    {
      scene: 'sales-order-detail-drawer',
      module: 'sales',
      flow: 'sales-lifecycle',
      step: 'order-detail',
      route: '/admin/sales/order',
      purpose: '销售订单明细下钻视图（含订单行、出库/销退入口及库存过账回执）',
      prepare: async (page) => {
        const detailBtn = page.locator('.el-table__body tr').first().locator('button').first()
        await detailBtn.waitFor({ state: 'visible', timeout: 10000 })
        await detailBtn.click()
        await page.locator('.section-title').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.locator('.section-title').first().scrollIntoViewIfNeeded().catch(() => {})
        await page.waitForTimeout(300)
      },
    },
    {
      scene: 'sales-order-fulfill-dialog',
      module: 'sales',
      flow: 'sales-lifecycle',
      step: 'order-fulfill',
      route: '/admin/sales/order',
      purpose: '销售订单行出库交付弹窗',
      prepare: async (page) => {
        await page.locator('.el-table__body tr').first().locator('button').first().click()
        await page.locator('.section-title').first().waitFor({ state: 'visible', timeout: 8000 })
        const deliverBtn = page.locator('.el-table').nth(1).locator('.el-button--primary').first()
        await deliverBtn.waitFor({ state: 'visible', timeout: 8000 })
        await deliverBtn.click()
        const dialog = page.locator('.el-dialog:visible').first()
        await dialog.waitFor({ state: 'visible', timeout: 8000 })
        await dialog.locator('input.el-input__inner').first().fill('1')
        await page.waitForTimeout(250)
      },
    },
    {
      scene: 'sales-order-return-dialog',
      module: 'sales',
      flow: 'sales-lifecycle',
      step: 'order-return',
      route: '/admin/sales/order',
      purpose: '销售订单行客户销退弹窗（关联原出库动作 ID）',
      prepare: async (page) => {
        await page.locator('.el-table__body tr').first().locator('button').first().click()
        await page.locator('.section-title').first().waitFor({ state: 'visible', timeout: 8000 })
        const retBtn = page.locator('.el-table').nth(1).locator('.el-button--warning').first()
        await retBtn.waitFor({ state: 'visible', timeout: 8000 })
        await retBtn.click()
        const dialog = page.locator('.el-dialog:visible').first()
        await dialog.waitFor({ state: 'visible', timeout: 8000 })
        await dialog.locator('input.el-input__inner').first().fill('1')
        await page.waitForTimeout(250)
      },
    },

    // --- 库存（3 场景）---
    {
      scene: 'inventory-warehouse-create-dialog',
      module: 'inventory',
      flow: 'warehouse-governance',
      step: 'warehouse-create',
      route: '/admin/inventory/warehouse',
      purpose: '新建物理仓库表单弹窗（仓库编码、名称与归属法人）',
      prepare: async (page) => {
        await page.locator('.omni-page-header .el-button--primary').first().click()
        const dialog = page.locator('.el-dialog:visible').first()
        await dialog.waitFor({ state: 'visible', timeout: 8000 })
        const inputs = dialog.locator('input.el-input__inner')
        await inputs.nth(0).fill('WH-DEMO-02')
        await inputs.nth(1).fill('South China Spare Warehouse')
        await page.waitForTimeout(250)
      },
    },
    {
      scene: 'inventory-stocktake-dialog',
      module: 'inventory',
      flow: 'inventory-lifecycle',
      step: 'stocktake-create',
      route: '/admin/inventory/stocktake',
      purpose: '库存盘点录入确认弹窗（仓库、SKU、实盘数量与差异原因）',
      prepare: async (page) => {
        await page.locator('.omni-page-header .el-button--primary').first().click()
        const dialog = page.locator('.el-dialog:visible').first()
        await dialog.waitFor({ state: 'visible', timeout: 8000 })
        const inputs = dialog.locator('input.el-input__inner')
        await inputs.nth(1).fill('SKU-PILOT-001')
        await inputs.nth(3).fill('STK-WIKI-DEMO-01')
        await inputs.nth(4).fill('7')
        await page.waitForTimeout(250)
      },
    },
    {
      scene: 'inventory-stocktake-result',
      module: 'inventory',
      flow: 'inventory-lifecycle',
      step: 'stocktake-result',
      route: '/admin/inventory/stocktake',
      purpose: '按 SKU 精准检索后的盘点差异明细与不可变移动流水追踪表',
      prepare: async (page) => {
        const firstSkuCell = page.locator('.el-table__body tr').first().locator('td').nth(1)
        await firstSkuCell.waitFor({ state: 'visible', timeout: 10000 })
        const skuText = (await firstSkuCell.innerText()).trim()
        const inputs = page.locator('.el-card input.el-input__inner')
        await inputs.nth(1).fill(skuText)
        await page.locator('.el-card button[type="submit"]').first().click()
        await page.waitForTimeout(500)
        assert.ok((await page.locator('.el-table__body tr').count()) >= 1, '盘点过滤结果为空')
      },
    },

    // --- 制造（4 场景）---
    {
      scene: 'manufacturing-mrp-unmapped-warning',
      module: 'manufacturing',
      flow: 'manufacturing-lifecycle',
      step: 'mrp-run-and-expand',
      route: '/admin/manufacturing/plan',
      purpose: 'MRP 计划展开自制/补货建议行及运行 MRP 参数弹窗',
      prepare: async (page) => {
        const expand = page.locator('.el-table__expand-icon').first()
        if (await expand.count()) {
          await expand.click()
          await page.waitForTimeout(300)
        }
        await page.locator('.header-actions .el-button--primary').first().click()
        await page.locator('.el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
      },
    },
    {
      scene: 'manufacturing-wo-issue-dialog',
      module: 'manufacturing',
      flow: 'manufacturing-lifecycle',
      step: 'wo-issue',
      route: '/admin/manufacturing/work-order',
      purpose: '生产工单领料出库弹窗（扣减原料库存并按加权均价归集材料成本）',
      prepare: async (page) => {
        await page.locator('.el-table__body tr').first().locator('.el-button--primary').first().click()
        const dialog = page.locator('.el-dialog:visible').first()
        await dialog.waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(250)
      },
    },
    {
      scene: 'manufacturing-wo-report-minutes-dialog',
      module: 'manufacturing',
      flow: 'manufacturing-lifecycle',
      step: 'wo-report',
      route: '/admin/manufacturing/work-order',
      purpose: '生产工单工序报工弹窗（按分钟录入实作工时并按费率计提人工/制造费）',
      prepare: async (page) => {
        // 选中存在未确认工序的工单行（如 WO-TRACE-001）
        const rows = page.locator('.el-table__body tr')
        const count = await rows.count()
        let opened = false
        for (let i = 0; i < count; i++) {
          const btn = rows.nth(i).locator('button').nth(2)
          if (await btn.isEnabled()) {
            await btn.click()
            opened = true
            break
          }
        }
        assert.ok(opened, '未找到可报工的未确认工序工单')
        await page.locator('.el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
      },
    },
    {
      scene: 'manufacturing-wo-trace-dialog',
      module: 'manufacturing',
      flow: 'manufacturing-lifecycle',
      step: 'wo-trace',
      route: '/admin/manufacturing/work-order',
      purpose: '生产工单原料与成品批次血缘追溯弹窗',
      prepare: async (page) => {
        await page.locator('.el-table__body tr').first().locator('button').last().click()
        await page.locator('.el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(300)
      },
    },
  ],
})
