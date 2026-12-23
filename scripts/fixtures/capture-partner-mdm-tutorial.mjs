/**
 * BP-MDM-2026 客商主数据治理、财务账期信控、工作台抽屉及资产独立审批四语 1440x900 实景采图脚本。
 * 所有交互场景均附带显式 DOM 状态断言。
 */
import assert from 'node:assert/strict'
import { runCaptureSuite } from './erp-wiki-capture-lib.mjs'

await runCaptureSuite({
  suiteName: 'partner-mdm-tutorial',
  scriptPath: 'scripts/fixtures/capture-partner-mdm-tutorial.mjs',
  scenes: [
    {
      scene: 'master-overview',
      module: 'master-tutorial',
      flow: 'master-overview',
      step: 'entry',
      route: '/admin/master/overview',
      purpose: '主数据管理概览页（含 7 个治理台账快捷入口）',
    },
    {
      scene: 'master-partner',
      module: 'master-tutorial',
      flow: 'master-partner',
      step: 'list',
      route: '/admin/master/partner',
      purpose: '统一客商主数据台账（正交三态与黑名单双标签）',
    },
    {
      scene: 'master-partner-wizard',
      module: 'master-tutorial',
      flow: 'master-partner-wizard',
      step: 'create-or-edit',
      route: '/admin/master/partner',
      purpose: '客商建档向导与预判重弹窗',
      prepare: async (page) => {
        const btn = page.locator('.page-header .el-button--primary').first()
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        await btn.click()
        await page.locator('.el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
      },
    },
    {
      scene: 'master-partner-360',
      module: 'master-tutorial',
      flow: 'master-partner-360',
      step: 'detail',
      route: '/admin/master/partner',
      purpose: '统一客商 360 抽屉（基础档案、法人绑定、子资源与变更 Diff）',
      prepare: async (page) => {
        const link = page.locator('.el-table__body .el-link').first()
        await link.waitFor({ state: 'visible', timeout: 10000 })
        await link.click()
        await page.locator('.el-drawer:visible').first().waitFor({ state: 'visible', timeout: 8000 })
      },
    },
    {
      scene: 'master-partner-review',
      module: 'master-tutorial',
      flow: 'master-partner-review',
      step: 'key-action',
      route: '/admin/master/partner-review',
      purpose: '客商审核台（两阶段准入与敏感字段变更审批）',
    },
    {
      scene: 'master-partner-policy',
      module: 'master-tutorial',
      flow: 'master-partner-policy',
      step: 'list',
      route: '/admin/master/partner-policy',
      purpose: '客商治理策略配置页',
    },
    {
      scene: 'master-partner-group',
      module: 'master-tutorial',
      flow: 'master-partner-group',
      step: 'list',
      route: '/admin/master/partner-group',
      purpose: '关联客商群组台账',
    },
    {
      scene: 'finance-overview',
      module: 'finance-tutorial',
      flow: 'finance-overview',
      step: 'entry',
      route: '/admin/finance/overview',
      purpose: '财务管理概览页（含全部 16 个财务独立页快捷入口）',
    },
    {
      scene: 'finance-partner-finance',
      module: 'finance-tutorial',
      flow: 'finance-partner-finance',
      step: 'list',
      route: '/admin/finance/partner-finance',
      purpose: '财务客商与账期汇率页（付款条件、三层结算规则、客商汇率与逾期）',
    },
    {
      scene: 'finance-credit-pool',
      module: 'finance-tutorial',
      flow: 'finance-credit-pool',
      step: 'key-action',
      route: '/admin/finance/credit-pool',
      purpose: '客商信控与资金池页（额度管理、预收缓冲与 Append-Only 流水）',
    },
    {
      scene: 'finance-ar-ledger',
      module: 'finance-tutorial',
      flow: 'finance-ar-ledger',
      step: 'list',
      route: '/admin/finance/ar',
      purpose: '客户应收往来双页签页（应收发票与收款单取消红冲）',
    },
    {
      scene: 'platform-app-drawer',
      module: 'platform',
      flow: 'workspace-overview-ia',
      step: 'app-drawer',
      route: '/workspace/overview',
      purpose: '顶栏全局应用抽屉（按 5 大业务域分组呈现 16 个应用模块）',
      prepare: async (page) => {
        const trigger = page.locator('button.console-header__apps').first()
        await trigger.waitFor({ state: 'visible', timeout: 10000 })
        await trigger.click()
        await page.locator('.el-drawer:visible').first().waitFor({ state: 'visible', timeout: 8000 })
      },
    },
    {
      scene: 'crm-customers',
      module: 'crm-tutorial',
      flow: 'crm-customers',
      step: 'list',
      route: '/admin/crm/customer',
      purpose: 'CRM 客户管理列表（正交黑名单双标签与查看统一客商 360 入口）',
    },
    {
      scene: 'srm-suppliers',
      module: 'srm-tutorial',
      flow: 'srm-suppliers',
      step: 'list',
      route: '/admin/srm/supplier',
      purpose: 'SRM 供应商列表（正交黑名单双标签与查看统一客商 360 入口）',
    },
    {
      scene: 'asset-transfer-approval',
      module: 'asset-tutorial',
      flow: 'asset-transfer-approval',
      step: 'key-action',
      route: '/admin/asset/transfer',
      purpose: '资产调拨审批与状态追踪独立页面（区别于工作台通用审批页与资产处置页）',
      prepare: async (page) => {
        await page.locator('.el-table').first().waitFor({ state: 'visible', timeout: 10000 })
        assert.ok(page.url().includes('/admin/asset/transfer'), '未能停留在资产调拨页')
      },
    },
    {
      scene: 'asset-disposal-approval',
      module: 'asset-tutorial',
      flow: 'asset-disposal-approval',
      step: 'key-action',
      route: '/admin/asset/disposal',
      purpose: '资产处置审批与状态追踪独立页面（区别于工作台通用审批页与资产调拨页）',
      prepare: async (page) => {
        await page.locator('.el-table').first().waitFor({ state: 'visible', timeout: 10000 })
        assert.ok(page.url().includes('/admin/asset/disposal'), '未能停留在资产处置页')
      },
    },
  ],
})
