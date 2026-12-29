/**
 * @module cargo/blob-download.test
 * @description WP-P01-S02 Axios Blob-JSON 错误解包与 Content-Disposition 文件名提取单元测试。
 */
import assert from 'node:assert/strict'
import { test } from 'node:test'
import {
  extractBlobDownload,
  isJsonContentType,
  parseFilenameFromContentDisposition,
  sanitizeFilename,
  tryParseBlobJsonError,
} from '../../src/utils/blob-download.ts'

test('isJsonContentType 识别常见 JSON 响应头并排除二进制文件流', () => {
  assert.equal(isJsonContentType('application/json;charset=UTF-8'), true)
  assert.equal(isJsonContentType('application/problem+json'), true)
  assert.equal(
    isJsonContentType('application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'),
    false,
  )
  assert.equal(isJsonContentType('application/octet-stream'), false)
  assert.equal(isJsonContentType(undefined), false)
})

test('parseFilenameFromContentDisposition 正确解析 RFC 5987 与普通文件名并防御路径穿越', () => {
  assert.equal(
    parseFilenameFromContentDisposition(
      'attachment; filename="fallback.xlsx"; filename*=UTF-8\'\'%E8%BF%90%E4%BB%B7%E5%AF%BC%E5%87%BA.xlsx',
      'default.xlsx',
    ),
    '运价导出.xlsx',
  )
  assert.equal(
    parseFilenameFromContentDisposition('attachment; filename="eq-list-2026.xlsx"', 'default.xlsx'),
    'eq-list-2026.xlsx',
  )
  assert.equal(
    parseFilenameFromContentDisposition('attachment; filename="../../etc/passwd"', 'safe.xlsx'),
    'passwd',
  )
  assert.equal(sanitizeFilename('..\\..\\..'), '')
  assert.equal(parseFilenameFromContentDisposition(undefined, 'rates.xlsx'), 'rates.xlsx')
})

test('tryParseBlobJsonError 精准解包 Blob 包装的业务错误 JSON 并跳过正常二进制流', async () => {
  const errBlob = new Blob([JSON.stringify({ code: 400, message: '参数错误' })], {
    type: 'application/json',
  })
  const parsed = await tryParseBlobJsonError(errBlob, 'application/json;charset=UTF-8')
  assert.deepEqual(parsed, { code: 400, message: '参数错误' })

  const excelBlob = new Blob(['PK\x03\x04binary-excel'], {
    type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  })
  const binaryResult = await tryParseBlobJsonError(
    excelBlob,
    'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  )
  assert.equal(binaryResult, null)
})

test('extractBlobDownload 并发调用互不干扰且不依赖全局存储', () => {
  const b1 = new Blob(['a'])
  const b2 = new Blob(['b'])
  const r1 = extractBlobDownload(
    b1,
    { 'content-disposition': 'attachment; filename="first.xlsx"' },
    'fallback1.xlsx',
  )
  const r2 = extractBlobDownload(
    b2,
    { 'Content-Disposition': 'attachment; filename*=UTF-8\'\'second.zip' },
    'fallback2.zip',
  )
  assert.equal(r1.filename, 'first.xlsx')
  assert.equal(r2.filename, 'second.zip')
  assert.equal(r1.blob, b1)
  assert.equal(r2.blob, b2)
})
