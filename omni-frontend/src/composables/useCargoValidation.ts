/**
 * @module composables/useCargoValidation
 * 航空货运订舱前端共享校验工具：IATA Mod7 运单号校验、十进制字符串规范化、体积重换算提示与日期格式化。
 */

/** IATA 112 运单 8 位数字 Mod7 校验：前 7 位除以 7 的余数必须等于第 8 位校验位。 */
export function isValidAwbMod7(awbNo: string): boolean {
  const trimmed = awbNo.trim()
  if (!/^\d{8}$/.test(trimmed)) return false
  const serial7 = Number.parseInt(trimmed.slice(0, 7), 10)
  const checkDigit = Number.parseInt(trimmed.slice(7), 10)
  return serial7 % 7 === checkDigit
}

/** 校验正数十进制字符串（拒绝科学计数法、非数字与 <= 0 数值），防止浮点精度丢失。 */
export function isPositiveDecimalString(value: string): boolean {
  const trimmed = value.trim()
  if (!/^\d+(\.\d{1,6})?$/.test(trimmed)) return false
  return Number.parseFloat(trimmed) > 0
}

/** 将输入值规范化为固定小数位的十进制字符串。 */
export function formatDecimalString(value: string | number, scale = 3): string {
  const raw = typeof value === 'number' ? String(value) : value.trim()
  if (!raw || !/^-?\d+(\.\d+)?$/.test(raw)) return (0).toFixed(scale)
  const negative = raw.startsWith('-')
  const abs = negative ? raw.slice(1) : raw
  const [intPart = '0', fracPart = ''] = abs.split('.')
  const padded = (fracPart + '0'.repeat(scale + 1)).slice(0, scale)
  return `${negative ? '-' : ''}${intPart}.${padded}`
}

/** 根据毛重(kg)与体积(m³)按 1:167(6000 cm³/kg)估算航空计费重量字符串。 */
export function estimateChargeableWeight(grossWeight: string, volumeM3: string): string {
  const w = isPositiveDecimalString(grossWeight) ? Number.parseFloat(grossWeight) : 0
  const v = isPositiveDecimalString(volumeM3) ? Number.parseFloat(volumeM3) : 0
  const volWeight = v * 166.667
  return Math.max(w, volWeight).toFixed(3)
}

/** 返回 Element Plus 日期时间选择器统一的 YYYY-MM-DD HH:mm:ss 格式常量。 */
export const CARGO_DATETIME_FORMAT = 'YYYY-MM-DD HH:mm:ss'

/** 返回日期选择器统一的 YYYY-MM-DD 格式常量。 */
export const CARGO_DATE_FORMAT = 'YYYY-MM-DD'

/** 组合式函数封装，供 Vue 组件直接解构复用。 */
export function useCargoValidation() {
  return {
    isValidAwbMod7,
    isPositiveDecimalString,
    formatDecimalString,
    estimateChargeableWeight,
    CARGO_DATETIME_FORMAT,
    CARGO_DATE_FORMAT,
  }
}
