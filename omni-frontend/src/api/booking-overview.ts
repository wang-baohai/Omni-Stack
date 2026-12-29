/**
 * @module api/booking-overview
 * 订舱域 KPI 概览接口客户端。
 */
import request from './request'
import type { ApiResponse } from '@/types/api'

export interface BookingOverviewVO {
  totalReservations: number
  todayReservations: number
  ssSegments: number
  nnSegments: number
  uuSegments: number
  ssRatePct: string
  pendingChanges: number
  publishedCbaCount: number
  inStockPullCount: number
}

export function getBookingOverview() {
  return request.get<ApiResponse<BookingOverviewVO>>('/booking/overview')
}
