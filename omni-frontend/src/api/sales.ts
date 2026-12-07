/**
 * @module api/sales
 * 销售报价、订单与履约 API。
 */
import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'
import type { StockPostingResult } from '@/types/stock-posting'
import type { TaxSnapshot } from './tax'

type SalesId = string | number

export interface SalesModuleInfo {
  serviceId: string
  status: string
}

export interface QuoteView {
  id: SalesId
  quoteNo: string
  customerId: number
  partnerId: number
  status: string
  currencyCode: string
  totalAmount: string
  memo: string
  lines: SalesLineView[]
}

export interface SalesLineView {
  lineNo: number
  skuId: SalesId
  projectId?: string | null
  skuCode: string
  skuName: string
  unit: string
  quantity: string
  unitPrice: string
  totalAmount: string
  taxSnapshot?: TaxSnapshot | null
}

export interface OrderLineView extends SalesLineView {
  id: SalesId
  fulfilledQty: string
  returnedQty: string
}

export interface OrderView {
  id: SalesId
  orderNo: string
  quoteId: SalesId | null
  openingSourceKey?: string | null
  openingDate?: string | null
  partnerId: number
  status: string
  currencyCode: string
  legalEntityCode: string
  totalAmount: string
  lines: OrderLineView[]
}

export interface FulfillmentView {
  id: SalesId
  orderId: SalesId
  orderLineId: SalesId
  projectId?: string | null
  actionType: string
  actionId: string
  quantity: string
  status: string
  remainingQuantity?: string | null
  originalActionId: string | null
  unitCost: string | null
  value: string | null
  postingResults?: StockPostingResult[] | null
}

export function getSalesModuleInfo() {
  return request.get<ApiResponse<SalesModuleInfo>>('/sales/status')
}

export function listQuotes(page = 1, size = 10, status?: string) {
  return request.get<ApiResponse<PageResult<QuoteView>>>('/sales/quote/list', {
    params: { page, size, status },
  })
}

export function createQuote(data: {
  requestId: string
  opportunityId: string
  legalEntityCode: string
  currencyCode: string
  lines: Array<{ skuId: string; quantity: string; unitPrice: string; projectId?: string; taxConfigurationId?: string }>
}) {
  return request.post<ApiResponse<QuoteView>>('/sales/quote', data)
}

export function confirmQuote(id: SalesId, confirmRequestId: string) {
  return request.post<ApiResponse<OrderView>>(`/sales/quote/${id}/confirm`, {
    confirmRequestId,
  })
}

export function listOrders(page = 1, size = 10, status?: string) {
  return request.get<ApiResponse<PageResult<OrderView>>>('/sales/order/list', {
    params: { page, size, status },
  })
}

export function getOrder(id: SalesId) {
  return request.get<ApiResponse<OrderView>>(`/sales/order/${id}`)
}

export function listFulfillments(orderId: SalesId) {
  return request.get<ApiResponse<FulfillmentView[]>>(
    `/sales/order/${orderId}/fulfillments`)
}

export function deliver(orderId: SalesId, data: {
  lineId: SalesId
  quantity: string
  actionId: string
  businessDate?: string
}) {
  return request.post<ApiResponse<FulfillmentView>>(
    `/sales/order/${orderId}/deliver`, data)
}

export function returnGoods(orderId: SalesId, data: {
  lineId: SalesId
  quantity: string
  actionId: string
  deliverActionId: string
  businessDate?: string
}) {
  return request.post<ApiResponse<FulfillmentView>>(
    `/sales/order/${orderId}/return`, data)
}
