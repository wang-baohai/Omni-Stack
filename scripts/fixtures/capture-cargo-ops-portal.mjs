/**
 * WP-1 Step 1.4：采集航空货运「改单审核 + CBA 预配/FBL4 + 拉货补班/次日收益 + ULD + 规则开关 + 代理人门户」11 场景四语 1440x900 真实截图。
 */
import assert from 'node:assert/strict'
import { runCaptureSuite } from './erp-wiki-capture-lib.mjs'

async function loadCbaCk221(page) {
  const bar = page.locator('.cargo-filter-bar')
  await bar.waitFor({ state: 'visible', timeout: 10000 })
  const inputs = bar.locator('input.el-input__inner')
  await inputs.nth(0).fill('CK')
  await inputs.nth(1).fill('221')
  await inputs.nth(2).fill('2026-12-27')
  await inputs.nth(2).press('Enter')
  await inputs.nth(3).fill('PVG')
  await bar.locator('button.el-button--primary').click()
  await page.waitForTimeout(700)
}

await runCaptureSuite({
  suiteName: 'cargo-ops-portal',
  scriptPath: 'scripts/fixtures/capture-cargo-ops-portal.mjs',
  scenes: [
    {
      scene: 'booking-change-list',
      module: 'cargo-tutorial',
      flow: 'booking-change',
      step: 'change-list',
      route: '/admin/booking/change',
      purpose: '订舱改单审核台账（展示混合变更自动拆单 AGREED 与 APPLYING 记录）',
    },
    {
      scene: 'booking-change-review',
      module: 'cargo-tutorial',
      flow: 'booking-change',
      step: 'change-review',
      route: '/admin/booking/change',
      purpose: '四策略订舱变更申请弹窗（FLIGHT_EDIT / FLIGHT_UU / FLIGHT_TRANSFER / SALES_POLICY）',
      prepare: async (page) => {
        await page.locator('.cargo-actions .el-button--primary').first().click()
        const dialog = page.locator('.el-dialog:visible').first()
        await dialog.waitFor({ state: 'visible', timeout: 8000 })
      },
    },
    {
      scene: 'booking-cba-publish',
      module: 'cargo-tutorial',
      flow: 'booking-cba',
      step: 'cba-publish',
      route: '/admin/booking/cba',
      purpose: 'CBA 预配装机计划页（CK221 / 2026-12-27 v1 汇总、载运率 1.32% 与历史版本）',
      prepare: async (page) => {
        await loadCbaCk221(page)
        assert.ok((await page.locator('.cargo-alert').count()) >= 1, 'CBA 载运率提示横幅未渲染')
      },
    },
    {
      scene: 'booking-cba-fbl4',
      module: 'cargo-tutorial',
      flow: 'booking-cba',
      step: 'cba-fbl4',
      route: '/admin/booking/cba',
      allowPostPaths: ['/api/booking/cba/1/resend-fbl'],
      purpose: 'IATA 标准 FBL/4 报文预览弹窗',
      prepare: async (page) => {
        await loadCbaCk221(page)
        const btn = page.locator('.cargo-history-table button.el-button').first()
        await btn.waitFor({ state: 'visible', timeout: 8000 })
        await btn.click()
        await page.locator('.el-dialog:visible .cargo-fbl-box').waitFor({ state: 'visible', timeout: 8000 })
      },
    },
    {
      scene: 'booking-pull-goods',
      module: 'cargo-tutorial',
      flow: 'booking-pull-goods',
      step: 'pull-goods-list',
      route: '/admin/booking/pull-goods',
      purpose: '货站拉货补班明细页（PULL-D153572F 112-10254462 补班至 CK221 / 2026-12-28）',
      prepare: async (page) => {
        const pullTab = page.locator('.el-tabs__item').nth(1)
        await pullTab.waitFor({ state: 'visible', timeout: 8000 })
        await pullTab.click()
        await page.waitForTimeout(350)
      },
    },
    {
      scene: 'booking-pull-goods-revenue',
      module: 'cargo-tutorial',
      flow: 'booking-pull-goods',
      step: 'pull-goods-revenue',
      route: '/admin/booking/approve',
      purpose: '次日批舱看板（CK221 / 2026-12-28）拉货滚动收益 pullGoodsFee 5400.0000 展示',
      prepare: async (page) => {
        const bar = page.locator('.cargo-filter-bar')
        await bar.waitFor({ state: 'visible', timeout: 10000 })
        const inputs = bar.locator('input.el-input__inner')
        await inputs.nth(0).fill('CK')
        await inputs.nth(1).fill('221')
        await inputs.nth(2).fill('2026-12-28')
        await inputs.nth(2).press('Enter')
        await inputs.nth(3).fill('PVG')
        await inputs.nth(4).fill('LAX')
        await bar.locator('button.el-button--primary').click()
        await page.waitForTimeout(700)
        assert.ok((await page.locator('.cargo-kpi-card').count()) >= 4, '次日批舱看板 KPI 卡片未渲染')
      },
    },
    {
      scene: 'booking-uld-transfer',
      module: 'cargo-tutorial',
      flow: 'booking-uld',
      step: 'uld-transfer',
      route: '/admin/booking/uld-transfer',
      purpose: '板箱调拨订舱管理页与新建调拨入口',
      prepare: async (page) => {
        await page.locator('.cargo-actions .el-button--primary').first().click()
        await page.locator('.el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
      },
    },
    {
      scene: 'booking-approve-rules',
      module: 'cargo-tutorial',
      flow: 'booking-rules',
      step: 'approve-rules',
      route: '/admin/booking/approve-rule',
      purpose: '审批规则与 6 项租户级特征开关配置页（全部默认关闭安全基线）',
    },
    {
      scene: 'cargo-agent-portal-home',
      module: 'cargo-tutorial',
      flow: 'agent-portal',
      step: 'portal-home',
      route: '/agent-portal',
      tokenKey: 'cargoAgentToken',
      username: 'cargo_agent_e2e',
      role: 'cargo_agent',
      purpose: '独立代理人门户首页（AGT001 / SH0001 身份标签与我的订舱台账）',
    },
    {
      scene: 'cargo-agent-portal-booking',
      module: 'cargo-tutorial',
      flow: 'agent-portal',
      step: 'portal-rate-sim',
      route: '/agent-portal',
      tokenKey: 'cargoAgentToken',
      username: 'cargo_agent_e2e',
      role: 'cargo_agent',
      allowPostPaths: ['/api/booking/portal/rates/simulate'],
      purpose: '代理人门户实时阶梯运价试算页（PVG → LAX 150kg 实时试算 5400.0000 CNY）',
      prepare: async (page) => {
        const rateTab = page.locator('.el-tabs__item').nth(2)
        await rateTab.waitFor({ state: 'visible', timeout: 8000 })
        await rateTab.click()
        await page.waitForTimeout(300)
        await page.locator('.cargo-filter-bar button.el-button--primary').first().click()
        await page.locator('.el-descriptions').first().waitFor({ state: 'visible', timeout: 8000 })
      },
    },
    {
      scene: 'cargo-agent-portal-notify',
      module: 'cargo-tutorial',
      flow: 'agent-portal',
      step: 'portal-notify',
      route: '/agent-portal',
      tokenKey: 'cargoAgentToken',
      username: 'cargo_agent_e2e',
      role: 'cargo_agent',
      purpose: '代理人门户站内通知页（批复确认、分票与改单状态回执）',
      prepare: async (page) => {
        const notifyTab = page.locator('.el-tabs__item').nth(1)
        await notifyTab.waitFor({ state: 'visible', timeout: 8000 })
        await notifyTab.click()
        await page.waitForTimeout(350)
      },
    },
  ],
})
