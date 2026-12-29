/**
 * @module utils/agreement-matrix
 * @description WP-P03 策略化计价矩阵：各计价方式预置价格行与编辑器路由（纯函数，供组件与单测复用）。
 */
import type { AgreementPriceInput } from '../api/pricing-agreement'

/** 策略矩阵编辑器类型 */
export type MatrixEditorKind = 'WEIGHT' | 'DENSITY' | 'ULD_PIVOT' | 'ZBLJ_TIER'

/** 根据计价方式选择对应的矩阵编辑器 */
export function resolveMatrixEditor(pricingMeth: string): MatrixEditorKind {
  if (pricingMeth === 'MDBL') return 'DENSITY'
  if (pricingMeth === 'DBSY' || pricingMeth === 'DBLJ' || pricingMeth === 'DXLD') return 'ULD_PIVOT'
  if (pricingMeth === 'ZBLJ') return 'ZBLJ_TIER'
  return 'WEIGHT'
}

/** 标准重量阶梯预置（M 最低费 + N + Q45~Q1000） */
export function weightLevelPreset(): AgreementPriceInput[] {
  return [
    { breakCode: 'M', weightBreak: null, priceType: 'FLAT', unitPrice: '320.00', sortOrder: 1 },
    { breakCode: 'N', weightBreak: '0', priceType: 'UNIT', unitPrice: '28.50', sortOrder: 2 },
    { breakCode: 'Q45', weightBreak: '45', priceType: 'UNIT', unitPrice: '24.80', sortOrder: 3 },
    { breakCode: 'Q100', weightBreak: '100', priceType: 'UNIT', unitPrice: '22.20', sortOrder: 4 },
    { breakCode: 'Q300', weightBreak: '300', priceType: 'UNIT', unitPrice: '19.60', sortOrder: 5 },
    { breakCode: 'Q500', weightBreak: '500', priceType: 'UNIT', unitPrice: '18.20', sortOrder: 6 },
    { breakCode: 'Q1000', weightBreak: '1000', priceType: 'UNIT', unitPrice: '16.90', sortOrder: 7 },
  ]
}

/** 密度比 × 重量二维矩阵预置（MDBL） */
export function densityPreset(): AgreementPriceInput[] {
  return [
    { breakCode: 'Q100', weightBreak: '100', densityCode: '1:167', priceType: 'UNIT', unitPrice: '21.50', sortOrder: 1 },
    { breakCode: 'Q100', weightBreak: '100', densityCode: '1:300', priceType: 'UNIT', unitPrice: '19.80', sortOrder: 2 },
    { breakCode: 'Q300', weightBreak: '300', densityCode: '1:167', priceType: 'UNIT', unitPrice: '19.20', sortOrder: 3 },
    { breakCode: 'Q300', weightBreak: '300', densityCode: '1:300', priceType: 'UNIT', unitPrice: '17.60', sortOrder: 4 },
    { breakCode: 'Q500', weightBreak: '500', densityCode: '1:500', priceType: 'UNIT', unitPrice: '16.10', sortOrder: 5 },
  ]
}

/** 单板基重 + 超重单价预置（DBSY/DBLJ/DXLD） */
export function uldPivotPreset(): AgreementPriceInput[] {
  return [
    { breakCode: 'PIVOT', weightBreak: '2800', uldType: 'PMC', priceType: 'PIVOT', unitPrice: '48500.00', sortOrder: 1 },
    { breakCode: 'OVER', weightBreak: '2800', uldType: 'PMC', priceType: 'OVER_PIVOT', unitPrice: '16.20', sortOrder: 2 },
    { breakCode: 'PIVOT', weightBreak: '2400', uldType: 'PAG', priceType: 'PIVOT', unitPrice: '41800.00', sortOrder: 3 },
    { breakCode: 'OVER', weightBreak: '2400', uldType: 'PAG', priceType: 'OVER_PIVOT', unitPrice: '16.50', sortOrder: 4 },
  ]
}

/** 整板累计阶梯预置（ZBLJ） */
export function zbljPreset(): AgreementPriceInput[] {
  return [
    { breakCode: 'TIER1', weightBreak: '1', uldType: 'PMC', priceType: 'FLAT', unitPrice: '48000.00', sortOrder: 1 },
    { breakCode: 'TIER2', weightBreak: '3', uldType: 'PMC', priceType: 'FLAT', unitPrice: '46200.00', sortOrder: 2 },
    { breakCode: 'TIER3', weightBreak: '5', uldType: 'PMC', priceType: 'FLAT', unitPrice: '44500.00', sortOrder: 3 },
  ]
}

/** 按计价方式返回默认预置价格行 */
export function presetForPricingMeth(pricingMeth: string): AgreementPriceInput[] {
  const kind = resolveMatrixEditor(pricingMeth)
  if (kind === 'DENSITY') return densityPreset()
  if (kind === 'ULD_PIVOT') return uldPivotPreset()
  if (kind === 'ZBLJ_TIER') return zbljPreset()
  return weightLevelPreset()
}

/** IS_ALL_IN 开关联动：开启时仅保留制单费 AW，关闭时恢复默认杂费 */
export function applyAllInToggle(currentCodes: string | undefined, enabled: boolean): string {
  if (enabled) return 'AW'
  return currentCodes && currentCodes !== 'AW' ? currentCodes : 'MY,MS,AW'
}
