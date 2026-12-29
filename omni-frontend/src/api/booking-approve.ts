/**
 * @module api/booking-approve
 * 吨控批舱作业台（5 块聚合看板、容忍批量批复、按列改备注、航班转订）API 客户端。
 */
import request from './request'
import type { ApiResponse } from '@/types/api'
import type { SegmentVO } from './booking-reservation'

export interface ApproveFlightQuotaSummaryVO {
  flightQuotaId?: number | null
  carrierCode: string
  flightNo: string
  flightDate: string
  depAirportCode: string
  arrAirportCode: string
  actype?: string | null
  maxWeight: string
  maxVolume: string
  passengerNum: number
  baggageWeight: string
  baggageVolume: string
  bookedSsWeight: string
  bookedSsVolume: string
  bookedNnWeight: string
  bookedNnVolume: string
  remainingWeight: string
  remainingVolume: string
  slmCostDisplay: string
  estRevenue: string
  pullGoodsFee: string
  marginContribution: string
  cbaFlightRemark?: string | null
  departed: boolean
  charterFlight: boolean
}

export interface ApproveItemResultVO {
  segmentId: number
  success: boolean
  status?: string | null
  skipReason?: string | null
}

export function getApproveFlightQuota(params: {
  carrierCode: string
  flightNo: string
  flightDate: string
  depAirportCode: string
  arrAirportCode: string
}) {
  return request.get<ApiResponse<ApproveFlightQuotaSummaryVO>>('/booking/approve/flight-quota', { params })
}

export function listApproveFlightSegments(params: {
  carrierCode: string
  flightNo: string
  flightDate: string
  depAirportCode: string
  arrAirportCode?: string
}) {
  return request.get<ApiResponse<SegmentVO[]>>('/booking/approve/segments', { params })
}

export function approveSegmentsBatch(items: Array<{
  segmentId: number
  targetStatus: 'SS' | 'NN' | 'UU'
  blnUld?: string[]
  segRemarks?: string
}>) {
  return request.post<ApiResponse<ApproveItemResultVO[]>>('/booking/approve/batch', { items })
}

export function saveSegmentRemarks(items: Array<{
  segmentId: number
  flags: { editSegRemarks?: boolean; editUldRemarks?: boolean; editBlnUld?: boolean }
  segRemarks?: string
  uldRemarks?: string
  blnUld?: string[]
  editSegReason?: string
}>) {
  return request.post<ApiResponse<void>>('/booking/approve/remarks', items)
}

export function transferFlights(data: {
  segmentIds: number[]
  targetCarrierCode: string
  targetFlightNo: string
  targetFlightDate: string
  targetDepAirportCode: string
  targetArrAirportCode: string
  reason?: string
}) {
  return request.post<ApiResponse<{ transferredCount: number; skippedDuplicateCount: number; detachedChildIds: number[] }>>(
    '/booking/approve/transfer',
    data,
  )
}

export interface ApproveFivePanelVO {
  flightQuotaId?: number | null
  carrierCode: string
  flightNo: string
  flightDate: string
  depAirportCode: string
  arrAirportCode: string
  actype?: string | null
  maxWeight: string
  maxVolume: string
  remainingWeight: string
  remainingVolume: string
  payloadRatio: string
  ssRatio: string
  nnRatio: string
  remainRatio: string
  estIncomeWan: string
  varCostWan: string
  pullFeeWan: string
  marginWan: string
  departed: boolean
  charterFlight: boolean
}

export function getApproveFivePanel(params: {
  carrierCode: string
  flightNo: string
  flightDate: string
  depAirportCode: string
  arrAirportCode: string
}) {
  return request.get<ApiResponse<ApproveFivePanelVO>>('/booking/approve/five-panel', { params })
}

export function exportBlnDiffCsv(params: {
  carrierCode: string
  flightNo: string
  flightDate: string
  depAirportCode: string
  arrAirportCode?: string
}) {
  return request.get<Blob>('/booking/approve/export-bln-diff', { params, responseType: 'blob' })
}

export function preCheckRfsAttachments(segmentIds: number[]) {
  return request.post<ApiResponse<{ allSatisfied: boolean; missingSegmentIds: number[] }>>(
    '/booking/approve/pre-check-rfs',
    segmentIds,
  )
}
