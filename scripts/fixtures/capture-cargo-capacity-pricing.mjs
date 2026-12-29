/**
 * WP-1 Step 1.2：采集航空货运「工作台目录 + 航班运力 + 运价配额」8 场景四语 1440x900 真实截图。
 */
import assert from 'node:assert/strict'
import { runCaptureSuite } from './erp-wiki-capture-lib.mjs'

await runCaptureSuite({
  suiteName: 'cargo-capacity-pricing',
  scriptPath: 'scripts/fixtures/capture-cargo-capacity-pricing.mjs',
  scenes: [
    {
      scene: 'cargo-workspace-catalog',
      module: 'cargo-tutorial',
      flow: 'cargo-workspace',
      step: 'apps-catalog',
      route: '/workspace/overview',
      purpose: '工作台应用目录中的航空货运业务域入口（订舱管理、航班运力、运价与配额）',
      prepare: async (page) => {
        const appsTab = page.locator('button.ws-subnav__tab[role="tab"]').nth(1)
        await appsTab.waitFor({ state: 'visible', timeout: 10000 })
        await appsTab.click()
        await page.waitForTimeout(450)
        assert.equal(await appsTab.getAttribute('aria-selected'), 'true', '未能切换至应用目录视角')
        // 滚动至航空货运分组确保其位于首屏可视区
        const cargoSection = page.locator('[data-domain-id="cargo-ops"], .app-domain-group, .domain-section').filter({ hasText: /flight|booking|航班|订舱|貨物|항공/i }).first()
        if (await cargoSection.count()) {
          await cargoSection.scrollIntoViewIfNeeded().catch(() => {})
          await page.waitForTimeout(250)
        }
      },
    },
    {
      scene: 'flight-overview',
      module: 'cargo-tutorial',
      flow: 'flight-capacity',
      step: 'overview',
      route: '/admin/flight/overview',
      purpose: '航班运力概览页',
    },
    {
      scene: 'flight-airport-route',
      module: 'cargo-tutorial',
      flow: 'flight-capacity',
      step: 'airport-route',
      route: '/admin/flight/airport-route',
      purpose: '机场与联运规则配置页（9 个种子机场、RFS 卡车路线与 PVG 联程规则）',
    },
    {
      scene: 'flight-schedule',
      module: 'cargo-tutorial',
      flow: 'flight-capacity',
      step: 'schedule',
      route: '/admin/flight/schedule',
      purpose: '14 天动态航班排班与业载台账（126 个航段）',
    },
    {
      scene: 'pricing-overview',
      module: 'cargo-tutorial',
      flow: 'pricing-quota',
      step: 'overview',
      route: '/admin/pricing/overview',
      purpose: '运价与配额管理概览页',
    },
    {
      scene: 'pricing-tariff',
      module: 'cargo-tutorial',
      flow: 'pricing-quota',
      step: 'tariff',
      route: '/admin/pricing/tariff',
      purpose: '产品、销售政策与 8 条阶梯运价管理页',
    },
    {
      scene: 'pricing-agreement-quota',
      module: 'cargo-tutorial',
      flow: 'pricing-quota',
      step: 'agreement-quota',
      route: '/admin/pricing/agreement-quota',
      purpose: '代理人协议配额管理页（AGM-PVG-LAX-2026 月度/日计划考核量）',
    },
    {
      scene: 'pricing-awb-stock',
      module: 'cargo-tutorial',
      flow: 'pricing-quota',
      step: 'awb-stock',
      route: '/admin/pricing/awb-stock',
      purpose: '112 运单号段与航班成本管理页（含 Mod7 号段实时校验入口）',
    },
  ],
})
