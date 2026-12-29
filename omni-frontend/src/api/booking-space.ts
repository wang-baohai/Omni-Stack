/**
 * @module api/booking-space
 * 舱位预设开关、人工重建、6 大业务开关与订舱规则 API 客户端。
 */
import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'

export interface PresetSpSwitchVO {
  id: number
  scopeType: string
  carrierCode?: string | null
  flightNo?: string | null
  depAirportCode: string
  arrAirportCode: string
  startDate: string
  endDate: string
  status: string
  details?: Array<{ policyCode: string; saleOpen: number }>
}

export interface DailyFlightQuotaVO {
  id: number
  carrierCode: string
  flightNo: string
  flightDate: string
  depAirportCode: string
  arrAirportCode: string
  actype?: string | null
  maxWeight: string
  maxVolume: string
  openPolicies: string[]
}

export interface ConfigFlagVO {
  flagKey: string
  flagName: string
  enabled: boolean
  description?: string | null
}

export interface EmbargoRuleVO {
  id: number
  ruleName: string
  origin?: string | null
  dest?: string | null
  sphcd?: string | null
  status: string
}

export interface AutoConfirmRuleVO {
  id: number
  ruleName: string
  ruleType: string
  origin?: string | null
  dest?: string | null
  maxWeight?: string | null
  status: string
}

export function pagePresetSwitches(params: { pageNum?: number; pageSize?: number }) {
  return request.get<ApiResponse<PageResult<PresetSpSwitchVO>>>('/booking/space/preset-switches', { params })
}

export function pageDailyFlightQuotas(params: {
  pageNum?: number
  pageSize?: number
  startDate?: string
  endDate?: string
  depAirportCode?: string
  arrAirportCode?: string
}) {
  return request.get<ApiResponse<PageResult<DailyFlightQuotaVO>>>('/booking/space/daily-flights', { params })
}

export function rebuildSpaceByFlight(data: {
  carrierCode: string
  flightNo: string
  flightDate: string
  depAirportCode: string
  arrAirportCode: string
}) {
  return request.post<ApiResponse<{ initializedLegs: number }>>('/booking/space/rebuild-flight', data)
}

export function rebuildSpaceByAirport(data: { airportCode: string; startDate: string; endDate: string }) {
  return request.post<ApiResponse<{ initializedLegs: number }>>('/booking/space/rebuild-airport', data)
}

export function listBookingFlags() {
  return request.get<ApiResponse<ConfigFlagVO[]>>('/booking/rules/flags')
}

export function updateBookingFlag(flagKey: string, enabled: boolean) {
  return request.put<ApiResponse<void>>('/booking/rules/flags', { flagKey, enabled })
}

export function listEmbargoRules() {
  return request.get<ApiResponse<EmbargoRuleVO[]>>('/booking/rules/embargoes')
}

export function listAutoConfirmRules() {
  return request.get<ApiResponse<AutoConfirmRuleVO[]>>('/booking/rules/auto-confirm-rules')
}
