/** 供应商/代理人账号中不构成内部管理身份的基础角色。 */
const NON_MANAGEMENT_SUPPLIER_ROLES = new Set(['USER', 'SUPPLIER', 'CARGO_AGENT'])
const ASSET_SELF_SERVICE_ROLES = new Set(['USER', 'ASSET_USER'])

/** 门户入驻权限独立于后台只读权限；企业资料仍由各接口校验 SUPPLIER 角色和关联。 */
export function hasSupplierPortalAccess(permissions: string[], roles: string[] = []): boolean {
  return roles.includes('SUPPLIER') || permissions.includes('srm:portal:enroll')
}

/** 航空货运代理人门户准入判断：需持有 CARGO_AGENT 角色或 booking:portal:access 权限。 */
export function hasAgentPortalAccess(permissions: string[], roles: string[] = []): boolean {
  return roles.includes('CARGO_AGENT') || permissions.includes('booking:portal:access')
}

/** 具备管理端准入资格的非 system/base 业务域权限前缀。 */
const MANAGEMENT_DOMAIN_PREFIXES = [
  'job:',
  'workflow:',
  'crm:',
  'procurement:',
  'master:',
  'inventory:',
  'finance:',
  'sales:',
  'manufacturing:',
  'project:',
  'hr:',
  'flight:',
  'pricing:',
]

/**
 * 判断当前账号是否具备管理端身份。
 *
 * USER 在入驻后会与 SUPPLIER 并存，且 USER 自带部分系统/任务/流程只读权限；
 * 因此只要包含 SUPPLIER，就必须存在第三个独立内部角色才可进入管理端。
 * 不含 SUPPLIER 的普通内部账号继续按真实权限判断，避免影响既有 USER 工作台。
 */
export function hasManagementAccess(permissions: string[], roles: string[] = []): boolean {
  if (roles.includes('SUPPLIER') || roles.includes('CARGO_AGENT')) {
    return roles.some((role) => !NON_MANAGEMENT_SUPPLIER_ROLES.has(role))
  }

  return permissions.some((code) => (
    code.startsWith('system:')
    || code.startsWith('base:')
    || MANAGEMENT_DOMAIN_PREFIXES.some((prefix) => code.startsWith(prefix))
    || (code.startsWith('booking:') && !code.startsWith('booking:portal:'))
    || code.startsWith('srm:overview:')
    || code.startsWith('srm:supplier:')
    || code.startsWith('srm:contact:')
    || code.startsWith('srm:qualification:')
    || code.startsWith('srm:bank-account:')
    || code.startsWith('srm:evaluation:')
    || code.startsWith('srm:risk:')
    || code.startsWith('srm:owner:')
    || code.startsWith('srm:invite:')
    || code === 'srm:portal:invite'
    || code.startsWith('srm:portal:invite:')
    || code.startsWith('asset:')
  ))
}

/**
 * 判断当前账号是否仅以资产使用人身份进入管理端。
 */
export function isAssetSelfServiceUser(permissions: string[], roles: string[]): boolean {
  return roles.length > 0
    && roles.every((role) => ASSET_SELF_SERVICE_ROLES.has(role))
    && permissions.includes('asset:asset:self')
    && !permissions.includes('asset:asset:list')
}

/**
 * 判断当前账号是否具备平台技术基线页（`/admin/dashboard`）访问资格。
 * 仅持有 `system` 或 `monitor` 域权限的管理员/运维账号可直达技术基线页，
 * 其余纯业务管理账号访问 `/admin` 或 `/admin/dashboard` 一律收口至 `/workspace`。
 */
export function hasPlatformDashboardAccess(permissions: string[]): boolean {
  return permissions.some((code) => (
    code === 'system'
    || code.startsWith('system:')
    || code === 'monitor'
    || code.startsWith('monitor:')
  ))
}
