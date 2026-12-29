/**
 * WP-P09 Step 1：采集航空货运「运价增强能力」8 场景 × 4 语 = 32 张 1440x900 真实业务数据截图。
 * 覆盖：运价基础配置（6 页签）、运价协议工作台、精度安全绿红 Diff 抽屉、TACT/特货/杂费/指导价工作台、
 * 算价引擎 v2 追踪与国内票面开关、6 页签运单诊断器、5 页签考核量全景台、代理人门户 v2 透明报价。
 */
import assert from 'node:assert/strict'
import { runCaptureSuite } from './erp-wiki-capture-lib.mjs'

await runCaptureSuite({
  suiteName: 'cargo-pricing-enhanced',
  scriptPath: 'scripts/fixtures/capture-cargo-pricing-enhanced.mjs',
  scenes: [
    {
      scene: 'pricing-master-data',
      module: 'cargo-tutorial',
      flow: 'pricing-enhanced',
      step: 'master-data',
      route: '/admin/pricing/master-data',
      purpose: '运价基础配置 6 页签工作台（分组字典、重/密度级、ULD 基准重、区域精度与 30 天三跳汇率）',
    },
    {
      scene: 'pricing-agreement-list',
      module: 'cargo-tutorial',
      flow: 'pricing-enhanced',
      step: 'agreement-list',
      route: '/admin/pricing/agreement',
      purpose: '运价模板与协议全生命周期台账（含已发布 WEIGHTLEVEL、v2 调价草案、MDBL 泡重与 DBSY ALL-IN 协议）',
    },
    {
      scene: 'pricing-agreement-diff',
      module: 'cargo-tutorial',
      flow: 'pricing-enhanced',
      step: 'agreement-diff',
      route: '/admin/pricing/agreement',
      purpose: '协议版本精度安全绿红 Diff 抽屉（v1 vs v2 零 ×100 失真价格差异对照）',
      prepare: async (page) => {
        // 找到带有 Diff（warning 链接按钮）的 v2 协议行并点击打开原生 Diff 抽屉
        const diffBtn = page.locator('.el-table__body button.el-button--warning').first()
        await diffBtn.waitFor({ state: 'visible', timeout: 10000 })
        await diffBtn.click()
        await page.locator('.el-drawer:visible').first().waitFor({ state: 'visible', timeout: 10000 })
        await page.waitForTimeout(500)
      },
    },
    {
      scene: 'pricing-special-tariff',
      module: 'cargo-tutorial',
      flow: 'pricing-enhanced',
      step: 'special-tariff',
      route: '/admin/pricing/special-tariff',
      purpose: 'TACT 公布运价、特货倍率、杂费服务费、单票调整、指导价与 4 类规则 6 页签工作台',
    },
    {
      scene: 'pricing-calc-monitor',
      module: 'cargo-tutorial',
      flow: 'pricing-enhanced',
      step: 'calc-monitor-logs',
      route: '/admin/pricing/calc-monitor',
      purpose: '算价引擎 v2 监控与国内票面价动态开关页（追踪日志展示 AGREEMENT / TACT_N / ADJUST_ZQ 实算记录）',
      prepare: async (page) => {
        const logsTab = page.locator('.el-tabs__item').nth(1)
        await logsTab.waitFor({ state: 'visible', timeout: 10000 })
        await logsTab.click()
        await page.locator('.el-tab-pane:visible .el-table__row').first().waitFor({ state: 'visible', timeout: 10000 })
        await page.waitForTimeout(400)
      },
    },
    {
      scene: 'pricing-calc-diag-drawer',
      module: 'cargo-tutorial',
      flow: 'pricing-enhanced',
      step: 'calc-diag-drawer',
      route: '/admin/pricing/calc-monitor',
      purpose: '运单算价 6 页签全链路诊断抽屉（费用汇率、杂费明细、零漂移分摊、协议下钻与等宽过滤追踪树）',
      prepare: async (page) => {
        const logsTab = page.locator('.el-tabs__item').nth(1)
        await logsTab.waitFor({ state: 'visible', timeout: 10000 })
        await logsTab.click()
        const diagBtn = page.locator('.el-tab-pane:visible .el-table__body button.el-button--primary').first()
        await diagBtn.waitFor({ state: 'visible', timeout: 10000 })
        await diagBtn.click()
        await page.locator('.el-drawer:visible').first().waitFor({ state: 'visible', timeout: 10000 })
        await page.waitForTimeout(500)
      },
    },
    {
      scene: 'pricing-agreement-quota-enhanced',
      module: 'cargo-tutorial',
      flow: 'pricing-enhanced',
      step: 'quota-assessment-periods',
      route: '/admin/pricing/agreement-quota',
      purpose: '升级版 5 页签考核量全景工作台（多周期三口径完成率、运单 SS 明细、三调整池与空舱违约金）',
      prepare: async (page) => {
        const periodsTab = page.locator('.el-tabs__item').nth(1)
        await periodsTab.waitFor({ state: 'visible', timeout: 10000 })
        await periodsTab.click()
        await page.locator('.el-tab-pane:visible .el-table__row').first().waitFor({ state: 'visible', timeout: 10000 })
        await page.waitForTimeout(400)
      },
    },
    {
      scene: 'pricing-agent-portal-v2',
      module: 'cargo-tutorial',
      flow: 'pricing-enhanced',
      step: 'agent-portal-v2-quote',
      route: '/agent-portal',
      tokenKey: 'cargoAgentToken',
      username: 'cargo_agent_e2e',
      role: 'cargo_agent',
      allowPostPaths: ['/api/booking/portal/rates/simulate'],
      purpose: '代理人门户 v2 透明实时报价（展示命中来源 TACT_N、主运费、杂费明细表、佣金与算价追踪号）',
      prepare: async (page) => {
        const rateTab = page.locator('.el-tabs__item').nth(2)
        await rateTab.waitFor({ state: 'visible', timeout: 10000 })
        await rateTab.click()
        await page.waitForTimeout(300)
        await page.locator('.cargo-filter-bar button.el-button--primary').first().click()
        await page.locator('.el-descriptions').first().waitFor({ state: 'visible', timeout: 10000 })
        await page.waitForTimeout(400)
        assert.ok((await page.locator('.el-descriptions').count()) >= 1, 'v2 报价明细卡片未渲染')
      },
    },
  ],
})
