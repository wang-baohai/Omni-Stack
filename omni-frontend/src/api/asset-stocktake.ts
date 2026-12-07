import request from './request'
import type { ApiResponse } from '@/types/api'
import type { AssetStatus } from './asset-asset'

/** 盘点事实、审批和确认结果。 */
export interface AssetStocktakeView {
  id: string
  stocktakeNo: string
  assetId: string
  expectedStatus: AssetStatus
  actualFound: boolean
  approvalStatus: 'PENDING' | 'APPROVED' | 'REJECTED'
  status: 'PENDING' | 'CONFIRMED' | 'CANCELLED'
  confirmedActionId: string | null
  writeOffVoucherId: string | null
  note: string | null
}

/** 查询当前管理范围内的盘点。 */
export function listAssetStocktakes() {
  return request.get<ApiResponse<AssetStocktakeView[]>>('/asset/stocktake/list')
}

/** 登记一张资产卡片的实物核对结果。 */
export function createAssetStocktake(assetId: string, actualFound: boolean, note: string) {
  return request.post<ApiResponse<AssetStocktakeView>>('/asset/stocktake', { assetId, actualFound, note })
}

/** 执行既有资产处置权限下的盘点审批。 */
export function approveAssetStocktake(id: string) {
  return request.post<ApiResponse<AssetStocktakeView>>(`/asset/stocktake/${id}/approve`)
}

/** 使用稳定动作键确认盘点，便于复用原核销。 */
export function confirmAssetStocktake(id: string) {
  return request.post<ApiResponse<AssetStocktakeView>>(`/asset/stocktake/${id}/confirm`, {
    actionId: `ASSET-STOCKTAKE-${id}`,
  })
}
