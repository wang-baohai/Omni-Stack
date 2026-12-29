/**
 * @module api/flight
 * 运力与航班微服务（omni-flight）前端接口客户端。
 */
import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'

export interface FlightOverviewVO {
  totalAirports: number
  totalRfsRoutes: number
  totalTransitRules: number
  activeLegs14Days: number
}

export interface FlightDynamicLegVO {
  id: number
  carrierCode: string
  flightNo: string
  flightDate: string
  depAirportCode: string
  arrAirportCode: string
  actype: string
  di: string
  voyageType: string
  flightStatus: string
  planDepTimeLc: string
  planArrTimeLc: string
  realDepTimeLc?: string | null
  maxWeight?: string | null
  maxVolume?: string | null
  passengerNum?: number | null
}

export interface FlightAirportVO {
  id: number
  airportCode: string
  airportName: string
  cityCode: string
  countryCode: string
  di: string
  measUnit: string
  status: string
}

export interface FlightRfsRouteVO {
  id: number
  depAirportCode: string
  arrAirportCode: string
  transHours: number
  effectiveDate: string
  expireDate: string
  requireAttachment: number
  status: string
}

export interface FlightTransitRuleVO {
  id: number
  airportCode: string
  fromDi: string
  toDi: string
  minConnectMinutes: number
  status: string
}

export function getFlightOverview() {
  return request.get<ApiResponse<FlightOverviewVO>>('/flight/overview')
}

export function pageFlightDynamics(params: {
  pageNum?: number
  pageSize?: number
  startDate?: string
  endDate?: string
  carrierCode?: string
  flightNo?: string
  depAirportCode?: string
  arrAirportCode?: string
  flightStatus?: string
}) {
  return request.get<ApiResponse<PageResult<FlightDynamicLegVO>>>('/flight/dynamics', { params })
}

export function generate14DaySchedule(days = 14) {
  return request.post<ApiResponse<{ createdLegs: number; skippedLegs: number; createdPayloads: number }>>(
    '/flight/dynamics/generate-schedule',
    { days },
  )
}

export function changeFlightStatus(legId: number, targetStatus: string) {
  return request.post<ApiResponse<FlightDynamicLegVO>>(`/flight/dynamics/${legId}/status`, { targetStatus })
}

export function updateFlightDynamic(legId: number, data: { actype?: string; flightStatus?: string }) {
  return request.put<ApiResponse<FlightDynamicLegVO>>(`/flight/dynamics/${legId}`, data)
}

export function pageAirports(params: { pageNum?: number; pageSize?: number; keyword?: string }) {
  return request.get<ApiResponse<PageResult<FlightAirportVO>>>('/flight/airports', { params })
}

export function createAirport(data: Omit<FlightAirportVO, 'id'>) {
  return request.post<ApiResponse<FlightAirportVO>>('/flight/airports', data)
}

export function listRfsRoutes() {
  return request.get<ApiResponse<FlightRfsRouteVO[]>>('/flight/rfs-routes')
}

export function createRfsRoute(data: Omit<FlightRfsRouteVO, 'id'>) {
  return request.post<ApiResponse<FlightRfsRouteVO>>('/flight/rfs-routes', data)
}

export function listTransitRules() {
  return request.get<ApiResponse<FlightTransitRuleVO[]>>('/flight/transit-rules')
}

export function createTransitRule(data: Omit<FlightTransitRuleVO, 'id'>) {
  return request.post<ApiResponse<FlightTransitRuleVO>>('/flight/transit-rules', data)
}
