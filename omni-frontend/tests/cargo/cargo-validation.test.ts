/**
 * @module cargo/cargo-validation.test
 * @description WP-09 Step 9.2 航空货运前端校验工具单元测试（Mod7 运单校验、十进制字符串零精度丢失与计费重估算）。
 */
import assert from 'node:assert/strict'
import { test } from 'node:test'
import {
  estimateChargeableWeight,
  formatDecimalString,
  isPositiveDecimalString,
  isValidAwbMod7,
} from '../../src/composables/useCargoValidation.ts'

test('IATA 8位运单号 Mod7 校验准确区分合法与非法运单号', () => {
  assert.equal(isValidAwbMod7('10000012'), true)
  assert.equal(isValidAwbMod7('10000001'), true)
  assert.equal(isValidAwbMod7('10000771'), true)
  assert.equal(isValidAwbMod7('10000010'), false)
  assert.equal(isValidAwbMod7('1234567'), false)
  assert.equal(isValidAwbMod7('1000001A'), false)
})

test('十进制字符串校验拒绝负数、零与科学计数法，保持零精度丢失', () => {
  assert.equal(isPositiveDecimalString('123.456'), true)
  assert.equal(isPositiveDecimalString('0.001'), true)
  assert.equal(isPositiveDecimalString('0'), false)
  assert.equal(isPositiveDecimalString('-12.5'), false)
  assert.equal(isPositiveDecimalString('1e5'), false)
  assert.equal(formatDecimalString('999999999999.1234', 3), '999999999999.123')
})

test('计费重量估算按 1:167 体积重与实重取大值', () => {
  assert.equal(estimateChargeableWeight('100.000', '1.200'), '200.000')
  assert.equal(estimateChargeableWeight('350.500', '1.000'), '350.500')
})
