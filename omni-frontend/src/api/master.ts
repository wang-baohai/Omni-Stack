/**
 * @module api/master
 * 主数据服务 API：法人、SKU 与单位换算、交易伙伴、来源映射与复核、模块状态。
 */
import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'

export interface MasterModuleInfo {
  serviceId: string
  status: string
}

export interface MasterScope {
  scopeCode: string
  scopeName: string
}

export interface MasterLegalEntity {
  id: number
  entityCode: string
  entityName: string
  baseCurrency: string
  status: number
  version: number
  scopes?: MasterScope[]
  createTime?: string
  updateTime?: string
}

export interface MasterAuthorizedEntity {
  id: number
  entityCode: string
  entityName: string
  baseCurrency: string
  scopes: MasterScope[]
  orgUnitIds: number[]
}

export interface MasterLegalEntityQuery {
  page: number
  size: number
  keyword?: string
  status?: number
}

export interface MasterLegalEntityPayload {
  entityCode: string
  entityName: string
  baseCurrency: string
}

/** SKU 单位换算视图。 */
export interface MasterUnitConversion {
  id: number
  fromUnit: string
  toUnit: string
  factor: string | number
}

/** SKU 主数据视图。 */
export interface MasterSku {
  id: number
  skuCode: string
  skuName: string
  baseUnit: string
  categoryCode?: string
  status: number
  version: number
  conversions?: MasterUnitConversion[]
}

/** SKU 分页查询参数。 */
export interface MasterSkuQuery {
  page: number
  size: number
  keyword?: string
  status?: number
}

/** 交易伙伴主数据视图。 */
export interface MasterPartner {
  id: number
  partnerCode: string
  partnerName: string
  partnerType: 'COMPANY' | 'PERSON' | string
  status: number
  version: number
  roles: string[]
  creditCode?: string | null
  domicileType?: string | null
  shortName?: string | null
  partnerCategory?: string | null
  businessSegment?: string | null
  approvalStatus?: string | null
  businessStatus?: string | null
  blacklisted?: number
  isInternal?: number
}

/** 交易伙伴分页查询参数。 */
export interface MasterPartnerQuery {
  page: number
  size: number
  keyword?: string
  roleCode?: string
  status?: number
}

/** 来源映射视图。 */
export interface MasterSourceMapping {
  id: number
  sourceDomain: string
  sourceType: string
  sourceId: string
  targetType: string
  targetId: number
  status: string
}

/** 来源映射待复核记录视图。 */
export interface MasterMatchReview {
  id: number
  sourceDomain: string
  sourceType: string
  sourceId: string
  sourceName: string
  candidateJson?: string
  reason?: string
  status: string
}

export function getMasterModuleInfo() {
  return request.get<ApiResponse<MasterModuleInfo>>('/master/status')
}

export function listLegalEntities(params: MasterLegalEntityQuery) {
  return request.get<ApiResponse<PageResult<MasterLegalEntity>>>('/master/legal-entities/list', { params })
}

export function listAuthorizedLegalEntities() {
  return request.get<ApiResponse<MasterAuthorizedEntity[]>>('/master/legal-entities/authorized')
}

export function createLegalEntity(data: MasterLegalEntityPayload) {
  return request.post<ApiResponse<MasterLegalEntity>>('/master/legal-entities', data)
}

export function updateLegalEntity(id: number, data: { entityName: string; baseCurrency: string; status: number; version: number }) {
  return request.put<ApiResponse<MasterLegalEntity>>(`/master/legal-entities/${id}`, data)
}

/** 分页查询 SKU。 */
export function listSkus(params: MasterSkuQuery) {
  return request.get<ApiResponse<PageResult<MasterSku>>>('/master/skus/list', { params })
}

/** 新建 SKU。 */
export function createSku(data: { skuCode: string; skuName: string; baseUnit: string; categoryCode?: string }) {
  return request.post<ApiResponse<MasterSku>>('/master/skus', data)
}

