/**
 * @module utils/blob-download
 * @description 通用文件流（Blob）下载与 Blob-JSON 业务错误识别工具。
 *
 * 彻底规避通过 sessionStorage 暂存下载文件名产生的并发竞态问题，
 * 直接从响应头 Content-Disposition 提取安全文件名，并在服务端以 HTTP 200/4xx
 * 返回 `application/json` 类型的 Blob 错误体时精准解析出业务错误 JSON。
 */

/** 解析后的文件下载载荷 */
export interface BlobDownloadResult {
  blob: Blob
  filename: string
}

/**
 * 判断 Content-Type 是否指向 JSON 响应（含 `application/json`、`application/problem+json` 等）。
 */
export function isJsonContentType(contentType: unknown): boolean {
  if (typeof contentType !== 'string') return false
  const normalized = contentType.trim().toLowerCase()
  return normalized.includes('application/json') || normalized.includes('+json')
}

/**
 * 从 `Content-Disposition` 响应头安全提取下载文件名（支持 RFC 5987 `filename*` 与普通 `filename`），
 * 自动过滤路径穿越片段并回退到调用方指定的默认文件名。
 */
export function parseFilenameFromContentDisposition(
  headerValue: unknown,
  fallbackFilename: string,
): string {
  const safeFallback = sanitizeFilename(fallbackFilename) || 'download.bin'
  if (typeof headerValue !== 'string' || !headerValue.trim()) {
    return safeFallback
  }

  // 优先解析 RFC 5987: filename*=UTF-8''encoded-name
  const extMatch = /filename\*\s*=\s*(?:UTF-8''|utf-8'')([^;]+)/i.exec(headerValue)
  if (extMatch?.[1]) {
    const raw = extMatch[1].trim().replace(/^["']|["']$/g, '')
    try {
      const decoded = decodeURIComponent(raw)
      const cleaned = sanitizeFilename(decoded)
      if (cleaned) return cleaned
    } catch {
      const cleaned = sanitizeFilename(raw)
      if (cleaned) return cleaned
    }
  }

  // 其次解析标准 filename="..." 或 filename=...
  const stdMatch = /filename\s*=\s*"([^"]+)"|filename\s*=\s*([^;]+)/i.exec(headerValue)
  const rawName = (stdMatch?.[1] ?? stdMatch?.[2] ?? '').trim()
  if (rawName) {
    try {
      const decoded = decodeURIComponent(rawName)
      const cleaned = sanitizeFilename(decoded)
      if (cleaned) return cleaned
    } catch {
      const cleaned = sanitizeFilename(rawName)
      if (cleaned) return cleaned
    }
  }

  return safeFallback
}

/**
 * 清洗文件名中的路径分隔符与非法控制字符，保留末尾文件名片段。
 */
export function sanitizeFilename(raw: string): string {
  const trimmed = raw.trim().replace(/[\r\n\0]/g, '')
  if (!trimmed) return ''
  const parts = trimmed.split(/[\\/]+/).filter(Boolean)
  const last = parts.length > 0 ? (parts[parts.length - 1] ?? '') : ''
  if (!last || last === '.' || last === '..') return ''
  return last
}

/**
 * 尝试将 Blob 响应体解析为 JSON 错误对象（例如导出/导入接口返回 `R.fail(...)` 时被 Axios 包装成 Blob）。
 * 若非 Blob 或无法解析为 JSON 对象则返回 `null`。
 */
export async function tryParseBlobJsonError(
  data: unknown,
  contentType?: unknown,
): Promise<Record<string, unknown> | null> {
  if (!(data instanceof Blob)) return null
  const isJsonHeader = isJsonContentType(contentType) || isJsonContentType(data.type)
  if (!isJsonHeader) return null
  if (data.size === 0 || data.size > 256 * 1024) return null
  try {
    const text = (await data.text()).trim()
    if (!text.startsWith('{')) return null
    const parsed: unknown = JSON.parse(text)
    if (typeof parsed === 'object' && parsed !== null && !Array.isArray(parsed)) {
      return parsed as Record<string, unknown>
    }
  } catch {
    return null
  }
  return null
}

/**
 * 从 Axios 响应中直接提取 `{ blob, filename }`，无全局可变状态。
 */
export function extractBlobDownload(
  data: Blob,
  headers: Record<string, unknown> | undefined,
  fallbackFilename: string,
): BlobDownloadResult {
  const contentDisposition = headers?.['content-disposition'] ?? headers?.['Content-Disposition']
  const filename = parseFilenameFromContentDisposition(contentDisposition, fallbackFilename)
  return { blob: data, filename }
}

/**
 * 在浏览器端触发文件下载并立即释放临时 ObjectURL。
 */
export function triggerBrowserDownload(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = sanitizeFilename(filename) || 'download.bin'
  link.style.display = 'none'
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
