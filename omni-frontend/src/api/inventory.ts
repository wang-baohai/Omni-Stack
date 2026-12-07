/**
 * @module api/inventory
 * 库存服务 API：库存余额查询、盘点台账确认、收货入库过账状态与模块状态。
 */
import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'

export interface InventoryModuleInfo {
  serviceId: string
  status: string
}

export function getInventoryModuleInfo() {
  return request.get<ApiResponse<InventoryModuleInfo>>('/inventory/status')
}

/** 库存余额视图（数量与金额均为十进制字符串）。 */
export interface InventoryBalanceView {
  warehouseCode: string
  skuCode: string
  pendingQty: string
  availableQty: string
  rejectedQty: string
  value: string
  reservedQty: string
  avgCost: string
}

/** 库存移动视图。 */
export interface InventoryMovementView {
  id: number
  movementType: string
  skuCode: string
  quantity: string
  status: string
  sourceActionId?: string
  sourceLineId?: string
  businessDate?: string
}

/** 收货行入库过账状态视图。 */
export interface InventoryReceiptStatusView {
  goodsReceiptLineId: number
  movements: InventoryMovementView[]
}

/** 盘点单输入，数量使用十进制字符串。 */
export interface ConfirmInventoryStocktake {
  warehouseCode: string
  skuCode: string
  batchNo?: string
  actualQty: string
  reason: string
  sourceDocumentId: string
  businessDate?: string
}

/** 盘点确认与原库存移动。 */
export interface InventoryStocktakeView extends ConfirmInventoryStocktake {
  id: string
  bookQty: string
  differenceQty: string
  movementId?: string
  adjustmentValue?: string
  currencyCode?: string
  confirmedBy?: string
  confirmedAt?: string
}

/** 按仓库与 SKU 查询库存余额。 */
export function getInventoryBalance(params: { warehouseCode: string; skuCode: string }) {
  return request.get<ApiResponse<InventoryBalanceView>>('/inventory/balances', { params })
}

/** 按收货行 ID 查询入库过账移动状态。 */
export function getInventoryReceiptStatus(goodsReceiptLineId: number) {
  return request.get<ApiResponse<InventoryReceiptStatusView>>('/inventory/receipt-status', {
    params: { goodsReceiptLineId },
  })
}

export function listInventoryStocktakes(params: {
  warehouseCode: string
  skuCode?: string
  page: number
  size: number
}) {
  return request.get<ApiResponse<PageResult<InventoryStocktakeView>>>('/inventory/stocktakes', { params })
}

export function confirmInventoryStocktake(data: ConfirmInventoryStocktake) {
  return request.post<ApiResponse<InventoryStocktakeView>>('/inventory/stocktakes', data)
}

/** 仓库参照数据视图。 */
export interface WarehouseView {
  id: number
  warehouseCode: string
  warehouseName: string
  legalEntityCode: string
  status: number
  version: number
}

/** 库位参照数据视图。 */
export interface WarehouseLocationView {
  id: number
  warehouseId: number
  locationCode: string
  locationName: string
  status: number
  version: number
}

/** 新建仓库请求体。 */
export interface CreateWarehousePayload {
  warehouseCode: string
  warehouseName: string
  legalEntityCode: string
}

/** 更新仓库请求体。 */
export interface UpdateWarehousePayload {
  warehouseName: string
  status: number
  version: number
}

/** 新建库位请求体。 */
export interface CreateWarehouseLocationPayload {
  locationCode: string
  locationName: string
}

/** 分页查询仓库列表。 */
export function listWarehouses(params: {
  keyword?: string
  status?: number
  page?: number
  size?: number
}) {
  return request.get<ApiResponse<PageResult<WarehouseView>>>('/inventory/warehouses', { params })
}

/** 新建仓库。 */
export function createWarehouse(data: CreateWarehousePayload) {
  return request.post<ApiResponse<WarehouseView>>('/inventory/warehouses', data)
}

/** 更新仓库名称或停启用状态。 */
export function updateWarehouse(id: number, data: UpdateWarehousePayload) {
  return request.put<ApiResponse<WarehouseView>>(`/inventory/warehouses/${id}`, data)
}

/** 查询指定仓库下的库位列表。 */
export function listWarehouseLocations(warehouseId: number) {
  return request.get<ApiResponse<WarehouseLocationView[]>>(`/inventory/warehouses/${warehouseId}/locations`)
}

/** 在指定仓库下新建库位。 */
export function createWarehouseLocation(warehouseId: number, data: CreateWarehouseLocationPayload) {
  return request.post<ApiResponse<WarehouseLocationView>>(`/inventory/warehouses/${warehouseId}/locations`, data)
}
