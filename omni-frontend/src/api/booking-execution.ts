/**
 * @module api/booking-execution
 * 舱控增强能力（四层可用性视图、超限大件货物、包车调度、营销域与主数据配置）API 客户端。
 */
import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'

export interface RoutingAvailabilityVO {
  flightQuotaId: number
  dynamicLegId: number
  carrierCode: string
  flightNo: string
  flightDate: string
  depAirportCode: string
  arrAirportCode: string
  actype?: string | null
  flightCategory?: string | null
  di?: string | null
  applyType?: string | null
  salesPolicyCode?: string | null
  spSaleStatus: string
  flightTotalWeight: string
  flightTotalVolume: string
  flightReqWeight: string
  flightCfmWeight: string
  flightRemainWeight: string
  flightRemainVolume: string
  spReqWeight: string
  spCfmWeight: string
  realtimeBookedRateWeight: string
  realtimeBookedRateVolume: string
}

export interface ExceedGoodsInitVO {
  awbPrefix: string
  awbNo: string
  resId?: number | null
  origin?: string | null
  transfer1?: string | null
  dest?: string | null
  carrierCode?: string | null
  flightNo?: string | null
  flightDate?: string | null
  actype?: string | null
  dimsDesc?: string | null
  maxDoorWidthCm?: string | null
  maxDoorHeightCm?: string | null
  maxFloorAffordability?: string | null
}

export interface ExceedGoodsVO {
  id: number
  awbPrefix: string
  awbNo: string
  resId?: number | null
  origin: string
  dest: string
  carrierCode: string
  flightNo: string
  flightDate: string
  actype?: string | null
  dimsDesc?: string | null
  singleMaxWeight?: string | null
  lengthCm?: string | null
  widthCm?: string | null
  heightCm?: string | null
  doorCheckPassed: boolean
  doorCheckMessage?: string | null
  ifOpen: boolean
  status: string
  remark?: string | null
}

export interface TruckDetailItem {
  truckType: string
  truckNum: number
}

export interface TruckWaybillItem {
  awbPrefix: string
  awbNo: string
  resId?: number | null
}

export interface TruckVO {
  id: number
  truckNo: string
  carrierCode: string
  flightNo: string
  flightDate: string
  depAirportCode: string
  arrAirportCode: string
  truckTotal: number
  dispatchTime?: string | null
  status: string
  remark?: string | null
  details: TruckDetailItem[]
  waybills: TruckWaybillItem[]
}

export interface MarketingDeptVO {
  id: number
  deptCode: string
  deptName: string
  parentCode?: string | null
  status?: string | null
}

export interface MarketingOfficeVO {
  id: number
  officeCode: string
  officeName: string
  deptCode?: string | null
  airportCode?: string | null
  status?: string | null
}

export interface AirRouteControlVO {
  id: number
  deptCode?: string | null
  officeCode?: string | null
  depAirportCode?: string | null
  arrAirportCode?: string | null
  carrierCode?: string | null
  di?: string | null
  status?: string | null
}

export interface SplGroupVO {
  id: number
  groupCode: string
  groupName: string
  splCodes: string
  status?: string | null
}

export interface LicenseAgreementVO {
  id: number
  participantCode: string
  carrierCode?: string | null
  depAirportCode?: string | null
  arrAirportCode?: string | null
  licenseType?: string | null
  effectiveDate?: string | null
  expireDate?: string | null
  status?: string | null
}

export function pageRoutingAvailability(params: {
  pageNum?: number
  pageSize?: number
  startDate?: string
  endDate?: string
  depAirportCode?: string
  arrAirportCode?: string
  carrierCode?: string
  flightNo?: string
  salesPolicyCode?: string
  onlyOpen?: boolean
}) {
  return request.get<ApiResponse<PageResult<RoutingAvailabilityVO>>>('/booking/availability/page', { params })
}

export function pageExceedGoods(params: {
  pageNum?: number
  pageSize?: number
  awbNo?: string
  flightNo?: string
  flightDate?: string
  status?: string
}) {
  return request.get<ApiResponse<PageResult<ExceedGoodsVO>>>('/booking/exceed-goods', { params })
}

export function loadExceedGoodsInit(awbPrefix: string, awbNo: string) {
  return request.get<ApiResponse<ExceedGoodsInitVO>>('/booking/exceed-goods/load-init', {
    params: { awbPrefix, awbNo },
  })
}

export function saveExceedGoods(data: Record<string, unknown>, id?: number) {
  return id
    ? request.put<ApiResponse<ExceedGoodsVO>>(`/booking/exceed-goods/${id}`, data)
    : request.post<ApiResponse<ExceedGoodsVO>>('/booking/exceed-goods', data)
}

export function deleteExceedGoods(id: number) {
  return request.delete<ApiResponse<void>>(`/booking/exceed-goods/${id}`)
}

export function exportExceedGoodsPdf(id: number) {
  return request.get<Blob>(`/booking/exceed-goods/${id}/pdf`, { responseType: 'blob' })
}

export function pageTrucks(params: {
  pageNum?: number
  pageSize?: number
  truckNo?: string
  flightNo?: string
  flightDate?: string
  status?: string
}) {
  return request.get<ApiResponse<PageResult<TruckVO>>>('/booking/trucks', { params })
}

export function saveTruck(data: Record<string, unknown>, id?: number) {
  return id
    ? request.put<ApiResponse<TruckVO>>(`/booking/trucks/${id}`, data)
    : request.post<ApiResponse<TruckVO>>('/booking/trucks', data)
}

export function deleteTruck(id: number) {
  return request.delete<ApiResponse<void>>(`/booking/trucks/${id}`)
}

export function listMarketingDepts() {
  return request.get<ApiResponse<MarketingDeptVO[]>>('/booking/master-configs/marketing-depts')
}

export function createMarketingDept(data: Partial<MarketingDeptVO>) {
  return request.post<ApiResponse<MarketingDeptVO>>('/booking/master-configs/marketing-depts', data)
}

export function listMarketingOffices() {
  return request.get<ApiResponse<MarketingOfficeVO[]>>('/booking/master-configs/marketing-offices')
}

export function createMarketingOffice(data: Partial<MarketingOfficeVO>) {
  return request.post<ApiResponse<MarketingOfficeVO>>('/booking/master-configs/marketing-offices', data)
}

export function listAirRouteControls() {
  return request.get<ApiResponse<AirRouteControlVO[]>>('/booking/master-configs/air-route-controls')
}

export function createAirRouteControl(data: Partial<AirRouteControlVO>) {
  return request.post<ApiResponse<AirRouteControlVO>>('/booking/master-configs/air-route-controls', data)
}

export function listSplGroups() {
  return request.get<ApiResponse<SplGroupVO[]>>('/booking/master-configs/spl-groups')
}

export function createSplGroup(data: Partial<SplGroupVO>) {
  return request.post<ApiResponse<SplGroupVO>>('/booking/master-configs/spl-groups', data)
}

export function listLicenseAgreements() {
  return request.get<ApiResponse<LicenseAgreementVO[]>>('/booking/master-configs/license-agreements')
}

export function createLicenseAgreement(data: Partial<LicenseAgreementVO>) {
  return request.post<ApiResponse<LicenseAgreementVO>>('/booking/master-configs/license-agreements', data)
}