/** 更新 SKU。 */
export function updateSku(id: number, data: { skuName: string; baseUnit: string; categoryCode?: string; status: number; version: number }) {
  return request.put<ApiResponse<MasterSku>>(`/master/skus/${id}`, data)
}

/** 停用 SKU。 */
export function disableSku(id: number, version: number) {
  return request.post<ApiResponse<MasterSku>>(`/master/skus/${id}/disable`, undefined, { params: { version } })
}

/** 新增 SKU 单位换算。 */
export function addSkuConversion(id: number, data: { fromUnit: string; toUnit: string; factor: string }) {
  return request.post<ApiResponse<MasterSku>>(`/master/skus/${id}/conversions`, data)
}

/** 分页查询交易伙伴。 */
export function listPartners(params: MasterPartnerQuery) {
  return request.get<ApiResponse<PageResult<MasterPartner>>>('/master/partners/list', { params })
}

/** 新建交易伙伴。 */
export function createPartner(data: {
  partnerCode: string
  partnerName: string
  partnerType: string
  roles: string[]
  creditCode?: string
  shortName?: string
  domicileType?: string
  partnerCategory?: string
  businessSegment?: string
  asDraft?: boolean
}) {
  return request.post<ApiResponse<MasterPartner>>('/master/partners', data)
}

/** 更新交易伙伴。 */
export function updatePartner(
  id: string | number,
  data: {
    partnerName: string
    partnerType: string
    status: number
    version: number
    creditCode?: string
    shortName?: string
    domicileType?: string
  },
) {
  return request.put<ApiResponse<MasterPartner>>(`/master/partners/${id}`, data)
}

/** 追加交易伙伴角色。 */
export function addPartnerRole(id: string | number, roleCode: string) {
  return request.post<ApiResponse<MasterPartner>>(`/master/partners/${id}/roles`, { roleCode })
}

/** 单条来源映射导入记录。 */
export interface MasterSourceImportItem {
  sourceDomain: 'PROCUREMENT' | 'CRM' | 'SRM'
  sourceType: 'MATERIAL' | 'CUSTOMER' | 'SUPPLIER'
  sourceId: string
  sourceCode: string
  sourceName: string
  unit?: string
  partnerType?: 'COMPANY' | 'PERSON'
  roleCode?: 'CUSTOMER' | 'SUPPLIER'
}

/** 批量来源映射导入请求。 */
export interface MasterSourceImportRequest {
  records: MasterSourceImportItem[]
}

/** 单条来源映射导入结果项。 */
export interface MasterSourceImportResultItem {
  sourceDomain: string
  sourceType: string
  sourceId: string
  action: string
  targetType: string | null
  targetId: number | null
}

/** 批量来源映射导入汇总结果。 */
export interface MasterSourceImportResult {
  total: number
  created: number
  mapped: number
  replayed: number
  reviews: number
  items: MasterSourceImportResultItem[]
}

/** 批量导入来源映射（自动建档、匹配或进入冲突复核队列）。 */
export function importSourceMappings(data: MasterSourceImportRequest) {
  return request.post<ApiResponse<MasterSourceImportResult>>('/master/source-mappings/import', data)
}

/** 查询来源映射复核列表。 */
export function listSourceMappingReviews(status?: string) {
  return request.get<ApiResponse<MasterMatchReview[]>>('/master/source-mappings/reviews', {
    params: status ? { status } : undefined,
  })
}

/** 处理来源映射复核记录。 */
export function resolveSourceMappingReview(id: number, data: { targetId: number; note?: string }) {
  return request.post<ApiResponse<MasterMatchReview>>(`/master/source-mappings/reviews/${id}/resolve`, data)
}

/** 按来源键解析目标映射。 */
export function resolveSourceMapping(params: { domain: string; type: string; sourceId: string }) {
  return request.get<ApiResponse<MasterSourceMapping>>('/master/source-mappings/resolve', { params })
}
