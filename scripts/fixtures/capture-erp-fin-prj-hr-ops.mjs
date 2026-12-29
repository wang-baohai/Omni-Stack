/**
 * WP-3 Step 3.3：采集 ERP「财务 + 项目 + 人力」10 个交互与风控场景四语 1440x900 真实截图。
 */
import assert from 'node:assert/strict'
import { runCaptureSuite } from './erp-wiki-capture-lib.mjs'

await runCaptureSuite({
  suiteName: 'erp-fin-prj-hr-ops',
  scriptPath: 'scripts/fixtures/capture-erp-fin-prj-hr-ops.mjs',
  scenes: [
    // --- 财务（4 场景）---
    {
      scene: 'finance-invoice-match-rematch-dialog',
      module: 'finance',
      flow: 'finance-lifecycle',
      step: 'invoice-rematch',
      route: '/admin/finance/invoice-match',
      purpose: '采购三单匹配差异核准与按原单重配弹窗',
      prepare: async (page) => {
        const btn = page.locator('.el-table__body button.el-button--primary').first()
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        await btn.click()
        await page.locator('.el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
      },
    },
    {
      scene: 'finance-credit-temp-limit-dialog',
      module: 'finance',
      flow: 'finance-credit-pool',
      step: 'credit-temp-limit',
      route: '/admin/finance/credit-pool',
      purpose: '客商信控资金池临时授信额度调整审批申请弹窗',
      prepare: async (page) => {
        const btn = page.locator('.el-table__body tr').first().locator('button').nth(1)
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        await btn.click()
        await page.locator('.el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
      },
    },
    {
      scene: 'finance-ar-receipt-cancel-dialog',
      module: 'finance',
      flow: 'finance-lifecycle',
      step: 'receipt-cancel',
      route: '/admin/finance/ar',
      purpose: '应收往来收款单页签及取消收款红冲回滚确认弹窗',
      prepare: async (page) => {
        const receiptsTab = page.locator('.el-tabs__item').nth(1)
        await receiptsTab.waitFor({ state: 'visible', timeout: 10000 })
        await receiptsTab.click()
        await page.waitForTimeout(450)
        const cancelBtn = page.locator('.el-tab-pane').nth(1).locator('button.el-button--danger').first()
        await cancelBtn.waitFor({ state: 'visible', timeout: 8000 })
        await cancelBtn.click()
        await page.locator('.el-message-box').first().waitFor({ state: 'visible', timeout: 8000 })
      },
    },
    {
      scene: 'finance-voucher-reverse-guard',
      module: 'finance',
      flow: 'finance-lifecycle',
      step: 'voucher-reverse',
      route: '/admin/finance/voucher',
      purpose: '总账已过账凭证人工红字冲销弹窗（受控子账凭证须回原子账处理）',
      prepare: async (page) => {
        const btn = page.locator('.el-table__body button.el-button--warning').first()
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        await btn.click()
        await page.locator('.el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
      },
    },

    // --- 项目（3 场景）---
    {
      scene: 'project-task-create-dialog',
      module: 'project',
      flow: 'project-lifecycle',
      step: 'task-create',
      route: '/admin/project/list',
      purpose: '项目 WBS 任务拆解新增弹窗',
      prepare: async (page) => {
        const btn = page.locator('.el-table__body tr').first().locator('button').first()
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        await btn.click()
        const dialog = page.locator('.el-dialog:visible').first()
        await dialog.waitFor({ state: 'visible', timeout: 8000 })
        const inputs = dialog.locator('input.el-input__inner')
        await inputs.nth(1).fill('System Integration Testing')
        await inputs.nth(2).fill('24')
        await page.waitForTimeout(250)
      },
    },
    {
      scene: 'project-timesheet-confirm-dialog',
      module: 'project',
      flow: 'project-lifecycle',
      step: 'timesheet-create',
      route: '/admin/project/timesheet',
      purpose: '项目成员工时填报弹窗（关联任务、工作日期与实作工时）',
      prepare: async (page) => {
        const btn = page.locator('.omni-page-header .el-button--primary').first()
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        if (await btn.isDisabled()) {
          // 切换到拥有 WBS 任务的项目
          const select = page.locator('.toolbar .el-select').first()
          await select.click()
          const options = page.locator('.el-select-dropdown__item:visible')
          const count = await options.count()
          for (let i = 0; i < count; i++) {
            if (i > 0) await select.click()
            await page.locator('.el-select-dropdown__item:visible').nth(i).click()
            await page.waitForTimeout(450)
            if (await btn.isEnabled()) break
          }
        }
        if (await btn.isEnabled()) {
          await btn.click()
          await page.locator('.el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        } else {
          // 若均无任务则填写费率与退回原因展示经理审批工具栏
          await page.locator('.toolbar input.el-input__inner').first().fill('150.000000')
          await page.waitForTimeout(300)
        }
      },
    },
    {
      scene: 'project-profit-voucher-drilldown',
      module: 'project',
      flow: 'project-lifecycle',
      step: 'profit-drilldown',
      route: '/admin/project/profit',
      purpose: '项目盈利看板完整收支拆解与财务总账凭证明细下钻视图',
      prepare: async (page) => {
        const btn = page.locator('.toolbar .el-button--primary').first()
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        await btn.click()
        await page.waitForTimeout(800)
        // 向下滚动展示完整成本拆解与关联凭证表
        await page.evaluate(() => window.scrollBy(0, 260))
        await page.waitForTimeout(300)
      },
    },

    // --- 人力（3 场景）---
    {
      scene: 'hr-employee-create-dialog',
      module: 'hr',
      flow: 'hr-lifecycle',
      step: 'employee-create',
      route: '/admin/hr/employee',
      purpose: '新建员工档案弹窗（独立维护工号、法人、直属主管与系统账号映射）',
      prepare: async (page) => {
        await page.locator('.header-actions .el-button--primary').first().click()
        await page.locator('.el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
      },
    },
    {
      scene: 'hr-leave-apply-dialog',
      module: 'hr',
      flow: 'hr-lifecycle',
      step: 'leave-apply',
      route: '/admin/hr/leave',
      purpose: '员工休假申请发起弹窗（接入 erp-hr-leave-approval 审批流）',
      prepare: async (page) => {
        await page.locator('.header-actions .el-button--primary').first().click()
        await page.locator('.el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
      },
    },
    {
      scene: 'hr-payroll-three-stage-handoff',
      module: 'hr',
      flow: 'hr-lifecycle',
      step: 'payroll-stage1-preview',
      route: '/admin/hr/payroll',
      purpose: '薪酬三阶段链路：阶段一计薪输入考勤/休假汇总预览与冻结入口',
      prepare: async (page) => {
        const collapseHeader = page.locator('.payroll-inputs .el-collapse-item__header').first()
        await collapseHeader.waitFor({ state: 'visible', timeout: 10000 })
        await collapseHeader.click()
        await page.waitForTimeout(350)
        const inputs = page.locator('.payroll-inputs input.el-input__inner')
        await inputs.nth(0).fill('LE-PILOT-01')
        await inputs.nth(1).fill('2026-11')
        await inputs.nth(1).press('Enter')
        await page.locator('.payroll-inputs button[type="submit"]').first().click()
        await page.locator('.payroll-inputs .el-descriptions').first().waitFor({ state: 'visible', timeout: 10000 })
        assert.ok((await page.locator('.payroll-inputs .el-descriptions').count()) >= 1, '计薪输入预览汇总未加载')
      },
    },
  ],
})
