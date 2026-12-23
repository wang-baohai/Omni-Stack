/**
 * Wiki 截图全面焕新 — 阶段 1（P0 菜单树/计数一致性 + P1 页面控件与前置微修复复采）。
 * 覆盖主数据（5 组）、财务（6 组）、平台工作台/调度/字典/流程（6 组）、项目与库存（3 组），共 20 组 × 4 语 = 80 张 1440x900 实景图。
 */
import assert from 'node:assert/strict'
import { runCaptureSuite } from './erp-wiki-capture-lib.mjs'

await runCaptureSuite({
  suiteName: 'wiki-refresh-stage1',
  scriptPath: 'scripts/fixtures/capture-wiki-refresh-stage1.mjs',
  scenes: [
    // ===== 主数据管理（补齐 8 项侧栏菜单 + 优化客商三态标签列） =====
    {
      scene: 'master-legal-entity',
      module: 'master',
      flow: 'master-governance',
      step: 'master-legal-entity',
      route: '/admin/master/legal-entity',
      purpose: '主数据法人实体页（含最新 8 项侧栏菜单）',
    },
    {
      scene: 'master-sku-dict-select',
      module: 'master',
      flow: 'master-governance',
      step: 'master-sku-dict-select',
      route: '/admin/master/sku',
      purpose: '物料与 SKU 主数据页（含最新 8 项侧栏菜单）',
    },
    {
      scene: 'master-source-mapping',
      module: 'master',
      flow: 'master-governance',
      step: 'master-source-mapping',
      route: '/admin/master/source-mapping',
      purpose: '来源映射与复核页（含最新 8 项侧栏菜单）',
    },
    {
      scene: 'master-source-mapping-import',
      module: 'master',
      flow: 'master-governance',
      step: 'master-source-mapping-import',
      route: '/admin/master/source-mapping',
      purpose: '来源映射批量导入弹窗（含最新 8 项侧栏菜单）',
      prepare: async (page) => {
        const btn = page.locator('.omni-page-header .el-button--primary, main .el-button--primary').first()
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        await btn.click()
        await page.locator('.el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(400)
      },
    },
    {
      scene: 'master-partner',
      module: 'master',
      flow: 'master-governance',
      step: 'master-partner',
      route: '/admin/master/partner',
      purpose: '统一客商主数据台账（优化正交三态标签换行，无横向截断）',
    },

    // ===== 财务管理（补齐「往来与结算」7 项子菜单 + 修正概览分组 + 填充信控资金池） =====
    {
      scene: 'finance-overview',
      module: 'finance',
      flow: 'finance-lifecycle',
      step: 'finance-overview',
      route: '/admin/finance/overview',
      purpose: '财务概览页（快捷入口分组与左侧三分组菜单完全对齐）',
    },
    {
      scene: 'finance-invoice-match',
      module: 'finance',
      flow: 'finance-lifecycle',
      step: 'finance-invoice-match',
      route: '/admin/finance/invoice-match',
      purpose: '应付发票匹配页（往来与结算展开完整 7 项子菜单）',
    },
    {
      scene: 'finance-supplier-payment',
      module: 'finance',
      flow: 'finance-lifecycle',
      step: 'finance-supplier-payment',
      route: '/admin/finance/supplier-payment',
      purpose: '供应商付款页（往来与结算展开完整 7 项子菜单）',
    },
    {
      scene: 'finance-payroll-payment',
      module: 'finance',
      flow: 'finance-lifecycle',
      step: 'finance-payroll-payment',
      route: '/admin/finance/payroll-payment',
      purpose: '薪酬付款页（往来与结算展开完整 7 项子菜单）',
    },
    {
      scene: 'finance-project-finance',
      module: 'finance',
      flow: 'finance-lifecycle',
      step: 'finance-project-finance',
      route: '/admin/finance/project-finance',
      purpose: '项目费控与付款页（往来与结算展开完整 7 项子菜单）',
    },
    {
      scene: 'finance-credit-pool',
      module: 'finance',
      flow: 'finance-credit-pool',
      step: 'finance-credit-pool',
      route: '/admin/finance/credit-pool',
      purpose: '客商信控与资金池（展示真实资金池记录与有效额度指标）',
      prepare: async (page) => {
        await page.locator('.el-table__body tr').first().waitFor({ state: 'visible', timeout: 10000 })
      },
    },

    // ===== 平台与工作台 / 调度 / 流程 / 字典 =====
    {
      scene: 'platform-workspace',
      module: 'platform-tutorial',
      flow: 'workspace',
      step: 'overview',
      route: '/workspace/overview',
      purpose: '个人工作台最新概览驾驶舱（12/21 IA 终版）',
    },
    {
      scene: 'platform-workspace-apps',
      module: 'platform-tutorial',
      flow: 'workspace',
      step: 'apps',
      route: '/workspace/overview',
      purpose: '个人工作台独立「应用目录」视角（含最新财务 17、主数据 8 菜单计数）',
      prepare: async (page) => {
        const tabs = page.locator('button.ws-subnav__tab[role="tab"]')
        await tabs.nth(1).waitFor({ state: 'visible', timeout: 10000 })
        await tabs.nth(1).click()
        await page.waitForTimeout(500)
        assert.equal(await tabs.nth(1).getAttribute('aria-selected'), 'true', '未能切换至应用目录视角')
      },
    },
    {
      scene: 'platform-workflow-models',
      module: 'platform-tutorial',
      flow: 'workflow-models',
      step: 'list',
      route: '/admin/workflow/model',
      purpose: '流程模型列表（含最新 11 套审批模型，含客商治理与信控审批）',
    },
    {
      scene: 'platform-jobs',
      module: 'platform-tutorial',
      flow: 'jobs',
      step: 'jobs-view',
      route: '/workspace/overview#my-tasks',
      purpose: '个人工作台「个人任务」视角（无弹窗遮挡）',
      prepare: async (page) => {
        const tabs = page.locator('button.ws-subnav__tab[role="tab"]')
        const jobsTab = tabs.nth((await tabs.count()) - 1)
        await jobsTab.waitFor({ state: 'visible', timeout: 10000 })
        if ((await jobsTab.getAttribute('aria-selected')) !== 'true') {
          await jobsTab.click()
          await page.waitForTimeout(500)
        }
        assert.equal(await jobsTab.getAttribute('aria-selected'), 'true', '未能切换至个人任务视角')
      },
    },
    {
      scene: 'xxl-job-create-form',
      module: 'scheduling-workspace',
      flow: 'personal-create',
      step: 'create-dialog',
      route: '/workspace/overview#my-tasks',
      purpose: '个人任务创建对话框（完整可见，无 Toast 遮挡与截断）',
      prepare: async (page) => {
        const tabs = page.locator('button.ws-subnav__tab[role="tab"]')
        const jobsTab = tabs.nth((await tabs.count()) - 1)
        await jobsTab.waitFor({ state: 'visible', timeout: 10000 })
        if ((await jobsTab.getAttribute('aria-selected')) !== 'true') {
          await jobsTab.click()
          await page.waitForTimeout(500)
        }
        const createBtn = page.locator('main .el-button--primary').first()
        await createBtn.waitFor({ state: 'visible', timeout: 10000 })
        await createBtn.click()
        const dialog = page.locator('.el-dialog:visible').first()
        await dialog.waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(500)
      },
    },
    {
      scene: 'platform-dict-encoding',
      module: 'platform-tutorial',
      flow: 'dict',
      step: 'list',
      route: '/admin/base/dict',
      purpose: '字典与编码管理页（优化左表列宽，编辑与删除按钮完整显示）',
    },

    // ===== 项目与库存 =====
    {
      scene: 'project-list-tasks',
      module: 'project',
      flow: 'project-lifecycle',
      step: 'project-list-tasks',
      route: '/admin/project/list',
      purpose: '项目台账与任务页（选中含任务的 Pilot Project 展示下方任务表）',
      prepare: async (page) => {
        const pilotRow = page.locator('.el-table__body tr', { hasText: 'PRJ-PILOT-001' }).first()
        await pilotRow.waitFor({ state: 'visible', timeout: 10000 })
        await pilotRow.click()
        await page.waitForTimeout(600)
      },
    },
    {
      scene: 'project-profit',
      module: 'project',
      flow: 'project-lifecycle',
      step: 'project-profit',
      route: '/admin/project/profit',
      purpose: '项目利润页（展示 12/22 新增账期控件与完整盈利报表）',
      prepare: async (page) => {
        // 优先选择 Pilot Project 再点击查询盈利
        const select = page.locator('.toolbar .el-select').first()
        await select.waitFor({ state: 'visible', timeout: 10000 })
        await select.click()
        await page.waitForTimeout(300)
        const opt = page.locator('.el-select-dropdown__item', { hasText: 'Pilot Project' }).first()
        if (await opt.isVisible().catch(() => false)) {
          await opt.click()
          await page.waitForTimeout(200)
        } else {
          await page.keyboard.press('Escape')
        }
        const queryBtn = page.locator('.toolbar .el-button--primary').first()
        await queryBtn.click()
        await page.waitForTimeout(800)
      },
    },
    {
      scene: 'inventory-overview',
      module: 'inventory',
      flow: 'inventory-lifecycle',
      step: 'inventory-overview',
      route: '/admin/inventory/overview',
      purpose: '库存概览页（快捷入口已补齐「仓库与库位」）',
    },
  ],
})
