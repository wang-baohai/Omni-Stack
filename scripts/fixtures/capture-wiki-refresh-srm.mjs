/**
 * Wiki 截图全面焕新 — 阶段 2.1：SRM 与供应商门户（方案 A 精简 17 组 × 4 语 = 68 张 1440x900 新壳实景图）。
 * 彻底消除 2026-11-10 旧青色壳、1440x1000 非标视口与 Goal 20261022 脏测试数据。
 */
import { runCaptureSuite } from './erp-wiki-capture-lib.mjs'

async function openSupplierResourcesTab(page, tabIndex) {
  // 点击首行操作列「更多」下拉按钮 -> 第一项「关联资料」
  const firstRow = page.locator('.el-table__body-wrapper tbody tr, .el-table__fixed-right tbody tr').first()
  await firstRow.waitFor({ state: 'visible', timeout: 10000 })
  const dropdownTrigger = page.locator('.el-table__body .el-dropdown').first()
  await dropdownTrigger.click()
  await page.waitForTimeout(300)
  const firstItem = page.locator('.el-dropdown-menu:visible .el-dropdown-menu__item').first()
  await firstItem.waitFor({ state: 'visible', timeout: 5000 })
  await firstItem.click()
  const dialogOrDrawer = page.locator('.el-dialog:visible, .el-drawer:visible').first()
  await dialogOrDrawer.waitFor({ state: 'visible', timeout: 8000 })
  await page.waitForTimeout(400)
  if (tabIndex > 0) {
    const tabs = dialogOrDrawer.locator('.el-tabs__item')
    await tabs.nth(tabIndex).click()
    await page.waitForTimeout(500)
  }
}

