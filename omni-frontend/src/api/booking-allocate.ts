/**
 * @module api/booking-allocate
 * 无转有批量分配与 112 票证预校验 API 客户端。
 */
import request from './request'
import type { ApiResponse } from '@/types/api'

export interface AllocateItemInput {
  awbPrefix: string
  awbNo: string
  pieces: number
  weight: string
  chargeWeight: string
  volume: string
  cargoDesc?: string
  attachmentUploadIds?: string[]
}

export interface AllocateRowResultVO {
  awbPrefix: string
  awbNo: string
  success: boolean
  childResId?: number | null
  status?: string | null
  errMsg?: string | null
}

export interface BatchAllocateResponseVO {
  parentResId: number
  successCount: number
  failureCount: number
  successAllocates: AllocateRowResultVO[]
  errorAllocates: AllocateRowResultVO[]
}

export function preCheckAllocate(parentResId: number, items: AllocateItemInput[]) {
  return request.post<ApiResponse<AllocateRowResultVO[]>>('/booking/allocate/pre-check', { parentResId, items })
}

export function executeBatchAllocate(parentResId: number, items: AllocateItemInput[]) {
  return request.post<ApiResponse<BatchAllocateResponseVO>>('/booking/allocate/batch', { parentResId, items })
}
