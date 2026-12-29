/**
 * @module utils/workspace-domains
 * 工作台业务域分组纯函数：将统一导航派生的可见模块按企业业务域归类，
 * 供工作台 Bento 应用目录按域分组与胶囊筛选使用。
 *
 * 约束：
 * - 纯函数，无请求、无存储、无路由副作用；
 * - 仅对调用方传入的已授权可见模块分组，不凭空合成未授权模块或空业务域；
 * - 未登记的新模块编码自动归入 `other`（其他应用），确保向后兼容扩展。
 */

/** 业务域稳定标识符。 */
export type WorkspaceDomainId =
  | 'finance-tax'
  | 'supply-sales'
  | 'cargo-ops'
  | 'mfg-project'
  | 'hr-org'
  | 'platform-gov'
  | 'other'

/** 业务域元数据定义。 */
export interface WorkspaceDomainDef {
  /** 域唯一编码 */
  id: WorkspaceDomainId
  /** 域标题 i18n 键（嵌在 workspace.domains 下） */
  titleKey: string
  /** 域徽标 Element Plus 图标名 */
  icon: string
  /** 归属该域的模块权限根编码（按展示顺序） */
  moduleCodes: readonly string[]
}

/** 分组后的单个业务域结果（仅包含至少有一个可见模块的域）。 */
export interface WorkspaceDomainGroup<T> {
  id: WorkspaceDomainId
  titleKey: string
  icon: string
  items: T[]
}

/** 工作台业务域静态定义表。 */
export const WORKSPACE_DOMAIN_DEFS: readonly WorkspaceDomainDef[] = [
  {
    id: 'finance-tax',
    titleKey: 'workspace.domains.financeTax',
    icon: 'Wallet',
    moduleCodes: ['finance'],
  },
  {
    id: 'supply-sales',
    titleKey: 'workspace.domains.supplySales',
    icon: 'ShoppingCart',
    moduleCodes: ['crm', 'srm', 'procurement', 'sales', 'inventory'],
  },
  {
    id: 'cargo-ops',
    titleKey: 'workspace.domains.cargoOps',
    icon: 'Promotion',
    moduleCodes: ['booking', 'flight', 'pricing'],
  },
  {
    id: 'mfg-project',
    titleKey: 'workspace.domains.mfgProject',
    icon: 'SetUp',
    moduleCodes: ['manufacturing', 'project', 'asset'],
  },
  {
    id: 'hr-org',
    titleKey: 'workspace.domains.hrOrg',
    icon: 'UserFilled',
    moduleCodes: ['hr'],
  },
  {
    id: 'platform-gov',
    titleKey: 'workspace.domains.platformGov',
    icon: 'Setting',
    moduleCodes: ['master', 'system', 'base', 'monitor', 'job', 'workflow'],
  },
  {
    id: 'other',
    titleKey: 'workspace.domains.other',
    icon: 'Grid',
    moduleCodes: [],
  },
] as const

/** 模块编码 → 业务域编码的快速查找表。 */
const MODULE_TO_DOMAIN = new Map<string, WorkspaceDomainId>()
for (const def of WORKSPACE_DOMAIN_DEFS) {
  for (const code of def.moduleCodes) {
    MODULE_TO_DOMAIN.set(code, def.id)
  }
}

/**
 * 解析单个模块编码所属业务域；未知模块归入 `other`。
 *
 * @param moduleCode 模块根权限编码（如 `finance`、`crm`）
 */
export function resolveWorkspaceDomain(moduleCode: string): WorkspaceDomainId {
  return MODULE_TO_DOMAIN.get(moduleCode) ?? 'other'
}

/**
 * 将已授权可见模块按业务域聚合，自动剔除空域，域内保持传入顺序。
 *
 * @param items 调用方从统一导航派生出的可见模块条目（需携带 `permissionCode`）
 */
export function groupWorkspaceModulesByDomain<T extends { permissionCode: string }>(
  items: readonly T[],
): WorkspaceDomainGroup<T>[] {
  const buckets = new Map<WorkspaceDomainId, T[]>()
  for (const item of items) {
    const domainId = resolveWorkspaceDomain(item.permissionCode)
    const list = buckets.get(domainId)
    if (list) list.push(item)
    else buckets.set(domainId, [item])
  }

  const groups: WorkspaceDomainGroup<T>[] = []
  for (const def of WORKSPACE_DOMAIN_DEFS) {
    const list = buckets.get(def.id)
    if (list && list.length > 0) {
      groups.push({
        id: def.id,
        titleKey: def.titleKey,
        icon: def.icon,
        items: list,
      })
    }
  }
  return groups
}
