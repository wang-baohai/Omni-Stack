/**
 * WP-1 Step 1.3：采集航空货运「订舱建单 + 5 面板批复 + 120% 无转有配舱分票」9 场景四语 1440x900 真实截图。
 */
import assert from 'node:assert/strict'
import { runCaptureSuite } from './erp-wiki-capture-lib.mjs'

async function loadCk221ApproveBoard(page, flightDate) {
  const bar = page.locator('.cargo-filter-bar')
  await bar.waitFor({ state: 'visible', timeout: 10000 })
  const inputs = bar.locator('input.el-input__inner')
  await inputs.nth(0).fill('CK')
  await inputs.nth(1).fill('221')
  await inputs.nth(2).fill(flightDate)
  await inputs.nth(2).press('Enter')
  await inputs.nth(3).fill('PVG')
  await inputs.nth(4).fill('LAX')
  await bar.locator('button.el-button--primary').click()
  await page.waitForTimeout(700)
}

await runCaptureSuite({
  suiteName: 'cargo-booking-approve',
  scriptPath: 'scripts/fixtures/capture-cargo-booking-approve.mjs',
  scenes: [
    {
      scene: 'booking-overview',
      module: 'cargo-tutorial',
      flow: 'booking-core',
      step: 'overview',
      route: '/admin/booking/overview',
      purpose: '订舱核心工作台概览页',
    },
    {
      scene: 'booking-space-preset',
      module: 'cargo-tutorial',
      flow: 'booking-core',
      step: 'space-preset',
      route: '/admin/booking/space-preset',
      purpose: '航班舱位池与预设政策可售开关管理页（95 班舱位池 / 400 开关）',
    },
    {
      scene: 'booking-reservation-list',
      module: 'cargo-tutorial',
      flow: 'booking-core',
      step: 'reservation-list',
      route: '/admin/booking/reservation',
      purpose: '订舱单管理台账（展示有单号、无单号母单与分票子单及实时运费）',
    },
    {
      scene: 'booking-reservation-create',
      module: 'cargo-tutorial',
      flow: 'booking-core',
      step: 'reservation-create',
      route: '/admin/booking/reservation',
      purpose: '新建订舱单抽屉（含 112 运单号、航段、件重体与销售政策表单）',
      prepare: async (page) => {
        await page.locator('.cargo-actions .el-button--primary').first().click()
        const drawer = page.locator('.el-drawer:visible').first()
        await drawer.waitFor({ state: 'visible', timeout: 8000 })
        const inputs = drawer.locator('input.el-input__inner')
        await inputs.nth(1).fill('10254506')
        await inputs.nth(5).fill('CK')
        await inputs.nth(6).fill('221')
        await inputs.nth(7).fill('2026-12-27')
        await inputs.nth(7).press('Enter')
        await inputs.nth(9).fill('150.000')
        await inputs.nth(10).fill('150.000')
        await inputs.nth(11).fill('0.900')
        await inputs.nth(12).fill('STD_112')
        await page.waitForTimeout(300)
      },
    },
    {
      scene: 'booking-validation-blocked',
      module: 'cargo-tutorial',
      flow: 'booking-core',
      step: 'validation-blocked',
      route: '/admin/booking/reservation',
      purpose: '订舱建单 IATA 模 7 运单号校验拦截提示',
      prepare: async (page) => {
        await page.locator('.cargo-actions .el-button--primary').first().click()
        const drawer = page.locator('.el-drawer:visible').first()
        await drawer.waitFor({ state: 'visible', timeout: 8000 })
        const inputs = drawer.locator('input.el-input__inner')
        await inputs.nth(1).fill('10254509')
        await drawer.locator('button.el-button--primary').last().click()
        await page.locator('.el-message--warning').first().waitFor({ state: 'visible', timeout: 6000 })
      },
    },
    {
      scene: 'booking-approve-board',
      module: 'cargo-tutorial',
      flow: 'booking-approve',
      step: 'approve-board',
      route: '/admin/booking/approve',
      purpose: '5 面板吨控批舱作业台（CK221 / 2026-12-27 剩余舱位、成本收益与航段列表）',
      prepare: async (page) => {
        await loadCk221ApproveBoard(page, '2026-12-27')
        assert.ok((await page.locator('.cargo-kpi-card').count()) >= 4, '批舱看板 KPI 卡片未渲染')
      },
    },
    {
      scene: 'booking-approve-blnuld-block',
      module: 'cargo-tutorial',
      flow: 'booking-approve',
      step: 'blnuld-block',
      route: '/admin/booking/approve',
      purpose: '批舱作业台选中航段并配置无单号大舱板箱结构 2(PMC) 批复界面',
      prepare: async (page) => {
        await loadCk221ApproveBoard(page, '2026-12-27')
        const bar = page.locator('.cargo-filter-bar')
        await bar.locator('input.el-input__inner').nth(5).fill('2(PMC)')
        const cb = page.locator('.el-table__body .el-checkbox').first()
        if (await cb.count()) {
          await cb.click()
        }
        await page.waitForTimeout(300)
      },
    },
    {
      scene: 'booking-approve-transfer',
      module: 'cargo-tutorial',
      flow: 'booking-approve',
      step: 'transfer-flight',
      route: '/admin/booking/approve',
      purpose: '批舱作业台双向航班转订弹窗（原航班释放 + 目标航班扣减）',
      prepare: async (page) => {
        await loadCk221ApproveBoard(page, '2026-12-27')
        const cb = page.locator('.el-table__body .el-checkbox').first()
        if (await cb.count()) {
          await cb.click()
        }
        await page.locator('.cargo-toolbar .el-button--warning').first().click()
        const dialog = page.locator('.el-dialog:visible').first()
        await dialog.waitFor({ state: 'visible', timeout: 8000 })
        const dInputs = dialog.locator('input.el-input__inner')
        await dInputs.nth(0).fill('CK')
        await dInputs.nth(1).fill('221')
        await dInputs.nth(2).fill('2026-12-28')
        await dInputs.nth(2).press('Enter')
        await page.waitForTimeout(250)
      },
    },
    {
      scene: 'booking-allocate-120',
      module: 'cargo-tutorial',
      flow: 'booking-allocate',
      step: 'allocate-120',
      route: '/admin/booking/allocate',
      allowPostPaths: ['/api/booking/allocate/pre-check'],
      purpose: '无单号 120% 配舱分票与 112 运单号批量预校验结果页',
      prepare: async (page) => {
        const resIdInput = page.locator('.cargo-filter-bar .el-input-number input').first()
        await resIdInput.click()
        await resIdInput.fill('3')
        await resIdInput.press('Enter')
        await resIdInput.blur()
        // 第一票子单：112-10254506，40 件 / 550.000 kg / 3.200 m³
        const firstRowInputs = page.locator('.el-table__body tr').first().locator('input.el-input__inner')
        await firstRowInputs.nth(1).fill('10254506')
        await firstRowInputs.nth(2).fill('40')
        await firstRowInputs.nth(2).blur()
        await firstRowInputs.nth(3).fill('550.000')
        await firstRowInputs.nth(4).fill('550.000')
        await firstRowInputs.nth(5).fill('3.200')
        await page.locator('.cargo-filter-bar button').nth(0).click()
        await page.waitForTimeout(200)
        // 第二票子单：112-10254510，20 件 / 200.000 kg / 1.200 m³
        const secondRowInputs = page.locator('.el-table__body tr').nth(1).locator('input.el-input__inner')
        await secondRowInputs.nth(1).fill('10254510')
        await secondRowInputs.nth(2).fill('20')
        await secondRowInputs.nth(2).blur()
        await secondRowInputs.nth(3).fill('200.000')
        await secondRowInputs.nth(4).fill('200.000')
        await secondRowInputs.nth(5).fill('1.200')
        // 点击预校验（只读 POST）
        await page.locator('.cargo-filter-bar button').nth(1).click()
        await page.locator('.cargo-result-table').waitFor({ state: 'visible', timeout: 8000 })
      },
    },
  ],
})
