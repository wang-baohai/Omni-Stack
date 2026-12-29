/**
 * @module api/booking-cba
 * CBA 装机计划、预配载仿真与 IATA FBL 报文发布 API 客户端。
 */
import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'

export interface PreloadingPlanStatusVO {
  maxPayloadWeight: string
  maxPayloadVolume: string
  plannedWeight: string
  plannedVolume: string
  loadRatePct: string
  volumeRatePct: string
  overloadWarning: boolean
  uldBalanceAdvice: string
}

export interface CbaContentItemVO {
  resId: number
  segmentId: number
  origin: string
  dest: string
  awbPrefix?: string | null
  awbNo?: string | null
  ownParticipantCode?: string | null
  cbaPriority?: string | null
  cfmPieces: number
  cfmWeight: string
  cfmVolume: string
  cargoDesc?: string | null
  sourceType: string
}

export interface CbaPreviewVO {
  cbaType: string
  carrierCode: string
  flightNo: string
  flightDate: string
  airportCode: string
  actype?: string | null
  flightRemark?: string | null
  totalPcs: number
  totalWeight: string
  totalVol: string
  latestPublishCount: number
  preloadingStatus: PreloadingPlanStatusVO
  items: CbaContentItemVO[]
}

export interface CbaPublishVO {
  id: number
  cbaType: string
  carrierCode: string
  flightNo: string
  flightDate: string
  airportCode: string
  totalPcs: number
  totalWeight: string
  totalVol: string
  publishCount: number
  loadRatePct: string
  volumeRatePct: string
  overloadWarning: boolean
  fblText?: string | null
  createTime?: string | null
}

export function previewCbaPlan(params: {
  carrierCode: string
  flightNo: string
  flightDate: string
  airportCode: string
  cbaType?: string
}) {
  return request.get<ApiResponse<CbaPreviewVO>>('/booking/cba/preview', { params })
}

export function publishCbaPlan(data: {
  cbaType?: string
  carrierCode: string
  flightNo: string
  flightDate: string
  airportCode: string
  flightRemark?: string
}) {
  return request.post<ApiResponse<CbaPublishVO>>('/booking/cba/publish', data)
}

export function resendCbaFbl(pubId: number) {
  return request.post<ApiResponse<{ id: number; fblText: string }>>(`/booking/cba/${pubId}/resend-fbl`)
}

export function pageCbaHistory(params: { pageNum?: number; pageSize?: number; carrierCode?: string; flightNo?: string }) {
  return request.get<ApiResponse<PageResult<CbaPublishVO>>>('/booking/cba/history', { params })
}

export function saveCbaFlightRemark(data: {
  carrierCode: string
  flightNo: string
  flightDate: string
  origin: string
  dest?: string
  remark: string
}) {
  return request.put<ApiResponse<void>>('/booking/cba/flight-remark', data)
}

export function listCbaOperations(params: { carrierCode: string; flightNo: string; flightDate: string }) {
  return request.get<ApiResponse<Array<{ id: number; opType: string; operatorName: string; opTime: string; detail?: string }>>>(
    '/booking/cba/operations',
    { params },
  )
}

export function listCbaRemarkLogs(params: { carrierCode: string; flightNo: string; flightDate: string; origin?: string }) {
  return request.get<ApiResponse<Array<{ id: number; remarkLevel: string; oldRemark?: string; newRemark?: string; operatorName: string; createTime: string }>>>(
    '/booking/cba/remark-logs',
    { params },
  )
}

export function exportCbaPdf(pubId: number) {
  return request.get<Blob>(`/booking/cba/${pubId}/print-pdf`, { responseType: 'blob' })
}

export function exportCbaCsv(pubId: number) {
  return request.get<Blob>(`/booking/cba/${pubId}/export-csv`, { responseType: 'blob' })
}
