/**
 * @module cargo/agreement-matrix-editor.test
 * @description WP-P03-S04 策略化计价矩阵预置、编辑器路由与 IS_ALL_IN 联动单元测试。
 */
import assert from 'node:assert/strict'
import { test } from 'node:test'
import {
  applyAllInToggle,
  densityPreset,
  presetForPricingMeth,
  resolveMatrixEditor,
  uldPivotPreset,
  weightLevelPreset,
  zbljPreset,
} from '../../src/utils/agreement-matrix.ts'

test('resolveMatrixEditor 按计价方式路由到独立策略编辑器', () => {
  assert.equal(resolveMatrixEditor('WEIGHTLEVEL'), 'WEIGHT')
  assert.equal(resolveMatrixEditor('THLD'), 'WEIGHT')
  assert.equal(resolveMatrixEditor('MDBL'), 'DENSITY')
  assert.equal(resolveMatrixEditor('DBSY'), 'ULD_PIVOT')
  assert.equal(resolveMatrixEditor('DBLJ'), 'ULD_PIVOT')
  assert.equal(resolveMatrixEditor('DXLD'), 'ULD_PIVOT')
  assert.equal(resolveMatrixEditor('ZBLJ'), 'ZBLJ_TIER')
})

test('重量阶梯预置 M 最低费 weightBreak 为空且分界点严格递增', () => {
  const rows = weightLevelPreset()
  assert.deepEqual(rows.map((r) => r.breakCode), ['M', 'N', 'Q45', 'Q100', 'Q300', 'Q500', 'Q1000'])
  assert.equal(rows[0].weightBreak, null)
  const breaks = rows.slice(1).map((r) => Number(r.weightBreak))
  assert.deepEqual([...breaks].sort((a, b) => a - b), breaks)
  rows.forEach((r) => assert.equal(typeof r.unitPrice, 'string'))
})

test('密度矩阵预置包含多个密度档且 (密度, 分界) 组合唯一', () => {
  const rows = densityPreset()
  const keys = rows.map((r) => `${r.densityCode}|${r.breakCode}`)
  assert.equal(new Set(keys).size, keys.length)
  assert.ok(rows.some((r) => r.densityCode === '1:167'))
  assert.ok(rows.some((r) => r.densityCode === '1:300'))
})

test('ULD 预置每种板型同时具备 PIVOT 与 OVER_PIVOT', () => {
  const rows = uldPivotPreset()
  for (const uld of ['PMC', 'PAG']) {
    const types = rows.filter((r) => r.uldType === uld).map((r) => r.priceType)
    assert.deepEqual(types.sort(), ['OVER_PIVOT', 'PIVOT'])
  }
})

test('ZBLJ 预置累计板数递增且整板价递减', () => {
  const rows = zbljPreset()
  assert.deepEqual(rows.map((r) => r.breakCode), ['TIER1', 'TIER2', 'TIER3'])
  const prices = rows.map((r) => Number(r.unitPrice))
  assert.ok(prices[0] > prices[1] && prices[1] > prices[2])
  assert.equal(presetForPricingMeth('ZBLJ').length, 3)
})

test('IS_ALL_IN 开启仅保留 AW，关闭恢复默认杂费', () => {
  assert.equal(applyAllInToggle('MY,MS,AW', true), 'AW')
  assert.equal(applyAllInToggle('AW', false), 'MY,MS,AW')
  assert.equal(applyAllInToggle('MY,AW', false), 'MY,AW')
  assert.equal(applyAllInToggle(undefined, false), 'MY,MS,AW')
})
