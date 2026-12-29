/**
 * @module api/flight-capacity
 * 航空货运运力全量能力（机型货舱门、航季与SCR-SSIM、80%执行率、闭环航线运力池、五模式甘特编排与发布）API 客户端。
 */
import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'

export interface CabinDoorVO {
  id?: number
  doorCode: string
  doorName?: string | null
  doorWidthCm: number
  doorHeightCm: number
}

export interface ActypeCabinVO {
  id: number
  actypeId: number
  actypeCode?: string | null
  cabinType: string
  maxVolume?: string | null
  maxPayload?: string | null
  floorAffordability?: number | null
  doors?: CabinDoorVO[]
}

export interface ActypeVO {
  id: number
  actypeCode: string
  actypeDescription?: string | null
  iataActypeCode?: string | null
  bodyType?: string | null
  maxVolume?: string | null
  maxPayload?: string | null
  maxDoorWidthCm?: number | null
  maxDoorHeightCm?: number | null
  maxFloorAffordability?: number | null
  status?: string | null
}

export interface AirportWorkConfigVO {
  id: number
  airportCode: string
  workType?: string | null
  workStartTime: string
  workEndTime: string
  configStartDate?: string | null
  configEndDate?: string | null
  valid: number
  remark?: string | null
}

export interface SeasonVO {
  id: number
  flightSession?: string | null
  seaType?: string | null
  seaYear?: number | null
  startDate: string
  endDate: string
  remarks?: string | null
}

export interface SeasonScrVO {
  id: number
  flightSession: string
  scrType: string
  scrAirport: string
  scrActionType?: string | null
  firstFltNo?: string | null
  fltAcType?: string | null
  preAirports?: string | null
  nextAirports?: string | null
  startDate: string
  endDate: string
  fltWeekUtc: string
  isVersion?: string | null
  versionNo?: string | null
  shlDiff?: boolean
}

export interface ScrVersionVO {
  id: number
  flightSession?: string | null
  versionNo?: string | null
  scrType?: string | null
  scrAirport?: string | null
  createTime?: string | null
}

export interface WeekdayExecutionRateVO {
  weekday: number
  plannedNum: number
  executedNum: number
  executionRate: string
  complianceLevel: string
}

export interface ExecutionRateResultVO {
  flightSession: string
  flightCarrierNo: string
  rateType: string
  totalPlanned: number
  totalExecuted: number
  overallRate: string
  complianceLevel: string
  weekdayDetails: WeekdayExecutionRateVO[]
}

export interface LoopRouteVO {
  id: number
  flightSession: string
  loopCode: string
  regionCode?: string | null
  flightNos?: string | null
  loopAirports?: string | null
  startDate: string
  endDate?: string | null
}

export interface PoolPlanVO {
  id: number
  flightSession: string
  flightCarrierNo: string
  actype?: string | null
  regionCode?: string | null
  fltWeekBj: string
  startDate: string
  endDate: string
  status?: string | null
}

export interface CapacityAircraftVO {
  id: number
  acNo: string
  acType: string
  planPriority?: number | null
  maxDayHours?: number | null
  defaultAirport?: string | null
}

export interface CapacityPlanVO {
  id: number
  planNo: string
  planName: string
  planType: string
  planSeason?: string | null
  scheduleMode?: string | null
  planStartDate: string
  planEndDate: string
  status: string
}

export interface GanttFlightItem {
  id?: number
  acNo?: string | null
  acType?: string | null
  carrierCode: string
  flightNo: string
  flightDate: string
  depAirportCode: string
  arrAirportCode: string
  depTimeBj?: string | null
  arrTimeBj?: string | null
  predict?: boolean
}

export interface GanttAircraftRowVO {
  acNo: string
  acType: string
  virtualAircraft: boolean
  maxDayHours: number
  utilizationPct: string
  flights: GanttFlightItem[]
}

export interface CapacityScheduleResultVO {
  flightSession: string
  planType: string
  scheduleMode: string
  startDate: string
  endDate: string
  totalGroups: number
  assignedGroups: number
  unassignedGroups: number
  aircraftRows: GanttAircraftRowVO[]
  unassignedFlights: GanttFlightItem[]
}

export function listActypes(params?: { keyword?: string }) {
  return request.get<ApiResponse<ActypeVO[]>>('/flight/actypes', { params })
}

export function createActype(data: Record<string, unknown>) {
  return request.post<ApiResponse<ActypeVO>>('/flight/actypes', data)
}

export function deleteActype(id: number) {
  return request.delete<ApiResponse<void>>(`/flight/actypes/${id}`)
}

export function listActypeCabins(actypeId: number) {
  return request.get<ApiResponse<ActypeCabinVO[]>>(`/flight/actypes/${actypeId}/cabins`)
}

export function createActypeCabin(data: Record<string, unknown>) {
  return request.post<ApiResponse<ActypeCabinVO>>('/flight/actypes/cabins', data)
}

