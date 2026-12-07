/**
 * @module base/master-source-mapping-import.test
 * @description WP-MDM-03-S01 来源映射批量导入接口与前端权限门控不变量测试（node:test）。
 */
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { test } from 'node:test'

const apiSource = readFileSync(new URL('../../src/api/master.ts', import.meta.url), 'utf8')
const viewSource = readFileSync(new URL('../../src/views/master/source-mapping/index.vue', import.meta.url), 'utf8')

test('master API 导出 importSourceMappings 并指向 /master/source-mappings/import', () => {
  assert.match(apiSource, /export function importSourceMappings\(/)
  assert.match(apiSource, /\/master\/source-mappings\/import/)
})

test('source-mapping 视图受 master:mapping:import 保护并支持路由参数预填与导入提交', () => {
  assert.match(viewSource, /v-permission="'master:mapping:import'"/)
  assert.match(viewSource, /importSourceMappings\(/)
  assert.match(viewSource, /route\.query\.sourceId/)
})
