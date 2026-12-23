/**
 * Wiki 截图全面焕新 — 阶段 2.2：采购全功能教程（方案 A 精简 16 组 × 4 语 = 64 张新壳实景图）。
 * 覆盖全部 12 项 procurement-tutorial 必检流程 + 三视口规则匹配试算 + 403 越权拦截。
 */
import { runCaptureSuite } from './erp-wiki-capture-lib.mjs'

async function runRuleMatchPreview(page) {
  // 在首个卡片（RuleMatchTester）中选择具体品类并填入金额 1000.00，再点击测试匹配
  const card = page.locator('main .el-card').first()
  await card.waitFor({ state: 'visible', timeout: 10000 })
  const catSelect = card.locator('.el-select').first()
  await catSelect.click()
  await page.waitForTimeout(300)
  const firstOpt = page.locator('.el-select-dropdown:visible .el-select-dropdown__item').first()
  await firstOpt.waitFor({ state: 'visible', timeout: 8000 })
  await firstOpt.click()
  await page.waitForTimeout(200)
  const amountInput = card.locator('.el-input__inner').last()
  await amountInput.fill('1000.00')
  const previewBtn = card.locator('button.el-button--primary').first()
  await previewBtn.click()
  await page.waitForTimeout(900)
}

await runCaptureSuite({
  suiteName: 'wiki-refresh-procurement',
  scriptPath: 'scripts/fixtures/capture-wiki-refresh-procurement.mjs',
  scenes: [
    {
      scene: 'procurement-overview',
      module: 'procurement-tutorial',
      flow: 'procurement-overview',
      step: 'entry',
      route: '/admin/procurement/overview',
      purpose: '采购概览（修复执行中订单数数值求和 Bug 后的真实看板）',
    },
    {
      scene: 'procurement-material-category',
      module: 'procurement-tutorial',
      flow: 'procurement-material-category',
      step: 'list',
      route: '/admin/procurement/material',
      purpose: '物料目录页的品类树与物料列表',
    },
    {
      scene: 'procurement-material',
      module: 'procurement-tutorial',
      flow: 'procurement-material',
      step: 'create-or-edit',
      route: '/admin/procurement/material',
      purpose: '新建物料弹窗（品类、计量单位与纳入资产管理选项）',
      prepare: async (page) => {
        const btn = page.locator('main .el-button--primary').first()
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        await btn.click()
        await page.locator('.el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(400)
      },
    },
    {
      scene: 'procurement-approval-route',
      module: 'procurement-tutorial',
      flow: 'procurement-approval-route',
      step: 'list',
      route: '/admin/procurement/approval-route',
      purpose: '请购审批规则列表、覆盖状态与试算区',
    },
    {
      scene: 'procurement-tutorial-rule-match',
      module: 'procurement',
      flow: 'approval-rule-match',
      step: 'key-action',
      route: '/admin/procurement/approval-route',
      allowPostPaths: ['/api/procurement/approval-route/match-preview'],
      purpose: '桌面端请购审批规则试算命中结果（1440x900）',
      prepare: runRuleMatchPreview,
    },
    {
      scene: 'procurement-tutorial-rule-match-mobile',
      module: 'procurement',
      flow: 'approval-rule-match',
      step: 'key-action',
      route: '/admin/procurement/approval-route',
      viewport: { width: 390, height: 844 },
      allowPostPaths: ['/api/procurement/approval-route/match-preview'],
      purpose: '移动端请购审批规则试算命中结果（390x844）',
      prepare: runRuleMatchPreview,
    },
    {
      scene: 'procurement-tutorial-rule-match-tablet',
      module: 'procurement',
      flow: 'approval-rule-match',
      step: 'key-action',
      route: '/admin/procurement/approval-route',
      viewport: { width: 1024, height: 768 },
      allowPostPaths: ['/api/procurement/approval-route/match-preview'],
      purpose: '平板端请购审批规则试算命中结果（1024x768）',
      prepare: runRuleMatchPreview,
    },
    {
      scene: 'procurement-requisition',
      module: 'procurement-tutorial',
      flow: 'procurement-requisition',
      step: 'list',
      route: '/admin/procurement/requisition',
      purpose: '请购管理列表（展示真实已批准 PR-1-1 记录）',
    },
    {
      scene: 'procurement-requisition-detail',
      module: 'procurement-tutorial',
      flow: 'procurement-requisition-detail',
      step: 'detail',
      route: '/admin/procurement/requisition',
      purpose: '请购单详情抽屉（明细行、估算金额与审批完成状态）',
      prepare: async (page) => {
        const btn = page.locator('.el-table__body tr').first().locator('button').first()
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        await btn.click()
        await page.locator('.el-drawer:visible, .el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(400)
      },
    },
    {
      scene: 'procurement-supplier-approved',
      module: 'procurement-tutorial',
      flow: 'procurement-supplier-approved',
      step: 'list',
      route: '/admin/srm/supplier',
      purpose: '询价前置：已批准供应商档案与供货品类',
    },
    {
      scene: 'procurement-rfq',
      module: 'procurement-tutorial',
      flow: 'procurement-rfq',
      step: 'key-action',
      route: '/admin/procurement/rfq',
      purpose: '询价比价详情与双供应商实时报价比较（RFQ-1-1）',
      prepare: async (page) => {
        const row = page.locator('.el-table__body tr').first()
        await row.waitFor({ state: 'visible', timeout: 10000 })
        // 优先点击比价/详情按钮
        const btns = row.locator('button')
        const count = await btns.count()
        await btns.nth(count >= 2 ? 1 : 0).click()
        await page.locator('.el-drawer:visible, .el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(600)
      },
    },
    {
      scene: 'procurement-portal-quote',
      module: 'procurement-tutorial',
      flow: 'procurement-portal-quote',
      step: 'create-or-edit',
      route: '/supplier-portal',
      tokenKey: 'supplierToken',
      username: 'supplier1',
      role: 'supplier',
      purpose: '供应商门户询价报价详情（已提交版本 1 报价明细）',
      prepare: async (page) => {
        const tab = page.locator('#tab-quotation')
        await tab.waitFor({ state: 'visible', timeout: 10000 })
        await tab.click()
        await page.waitForTimeout(600)
        const btn = page.locator('#pane-quotation .el-table__body tr').first().locator('button').first()
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        await btn.click()
        await page.locator('.el-dialog:visible, .el-drawer:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(500)
      },
    },
    {
      scene: 'procurement-purchase-order',
      module: 'procurement-tutorial',
      flow: 'procurement-purchase-order',
      step: 'detail',
      route: '/admin/procurement/purchase-order',
      purpose: '采购订单列表与详情抽屉（累计收货与金额快照）',
      prepare: async (page) => {
        const btn = page.locator('.el-table__body tr').first().locator('button').first()
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        await btn.click()
        await page.locator('.el-drawer:visible, .el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(500)
      },
    },
    {
      scene: 'procurement-goods-receipt',
      module: 'procurement-tutorial',
      flow: 'procurement-goods-receipt',
      step: 'success',
      route: '/admin/procurement/goods-receipt',
      purpose: '采购收货确认详情（质检合格结果与库存过账回执）',
      prepare: async (page) => {
        const btn = page.locator('.el-table__body tr').first().locator('button').first()
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        await btn.click()
        await page.locator('.el-drawer:visible, .el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(500)
      },
    },
    {
      scene: 'procurement-assets',
      module: 'procurement-tutorial',
      flow: 'procurement-assets',
      step: 'detail',
      route: '/admin/asset/asset',
      purpose: '采购来源资产卡详情（关联采购订单 PO-S01-ASSET 与收货单 GR-1-3）',
      prepare: async (page) => {
        const row = page.locator('.el-table__body tr', { hasText: 'AST-2122204600849444865' }).first()
        await row.waitFor({ state: 'visible', timeout: 10000 })
        await row.locator('button').first().click()
        await page.locator('.el-drawer:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(500)
      },
    },
    {
      scene: 'procurement-tutorial-forbidden',
      module: 'procurement',
      flow: 'requisition-approval',
      step: 'failure-or-forbidden',
      route: '/admin/procurement/requisition',
      tokenKey: 'employeeToken',
      username: 'zhangsan',
      role: 'employee',
      allowApi4xx: true,
      purpose: '无权访问：无采购权限的普通员工访问请购页触发 403',
    },
  ],
})
