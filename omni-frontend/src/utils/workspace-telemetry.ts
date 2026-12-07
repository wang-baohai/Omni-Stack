/**
 * @module utils/workspace-telemetry
 * @description 工作台同期 A/B 轻量点击信标工具（零后端改动、零 PII、零阻塞）。
 *
 * 通过浏览器原生 `navigator.sendBeacon('/_ws_beacon?...')` 向同源 Nginx 信标端点上报，
 * 仅携带白名单短参数（`v/s/m/c/b/t/u`），其中 `u` 为对 `userId` 做单向 FNV-1a 32-bit 8 位十六进制摘要，
 * 绝不上报明文用户名、令牌、路由 query 或业务单据号。
 */

/** 工作台点击来源面标识（用于对比信号卡与纯模块入口转化）。 */
export type WorkspaceTelemetrySurface = 'signal_card' | 'app_catalog' | 'app_drawer' | 'recent_entry'

/** 同期 A/B 分桶标识。 */
export type WorkspaceExperimentBucket = 'treatment' | 'control'

/** 点击上报负载。 */
export interface WorkspaceClickPayload {
  surface: WorkspaceTelemetrySurface
  moduleCode: string
  cardId?: string
  bucket: WorkspaceExperimentBucket
  tenantId: number
  userId: number
}

/** 仅允许安全标识符字符，防止异常字符串注入查询串。 */
function sanitizeToken(value: string): string {
  return value.replace(/[^a-zA-Z0-9_-]/g, '').slice(0, 32)
}

/** 对用户稳定 ID 生成 8 位单向十六进制摘要（FNV-1a 32-bit），避免明文 userId 落入访问日志。 */
export function hashTelemetryUserId(tenantId: number, userId: number): string {
  const input = `ws-u:${tenantId}:${userId}`
  let hash = 0x811c9dc5
  for (let i = 0; i < input.length; i += 1) {
    hash ^= input.charCodeAt(i)
    hash = Math.imul(hash, 0x01000193) >>> 0
  }
  return hash.toString(16).padStart(8, '0')
}

/**
 * 构造同源 Nginx 信标 URL（纯函数，便于单测验证零 PII 与白名单参数）。
 *
 * @param payload 点击事件负载
 * @returns `/_ws_beacon?...` 相对路径；身份无效时返回 `null`
 */
export function buildWorkspaceBeaconUrl(payload: WorkspaceClickPayload): string | null {
  if (!Number.isFinite(payload.tenantId) || !Number.isFinite(payload.userId)) return null
  const moduleCode = sanitizeToken(payload.moduleCode)
  if (moduleCode === '') return null

  const params = new URLSearchParams()
  params.set('v', '1')
  params.set('s', payload.surface)
  params.set('m', moduleCode)
  if (payload.cardId) {
    const cardId = sanitizeToken(payload.cardId)
    if (cardId !== '') params.set('c', cardId)
  }
  params.set('b', payload.bucket)
  params.set('t', String(Math.trunc(payload.tenantId)))
  params.set('u', hashTelemetryUserId(payload.tenantId, payload.userId))
  return `/_ws_beacon?${params.toString()}`
}

/**
 * 触发一次零阻塞点击信标上报；在无 `navigator.sendBeacon` 的测试或降级环境中静默跳过。
 *
 * @param payload 点击事件负载
 */
export function emitWorkspaceClick(payload: WorkspaceClickPayload): void {
  const url = buildWorkspaceBeaconUrl(payload)
  if (url === null) return
  if (typeof navigator === 'undefined' || typeof navigator.sendBeacon !== 'function') return
  try {
    navigator.sendBeacon(url)
  } catch {
    // 遥测失败绝不阻塞用户正常导航。
  }
}
