/**
 * WP-WIKI-02-S02：采集新工作台 IA 与主数据/参照数据治理四语 1440x900 真实截图。
 */
import assert from 'node:assert/strict'
import { runCaptureSuite } from './erp-wiki-capture-lib.mjs'

await runCaptureSuite({
  suiteName: 'workspace-mdm',
  scriptPath: 'scripts/fixtures/capture-workspace-mdm-tutorial.mjs',
  scenes: [
    {
      scene: 'platform-workspace',
      module: 'platform',
      flow: 'workspace-overview-ia',
      step: 'overview',
      route: '/workspace/overview',
      purpose: '新工作台概览开工桌面：2 张系统统计卡 + 4 张业务信号卡 + 右轨账户/最近访问/收藏',
    },
    {
      scene: 'platform-workspace-apps',
      module: 'platform',
      flow: 'workspace-overview-ia',
      step: 'apps-catalog',
      route: '/workspace/overview',
      purpose: '工作台独立全宽应用目录：5 大业务域与 16 个应用模块（master 归入平台与治理，base 显示字典与编码）',
      prepare: async (page) => {
        const appsTab = page.locator('button.ws-subnav__tab[role="tab"]').nth(1)
        await appsTab.waitFor({ state: 'visible', timeout: 10000 })
        await appsTab.click()
        await page.waitForTimeout(400)
        assert.equal(await appsTab.getAttribute('aria-selected'), 'true', '未能切换至应用目录视角')
      },
    },
    {
      scene: 'platform-app-drawer',
      module: 'platform',
      flow: 'workspace-overview-ia',
      step: 'app-drawer',
      route: '/workspace/overview',
      purpose: '顶栏全局应用抽屉，与工作台应用目录同源展示 5 域 16 模块',
      prepare: async (page) => {
        const trigger = page.locator('button.console-header__apps').first()
        await trigger.waitFor({ state: 'visible', timeout: 10000 })
        await trigger.click()
        await page.locator('.el-drawer:visible').first().waitFor({ state: 'visible', timeout: 8000 })
      },
    },
    {
      scene: 'platform-approvals',
      module: 'platform',
      flow: 'workspace-overview-ia',
      step: 'approvals-view',
      route: '/workspace/overview#approvals',
      purpose: '工作台独立待办审批全宽视角',
      prepare: async (page) => {
        const tab = page.locator('button.ws-subnav__tab[role="tab"]').nth(2)
        await tab.waitFor({ state: 'visible', timeout: 10000 })
        if ((await tab.getAttribute('aria-selected')) !== 'true') await tab.click()
        await page.waitForTimeout(400)
        assert.equal(await tab.getAttribute('aria-selected'), 'true', '未能切换至待办审批视角')
      },
    },
    {
      scene: 'platform-jobs',
      module: 'platform',
      flow: 'workspace-overview-ia',
      step: 'jobs-view',
      route: '/workspace/overview#my-tasks',
      purpose: '工作台独立个人任务全宽视角',
      prepare: async (page) => {
        const tabs = page.locator('button.ws-subnav__tab[role="tab"]')
        const tab = tabs.nth((await tabs.count()) - 1)
        await tab.waitFor({ state: 'visible', timeout: 10000 })
        if ((await tab.getAttribute('aria-selected')) !== 'true') await tab.click()
        await page.waitForTimeout(400)
        assert.equal(await tab.getAttribute('aria-selected'), 'true', '未能切换至个人任务视角')
      },
    },
    {
      scene: 'platform-dict-encoding',
      module: 'base',
      flow: 'dict-encoding',
      step: 'dict-list',
      route: '/admin/base/dict',
      purpose: '字典与编码管理页（包含 proc_material_unit、md_sku_category、asset_category 受控字典）',
    },
    {
      scene: 'master-overview',
      module: 'master',
      flow: 'master-governance',
      step: 'overview',
      route: '/admin/master/overview',
      purpose: '主数据管理概览页',
    },
    {
      scene: 'master-legal-entity',
      module: 'master',
      flow: 'master-governance',
      step: 'legal-entity',
      route: '/admin/master/legal-entity',
      purpose: '法人组织主数据台账（LE-PILOT-01）',
    },
    {
      scene: 'master-sku-dict-select',
      module: 'master',
      flow: 'master-governance',
      step: 'sku-dict-dialog',
      route: '/admin/master/sku',
      purpose: '标准 SKU 台账与新建弹窗，展示受控单位/品类字典下拉选择',
      prepare: async (page) => {
        const btn = page.locator('.omni-page-header__actions .el-button--primary, .el-card .el-button--primary').first()
        if (await btn.isVisible()) await btn.click()
      },
    },
    {
      scene: 'master-partner',
      module: 'master',
      flow: 'master-governance',
      step: 'partner',
      route: '/admin/master/partner',
      purpose: '统一交易伙伴主数据台账（支持客户/供应商双角色）',
    },
    {
      scene: 'master-source-mapping',
      module: 'master',
      flow: 'master-governance',
      step: 'source-mapping',
      route: '/admin/master/source-mapping',
      purpose: '来源映射与冲突复核页面',
    },
    {
      scene: 'master-source-mapping-import',
      module: 'master',
      flow: 'master-governance',
      step: 'source-mapping-import',
      route: '/admin/master/source-mapping',
      purpose: '来源映射批量导入弹窗',
      prepare: async (page) => {
        const btn = page.locator('.omni-page-header__actions .el-button--primary, .el-button--primary').first()
        if (await btn.isVisible()) await btn.click()
      },
    },
    {
      scene: 'inventory-warehouse-locations',
      module: 'inventory',
      flow: 'warehouse-governance',
      step: 'warehouse-and-locations',
      route: '/admin/inventory/warehouse',
      purpose: '仓库与库位参照数据治理页及库位抽屉（WH-WIKI-01 及其下属库位）',
      prepare: async (page) => {
        const locBtn = page.locator('.el-table__body-wrapper tbody tr').first().locator('button').first()
        if (await locBtn.isVisible()) await locBtn.click()
      },
    },
    {
      scene: 'finance-account',
      module: 'finance',
      flow: 'account-governance',
      step: 'account-list',
      route: '/admin/finance/account',
      purpose: '会计科目参照数据治理页（总账科目表与启停控制）',
    },
    {
      scene: 'finance-exchange-rate',
      module: 'finance',
      flow: 'exchange-rate-governance',
      step: 'rate-list',
      route: '/admin/finance/exchange-rate',
      purpose: '多账簿外币汇率快照治理页（USD->CNY）',
    },
    {
      scene: 'finance-tax-config',
      module: 'finance',
      flow: 'tax-config-governance',
      step: 'tax-config-list',
      route: '/admin/finance/tax-config',
      purpose: '外部税务配置版本治理页（VAT13）',
    },
  ],
})
