/**
 * @module navigation/workspace-telemetry.test
 * @description WP-WS-03-S01 工作台轻量点击信标单测（node:test）。
 *
 * 断言：
 * - 信标 URL 仅包含白名单短参数（v/s/m/c/b/t/u），不含明文 userId、用户名、Bearer 或路径 query；
 * - 无浏览器 navigator.sendBeacon 时静默跳过不抛错；
 * - Nginx 配置文件包含精确匹配 `location = /_ws_beacon` 且返回 204。
 */
import assert from 'node:assert/strict'
import { existsSync, readFileSync } from 'node:fs'
import { test } from 'node:test'
import {
  buildWorkspaceBeaconUrl,
  emitWorkspaceClick,
  hashTelemetryUserId,
} from '../../src/utils/workspace-telemetry.ts'

test('信标 URL 仅含白名单短参数且对 userId 单向哈希，不含明文凭据或 PII', () => {
  const url = buildWorkspaceBeaconUrl({
    surface: 'signal_card',
    moduleCode: 'crm',
    cardId: 'crm',
    bucket: 'treatment',
    tenantId: 1,
    userId: 998877,
  })
  assert.ok(url !== null && url.startsWith('/_ws_beacon?'))
  const query = new URLSearchParams(url.slice('/_ws_beacon?'.length))
  assert.deepEqual([...query.keys()].sort(), ['b', 'c', 'm', 's', 't', 'u', 'v'])
  assert.equal(query.get('v'), '1')
  assert.equal(query.get('s'), 'signal_card')
  assert.equal(query.get('m'), 'crm')
  assert.equal(query.get('c'), 'crm')
  assert.equal(query.get('b'), 'treatment')
  assert.equal(query.get('t'), '1')
  assert.match(query.get('u') ?? '', /^[0-9a-f]{8}$/)
  assert.equal(query.get('u'), hashTelemetryUserId(1, 998877))
  assert.equal(url.includes('998877'), false, '不得包含明文 userId')
  assert.equal(url.includes('Bearer'), false)
})

test('非法身份返回 null，Node 环境调用 emitWorkspaceClick 静默不抛错', () => {
  assert.equal(
    buildWorkspaceBeaconUrl({
      surface: 'app_catalog',
      moduleCode: 'crm',
      bucket: 'control',
      tenantId: Number.NaN,
      userId: 1,
    }),
    null,
  )
  assert.doesNotThrow(() =>
    emitWorkspaceClick({
      surface: 'app_drawer',
      moduleCode: 'crm',
      bucket: 'control',
      tenantId: 1,
      userId: 42,
    }),
  )
})

test('docker/frontend/nginx.conf 声明了精准匹配 /_ws_beacon 并返回 204', () => {
  const containerPath = '/source/docker/frontend/nginx.conf'
  const nginxConf = existsSync(containerPath)
    ? readFileSync(containerPath, 'utf8')
    : readFileSync(new URL('../../../docker/frontend/nginx.conf', import.meta.url), 'utf8')
  assert.match(nginxConf, /location = \/_ws_beacon \{\s*\r?\n\s*access_log \/dev\/stdout;\s*\r?\n\s*return 204;\s*\r?\n\s*\}/)
})