await runCaptureSuite({
  suiteName: 'wiki-refresh-srm',
  scriptPath: 'scripts/fixtures/capture-wiki-refresh-srm.mjs',
  scenes: [
    {
      scene: 'srm-overview',
      module: 'srm-tutorial',
      flow: 'srm-overview',
      step: 'entry',
      route: '/admin/srm/overview',
      purpose: '供应商概览看板（数量、合作状态与风险分布）',
    },
    {
      scene: 'srm-suppliers',
      module: 'srm-tutorial',
      flow: 'srm-suppliers',
      step: 'list',
      route: '/admin/srm/supplier',
      purpose: '供应商管理列表（正式种子供应商与统一客商 360 入口）',
    },
    {
      scene: 'srm-supplier-create',
      module: 'srm-tutorial',
      flow: 'srm-supplier-create',
      step: 'create-or-edit',
      route: '/admin/srm/supplier',
      purpose: '新建供应商表单弹窗（填写前预览，未提交）',
      prepare: async (page) => {
        const btn = page.locator('main .el-button--primary').first()
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        await btn.click()
        await page.locator('.el-dialog:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(400)
      },
    },
    {
      scene: 'srm-supplier-detail',
      module: 'srm-tutorial',
      flow: 'srm-supplier-detail',
      step: 'detail',
      route: '/admin/srm/supplier',
      purpose: '供应商 360 视图抽屉（基本信息、联系人、资质、银行账户、评估与风险）',
      prepare: async (page) => {
        const firstRowBtn = page.locator('.el-table__body tr').first().locator('button').first()
        await firstRowBtn.waitFor({ state: 'visible', timeout: 10000 })
        await firstRowBtn.click()
        await page.locator('.el-drawer:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(500)
      },
    },
    {
      scene: 'srm-contacts',
      module: 'srm-tutorial',
      flow: 'srm-contacts',
      step: 'list',
      route: '/admin/srm/supplier',
      purpose: '供应商关联资料 — 联系人维护（联系方式脱敏）',
      prepare: async (page) => openSupplierResourcesTab(page, 0),
    },
    {
      scene: 'srm-qualifications',
      module: 'srm-tutorial',
      flow: 'srm-qualifications',
      step: 'list',
      route: '/admin/srm/supplier',
      purpose: '供应商关联资料 — 资质证书维护',
      prepare: async (page) => openSupplierResourcesTab(page, 1),
    },
    {
      scene: 'srm-bank-accounts',
      module: 'srm-tutorial',
      flow: 'srm-bank-accounts',
      step: 'list',
      route: '/admin/srm/supplier',
      purpose: '供应商关联资料 — 银行账户维护（账号脱敏）',
      prepare: async (page) => openSupplierResourcesTab(page, 2),
    },
    {
      scene: 'srm-evaluations',
      module: 'srm-tutorial',
      flow: 'srm-evaluations',
      step: 'list',
      route: '/admin/srm/evaluation',
      purpose: '供应商绩效评估列表（周期、加权总分与等级）',
    },
    {
      scene: 'srm-evaluation-detail',
      module: 'srm-tutorial',
      flow: 'srm-evaluation-detail',
      step: 'detail',
      route: '/admin/srm/evaluation',
      purpose: '已保存的绩效评估详情（四维度得分、权重与总分）',
      prepare: async (page) => {
        const btn = page.locator('.el-table__body tr').first().locator('button').first()
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        await btn.click()
        await page.locator('.el-dialog:visible, .el-drawer:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(400)
      },
    },
    {
      scene: 'srm-risks',
      module: 'srm-tutorial',
      flow: 'srm-risks',
      step: 'list',
      route: '/admin/srm/risk',
      purpose: '供应商风险管理列表（综合等级、分值与详情入口）',
    },
    {
      scene: 'srm-risk-detail',
      module: 'srm-tutorial',
      flow: 'srm-risk-detail',
      step: 'detail',
      route: '/admin/srm/risk',
      purpose: '供应商风险指标详情与综合风险结果',
      prepare: async (page) => {
        const btn = page.locator('.el-table__body tr').first().locator('button').first()
        await btn.waitFor({ state: 'visible', timeout: 10000 })
        await btn.click()
        await page.locator('.el-dialog:visible, .el-drawer:visible').first().waitFor({ state: 'visible', timeout: 8000 })
        await page.waitForTimeout(400)
      },
    },
    {
      scene: 'srm-risk-config',
      module: 'srm-tutorial',
      flow: 'srm-risk-config',
      step: 'key-action',
      route: '/admin/srm/risk/config',
      purpose: '风险指标配置（类型、评分标准与综合风险阈值）',
      prepare: async (page) => {
        const row = page.locator('.el-table__body tr').first()
        if (await row.isVisible().catch(() => false)) {
          await row.click()
          await page.waitForTimeout(400)
        }
      },
    },
    {
      scene: 'srm-invites',
      module: 'srm-tutorial',
      flow: 'srm-invites',
      step: 'list',
      route: '/admin/srm/invite',
      purpose: '供应商入驻邀请管理（有效期、次数与状态）',
    },
    {
      scene: 'srm-portal-profile',
      module: 'srm-tutorial',
      flow: 'srm-portal-profile',
      step: 'detail',
      route: '/supplier-portal',
      tokenKey: 'supplierToken',
      username: 'supplier1',
      role: 'supplier',
      purpose: '供应商门户 — 本企业信息与准入状态',
      prepare: async (page) => {
        const tab = page.locator('#tab-profile')
        if (await tab.isVisible().catch(() => false)) await tab.click()
        await page.waitForTimeout(400)
      },
    },
    {
      scene: 'srm-portal-quotation',
      module: 'srm-tutorial',
      flow: 'srm-portal-quotation',
      step: 'list',
      route: '/supplier-portal',
      tokenKey: 'supplierToken',
      username: 'supplier1',
      role: 'supplier',
      purpose: '供应商门户 — 询价报价邀请列表（含真实 RFQ-1-1 报价记录）',
      prepare: async (page) => {
        const tab = page.locator('#tab-quotation')
        await tab.waitFor({ state: 'visible', timeout: 10000 })
        await tab.click()
        await page.waitForTimeout(600)
      },
    },
    {
      scene: 'srm-portal-evaluation',
      module: 'srm-tutorial',
      flow: 'srm-portal-evaluation',
      step: 'list',
      route: '/supplier-portal',
      tokenKey: 'supplierToken',
      username: 'supplier1',
      role: 'supplier',
      purpose: '供应商门户 — 本企业绩效评估历史',
      prepare: async (page) => {
        const tab = page.locator('#tab-evaluation')
        await tab.waitFor({ state: 'visible', timeout: 10000 })
        await tab.click()
        await page.waitForTimeout(600)
      },
    },
    {
      scene: 'srm-employee-403',
      module: 'srm-tutorial',
      flow: 'srm-employee-403',
      step: 'failure-or-forbidden',
      route: '/admin/srm/supplier',
      tokenKey: 'employeeToken',
      username: 'zhangsan',
      role: 'employee',
      allowApi4xx: true,
      purpose: '无权访问：普通员工访问供应商管理触发 403',
    },
  ],
})
