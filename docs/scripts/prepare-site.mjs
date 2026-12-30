import { cpSync, existsSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs'
import { dirname, relative, resolve, sep } from 'node:path'
import { fileURLToPath } from 'node:url'
import YAML from 'yaml'
import { reviewErrors, translationLocales } from '../../tools/omni-cli/scripts/translation-review.mjs'
import { copyReferencedUpstreamAssets, upstreamAssetRoute } from './publish-upstream.mjs'

export const locales = ['zh-CN', 'en-US', 'ja-JP', 'ko-KR']

/** 章节标识保持稳定；WIKI-14..17 为 ERP 业财闭环、主数据治理、工作台 IA 与航空货运订舱架构专题。 */
export const WIKI_SECTIONS = ['WIKI-01', 'WIKI-02', 'WIKI-03', 'WIKI-04', 'WIKI-05', 'WIKI-06', 'WIKI-07', 'WIKI-08', 'WIKI-10', 'WIKI-11', 'WIKI-12', 'WIKI-13', 'WIKI-14', 'WIKI-15', 'WIKI-16', 'WIKI-17']

/**
 * 阅读顺序严格按 14 个顶层菜单递进（WIKI-04 与 WIKI-16 已分别归并至 WIKI-01 与 WIKI-05，原 WIKI-09 已退役）：
 * 1. 项目介绍（WIKI-01，唯一介绍入口：总览 + 预设选型 + Docker 快速部署）
 * 2. 全功能图文使用教程（WIKI-03，紧跟项目介绍直接进入，仅含纯图文 usage-*）
 * 3~14. 12 大专题（精确顺序）：
 *   主数据(WIKI-15) → 认证授权与控制台(WIKI-05) → 多租户(WIKI-06) → 工作审批流(WIKI-07)
 *   → 可靠异步消息(WIKI-12) → 分布式定时任务(WIKI-13) → 统一日志(WIKI-11) → 可观测(WIKI-10)
 *   → Common 能力(WIKI-08) → Harness+AI+工程事实(WIKI-02) → ERP 专题(WIKI-14) → 航空货运专题(WIKI-17)
 * 兜底：任何未标章节的工程事实仍落入 engineering（实际站点全部已归口至 WIKI-02）。
 */
export const WIKI_DISPLAY_ORDER = [
  'WIKI-01',
  'WIKI-03',
  'WIKI-15',
  'WIKI-05',
  'WIKI-06',
  'WIKI-07',
  'WIKI-12',
  'WIKI-13',
  'WIKI-11',
  'WIKI-10',
  'WIKI-08',
  'WIKI-02',
  'WIKI-14',
  'WIKI-17',
  'WIKI-04',
  'WIKI-16',
  'engineering',
]

/** 项目介绍（WIKI-01）二级子分组：项目总览与快速启动 / 预设选型与组合。 */
const INTRO_SUBGROUPS = [
  { key: 'overview', ids: ['project-readme', 'wiki-index', 'docker-deployment'] },
  {
    key: 'presets',
    ids: [
      'presets-overview',
      'preset-quick-selection',
      'preset-dependency-matrix',
      'preset-core',
      'preset-workflow',
      'preset-crm',
      'preset-supply-chain',
      'preset-full',
      'preset-erp-full',
    ],
  },
]

/** 全功能图文使用教程（WIKI-03）按业务域拆分的二级分组映射（仅包含纯图文 usage-* 文章）。 */
const USAGE_SUBGROUPS = [
  { key: 'platform', ids: ['usage-platform', 'usage-workflow', 'usage-ops-monitor'] },
  { key: 'crmSupplyChain', ids: ['usage-crm', 'usage-srm', 'usage-procurement', 'usage-asset'] },
  { key: 'cargoOps', ids: ['usage-cargo', 'usage-cargo-flight-capacity', 'usage-cargo-capacity-pricing', 'usage-cargo-booking-approve', 'usage-cargo-change-cba-pull', 'usage-cargo-portal-rules'] },
  { key: 'erpCore', ids: ['usage-master', 'usage-sales', 'usage-inventory', 'usage-manufacturing', 'usage-finance'] },
  { key: 'projectHr', ids: ['usage-project', 'usage-hr'] },
]

/** 认证授权专题（统一认证+控制台，WIKI-05）二级子分组。 */
const AUTH_CONSOLE_SUBGROUPS = [
  {
    key: 'authCenter',
    ids: [
      'authentication-principles',
      'authentication-design',
      'auth-console-architecture-and-data',
      'authentication-framework',
      'authentication-password',
      'authentication-oauth2',
      'authentication-device-social',
      'authentication-security',
    ],
  },
  {
    key: 'consoleWorkspace',
    ids: [
      'console-rbac-and-governance',
      'workspace-ia-evolution',
      'workspace-navigation-and-perf',
      'workspace-signal-governance-telemetry',
    ],
  },
]

/** Harness + AI + 工程事实专题（WIKI-02）四级子分组。 */
const HARNESS_TRUTH_SUBGROUPS = [
  {
    key: 'harnessAi',
    ids: [
      'harness-what-and-why',
      'harness-anatomy',
      'harness-ai-architecture-and-facts',
      'harness-industry-practice',
      'harness-omni-stack-practice',
      'harness-guardrails-and-tooling',
      'harness-fact-maintenance',
      'harness-improvement',
      'harness-secondary-development',
    ],
  },
  {
    key: 'scaffoldPresets',
    ids: ['guide-scaffold-development', 'custom-preset-tutorial', 'preset-upgrade-guide', 'preset-maintenance'],
  },
  {
    key: 'platformFacts',
    ids: [
      'architecture', 'api-contract', 'core-flows', 'backend-patterns', 'frontend-patterns',
      'workflow', 'scheduling', 'mq-reliability', 'observability', 'source-map', 'repository-governance',
      'adr-0001-scaffold-upgrade-foundations', 'adr-wiki-ai-assets',
      'adr-0003-authorized-ai-translation-review', 'adr-0004-authorized-workbuddy-translation-review',
      'adr-0005-authorized-antigravity-translation-review', 'adr-0006-native-alertmanager-localization',
    ],
  },
  {
    key: 'domainFacts',
    ids: [
      'crm', 'srm', 'procurement', 'asset', 'cargo-booking',
      'crm-design', 'srm-design', 'procurement-design', 'asset-design',
      'service-master', 'service-inventory', 'service-finance', 'service-sales',
      'service-manufacturing', 'service-project', 'service-hr',
      'partner-mdm-architecture', 'mdm-governance', 'workspace-ia',
    ],
  },
]

/** ERP 专题（WIKI-14）按 7 层递进与业务域拆分的二级子分组。 */
const ERP_TOPIC_SUBGROUPS = [
  { key: 'fundamentals', ids: ['erp-fundamentals-basics', 'erp-fundamentals-mechanics', 'erp-fundamentals-evolution'] },
  { key: 'panorama', ids: ['erp-architecture-panorama'] },
  {
    key: 'crmSupplyChain',
    ids: ['erp-crm-pipeline-and-security', 'erp-srm-lifecycle-and-portal-saga', 'erp-procurement-p2p-boundaries', 'erp-asset-lifecycle-and-occupancy'],
  },
  {
    key: 'coreFinanceOps',
    ids: [
      'erp-sales-o2c-credit',
      'erp-inventory-valuation',
      'erp-manufacturing-mrp-wip',
      'erp-auto-posting-closing',
      'erp-finance-apar-treasury',
      'erp-project-profitability',
      'erp-hr-privacy-payroll',
    ],
  },
]

/** Common 能力专题（WIKI-08）二级子分组。 */
const COMMON_SUBGROUPS = [
  { key: 'overview', ids: ['common-overview-and-architecture'] },
  {
    key: 'libraries',
    ids: [
      'common-core', 'common', 'common-mybatis', 'common-redis', 'common-redis-reactive',
      'common-service', 'common-operlog', 'common-job', 'common-mqlog', 'common-workflow',
    ],
  },
]

/** 航空货运专题（WIKI-17）按 7 层递进与职责拆分的二级子菜单映射。 */
const CARGO_ARCH_SUBGROUPS = [
  { key: 'fundamentals', ids: ['cargo-fundamentals-basics', 'cargo-fundamentals-mechanics', 'cargo-fundamentals-evolution'] },
  { key: 'foundationPricing', ids: ['cargo-four-layer-architecture', 'cargo-architecture-three-services', 'cargo-validation-and-pricing-engine'] },
  { key: 'approvalFulfillment', ids: ['cargo-approval-allocation-and-change', 'cargo-cba-fbl-and-pull-goods'] },
  { key: 'ecosystemGovernance', ids: ['cargo-portal-openapi-and-flags', 'cargo-capacity-season-scr-and-gantt'] },
]

/** 工程事实兜底分组（供未标章节的工程事实保持兼容）。 */
const ENGINEERING_SUBGROUPS = [
  { key: 'platform', ids: ['architecture', 'api-contract', 'core-flows', 'backend-patterns', 'frontend-patterns', 'workflow', 'scheduling', 'mq-reliability', 'observability', 'source-map', 'preset-maintenance', 'repository-governance', 'adr-0001-scaffold-upgrade-foundations', 'adr-wiki-ai-assets', 'adr-0003-authorized-ai-translation-review', 'adr-0004-authorized-workbuddy-translation-review', 'adr-0005-authorized-antigravity-translation-review', 'adr-0006-native-alertmanager-localization'] },
  { key: 'domains', ids: ['crm', 'srm', 'procurement', 'asset', 'cargo-booking', 'crm-design', 'srm-design', 'procurement-design', 'asset-design', 'service-master', 'service-inventory', 'service-finance', 'service-sales', 'service-manufacturing', 'service-project', 'service-hr', 'partner-mdm-architecture', 'mdm-governance', 'workspace-ia'] },
]

/** 顶部 5 大频道导航候选入口；按当前工程已发布页面动态解析，确保任意裁剪预设均无死链。 */
const NAV_CHANNELS = [
  { key: 'gettingStarted', fallbackRoute: 'wiki/index', ids: ['wiki-index', 'project-readme', 'presets-overview'] },
  { key: 'tutorials', ids: ['usage-platform', 'usage-crm', 'usage-master', 'usage-srm'] },
  { key: 'architecture', ids: ['mdm-fundamentals-and-flows', 'mdm-why-hub-and-spoke', 'authentication-principles', 'tenancy-principles', 'workflow-principles', 'common-core'] },
  { key: 'development', ids: ['harness-what-and-why', 'architecture', 'guide-scaffold-development'] },
  { key: 'reference', ids: ['erp-fundamentals-basics', 'cargo-fundamentals-basics', 'erp-architecture-panorama', 'cargo-architecture-three-services', 'architecture'] },
]

/** 校验登记的章节元数据；工程事实可以不标章节。 */
export function validateWikiMetadata(document) {
  if (document.wiki_section !== undefined && !WIKI_SECTIONS.includes(document.wiki_section)) {
    throw new Error(`${document.id}: invalid wiki_section ${document.wiki_section}`)
  }
  if (document.wiki_order !== undefined && (!Number.isInteger(document.wiki_order) || document.wiki_order < 0)) {
    throw new Error(`${document.id}: invalid wiki_order ${document.wiki_order}`)
  }
}

/** 按用户阅读顺序分组；空章节不输出，未标章节条目仍保持工程事实分类。 */
export function groupWikiSections(entries, labels = {}) {
  const chapters = WIKI_DISPLAY_ORDER.filter(id => id !== 'engineering').map((id) => ({
    id,
    text: labels[id] ?? id,
    items: entries.filter((entry) => entry.section === id).sort((left, right) => (left.order ?? 0) - (right.order ?? 0)),
  })).filter((group) => group.items.length > 0)
  return { chapters, engineering: entries.filter((entry) => !entry.section) }
}

/** 按子组规则将平铺条目组织为二级分组；无标签或未命中任何映射时保持平铺兼容。 */
function partitionSubgroups(items, definitions, labels) {
  if (!labels) return items
  const matchedIds = new Set()
  const grouped = []
  for (const def of definitions) {
    const subItems = def.ids
      .map((id) => items.find((entry) => entry.id === id))
      .filter(Boolean)
    if (subItems.length > 0) {
      subItems.forEach((entry) => matchedIds.add(entry.id))
      grouped.push({
        text: labels[def.key] ?? def.key,
        collapsed: false,
        items: subItems,
      })
    }
  }
  if (grouped.length === 0) return items
  const leftovers = items.filter((entry) => !matchedIds.has(entry.id))
  if (leftovers.length > 0) {
    grouped.push({ text: labels.other ?? 'Other', collapsed: false, items: leftovers })
  }
  return grouped
}

/** VitePress 顶部 5 频道导航；自动跳过未包含页面的频道，保证裁剪预设零死链。 */
export function buildWikiNav(entries, text, locale) {
  const byId = new Map(entries.map((entry) => [entry.id, entry]))
  const navLabels = text.nav
  if (!navLabels) {
    return [{ text: text.wiki, link: `/${locale}/wiki/index` }]
  }
  const items = []
  for (const channel of NAV_CHANNELS) {
    const label = navLabels[channel.key]
    if (!label) continue
    const hit = channel.ids.map((id) => byId.get(id)).find(Boolean)
    const link = hit?.link ?? (channel.fallbackRoute ? `/${locale}/${channel.fallbackRoute}` : null)
    if (link) items.push({ text: label, link })
  }
  return items.length > 0 ? items : [{ text: text.wiki, link: `/${locale}/wiki/index` }]
}

/** 将正整数（1..99）转换为中文数字（一、二、…、十、十一、…、二十一）。 */
export function toChineseNumber(value) {
  const digits = ['', '一', '二', '三', '四', '五', '六', '七', '八', '九']
  if (value <= 0 || !Number.isInteger(value)) return String(value)
  if (value < 10) return digits[value]
  if (value < 20) return `十${digits[value - 10]}`
  if (value < 100) {
    const tens = Math.floor(value / 10)
    const ones = value % 10
    return `${digits[tens]}十${digits[ones]}`
  }
  return String(value)
}

/** 剥离旧标题前置的 "0. " / "1. " / "10. " 等阿拉伯数字序号，避免与层级序号重复。 */
export function stripLeadingIndex(title) {
  if (typeof title !== 'string') return ''
  return title.replace(/^\s*\d+\.\s+/, '').trim()
}

/** 生成三层级（章 / 节 / 小点）本地化序号前缀。 */
export function formatHierarchyPrefix(level, index, locale) {
  if (locale === 'zh-CN') {
    const num = toChineseNumber(index)
    if (level === 1) return `第${num}章`
    if (level === 2) return `第${num}节`
    return `第${num}小点`
  }
  if (locale === 'ja-JP') {
    if (level === 1) return `第${index}章`
    if (level === 2) return `第${index}節`
    return `第${index}項`
  }
  if (locale === 'ko-KR') {
    if (level === 1) return `제${index}장`
    if (level === 2) return `제${index}절`
    return `제${index}항`
  }
  if (level === 1) return `Chapter ${index}`
  if (level === 2) return `Section ${index}`
  return `Item ${index}`
}

function resolveSidebarLocale(text, explicitLocale) {
  if (explicitLocale) return explicitLocale
  const label = text?.label
  if (label === '简体中文') return 'zh-CN'
  if (label === 'English') return 'en-US'
  if (label === '日本語') return 'ja-JP'
  if (label === '한국어') return 'ko-KR'
  return null
}

/** VitePress 侧边栏：默认仅展开首章「项目介绍」，并为全站启用「章 → 节 → 小点」统一三级序号。 */
export function buildWikiSidebar(entries, text, explicitLocale) {
  const { chapters, engineering } = groupWikiSections(entries, text.chapters)
  const subgroupMap = {
    'WIKI-01': [INTRO_SUBGROUPS, text.subgroups?.intro],
    'WIKI-03': [USAGE_SUBGROUPS, text.subgroups?.usage],
    'WIKI-05': [AUTH_CONSOLE_SUBGROUPS, text.subgroups?.authConsole],
    'WIKI-08': [COMMON_SUBGROUPS, text.subgroups?.common],
    'WIKI-02': [HARNESS_TRUTH_SUBGROUPS, text.subgroups?.harnessTruth],
    'WIKI-14': [ERP_TOPIC_SUBGROUPS, text.subgroups?.erpTopic],
    'WIKI-17': [CARGO_ARCH_SUBGROUPS, text.subgroups?.cargoArch],
  }
  const groups = new Map(chapters.map(group => {
    const sub = subgroupMap[group.id]
    return [group.id, {
      text: group.text,
      collapsed: group.id !== 'WIKI-01',
      items: sub ? partitionSubgroups(group.items, sub[0], sub[1]) : group.items,
    }]
  }))
  groups.set('engineering', {
    text: text.truth,
    collapsed: true,
    items: partitionSubgroups(engineering, ENGINEERING_SUBGROUPS, text.subgroups?.engineering),
  })
  const ordered = WIKI_DISPLAY_ORDER.map(id => groups.get(id)).filter(group => group?.items.length > 0)
  const locale = resolveSidebarLocale(text, explicitLocale)
  if (!locale) return ordered
  return ordered.map((group, chapterIdx) => {
    const chapterPrefix = formatHierarchyPrefix(1, chapterIdx + 1, locale)
    return {
      ...group,
      text: `${chapterPrefix} ${stripLeadingIndex(group.text)}`,
      items: group.items.map((child, sectionIdx) => {
        const sectionPrefix = formatHierarchyPrefix(2, sectionIdx + 1, locale)
        if (Array.isArray(child.items)) {
          return {
            ...child,
            text: `${sectionPrefix} ${stripLeadingIndex(child.text)}`,
            items: child.items.map((leaf, itemIdx) => {
              const itemPrefix = formatHierarchyPrefix(3, itemIdx + 1, locale)
              return {
                ...leaf,
                hierarchyPrefix: itemPrefix,
                text: `${itemPrefix} ${stripLeadingIndex(leaf.text)}`,
              }
            }),
          }
        }
        return {
          ...child,
          hierarchyPrefix: sectionPrefix,
          text: `${sectionPrefix} ${stripLeadingIndex(child.text)}`,
        }
      }),
    }
  })
}

/** 将侧边栏层级映射为按页面 ID 索引的序号前缀（供投影正文 H1 对齐侧边栏）。 */
function collectPageHierarchyPrefixes(sidebarGroups) {
  const prefixes = new Map()
  for (const group of sidebarGroups) {
    for (const child of group.items || []) {
      if (Array.isArray(child.items)) {
        for (const leaf of child.items) {
          if (leaf.id && leaf.hierarchyPrefix) prefixes.set(leaf.id, leaf.hierarchyPrefix)
        }
      } else if (child.id && child.hierarchyPrefix) {
        prefixes.set(child.id, child.hierarchyPrefix)
      }
    }
  }
  return prefixes
}

/** 仅在站点投影阶段规范化首个 H1 标题，剥离旧数字前缀并补齐层级序号（不修改仓库源文件与锚点正文）。 */
function applyHierarchyToHeading(body, prefix) {
  if (!prefix) return body
  return body.replace(/^(#\s+)(.+)$/m, (_, hashes, heading) => `${hashes}${prefix} ${stripLeadingIndex(heading)}`)
}

const root = resolve(dirname(fileURLToPath(import.meta.url)), '../..')

/** 只发布登记章节、显式标记发布的高价值参考页与工程事实；旧学习路径与废弃操作指南不再生成 Wiki 页面。 */
export function isWikiPagePublished(document) {
  return Boolean(document.wiki_section) || document.wiki_published === true || (!document.id.startsWith('wiki-') &&
    ['system-truth', 'development-guide', 'module-guide'].includes(document.type))
}

/** 从规范清单构造实际发布的路径；正文仍只维护在仓库 Markdown 中。 */
export function sitePages(manifest) {
  return manifest.documents.filter((document) => document.source.endsWith('.md')).flatMap((document) => {
    validateWikiMetadata(document)
    if (!isWikiPagePublished(document)) return []
    const sourceRoute = document.source.replace(/^docs\//, '').replace(/\.md$/, '')
    const section = document.wiki_section ?? null
    const order = document.wiki_order ?? 0
    const pages = [{ source: document.source, route: `zh-CN/${sourceRoute}`, locale: 'zh-CN', document, section, order }]
    if ((document.language_scope || 'full') === 'full') {
      for (const locale of locales.slice(1)) {
        const translation = document.translations?.[locale]
        if (!translation?.path || translation.status === 'missing') throw new Error(`${document.id}: missing ${locale}`)
        pages.push({ source: translation.path, route: `${locale}/${sourceRoute}`, locale, document, section, order })
      }
    } else {
      // 豁免文档保留中文正文；其他语言提供说明与规范源入口，避免语言切换静默 404。
      for (const locale of locales.slice(1)) pages.push({ source: document.source, route: `${locale}/${sourceRoute}`, locale, document, sourceOnly: true, section, order })
    }
    return pages
  })
}

/** 保留仓库可读相对链接，站点投影中转成页面、图片或托管平台源码链接。 */
export function rewriteLinks(content, source, pages, repositoryUrl, { repositoryRoot = root, sourceRef = 'main' } = {}) {
  const routeMap = new Map(pages.filter((page) => !page.sourceOnly).map((page) => [page.source, `/${page.route}.md`]))
  let fence = null
  return content.split('\n').map((line) => {
    const marker = /^\s*(`{3,}|~{3,})/.exec(line)
    if (marker) {
      if (!fence) fence = marker[1][0]
      else if (fence === marker[1][0]) fence = null
      return line
    }
    if (fence) return line
    return line.replace(/(!?\[[^\]]*\]\()([^\s)]+)(\))/g, (match, prefix, target, end) => {
      if (/^(?:https?:|mailto:|data:|#)/i.test(target)) return match
      const [path, anchor] = target.split('#', 2)
      const absolute = resolve(repositoryRoot, dirname(source), decodeURIComponent(path))
      const repoPath = relative(repositoryRoot, absolute).split(sep).join('/')
      if (repoPath.startsWith('../') || repoPath === '..') throw new Error(`${source}: link escapes repository: ${target}`)
      const fragment = anchor ? `#${anchor}` : ''
      if (routeMap.has(repoPath)) return `${prefix}${routeMap.get(repoPath)}${fragment}${end}`
      if (repoPath.startsWith('docs/images/')) {
        return `${prefix}/${repoPath.slice(5)}${fragment}${end}`
      }
      // 正式脱敏证据随独立站点交付，不依赖远端仓库的分支或网络。
      if (/^docs\/reference\/evidence\/[a-z0-9][a-z0-9.-]*\.json$/.test(repoPath)) {
        return `${prefix}/${repoPath.slice(5)}${fragment}${end}`
      }
      const upstreamRoute = upstreamAssetRoute(repoPath)
      if (upstreamRoute) return `${prefix}${upstreamRoute}${fragment}${end}`
      const encoded = repoPath.split('/').map(encodeURIComponent).join('/')
      return `${prefix}${repositoryUrl}/blob/${encodeURIComponent(sourceRef)}/${encoded}${fragment}${end}`
    })
  }).join('\n')
}

/** 站点提示与严格质量门使用同一签核判断，不只相信 synchronized 字面值。 */
export function isReviewPending(document, locale, source, translations, reviewContext = {}) {
  if ((document.language_scope || 'full') !== 'full') return false
  const selected = locale === 'zh-CN' ? translationLocales : [locale]
  return selected.some((language) => {
    const entry = document.translations?.[language]
    return !entry || reviewErrors(document, language, entry, source, translations[language] || '', reviewContext).length > 0
  })
}

export function prepareSite(repositoryRoot = root) {
  const docs = resolve(repositoryRoot, 'docs')
  const output = resolve(docs, '.vitepress/source')
  // 只清理本工具专属投影目录，规范文档与静态产物不受影响。
  if (!output.startsWith(`${docs}${sep}.vitepress${sep}`)) throw new Error('invalid site output')
  rmSync(output, { recursive: true, force: true })
  mkdirSync(output, { recursive: true })
  const manifest = YAML.parse(readFileSync(resolve(docs, 'docs-manifest.yaml'), 'utf8'))
  const pages = sitePages(manifest)
  const repositoryUrl = process.env.DOCS_REPOSITORY_URL || 'https://github.com/wang-baohai/Omni-Stack'
  const sourceRef = process.env.DOCS_SOURCE_REF || 'main'
  const base = process.env.DOCS_BASE || '/'
  if (!/^\/(?:[A-Za-z0-9_-]+\/)*$/.test(base)) throw new Error('DOCS_BASE must be / or a safe path ending in /')
  if (!/^[A-Za-z0-9_-]+(?:[./][A-Za-z0-9_-]+)*$/.test(sourceRef)) throw new Error('Invalid DOCS_SOURCE_REF')
  if (!/^https:\/\/(?:github\.com|gitee\.com)\/[^/]+\/[^/]+\/?$/.test(repositoryUrl)) {
    throw new Error('DOCS_REPOSITORY_URL must be a GitHub/Gitee repository URL')
  }
  const reviewText = {
    'zh-CN': '翻译复核尚未完成。当前分支用于审阅；页面生成成功不代表发布验收通过。',
    'en-US': 'Translation review is pending. This branch is for review; a successful site build does not mean release acceptance.',
    'ja-JP': '翻訳のレビューは未完了です。このブランチはレビュー用です。サイトのビルド成功はリリース承認を意味しません。',
    'ko-KR': '번역 검토가 완료되지 않았습니다. 이 브랜치는 검토용이며 사이트 빌드 성공이 릴리스 승인을 의미하지 않습니다.',
  }
  const navigation = Object.fromEntries(locales.map((locale) => [locale, []]))
  const interfaceCopyByLocale = Object.fromEntries(locales.map((locale) =>
    [locale, JSON.parse(readFileSync(resolve(docs, `.vitepress/locales/${locale}.json`), 'utf8'))]))
  const pendingWrites = []
  for (const page of pages) {
    const path = resolve(repositoryRoot, page.source)
    if (!existsSync(path)) throw new Error(`missing source: ${page.source}`)
    const content = readFileSync(path, 'utf8').replace(/\r\n?/g, '\n')
    const title = /^#\s+(.+)$/m.exec(content)?.[1] || page.document.id
    const destination = resolve(output, `${page.route}.md`)
    mkdirSync(dirname(destination), { recursive: true })
    const sourceContent = readFileSync(resolve(repositoryRoot, page.document.source), 'utf8')
    const translations = Object.fromEntries(Object.entries(page.document.translations || {}).map(([locale, entry]) =>
      [locale, existsSync(resolve(repositoryRoot, entry.path)) ? readFileSync(resolve(repositoryRoot, entry.path), 'utf8') : '']))
    const pending = isReviewPending(page.document, page.locale, sourceContent, translations, {
      policy: manifest.release_policy,
      readEvidence: (path) => existsSync(resolve(repositoryRoot, path)) ? readFileSync(resolve(repositoryRoot, path), 'utf8') : null,
    })
    const banner = pending ? `> ${reviewText[page.locale]}\n\n` : ''
    // Vue 模板分隔符在规范文档中也可能表示协议字段，用 v-pre 保留原文。
    const interfaceCopy = interfaceCopyByLocale[page.locale]
    const navTitle = interfaceCopy.navTitles?.[page.document.id]
      || (typeof page.document.nav_title === 'string' ? page.document.nav_title : page.document.nav_title?.[page.locale])
      || title
    const originalRoute = `zh-CN/${page.document.source.replace(/^docs\//, '').replace(/\.md$/, '')}`
    const body = page.sourceOnly
      ? `# ${interfaceCopy.sourceOnlyTitle}: ${title}\n\n${interfaceCopy.sourceOnlyNotice}\n\n[${interfaceCopy.sourceOnlyLink}](/${originalRoute}.md)\n`
      : rewriteLinks(content, page.source, pages, repositoryUrl.replace(/\/$/, ''), { repositoryRoot, sourceRef })
    pendingWrites.push({ page, destination, banner, body })
    if (!page.sourceOnly) navigation[page.locale].push({ text: navTitle, link: `/${page.route}`, type: page.document.type, id: page.document.id, section: page.section, order: page.order })
  }
  const hierarchyByLocale = Object.fromEntries(locales.map((locale) => [
    locale,
    collectPageHierarchyPrefixes(buildWikiSidebar(navigation[locale], interfaceCopyByLocale[locale], locale)),
  ]))
  for (const { page, destination, banner, body } of pendingWrites) {
    const prefix = page.document.id === 'wiki-index' || page.sourceOnly
      ? null
      : hierarchyByLocale[page.locale]?.get(page.document.id)
    const renderedBody = applyHierarchyToHeading(body, prefix)
    writeFileSync(destination, `---\noutline: [2, 3]\n---\n\n${banner}<div v-pre>\n\n${renderedBody}\n\n</div>\n`)
  }
  if (existsSync(resolve(docs, 'images'))) cpSync(resolve(docs, 'images'), resolve(output, 'public/images'), { recursive: true })
  copyReferencedUpstreamAssets(repositoryRoot, output, pages)
  const evidenceDirectory = resolve(docs, 'reference/evidence')
  if (existsSync(evidenceDirectory)) {
    const publicEvidence = resolve(output, 'public/reference/evidence')
    mkdirSync(publicEvidence, { recursive: true })
    // 只带正式目录中的直接 JSON 文件，不复制子目录、软链接、日志或私有配置。
    for (const entry of readdirSync(evidenceDirectory, { withFileTypes: true })) {
      if (!entry.isFile() || !/^[a-z0-9][a-z0-9.-]*\.json$/.test(entry.name)) continue
      const source = resolve(evidenceDirectory, entry.name)
      JSON.parse(readFileSync(source, 'utf8'))
      cpSync(source, resolve(publicEvidence, entry.name))
    }
  }
  // 语言根路径供标题链接和对应页面切换使用，首页复用同一份规范正文。
  for (const locale of locales) {
    const home = readFileSync(resolve(output, locale, 'wiki/index.md'), 'utf8')
    const metadata = `search: false\nhead:\n  - - link\n    - rel: canonical\n      href: ${base}${locale}/wiki/index.html\n`
    writeFileSync(resolve(output, locale, 'index.md'), home.replace(/^---\n/, `---\n${metadata}`))
  }
  writeFileSync(resolve(output, 'index.md'), '# Omni-Stack Wiki\n\n' + locales.map((locale) => `[${locale}](/${locale}/wiki/index.md)`).join(' · ') + '\n')
  writeFileSync(resolve(docs, '.vitepress/navigation.json'), JSON.stringify(navigation, null, 2) + '\n')
  console.log(`Prepared ${pages.length} canonical pages and ${locales.length} language homes from one repository content source.`)
  return pages
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) prepareSite()
