/**
 * @module base/asset-category-dict.test
 * @description WP-MDM-02-S02 资产台账 categoryCode 受控字典下拉不变量测试（node:test）。
 */
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { test } from 'node:test'

const source = readFileSync(new URL('../../src/views/asset/asset/index.vue', import.meta.url), 'utf8')

test('资产台账页面消费 asset_category 字典且禁止 categoryCode 自由文本输入', () => {
  assert.match(source, /useDictOptions\(\s*['"]asset_category['"]\s*\)/, '应调用 useDictOptions("asset_category")')
  assert.match(source, /<el-select[^>]*v-model="form\.categoryCode"/, '表单 categoryCode 应使用受控 el-select')
  assert.match(source, /<el-select[^>]*v-model="query\.categoryCode"/, '筛选区 categoryCode 应使用受控 el-select')
  assert.doesNotMatch(source, /<el-input[^>]*v-model="form\.categoryCode"/, '禁止表单 categoryCode 回退为自由 el-input')
})
