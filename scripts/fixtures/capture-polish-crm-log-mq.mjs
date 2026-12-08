/**
 * WP-POLISH-04-S02：重采 CRM 全套 15 组 + 统一日志/MQ 2 组浅色新壳四语截图（17 组 × 4 语 = 68 PNG）。
 * 彻底替换旧深色主题与旧顶栏历史截图。
 */
import assert from 'node:assert/strict'
import { runCaptureSuite } from './erp-wiki-capture-lib.mjs'

await runCaptureSuite({
  suiteName: 'polish-crm-log-mq',
  scriptPath: 'scripts/fixtures/capture-polish-crm-log-mq.mjs',
  scenes: [
    {
      scene: 'crm-overview',
      module: 'crm',
      flow: 'crm-tutorial',
      step: 'overview',
      route: '/admin/crm/overview',
      purpose: 'CRM 销售概览：六张指标卡、销售漏斗与跟进提醒（浅色新壳）',
    },
    {
      scene: 'crm-leads',
      module: 'crm',
      flow: 'crm-tutorial',
      step: 'lead-list',
      route: '/admin/crm/lead',
      purpose: 'CRM 线索管理列表（浅色新壳）',
      prepare: async (page) => {
        await page.locator('.el-table').first().waitFor({ state: 'visible', timeout: 10000 })
      },
    },
    {
      scene: 'crm-lead-dialog',
      module: 'crm',
      flow: 'crm-tutorial',
      step: 'lead-create-dialog',
      route: '/admin/crm/lead',
      purpose: 'CRM 新建线索对话框（浅色新壳）',
      prepare: async (page) => {
        const btn = page.locator('.omni-page-header__actions .el-button--primary, .el-button--primary').first()
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        await btn.click()
        await page.locator('.el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
      },
    },
    {
      scene: 'crm-lead-validation',
      module: 'crm',
      flow: 'crm-tutorial',
      step: 'lead-validation',
      route: '/admin/crm/lead',
      purpose: 'CRM 新建线索必填校验提示（未填姓名时弹窗内直接拦截）',
      prepare: async (page) => {
        const btn = page.locator('.omni-page-header__actions .el-button--primary, .el-button--primary').first()
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        await btn.click()
        const dialog = page.locator('.el-dialog:visible').first()
        await dialog.waitFor({ state: 'visible', timeout: 8000 })
        const submitBtn = dialog.locator('.el-dialog__footer .el-button--primary').first()
        await submitBtn.click()
        await dialog.locator('.el-form-item__error').first().waitFor({ state: 'visible', timeout: 5000 })
      },
    },
    {
      scene: 'crm-lead-converted',
      module: 'crm',
      flow: 'crm-tutorial',
      step: 'lead-converted',
      route: '/admin/crm/lead',
      purpose: 'CRM 已转换状态线索列表（浅色新壳）',
      prepare: async (page) => {
        await page.locator('.el-table').first().waitFor({ state: 'visible', timeout: 10000 })
        const statusSelect = page.locator('.el-form .el-select').first()
        if (await statusSelect.isVisible()) {
          await statusSelect.click()
          await page.waitForTimeout(250)
          const opts = page.locator('.el-select-dropdown__item:visible')
          if ((await opts.count()) >= 4) {
            await opts.nth(3).click()
            await page.waitForTimeout(300)
          }
        }
      },
    },
    {
      scene: 'crm-customers',
      module: 'crm',
      flow: 'crm-tutorial',
      step: 'customer-list',
      route: '/admin/crm/customer',
      purpose: 'CRM 客户管理列表（浅色新壳）',
      prepare: async (page) => {
        await page.locator('.el-table').first().waitFor({ state: 'visible', timeout: 10000 })
      },
    },
    {
      scene: 'crm-customer-360',
      module: 'crm',
      flow: 'crm-tutorial',
      step: 'customer-360',
      route: '/admin/crm/customer',
      purpose: 'CRM 客户 360 全景详情视图（浅色新壳）',
      prepare: async (page) => {
        await page.locator('.el-table__body-wrapper tbody tr').first().waitFor({ state: 'visible', timeout: 10000 })
        const firstBtn = page.locator('.el-table__body-wrapper tbody tr').first().locator('button').first()
        await firstBtn.click()
        await page.locator('.el-drawer:visible, .el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
      },
    },
    {
      scene: 'crm-contacts',
      module: 'crm',
      flow: 'crm-tutorial',
      step: 'contact-list',
      route: '/admin/crm/contact',
      purpose: 'CRM 联系人管理列表（浅色新壳）',
      prepare: async (page) => {
        await page.locator('.el-table').first().waitFor({ state: 'visible', timeout: 10000 })
      },
    },
    {
      scene: 'crm-contacts-primary-actions',
      module: 'crm',
      flow: 'crm-tutorial',
      step: 'contact-actions',
      route: '/admin/crm/contact',
      purpose: 'CRM 联系人列表右侧设为主联系人与编辑操作区（浅色新壳）',
      prepare: async (page) => {
        await page.locator('.el-table').first().waitFor({ state: 'visible', timeout: 10000 })
      },
    },
    {
      scene: 'crm-opportunities',
      module: 'crm',
      flow: 'crm-tutorial',
      step: 'opportunity-list',
      route: '/admin/crm/opportunity',
      purpose: 'CRM 商机管理列表与销售阶段（浅色新壳）',
      prepare: async (page) => {
        await page.locator('.el-table').first().waitFor({ state: 'visible', timeout: 10000 })
      },
    },
    {
      scene: 'crm-opportunity-won',
      module: 'crm',
      flow: 'crm-tutorial',
      step: 'opportunity-won',
      route: '/admin/crm/opportunity',
      purpose: 'CRM 赢单商机记录视图（浅色新壳）',
      prepare: async (page) => {
        await page.locator('.el-table').first().waitFor({ state: 'visible', timeout: 10000 })
      },
    },
    {
      scene: 'crm-activities',
      module: 'crm',
      flow: 'crm-tutorial',
      step: 'activity-list',
      route: '/admin/crm/activity',
      purpose: 'CRM 跟进活动列表（浅色新壳）',
      prepare: async (page) => {
        await page.locator('.el-table').first().waitFor({ state: 'visible', timeout: 10000 })
      },
    },
    {
      scene: 'crm-activity-completed',
      module: 'crm',
      flow: 'crm-tutorial',
      step: 'activity-completed',
      route: '/admin/crm/activity',
      purpose: 'CRM 已完成跟进活动记录（浅色新壳）',
      prepare: async (page) => {
        await page.locator('.el-table').first().waitFor({ state: 'visible', timeout: 10000 })
      },
    },
    {
      scene: 'crm-lead-empty',
      module: 'crm',
      flow: 'crm-tutorial',
      step: 'lead-empty-filter',
      route: '/admin/crm/lead',
      purpose: 'CRM 线索空筛选结果提示（浅色新壳）',
      prepare: async (page) => {
        const input = page.locator('.el-form input.el-input__inner').first()
        await input.waitFor({ state: 'visible', timeout: 10000 })
        await input.fill('NO_MATCH_WIKI_99999')
        await input.press('Enter')
        await page.waitForTimeout(500)
        const emptyVisible = await page.locator('.el-table__empty-block, .el-empty').first().isVisible()
        assert.ok(emptyVisible, '空筛选未呈现空状态')
      },
    },
    {
      scene: 'crm-employee-403',
      module: 'crm',
      flow: 'crm-tutorial',
      step: 'access-denied-403',
      route: '/admin/crm/forbidden-preview',
      purpose: 'CRM 无权限访问受保护路由时的 403 提示页（浅色新壳）',
      allowApi4xx: true,
    },
    {
      scene: 'unified-logging-operlog',
      module: 'monitor',
      flow: 'logging-practice',
      step: 'operlog-list',
      route: '/admin/base/operlog',
      purpose: '运维监控 → 操作日志查询页面（浅色新壳）',
      prepare: async (page) => {
        await page.locator('.el-table').first().waitFor({ state: 'visible', timeout: 10000 })
      },
    },
    {
      scene: 'unified-mq-records',
      module: 'monitor',
      flow: 'mq-practice',
      step: 'mq-records-list',
      route: '/admin/base/mqmessage',
      purpose: '运维监控 → MQ 消息管理列表（浅色新壳）',
      prepare: async (page) => {
        await page.locator('.el-table').first().waitFor({ state: 'visible', timeout: 10000 })
      },
    },
  ],
})
