/**
 * @module utils/awb-input
 * @description 航空运单号 3 段输入（3 位前缀 + 7 位流水号 + 1 位 Mod7 校验位）粘贴清洗与拆分工具。
 */

export interface ParsedAwbParts {
  prefix: string
  serial7: string
  checkDigit: string
  awbNo: string
}

/**
 * 计算 7 位流水号对应的 IATA Mod7 校验位；非 7 位数字时返回 null。
 */
export function computeAwbMod7CheckDigit(serial7: string): string | null {
  const digits = serial7.replace(/\D/g, '')
  if (digits.length !== 7) return null
  return String(Number.parseInt(digits, 10) % 7)
}

/**
 * 清洗并拆分任意粘贴的运单号文本（支持 `112-1000-0012`、`112 10000012`、`10000012`、`1000001` 等格式）。
 *
 * @param raw 原始粘贴或输入字符串
 * @param fallbackPrefix 当粘贴文本仅含 7~8 位运单号时保留的当前前缀
 */
export function parseAwbPaste(raw: string, fallbackPrefix = '112'): ParsedAwbParts {
  const digits = raw.replace(/\D/g, '')
  const safePrefix = fallbackPrefix.replace(/\D/g, '').slice(0, 3)

  if (digits.length >= 11) {
    const prefix = digits.slice(0, 3)
    const serial7 = digits.slice(3, 10)
    const checkDigit = digits.slice(10, 11)
    return { prefix, serial7, checkDigit, awbNo: `${serial7}${checkDigit}` }
  }

  if (digits.length === 8) {
    const serial7 = digits.slice(0, 7)
    const checkDigit = digits.slice(7, 8)
    return { prefix: safePrefix, serial7, checkDigit, awbNo: `${serial7}${checkDigit}` }
  }

  if (digits.length === 7) {
    const autoCheck = computeAwbMod7CheckDigit(digits) ?? ''
    return { prefix: safePrefix, serial7: digits, checkDigit: autoCheck, awbNo: `${digits}${autoCheck}` }
  }

  if (digits.length <= 3) {
    return { prefix: digits || safePrefix, serial7: '', checkDigit: '', awbNo: '' }
  }

  // 4~6 位或 9~10 位局部数字：若超过 8 位按带前缀拆分，否则按流水号截断
  if (digits.length > 8) {
    const prefix = digits.slice(0, 3)
    const serial7 = digits.slice(3, 10)
    const checkDigit = digits.slice(10, 11)
    return { prefix, serial7, checkDigit, awbNo: `${serial7}${checkDigit}` }
  }

  return { prefix: safePrefix, serial7: digits.slice(0, 7), checkDigit: '', awbNo: digits.slice(0, 7) }
}
