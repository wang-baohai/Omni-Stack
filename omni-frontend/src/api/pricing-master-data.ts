/**
 * @module api/pricing-master-data
 * @description WP-P02 运价主数据与计费参数底座（分组、重量等级/密度比、ULD 基重与留痕、航线最低重、代理最低费、区域精度、30 天三跳汇率与流水号）前端客户端。
 */
import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'

export interface GroupMemberVO {
  id?: number
  groupId?: number
  memberCode: string
  memberName?: string | null
  memberMode: string
  sortOrder?: number
}

export interface GroupDetailVO {
  id: number
  groupType: string
  groupCode: string
  groupName: string
  matchMode: string
  refCount: number
  status: string
  remark?: string | null
  members: GroupMemberVO[]
}

export interface GroupSavePayload {
  groupType: string
  groupCode: string
  groupName: string
  matchMode: string
  status: string
  remark?: string
  members: Array<{
    memberCode: string
    memberName?: string
    memberMode: string
    sortOrder?: number
  }>
}

export interface WeightLevelItemVO {
  id?: number
  breakCode: string
  minWeight: string
  maxWeight?: string | null
  sortOrder?: number
}

export interface WeightLevelScaleVO {
  id?: number
  scaleCode: string
  minDensity: string
  maxDensity?: string | null
  sortOrder?: number
}

export interface WeightLevelDetailVO {
  id: number
  levelCode: string
  levelName: string
  levelType: string
  hasMinCharge: number
  di: string
  status: string
  remark?: string | null
  items: WeightLevelItemVO[]
  scales: WeightLevelScaleVO[]
}

export interface WeightLevelSavePayload {
  levelCode: string
  levelName: string
  levelType: string
  hasMinCharge: number
  di: string
  status: string
  remark?: string
  items?: Array<{ breakCode: string; minWeight: string; maxWeight?: string; sortOrder?: number }>
  scales?: Array<{ scaleCode: string; minDensity: string; maxDensity?: string; sortOrder?: number }>
}

export interface UldBaseWeightVO {
  id: number
  uldType: string
  actype: string
  di: string
  pivotWeight: string
  maxWeight: string
  volumeCbm: string
  effectiveDate: string
  expireDate?: string | null
  status: string
  remark?: string | null
}

export interface UldBaseWeightSavePayload {
  uldType: string
  actype: string
  di: string
  pivotWeight: string
  maxWeight: string
  volumeCbm?: string
  effectiveDate: string
  expireDate?: string
  status: string
  remark?: string
  changeReason?: string
}

export interface UldBaseWeightLogVO {
  id: number
  uldBaseWeightId: number
  uldType: string
  actype: string
  beforePivotWeight?: string | null
  afterPivotWeight: string
  beforeMaxWeight?: string | null
  afterMaxWeight: string
  changeReason?: string | null
  operatorName?: string | null
  operatedTime: string
}

export interface LineMinWeightVO {
  id: number
  origin: string
  dest: string
  di: string
  productCode: string
  minChargeableWeight: string | number
  effectiveDate: string
  expireDate?: string | null
  status: string
  remark?: string | null
}

export interface LineMinWeightSavePayload {
  origin: string
  dest: string
  di: string
  productCode: string
  minChargeableWeight: string
  effectiveDate: string
  expireDate?: string
  status: string
  remark?: string
}

export interface AgentMinChargeVO {
  id: number
  agentSixCode: string
  origin: string
  dest: string
  di: string
  currencyCode: string
  minChargeAmount: string | number
  effectiveDate: string
  expireDate?: string | null
  status: string
  remark?: string | null
}

export interface AgentMinChargeSavePayload {
  agentSixCode: string
  origin: string
  dest: string
  di: string
  currencyCode: string
  minChargeAmount: string
  effectiveDate: string
  expireDate?: string
  status: string
  remark?: string
}

export interface AreaPrecisionVO {
  id: number
  areaCode: string
  currencyCode: string
  sceneType: string
  decimalScale: number
  roundingMode: string
  status: string
  remark?: string | null
}

export interface AreaPrecisionSavePayload {
  areaCode: string
  currencyCode: string
  sceneType: string
  decimalScale: number
  roundingMode: string
  status: string
  remark?: string
}

export interface FxRateVO {
  id: number
  fromCurrency: string
  toCurrency: string
  rateDate: string
  exchangeRate: string | number
  sourceType: string
  status: string
  remark?: string | null
}

export interface FxRateSavePayload {
  fromCurrency: string
  toCurrency: string
  rateDate: string
  exchangeRate: string
  sourceType: string
  status: string
  remark?: string
}

export interface FxConvertResultVO {
  fromCurrency: string
  toCurrency: string
  hopMode: string
  exchangeRate: string
  sourceAmount: string
  convertedAmount: string
  effectiveRateDate: string
}

export interface SerialConfigVO {
  id: number
  bizType: string
  prefix: string
  datePattern: string
  seqLength: number
  currentDateKey: string
  currentSeq: number
  status: string
}

export function pagePricingGroups(params: {
  pageNum?: number
  pageSize?: number
  groupType?: string
  keyword?: string
  status?: string
}) {
  return request.get<ApiResponse<PageResult<GroupDetailVO>>>('/pricing/master-data/groups', { params })
}

export function getPricingGroup(id: number) {
  return request.get<ApiResponse<GroupDetailVO>>(`/pricing/master-data/groups/${id}`)
}

export function createPricingGroup(data: GroupSavePayload) {
  return request.post<ApiResponse<GroupDetailVO>>('/pricing/master-data/groups', data)
}

