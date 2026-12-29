/**
 * WP-W02-S01：采集管理端技术诊断仪表盘（/admin/dashboard）4 语 1440x900 真实截图。
 */
import { runCaptureSuite } from './erp-wiki-capture-lib.mjs'

await runCaptureSuite({
  suiteName: 'wiki-ia-gaps',
  scriptPath: 'scripts/fixtures/capture-wiki-ia-gaps.mjs',
  scenes: [
    {
      scene: 'platform-admin-dashboard',
      module: 'platform',
      flow: 'admin-dashboard',
      step: 'dashboard',
      route: '/admin/dashboard',
      purpose: '管理端运行概览仪表盘（集中查看平台用户、系统健康与核心运维统计指标）',
    },
  ],
})
