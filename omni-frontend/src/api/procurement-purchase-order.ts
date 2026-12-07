/**
 * @module api/procurement-purchase-order
 * 采购订单跟踪与状态命令 API。
 */
import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'
import type { TaxSnapshot } from './tax'

export type ProcurementPurchaseOrderStatus =
  | 'DRAFT'
  | 'SENT'
  | 'CONFIRMED'
  | 'PARTIAL_RECEIVED'
  | 'RECEIVED'
  | 'CLOSED'
  | 'CANCELLED'

export interface ProcurementPurchaseOrderSummary {
  id: number
  poNo: string
  sourceType: 'RFQ' | 'DIRECT' | 'REPLACEMENT' | 'OPENING'
  openingSourceKey?: string | null
  openingDate?: string | null
  legalEntityCode: string
  rfqId: number | null
  supplierId: number
  supplierNameSnapshot: string
  title: string
  totalAmount: string
  currencyCode: string
  status: ProcurementPurchaseOrderStatus
  orderTime: string | null
  expectedDeliveryDate: string | null
  actualDeliveryDate: string | null
  deliveryAddressMasked: string | null
  contactNameMasked: string | null
  contactPhoneMasked: string | null
  ownerUserId: number
  ownerUnitId: number
  version: number
  createTime: string
  updateTime: string
}

export interface ProcurementPurchaseOrderLine {
  id: number
  lineNo: number
  rfqLineId: number
  materialId: number
  projectId?: string | null
  materialCode: string
  materialName: string
  categoryCode: string
  unit: string
  quantity: string
  unitPrice: string
  totalPrice: string
  taxSnapshot?: TaxSnapshot | null
  deliveryDays: number
  expectedDeliveryDate: string | null
  receivedQuantity: string
  remainingQuantity: string
  remark: string | null
  version: number
}

export interface ProcurementPurchaseOrderDetail extends ProcurementPurchaseOrderSummary {
  quotationId: number
  quotationVersion: number
  deliveryAddress: string
  contactName: string
  contactPhone: string
  lines: ProcurementPurchaseOrderLine[]
  close: ProcurementPurchaseOrderClose | null
  replacementSource: {
    poId: string
    poLineId: string
    returnId: string
    returnNo: string
    quantity: string
  } | null
}

export interface ProcurementPurchaseOrderClose {
  closeNo: string
  reason: string
  waivedRemaining: boolean
  closedTime: string
  closedByUserId: string | null
  closedBy: string | null
  lines: {
    poLineId: string
    orderedQty: string
    receivedQty: string
    returnedQty: string
    waivedQty: string
    invoiceEligibleQty: string
  }[]
}

export interface ProcurementPurchaseOrderQuery {
  keyword?: string
  rfqId?: number
  supplierId?: number
  status?: ProcurementPurchaseOrderStatus
  expectedDeliveryFrom?: string
  expectedDeliveryTo?: string
  page: number
  size: number
}

export interface UpdateProcurementPurchaseOrderRequest {
  version: number
  title: string
  expectedDeliveryDate?: string
  deliveryAddress: string
  contactName: string
  contactPhone: string
  taxSelections?: { poLineId: string; taxConfigurationId: string | null }[]
}

export interface CreateProcurementDirectOrderLine {
  materialId: number | string
  projectId?: string
  taxConfigurationId?: string
  quantity: string
  unitPrice: string
  unit?: string
  deliveryDays?: number
  expectedDeliveryDate?: string
  remark?: string
}

export interface CreateProcurementDirectOrderRequest {
  requestId: string
  legalEntityCode: string
  supplierId: number | string
  title: string
  currencyCode: string
  expectedDeliveryDate?: string
  deliveryAddress: string
  contactName: string
  contactPhone: string
  lines: CreateProcurementDirectOrderLine[]
}

export function listProcurementPurchaseOrders(params: ProcurementPurchaseOrderQuery) {
  return request.get<ApiResponse<PageResult<ProcurementPurchaseOrderSummary>>>(
    '/procurement/purchase-order/list',
    {
      params: {
        ...params,
        page: Math.max(params.page, 1),
        size: Math.min(Math.max(params.size, 1), 100),
      },
    },
  )
}

export function getProcurementPurchaseOrder(id: number | string) {
  return request.get<ApiResponse<ProcurementPurchaseOrderDetail>>(
    `/procurement/purchase-order/${id}`,
  )
}

/** 确认关单原因与未交余量核销。 */
export function closeProcurementPurchaseOrder(id: number | string, data: {
  version: number
  reason: string
  waiveRemaining: boolean
}) {
  return request.post<ApiResponse<ProcurementPurchaseOrderDetail>>(`/procurement/purchase-order/${id}/close`, data)
}

export function updateProcurementPurchaseOrder(
  id: number,
  data: UpdateProcurementPurchaseOrderRequest,
) {
  return request.put<ApiResponse<ProcurementPurchaseOrderDetail>>(
    `/procurement/purchase-order/${id}`,
    data,
  )
}

export function createProcurementDirectOrder(data: CreateProcurementDirectOrderRequest) {
  return request.post<ApiResponse<ProcurementPurchaseOrderDetail>>(
    '/procurement/purchase-order/direct',
    data,
  )
}

export function deleteProcurementPurchaseOrder(id: number, version: number) {
  return request.delete<ApiResponse<void>>(`/procurement/purchase-order/${id}`, {
    params: { version },
  })
}

export function sendProcurementPurchaseOrder(id: number, version: number) {
  return request.post<ApiResponse<ProcurementPurchaseOrderDetail>>(
    `/procurement/purchase-order/${id}/send`,
    { version },
  )
}

export function confirmProcurementPurchaseOrder(id: number, version: number) {
  return request.post<ApiResponse<ProcurementPurchaseOrderDetail>>(
    `/procurement/purchase-order/${id}/confirm`,
    { version },
  )
}

export function cancelProcurementPurchaseOrder(id: number, version: number) {
  return request.post<ApiResponse<ProcurementPurchaseOrderDetail>>(
    `/procurement/purchase-order/${id}/cancel`,
    { version },
  )
}