export function listAirportWorkConfigs(params?: { airportCode?: string }) {
  return request.get<ApiResponse<AirportWorkConfigVO[]>>('/flight/actypes/work-configs', { params })
}

export function createAirportWorkConfig(data: Record<string, unknown>) {
  return request.post<ApiResponse<AirportWorkConfigVO>>('/flight/actypes/work-configs', data)
}

export function listSeasons() {
  return request.get<ApiResponse<SeasonVO[]>>('/flight/season-scr/seasons')
}

export function autoGenerateSeasons(years = 2) {
  return request.post<ApiResponse<SeasonVO[]>>('/flight/season-scr/seasons/auto-generate', null, { params: { years } })
}

export function listScrRecords(params?: { flightSession?: string; scrType?: string; isVersion?: string }) {
  return request.get<ApiResponse<SeasonScrVO[]>>('/flight/season-scr/scr', { params })
}

export function parseScrText(data: { scrType: string; rawMessage: string; saveToDb?: boolean }) {
  return request.post<ApiResponse<SeasonScrVO[]>>('/flight/season-scr/scr/parse', data)
}

export function previewScrMessage(data: { flightSession: string; scrType: string; scrAirport: string; scrIds?: number[] }) {
  return request.post<ApiResponse<string>>('/flight/season-scr/scr/preview', data)
}

export function confirmScrVersion(params: { flightSession: string; scrType: string; scrAirport: string }) {
  return request.post<ApiResponse<ScrVersionVO>>('/flight/season-scr/scr/versions/confirm', null, { params })
}

export function listScrVersions(params?: { flightSession?: string }) {
  return request.get<ApiResponse<ScrVersionVO[]>>('/flight/season-scr/scr/versions', { params })
}

export function queryExecutionRate(data: {
  flightSession: string
  flightCarrierNo: string
  rateType: 'DOMESTIC' | 'INTERNATIONAL' | 'TRAFFIC_RIGHT'
  startDate?: string
  endDate?: string
}) {
  return request.post<ApiResponse<ExecutionRateResultVO>>('/flight/execution-rate/query', data)
}

export function listLoopRoutes(params?: { flightSession?: string }) {
  return request.get<ApiResponse<LoopRouteVO[]>>('/flight/pool-plans/loop-routes', { params })
}

export function createLoopRoute(data: Record<string, unknown>) {
  return request.post<ApiResponse<LoopRouteVO>>('/flight/pool-plans/loop-routes', data)
}

export function deleteLoopRoute(id: number) {
  return request.delete<ApiResponse<void>>(`/flight/pool-plans/loop-routes/${id}`)
}

export function listPoolPlans(params?: { flightSession?: string }) {
  return request.get<ApiResponse<PoolPlanVO[]>>('/flight/pool-plans', { params })
}

export function createPoolPlan(data: Record<string, unknown>) {
  return request.post<ApiResponse<PoolPlanVO>>('/flight/pool-plans', data)
}

export function generateDailyPools(poolPlanId: number) {
  return request.post<ApiResponse<number>>(`/flight/pool-plans/${poolPlanId}/generate`)
}

export function listCapacityAircrafts() {
  return request.get<ApiResponse<CapacityAircraftVO[]>>('/flight/capacity-plans/aircrafts')
}

export function createCapacityAircraft(data: Record<string, unknown>) {
  return request.post<ApiResponse<CapacityAircraftVO>>('/flight/capacity-plans/aircrafts', data)
}

export function pageCapacityPlans(params?: { pageNum?: number; pageSize?: number; planType?: string }) {
  return request.get<ApiResponse<PageResult<CapacityPlanVO>>>('/flight/capacity-plans', { params })
}

export function runAutoCapacitySchedule(data: {
  flightSession: string
  planType: 'WEEKLY' | 'MONTHLY'
  scheduleMode: 'BASIC_GREEDY' | 'YEAR_TARGET' | 'ROUTE_PRIORITY' | 'WEEKLY_PREDICT' | 'MONTHLY_ROLLING'
  startDate: string
  endDate: string
  predictVirtualAircraftNum?: number
}) {
  return request.post<ApiResponse<CapacityScheduleResultVO>>('/flight/capacity-plans/schedule', data)
}

export function saveCapacityPlanDraft(data: Record<string, unknown>) {
  return request.post<ApiResponse<CapacityPlanVO>>('/flight/capacity-plans/draft', data)
}

export function listCapacityPlanFlights(planId: number) {
  return request.get<ApiResponse<GanttFlightItem[]>>(`/flight/capacity-plans/${planId}/flights`)
}

export function publishCapacityPlan(planId: number) {
  return request.post<ApiResponse<{ totalPublishedFlights: number }>>(`/flight/capacity-plans/${planId}/publish`)
}

export function exportCapacityPlanZip(planId: number) {
  return request.get<Blob>(`/flight/capacity-plans/${planId}/export`, { responseType: 'blob' })
}
