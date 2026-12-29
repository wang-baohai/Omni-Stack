/**
 * @module cargo/awb-input.test
 * @description WP-P01-S03 3 段运单号粘贴自动清洗、拆分与 Mod7 自动补齐单元测试。
 */
import assert from 'node:assert/strict'
import { test } from 'node:test'
import { computeAwbMod7CheckDigit, parseAwbPaste } from '../../src/utils/awb-input.ts'

test('parseAwbPaste 清洗连字符和空格并精准拆分为 3+7+1 段', () => {
  assert.deepEqual(parseAwbPaste('112-1000-0012'), {
    prefix: '112',
    serial7: '1000001',
    checkDigit: '2',
    awbNo: '10000012',
  })
  assert.deepEqual(parseAwbPaste('  112 10000012 '), {
    prefix: '112',
    serial7: '1000001',
    checkDigit: '2',
    awbNo: '10000012',
  })
})

test('parseAwbPaste 支持 8 位主单号保留原前缀及 7 位流水号自动计算 Mod7 校验位', () => {
  assert.deepEqual(parseAwbPaste('10000012', '781'), {
    prefix: '781',
    serial7: '1000001',
    checkDigit: '2',
    awbNo: '10000012',
  })
  assert.deepEqual(parseAwbPaste('1000001', '112'), {
    prefix: '112',
    serial7: '1000001',
    checkDigit: '2',
    awbNo: '10000012',
  })
  assert.equal(computeAwbMod7CheckDigit('1000077'), '1')
  assert.equal(computeAwbMod7CheckDigit('12345'), null)
})
