/**
 * @module api/booking-reservation
 * 订舱主表 CRUD、RFS 卡车附件与板箱调拨订舱 API 客户端。
 */
import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'

export interface SegmentVO {
  id: number
  resId: number
  parentResId?: number | null
  parentSegmentId?: number | null
  depAirportCode: string
  arrAirportCode: string
  carrierCode: string
  flightNo: string
  flightDate: string
  std?: string | null
  actype?: string | null
  voyageType: string
  status: string
  reqPieces: number
  reqWeight: string
  reqChargeWeight: string
  reqVolume: string
  cfmPieces?: number | null
  cfmWeight?: string | null
  cfmChargeWeight?: string | null
  cfmVolume?: string | null
  arrPieces?: number | null
  arrWeight?: string | null
  salesPolicyCode?: string | null
  reqUld?: string[] | null
  blnUld?: string[] | null
  price?: string | null
  fee?: string | null
  ratingResult?: string | null
  segRemarks?: string | null
}

export interface ReservationVO {
  id: number
  reservationNo: string
  awbPrefix?: string | null
  awbNo?: string | null
  awbType: string
  parentResId?: number | null
  bookedFrom: string
  ownParticipantCode: string
  accAgentCode?: string | null
  origin: string
  transfer1?: string | null
  dest: string
  di: string
  pieces: number
  weight: string
  chargeWeight: string
  volume: string
  cargoDesc: string
  sphcd?: string | null
  productCode?: string | null
  salesPolicyCode?: string | null
  ratePrice?: string | null
  fee?: string | null
  remarks?: string | null
  createTime?: string | null
  segments: SegmentVO[]
}

export interface BookingSavePayload {
  awbPrefix?: string
  awbNo?: string
  ownParticipantCode: string
  accAgentCode?: string
  origin: string
  transfer1?: string
  dest: string
  di?: string
  pieces: number
  weight: string
  chargeWeight: string
  volume: string
  cargoDesc: string
  sphcd?: string
  productCode?: string
  salesPolicyCode?: string
  remarks?: string
  attachmentUploadIds?: string[]
  segments: Array<{
    id?: number
    depAirportCode: string
    arrAirportCode: string
    carrierCode: string
    flightNo: string
    flightDate: string
    voyageType?: string
    reqPieces: number
    reqWeight: string
    reqChargeWeight: string
    reqVolume: string
    reqUld?: string[]
    blnUld?: string[]
    salesPolicyCode?: string
    segRemarks?: string
  }>
}

export function pageReservations(params: {
  pageNum?: number
  pageSize?: number
  keyword?: string
  origin?: string
  dest?: string
  awbNo?: string
}) {
  return request.get<ApiResponse<PageResult<ReservationVO>>>('/booking/reservations', { params })
}

export function getReservationDetail(id: number) {
  return request.get<ApiResponse<ReservationVO>>(`/booking/reservations/${id}`)
}

export function createReservation(data: BookingSavePayload) {
  return request.post<ApiResponse<ReservationVO>>('/booking/reservations', data)
}

export function updateReservation(id: number, data: BookingSavePayload) {
  return request.put<ApiResponse<ReservationVO>>(`/booking/reservations/${id}`, data)
}

export function deleteReservation(id: number) {
  return request.delete<ApiResponse<void>>(`/booking/reservations/${id}`)
}

export function uploadRfsAttachment(file: File) {
  const form = new FormData()
  form.append('file', file)
  return request.post<ApiResponse<{ uploadId: string; fileName: string }>>('/booking/attachments/upload', form, {
    headers: { 'Content-Type': 'multipart/form-data' },
  })
}

export function pageUldTransferBookings(params: { pageNum?: number; pageSize?: number; origin?: string; dest?: string }) {
  return request.get<ApiResponse<PageResult<ReservationVO>>>('/booking/uld-transfer', { params })
}

export function createUldTransferBooking(data: BookingSavePayload) {
  return request.post<ApiResponse<ReservationVO>>('/booking/uld-transfer', data)
}
