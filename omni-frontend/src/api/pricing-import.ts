import request from './request'
import type { ApiResponse } from '@/types/api'
import { extractBlobDownload, triggerBrowserDownload } from '@/utils/blob-download'

export type PricingImportBizType = 'AGREEMENT' | 'TACT' | 'GUIDE' | 'ADJUST'

export interface PreviewRowVO {
  rowNum: number
  valid: boolean
  values: Record<string, string>
  errors: string[]
}

export interface ImportPreviewResultVO {
  previewToken: string
  bizType: PricingImportBizType
  totalRows: number
  validRows: number
  errorRows: number
  hasErrorReport: boolean
  rows: PreviewRowVO[]
}

export interface ImportCommitResultVO {
  previewToken: string
  bizType: PricingImportBizType
  committedRows: number
  createdNos: string[]
}

/** 下载标准 .xlsx 导入模板 */
export async function downloadImportTemplate(bizType: PricingImportBizType) {
  const res = await request.get<Blob>('/pricing/import/template', {
    params: { bizType },
    responseType: 'blob',
  })
  const { blob, filename } = extractBlobDownload(
    res.data,
    res.headers as Record<string, unknown> | undefined,
    `pricing-import-${bizType.toLowerCase()}.xlsx`,
  )
  triggerBrowserDownload(blob, filename)
}

/** 阶段一：上传 .xlsx 进行逐行预检 */
export function previewPricingImport(bizType: PricingImportBizType, file: File) {
  const formData = new FormData()
  formData.append('file', file)
  return request.post<ApiResponse<ImportPreviewResultVO>>('/pricing/import/preview', formData, {
    params: { bizType },
    headers: { 'Content-Type': 'multipart/form-data' },
  })
}

/** 下载阶段一生成的带错误批注列 .xlsx 报告 */
export async function downloadImportErrorReport(previewToken: string) {
  const res = await request.get<Blob>(`/pricing/import/error-report/${previewToken}`, {
    responseType: 'blob',
  })
  const { blob, filename } = extractBlobDownload(
    res.data,
    res.headers as Record<string, unknown> | undefined,
    `import-errors-${previewToken}.xlsx`,
  )
  triggerBrowserDownload(blob, filename)
}

/** 阶段二：按预检令牌幂等提交落盘有效行 */
export function commitPricingImport(previewToken: string) {
  return request.post<ApiResponse<ImportCommitResultVO>>(`/pricing/import/commit/${previewToken}`)
}