export function updatePricingGroup(id: number, data: GroupSavePayload) {
  return request.put<ApiResponse<GroupDetailVO>>(`/pricing/master-data/groups/${id}`, data)
}

export function deletePricingGroup(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/master-data/groups/${id}`)
}

export function pageWeightLevels(params: {
  pageNum?: number
  pageSize?: number
  levelType?: string
  di?: string
}) {
  return request.get<ApiResponse<PageResult<WeightLevelDetailVO>>>('/pricing/master-data/weight-levels', { params })
}

export function createWeightLevel(data: WeightLevelSavePayload) {
  return request.post<ApiResponse<WeightLevelDetailVO>>('/pricing/master-data/weight-levels', data)
}

export function updateWeightLevel(id: number, data: WeightLevelSavePayload) {
  return request.put<ApiResponse<WeightLevelDetailVO>>(`/pricing/master-data/weight-levels/${id}`, data)
}

export function deleteWeightLevel(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/master-data/weight-levels/${id}`)
}

export function pageUldBaseWeights(params: {
  pageNum?: number
  pageSize?: number
  uldType?: string
  di?: string
}) {
  return request.get<ApiResponse<PageResult<UldBaseWeightVO>>>('/pricing/master-data/uld-base-weights', { params })
}

export function createUldBaseWeight(data: UldBaseWeightSavePayload) {
  return request.post<ApiResponse<UldBaseWeightVO>>('/pricing/master-data/uld-base-weights', data)
}

export function updateUldBaseWeight(id: number, data: UldBaseWeightSavePayload) {
  return request.put<ApiResponse<UldBaseWeightVO>>(`/pricing/master-data/uld-base-weights/${id}`, data)
}

export function deleteUldBaseWeight(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/master-data/uld-base-weights/${id}`)
}

export function listUldBaseWeightLogs(id: number) {
  return request.get<ApiResponse<UldBaseWeightLogVO[]>>(`/pricing/master-data/uld-base-weights/${id}/logs`)
}

export function pageLineMinWeights(params: {
  pageNum?: number
  pageSize?: number
  origin?: string
  dest?: string
}) {
  return request.get<ApiResponse<PageResult<LineMinWeightVO>>>('/pricing/master-data/line-min-weights', { params })
}

export function createLineMinWeight(data: LineMinWeightSavePayload) {
  return request.post<ApiResponse<LineMinWeightVO>>('/pricing/master-data/line-min-weights', data)
}

export function updateLineMinWeight(id: number, data: LineMinWeightSavePayload) {
  return request.put<ApiResponse<LineMinWeightVO>>(`/pricing/master-data/line-min-weights/${id}`, data)
}

export function deleteLineMinWeight(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/master-data/line-min-weights/${id}`)
}

export function pageAgentMinCharges(params: {
  pageNum?: number
  pageSize?: number
  agentSixCode?: string
  origin?: string
  dest?: string
}) {
  return request.get<ApiResponse<PageResult<AgentMinChargeVO>>>('/pricing/master-data/agent-min-charges', { params })
}

export function createAgentMinCharge(data: AgentMinChargeSavePayload) {
  return request.post<ApiResponse<AgentMinChargeVO>>('/pricing/master-data/agent-min-charges', data)
}

export function updateAgentMinCharge(id: number, data: AgentMinChargeSavePayload) {
  return request.put<ApiResponse<AgentMinChargeVO>>(`/pricing/master-data/agent-min-charges/${id}`, data)
}

export function deleteAgentMinCharge(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/master-data/agent-min-charges/${id}`)
}

export function pageAreaPrecisions(params: {
  pageNum?: number
  pageSize?: number
  areaCode?: string
  currencyCode?: string
  sceneType?: string
}) {
  return request.get<ApiResponse<PageResult<AreaPrecisionVO>>>('/pricing/master-data/area-precisions', { params })
}

export function createAreaPrecision(data: AreaPrecisionSavePayload) {
  return request.post<ApiResponse<AreaPrecisionVO>>('/pricing/master-data/area-precisions', data)
}

export function updateAreaPrecision(id: number, data: AreaPrecisionSavePayload) {
  return request.put<ApiResponse<AreaPrecisionVO>>(`/pricing/master-data/area-precisions/${id}`, data)
}

export function deleteAreaPrecision(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/master-data/area-precisions/${id}`)
}

export function pageFxRates(params: {
  pageNum?: number
  pageSize?: number
  fromCurrency?: string
  toCurrency?: string
  status?: string
}) {
  return request.get<ApiResponse<PageResult<FxRateVO>>>('/pricing/master-data/fx-rates', { params })
}

export function createFxRate(data: FxRateSavePayload) {
  return request.post<ApiResponse<FxRateVO>>('/pricing/master-data/fx-rates', data)
}

export function updateFxRate(id: number, data: FxRateSavePayload) {
  return request.put<ApiResponse<FxRateVO>>(`/pricing/master-data/fx-rates/${id}`, data)
}

export function deleteFxRate(id: number) {
  return request.delete<ApiResponse<void>>(`/pricing/master-data/fx-rates/${id}`)
}

export function convertFxRate(params: {
  fromCurrency: string
  toCurrency: string
  amount?: string
  asOfDate?: string
}) {
  return request.get<ApiResponse<FxConvertResultVO>>('/pricing/master-data/fx-rates/convert', { params })
}

export function listSerialConfigs() {
  return request.get<ApiResponse<SerialConfigVO[]>>('/pricing/master-data/serial-configs')
}

export function nextSerialNumber(bizType: string) {
  return request.post<ApiResponse<string>>(`/pricing/master-data/serial-configs/${bizType}/next`)
}
