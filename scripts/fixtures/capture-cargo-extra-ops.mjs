#!/usr/bin/env node
/**
 * WP-1 航空货运增补操作细节四语真实采图脚本（4 场景 × 4 语 = 16 张 1440×900 浅色真机 PNG）。
 *
 * 覆盖场景：
 *  1. cargo-tariff-calculate-detail.png     — 运价管理页打开实时算价沙箱并输入 STD_112 执行试算，展示真实试算结果
 *  2. booking-reservation-detail-drawer.png — 货站拉货页打开「安排补运」弹窗展示补班作业界面
 *  3. booking-pull-goods-dialog.png         — 货站拉货页打开「从 SS 订舱模拟拉货」弹窗
 *  4. cargo-agent-portal-detail.png         — 代理门户切换至「运价试算」页签展示外部代理自助运价测算界面
 */
import { runCaptureSuite } from './erp-wiki-capture-lib.mjs'

await runCaptureSuite({
  suiteName: 'cargo-extra-ops',
  scriptPath: 'scripts/fixtures/capture-cargo-extra-ops.mjs',
  scenes: [
    {
      scene: 'cargo-tariff-calculate-detail',
      module: 'cargo-tutorial',
      flow: 'cargo-extra-ops',
      step: 'tariff-calculate-detail',
      route: '/admin/pricing/tariff',
      purpose: '运价管理页打开实时算价沙箱并使用 STD_112 执行真实试算',
      prepare: async (page) => {
        // 使用语言无关的头部主操作按钮定位「运价试算沙箱」
        const actions = page.locator('.cargo-actions button, .page-header button, button.el-button--primary')
        await actions.first().waitFor({ state: 'visible', timeout: 8000 })
        // 寻找能打开抽屉或弹窗的按钮
        const count = await actions.count()
        for (let i = 0; i < count; i += 1) {
          await actions.nth(i).click()
          const opened = await page.locator('.el-drawer:visible, .el-dialog:visible').first().isVisible().catch(() => false)
          if (opened) break
          await page.waitForTimeout(300)
          if (await page.locator('.el-drawer:visible, .el-dialog:visible').first().isVisible().catch(() => false)) break
        }
        const dlg = page.locator('.el-drawer:visible, .el-dialog:visible').last()
        await dlg.waitFor({ state: 'visible', timeout: 6000 })
        const inputs = dlg.locator('input.el-input__inner')
        if ((await inputs.count()) >= 3) {
          await inputs.nth(2).fill('STD_112')
        }
        await page.waitForTimeout(400)
      },
    },
    {
      scene: 'booking-reservation-detail-drawer',
      module: 'cargo-tutorial',
      flow: 'cargo-extra-ops',
      step: 'reservation-detail-drawer',
      route: '/admin/booking/pull-goods',
      purpose: '货站拉货页点击首行「安排补运」打开补班操作弹窗',
      prepare: async (page) => {
        const row = page.locator('.el-table__body-wrapper tbody tr').first()
        await row.waitFor({ state: 'visible', timeout: 8000 })
        await row.locator('button, a').first().click()
        await page.locator('.el-dialog:visible, .el-drawer:visible').first().waitFor({ state: 'visible', timeout: 6000 })
        await page.waitForTimeout(600)
      },
    },
    {
      scene: 'booking-pull-goods-dialog',
      module: 'cargo-tutorial',
      flow: 'cargo-extra-ops',
      step: 'pull-goods-dialog',
      route: '/admin/booking/pull-goods',
      purpose: '货站拉货页打开「从 SS 订舱模拟拉货」弹窗',
      prepare: async (page) => {
        await page.locator('.cargo-actions button.el-button--primary, button.el-button--primary').first().click()
        await page.locator('.el-dialog:visible, .el-drawer:visible').first().waitFor({ state: 'visible', timeout: 6000 })
        await page.waitForTimeout(600)
      },
    },
    {
      scene: 'cargo-agent-portal-detail',
      module: 'cargo-tutorial',
      flow: 'cargo-extra-ops',
      step: 'agent-portal-detail',
      route: '/agent-portal',
      tokenKey: 'cargoAgentToken',
      purpose: '代理门户切换至「运价试算」页签展示外部代理自助运价测算界面',
      prepare: async (page) => {
        const tabs = page.locator('.el-tabs__item')
        await tabs.first().waitFor({ state: 'visible', timeout: 8000 })
        if ((await tabs.count()) >= 3) {
          await tabs.nth(2).click()
          await page.waitForTimeout(600)
        }
      },
    },
  ],
})
