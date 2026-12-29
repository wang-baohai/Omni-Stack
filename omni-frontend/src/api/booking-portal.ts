/**
 * @module api/booking-portal
 * 外部航空货运代理人门户专属 API 客户端。
 */
import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'
import type { BookingSavePayload, ReservationVO } from './booking-reservation'
import type { RateCalcQuery, RateCalcResultVO } from './pricing'

export interface AgentPortalProfileVO {
  userId: number
  tenantId: number
  agentPartnerId?: number | null
  agentCode: string
  accAgentCode: string
  vipCode?: string | null
  status: string
}

export interface PortalNotificationVO {
  id: number
  agentCode: string
  resId: number
  action: string
  title: string
  content: string
  read: boolean
  createTime?: string | null
}

export function getAgentPortalProfile() {
  return request.get<ApiResponse<AgentPortalProfileVO>>('/booking/portal/profile')
}

export function pagePortalReservations(params: { pageNum?: number; pageSize?: number; awbNo?: string }) {
  return request.get<ApiResponse<PageResult<ReservationVO>>>('/booking/portal/reservations', { params })
}

export function createPortalReservation(data: BookingSavePayload) {
  return request.post<ApiResponse<ReservationVO>>('/booking/portal/reservations', data)
}

export function simulatePortalRate(data: RateCalcQuery) {
  return request.post<ApiResponse<RateCalcResultVO>>('/booking/portal/rates/simulate', data)
}

export function pagePortalNotifications(params: { pageNum?: number; pageSize?: number; unreadOnly?: boolean }) {
  return request.get<ApiResponse<PageResult<PortalNotificationVO>>>('/booking/portal/notifications', { params })
}

export function markPortalNotificationRead(id: number) {
  return request.put<ApiResponse<void>>(`/booking/portal/notifications/${id}/read`)
}
