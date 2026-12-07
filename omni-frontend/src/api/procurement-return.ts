/**
 * @module api/procurement-return
 * 采购退货 API。
 */
import request from './request'
import type { ApiResponse } from '@/types/api'
import type { StockPostingResult } from '@/types/stock-posting'

export interface PurchaseReturnView {
  id: string
  returnNo: string
  requestId: string
  poId: string
  receiptId: string
  receiptLineId: string
  poLineId: string
  projectId?: string | null
  materialCode: string
  materialName: string
  quantity: string
  returnType: 'CREDIT' | 'REPLACEMENT'
  status: 'REQUESTED' | 'CONFIRMED' | 'REJECTED' | 'CANCELLED'
  reason: string
  replacementPoId: string | null
  replacementPoNo: string | null
  postingResults?: StockPostingResult[] | null
}

export function listPurchaseReturns(poId: string) {
  return request.get<ApiResponse<PurchaseReturnView[]>>(
    '/procurement/purchase-return/list', { params: { poId } })
}

export function createPurchaseReturn(data: {
  requestId: string
  receiptLineId: string
  quantity: string
  reason: string
  returnType?: PurchaseReturnView['returnType']
}) {
  return request.post<ApiResponse<PurchaseReturnView>>(
    '/procurement/purchase-return', data)
}
