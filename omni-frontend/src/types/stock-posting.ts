/** 已授权源单中的库存移动和会计回执。标识使用精确的十进制字符串。 */
export interface StockPostingResult {
  sourceActionId: string
  postingType: string
  movementType: string | null
  movementId: string | null
  financeStatus: 'PENDING' | 'POSTED' | 'FAILED' | 'NOT_APPLICABLE'
  voucherId: string | null
  failureCode: string | null
  periodCode: string | null
}
