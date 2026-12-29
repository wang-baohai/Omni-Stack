/**
 * @module api/booking-pull-goods
 * 货站模拟拉货库存池与拉货补运安排 API 客户端。
 */
import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'

export interface StockAwbVO {
  id: number
  stockUldId: number
  awbPrefix: string
  awbNo: string
  carrierCode: string
  flightNo: string
  flightDate: string
  depAirportCode: string
  arrAirportCode: string
  stockPieces: number
  stockWeight: string
  unitPrice: string
}

export interface CargoStockUldVO {
  id: number
  boardNo: string
  uldType: string
  depAirportCode: string
  arrAirportCode: string
  boardWeight: string
  status: string
  awbs: StockAwbVO[]
}

export interface PullGoodsItemVO {
  id: number
  boardNo: string
  awbPrefix: string
  awbNo: string
  origCarrierCode: string
  origFlightNo: string
  origFlightDate: string
  depAirportCode: string
  arrAirportCode: string
  repCarrierCode: string
  repFlightNo: string
  repFlightDate: string
  repPieces: number
  repWeight: string
  fee: string
}

export function pageCargoStock(params: { pageNum?: number; pageSize?: number; depAirportCode?: string; boardNo?: string }) {
  return request.get<ApiResponse<PageResult<CargoStockUldVO>>>('/booking/stock/ulds', { params })
}

export function simulatePullFromBooking(data: { resId: number; segmentId: number; boardNo?: string; uldType?: string }) {
  return request.post<ApiResponse<CargoStockUldVO>>('/booking/stock/simulate-from-booking', data)
}

export function pagePullGoods(params: { pageNum?: number; pageSize?: number; repFlightNo?: string; awbNo?: string }) {
  return request.get<ApiResponse<PageResult<PullGoodsItemVO>>>('/booking/pull-goods', { params })
}

export function savePullGoods(data: {
  stockUldId: number
  wholeBoardMode: boolean
  items: Array<{
    stockAwbId: number
    repCarrierCode: string
    repFlightNo: string
    repFlightDate: string
    repPieces: number
    repWeight: string
  }>
}) {
  return request.post<ApiResponse<PullGoodsItemVO[]>>('/booking/pull-goods', data)
}

export interface PullGoodsUldGroupVO {
  uldId: number
  boardNo: string
  uldType: string
  depAirportCode: string
  arrAirportCode: string
  bulk: boolean
  items: PullGoodsItemVO[]
}

export function listPullGoodsByUld(params?: {
  depAirportCode?: string
  arrAirportCode?: string
  repCarrierCode?: string
  repFlightNo?: string
  repFlightDate?: string
}) {
  return request.get<ApiResponse<PullGoodsUldGroupVO[]>>('/booking/pull-goods/by-uld', { params })
}

export function deletePullGoodsByBoard(boardNo: string) {
  return request.delete<ApiResponse<number>>(`/booking/pull-goods/by-board/${encodeURIComponent(boardNo)}`)
}

export function deletePullGoodsItem(id: number) {
  return request.delete<ApiResponse<void>>(`/booking/pull-goods/${id}`)
}
