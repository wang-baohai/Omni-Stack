import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { test } from 'node:test'
import { sitePages, rewriteLinks, isReviewPending, validateWikiMetadata, groupWikiSections, buildWikiSidebar, buildWikiNav, WIKI_DISPLAY_ORDER, toChineseNumber, stripLeadingIndex, formatHierarchyPrefix } from './prepare-site.mjs'
import { contentDigest } from '../../tools/omni-cli/scripts/translation-review.mjs'
import { markdownSlug, markdownAnchors } from './markdown-anchors.mjs'

test('numeric, multilingual and repeated headings retain repository link anchors', () => {
  assert.equal(markdownSlug('1. 系统定位'), '1-系统定位')
  assert.equal(markdownSlug('4. API / デバッグ'), '4-api--デバッグ')
  assert.deepEqual([...markdownAnchors('# Intro\n## 1. 系统定位\n```md\n## Fake\n```\n## 1. 系统定位')],
    ['intro', '1-系统定位', '1-系统定位-1'])
})

const document = { id: 'quick-start', source: 'docs/guides/quick-start.md', type: 'development-guide', translations: {
  'en-US': { path: 'docs/guides/quick-start.en.md', status: 'present-unverified' },
  'ja-JP': { path: 'docs/guides/quick-start.jp.md', status: 'present-unverified' },
  'ko-KR': { path: 'docs/guides/quick-start.kr.md', status: 'present-unverified' },
} }

test('each language has its own route and missing translations fail', () => {
  const pages = sitePages({ documents: [document] })
  assert.equal(pages.length, 4)
  assert.equal(pages[1].route, 'en-US/guides/quick-start')
  assert.throws(() => sitePages({ documents: [{ ...document, translations: {} }] }), /missing/)
  const references = sitePages({ documents: [{ ...document, language_scope: 'zh-CN', translations: {} }] })
  assert.equal(references.length, 4)
  assert.equal(references[1].sourceOnly, true)
  assert.match(rewriteLinks('[reference](quick-start.md)', document.source, references, 'https://gitee.com/a/b'), /\/zh-CN\/guides\/quick-start\.md/)
})

test('legacy groups produce no pages while chapter tutorials and engineering facts remain published', () => {
  const removed = [
    { ...document, id: 'wiki-feature-tour', type: 'wiki-guide' },
    { ...document, id: 'legacy-user-guide', type: 'user-guide' },
    { ...document, id: 'legacy-design', type: 'design' },
    { ...document, id: 'legacy-history', type: 'history' },
    { ...document, id: 'legacy-operations', type: 'operations-guide' },
  ]
  assert.deepEqual(sitePages({ documents: removed }), [])
  const current = { ...document, id: 'usage-srm', type: 'user-guide', wiki_section: 'WIKI-03' }
  const pages = sitePages({ documents: [...removed, current, document] })
  assert.equal(pages.length, 8)
  assert.deepEqual(new Set(pages.map((page) => page.document.id)), new Set(['usage-srm', 'quick-start']))
  assert.deepEqual(new Set(pages.map((page) => page.locale)), new Set(['zh-CN', 'en-US', 'ja-JP', 'ko-KR']))
})

test('links to removed Wiki pages resolve to preserved repository references, not dead internal routes', () => {
  const guide = { ...document, id: 'legacy-user-guide', type: 'user-guide' }
  const current = { ...document, id: 'usage-srm', source: 'docs/wiki/usage-srm.md', wiki_section: 'WIKI-03' }
  const pages = sitePages({ documents: [guide, current] })
  assert.equal(rewriteLinks('[legacy guide](../guides/quick-start.md)', current.source, pages, 'https://github.com/example/project'),
    '[legacy guide](https://github.com/example/project/blob/main/docs/guides/quick-start.md)')
  assert.throws(() => sitePages({ documents: [{ ...guide, wiki_section: 'WIKI-18' }] }), /invalid wiki_section/)
})

test('repository relative links become local pages or platform source links without rewriting commands', () => {
  const pages = sitePages({ documents: [document] })
  const content = '[next](quick-start.en.md#start)\n![screen](../images/zh-CN/login.png)\n[source](../../AGENTS.md)\n[evidence](../reference/evidence/scheduling-2026-10-10.json)\n[log](../reference/evidence/private.log)\n[other](../other.json)\n```md\n[next](missing.md)\n```'
  const result = rewriteLinks(content, document.source, pages, 'https://gitee.com/example/project')
  assert.match(result, /\/en-US\/guides\/quick-start\.md#start/)
  assert.match(result, /\/images\/zh-CN\/login\.png/)
  assert.match(result, /https:\/\/gitee.com\/example\/project\/blob\/main\/AGENTS.md/)
  assert.ok(result.includes('[evidence](/reference/evidence/scheduling-2026-10-10.json)'))
  assert.ok(result.includes('[log](https://gitee.com/example/project/blob/main/docs/reference/evidence/private.log)'))
  assert.ok(result.includes('[other](https://gitee.com/example/project/blob/main/docs/other.json)'))
  assert.match(result, /\[next\]\(missing\.md\)/)
  assert.throws(() => rewriteLinks('[escape](../../../private.md)', document.source, pages, 'https://gitee.com/a/b'), /escapes/)
  assert.match(rewriteLinks('[source](../../AGENTS.md)', document.source, pages, 'https://gitee.com/a/b',
    { repositoryRoot: '/moved/project', sourceRef: 'fc165e3' }), /\/blob\/fc165e3\/AGENTS.md/)
})

test('stale or automatic signatures remain visible as pending in the website', () => {
  const source = 'source', translated = 'translation'
  const review = { path: 'unused.md', status: 'synchronized', reviewed_at: '2026-10-09',
    reviewer: 'Test human fixture', review_type: 'HUMAN_REVIEW', reviewed_source_sha256: contentDigest(source),
    translation_sha256: contentDigest(translated) }
  const item = { ...document, translations: Object.fromEntries(['en-US', 'ja-JP', 'ko-KR'].map((locale) => [locale, { ...review }])) }
  const texts = { 'en-US': translated, 'ja-JP': translated, 'ko-KR': translated }
  assert.equal(isReviewPending(item, 'zh-CN', source, texts), false)
  assert.equal(isReviewPending(item, 'en-US', source, { ...texts, 'en-US': 'changed' }), true)
  item.translations['ja-JP'].reviewer = 'Codex'
  assert.equal(isReviewPending(item, 'zh-CN', source, texts), true)
  assert.equal(isReviewPending(item, 'en-US', source, texts), false)
})

test('owner-authorized AI evidence controls the website notice and stale content stays pending', () => {
  const source = 'current source', translated = 'current translation', decision = 'Owner explicitly authorizes AI review.'
  const path = document.translations['en-US'].path
  const at = '2026-10-13 11:00:00'
  const evidencePath = 'docs/reference/reviews/quick-start.json'
  const decisionPath = 'docs/adr/0003-review.md'
  const raw = JSON.stringify({ review_type: 'AI_REVIEW', document_id: document.id, source: document.source,
    source_sha256: contentDigest(source), authorization_sha256: contentDigest(decision), translations: {
      'en-US': { path, reviewer: 'Codex', reviewed_at: at, result: 'approved',
        translation_sha256: contentDigest(translated), findings: [], checks: {
          coverage_and_meaning: 'All sections agree in this controlled fixture.',
          technical_literals: 'Commands and protocol literals agree in this fixture.',
          security_and_failure_semantics: 'Tenant boundaries and failures agree in this fixture.',
          language_and_terminology: 'Terminology reviewed in this controlled fixture.',
          images_and_links: 'References agree in this controlled fixture.',
        } },
    } })
  const review = { path, status: 'synchronized', reviewer: 'Codex', reviewed_at: at, review_type: 'AI_REVIEW',
    reviewed_source_sha256: contentDigest(source), translation_sha256: contentDigest(translated),
    review_evidence: evidencePath, review_evidence_sha256: contentDigest(raw) }
  const item = { ...document, translations: { ...document.translations, 'en-US': review } }
  const context = { policy: { require_human_review: false, ai_review_authorization: { reference: decisionPath,
    reference_sha256: contentDigest(decision), approved_by: 'project-owner', approved_at: '2026-10-13', reviewer: 'Codex' } },
    readEvidence: (file) => file === decisionPath ? decision : file === evidencePath ? raw : null }
  assert.equal(isReviewPending(item, 'en-US', source, { 'en-US': translated }, context), false)
  assert.equal(isReviewPending(item, 'en-US', source, { 'en-US': translated }), true)
  assert.equal(isReviewPending(item, 'en-US', source, { 'en-US': translated + ' changed' }, context), true)
  assert.equal(isReviewPending(item, 'zh-CN', source, { 'en-US': translated }, context), true)
  assert.equal(isReviewPending(item, 'en-US', source, { 'en-US': translated },
    { ...context, readEvidence: () => null }), true)
})


test('text links to delivered screenshots stay inside the independent site', () => {
  const pages = sitePages({ documents: [document] })
  for (const locale of ['zh-CN', 'en-US', 'ja-JP', 'ko-KR']) {
    const content = `[open mobile image](../images/${locale}/operations-dashboard-mobile.png)`
    for (const repositoryUrl of ['https://github.com/example/project', 'https://gitee.com/example/project']) {
      assert.equal(rewriteLinks(content, document.source, pages, repositoryUrl),
        `[open mobile image](/images/${locale}/operations-dashboard-mobile.png)`)
    }
  }
})

test('authorized logging and MQ chapters preserve the first ten IDs and old records remain compatible', () => {
  assert.doesNotThrow(() => validateWikiMetadata(document))
  const pages = sitePages({ documents: [document] })
  assert.equal(pages[0].section, null)
  assert.equal(pages[0].order, 0)

  const tagged = sitePages({ documents: [{ ...document, wiki_section: 'WIKI-03', wiki_order: 3 }] })
  assert.equal(tagged[1].section, 'WIKI-03')
  assert.equal(tagged[1].order, 3)

  const entries = [
    { id: 'three-b', section: 'WIKI-03', order: 2, text: 'B' },
    { id: 'three-a', section: 'WIKI-03', order: 1, text: 'A' },
    { id: 'one', section: 'WIKI-01', order: 0, text: 'One' },
    { id: 'engineering', section: null, order: 0, text: 'Engineering' },
  ]
  const grouped = groupWikiSections(entries, { 'WIKI-01': 'Chapter one', 'WIKI-03': 'Chapter three' })
  assert.deepEqual(grouped.chapters.map((group) => group.id), ['WIKI-01', 'WIKI-03'])
  assert.deepEqual(grouped.chapters[1].items.map((item) => item.id), ['three-a', 'three-b'])
  assert.deepEqual(grouped.engineering.map((item) => item.id), ['engineering'])

  const observability = sitePages({ documents: [{ ...document, wiki_section: 'WIKI-10', wiki_order: 1 }] })
  assert.equal(observability.length, 4)
  assert.ok(observability.every(page => page.section === 'WIKI-10' && page.order === 1))
  assert.deepEqual(groupWikiSections([
    { id: 'ten', section: 'WIKI-10', order: 1 },
    { id: 'nine', section: 'WIKI-09', order: 1 },
    { id: 'one', section: 'WIKI-01', order: 1 },
  ]).chapters.map(group => group.id), ['WIKI-01', 'WIKI-10'])
  for (const section of ['WIKI-11', 'WIKI-12', 'WIKI-13', 'WIKI-14', 'WIKI-15', 'WIKI-16', 'WIKI-17']) {
    const added = sitePages({ documents: [{ ...document, wiki_section: section, wiki_order: 1 }] })
    assert.equal(added.length, 4)
    assert.ok(added.every(page => page.section === section && page.order === 1))
  }
  assert.throws(() => validateWikiMetadata({ id: 'retired', wiki_section: 'WIKI-09', wiki_order: 1 }), /invalid wiki_section/)
  assert.throws(() => validateWikiMetadata({ id: 'bad', wiki_section: 'WIKI-18' }), /invalid wiki_section/)
  assert.throws(() => validateWikiMetadata({ id: 'bad', wiki_order: -1 }), /invalid wiki_order/)
  assert.throws(() => sitePages({ documents: [{ ...document, wiki_section: 'WIKI-18' }] }), /invalid wiki_section/)
})

test('four locales keep the same chapter order', () => {
  const labels = {
    'zh-CN': { 'WIKI-01': '项目介绍', 'WIKI-09': '二次开发', 'WIKI-10': '可观测性', 'WIKI-11': '统一日志采集', 'WIKI-12': '统一MQ管理' },
    'en-US': { 'WIKI-01': 'Introduction', 'WIKI-09': 'Extension', 'WIKI-10': 'Observability', 'WIKI-11': 'Log collection', 'WIKI-12': 'MQ management' },
    'ja-JP': { 'WIKI-01': '紹介', 'WIKI-09': '拡張', 'WIKI-10': '可観測性', 'WIKI-11': '統合ログ収集', 'WIKI-12': '統合MQ管理' },
    'ko-KR': { 'WIKI-01': '소개', 'WIKI-09': '확장', 'WIKI-10': '관측 가능성', 'WIKI-11': '통합 로그 수집', 'WIKI-12': '통합 MQ 관리' },
  }
  const entries = [
    { id: 'twelve', section: 'WIKI-12', order: 0, text: '12' },
    { id: 'eleven', section: 'WIKI-11', order: 0, text: '11' },
    { id: 'ten', section: 'WIKI-10', order: 0, text: '10' },
    { id: 'nine', section: 'WIKI-09', order: 0, text: '9' },
    { id: 'one', section: 'WIKI-01', order: 0, text: '1' },
  ]
  for (const locale of Object.keys(labels)) {
    const chapters = groupWikiSections(entries, labels[locale]).chapters
    assert.deepEqual(chapters.map((group) => group.id), ['WIKI-01', 'WIKI-12', 'WIKI-11', 'WIKI-10'])
    assert.equal(chapters.at(-1).text, labels[locale]['WIKI-10'])
  }
})

test('actual sidebar in all four locales follows the 14-menu reading order, collapses secondary groups, and builds top nav', () => {
  const expected = [...WIKI_DISPLAY_ORDER]
  const entries = expected.map((section, index) => ({ section: section === 'engineering' ? null : section, order: 1, id: 'registered-' + index, text: 'Registered body', link: '/registered-' + index }))
  for (const locale of ['zh-CN', 'en-US', 'ja-JP', 'ko-KR']) {
    const labels = JSON.parse(readFileSync(new URL('../.vitepress/locales/' + locale + '.json', import.meta.url), 'utf8'))
    const groups = buildWikiSidebar(entries.toReversed(), labels, locale)
    assert.deepEqual(groups.map(group => group.items[0].section ?? 'engineering'), expected)
    assert.equal(groups[0].collapsed, false)
    assert.ok(groups.slice(1).every(group => group.collapsed === true))
    assert.equal(groups[0].text, `${formatHierarchyPrefix(1, 1, locale)} ${labels.chapters['WIKI-01']}`)
    assert.equal(groups[1].text, `${formatHierarchyPrefix(1, 2, locale)} ${labels.chapters['WIKI-03']}`)
    assert.equal(groups[2].text, `${formatHierarchyPrefix(1, 3, locale)} ${labels.chapters['WIKI-15']}`)
    assert.equal(groups[3].text, `${formatHierarchyPrefix(1, 4, locale)} ${labels.chapters['WIKI-05']}`)
    assert.equal(groups[11].text, `${formatHierarchyPrefix(1, 12, locale)} ${labels.chapters['WIKI-02']}`)
    assert.equal(groups[12].text, `${formatHierarchyPrefix(1, 13, locale)} ${labels.chapters['WIKI-14']}`)
    assert.equal(groups[13].text, `${formatHierarchyPrefix(1, 14, locale)} ${labels.chapters['WIKI-17']}`)
    assert.equal(groups.at(-1).text, `${formatHierarchyPrefix(1, groups.length, locale)} ${labels.truth}`)

    const nav = buildWikiNav([
      { id: 'wiki-index', link: `/${locale}/wiki/index` },
      { id: 'usage-platform', link: `/${locale}/wiki/usage-platform` },
      { id: 'mdm-why-hub-and-spoke', link: `/${locale}/wiki/mdm-why-hub-and-spoke` },
      { id: 'harness-what-and-why', link: `/${locale}/wiki/harness-what-and-why` },
      { id: 'erp-fundamentals-basics', link: `/${locale}/wiki/erp-fundamentals-basics` },
    ], labels, locale)
    assert.equal(nav.length, 5)
    assert.deepEqual(nav.map(item => item.text), [
      labels.nav.gettingStarted,
      labels.nav.tutorials,
      labels.nav.architecture,
      labels.nav.development,
      labels.nav.reference,
    ])
  }
})

test('usage, intro, authConsole, harnessTruth, erpTopic, cargoArch and engineering sidebar groups partition into nested subgroups', () => {
  const labels = JSON.parse(readFileSync(new URL('../.vitepress/locales/zh-CN.json', import.meta.url), 'utf8'))
  const entries = [
    { id: 'project-readme', section: 'WIKI-01', order: 0, text: '项目简介', link: '/zh-CN/README' },
    { id: 'presets-overview', section: 'WIKI-01', order: 3, text: '预设概览', link: '/zh-CN/wiki/presets-overview' },
    { id: 'usage-platform', section: 'WIKI-03', order: 1, text: '平台与工作台', link: '/zh-CN/wiki/usage-platform' },
    { id: 'usage-crm', section: 'WIKI-03', order: 2, text: 'CRM 销售管道', link: '/zh-CN/wiki/usage-crm' },
    { id: 'usage-master', section: 'WIKI-03', order: 6, text: '主数据', link: '/zh-CN/wiki/usage-master' },
    { id: 'usage-hr', section: 'WIKI-03', order: 12, text: '人力资源', link: '/zh-CN/wiki/usage-hr' },
    { id: 'authentication-principles', section: 'WIKI-05', order: 1, text: '认证入门', link: '/zh-CN/wiki/authentication-principles' },
    { id: 'workspace-ia-evolution', section: 'WIKI-05', order: 10, text: '工作台 IA', link: '/zh-CN/wiki/workspace-ia-evolution' },
    { id: 'harness-what-and-why', section: 'WIKI-02', order: 1, text: 'Harness', link: '/zh-CN/wiki/harness-what-and-why' },
    { id: 'architecture', section: 'WIKI-02', order: 20, text: '系统架构', link: '/zh-CN/architecture' },
    { id: 'service-finance', section: 'WIKI-02', order: 40, text: '财务服务', link: '/zh-CN/finance' },
    { id: 'erp-fundamentals-basics', section: 'WIKI-14', order: 1, text: 'ERP 入门', link: '/zh-CN/wiki/erp-fundamentals-basics' },
    { id: 'erp-architecture-panorama', section: 'WIKI-14', order: 4, text: 'ERP 全景', link: '/zh-CN/wiki/erp-architecture-panorama' },
    { id: 'erp-sales-o2c-credit', section: 'WIKI-14', order: 10, text: '销售防线', link: '/zh-CN/wiki/erp-sales-o2c-credit' },
    { id: 'cargo-architecture-three-services', section: 'WIKI-17', order: 4, text: '5. 三服务拆分', link: '/zh-CN/wiki/cargo-architecture-three-services' },
    { id: 'cargo-approval-allocation-and-change', section: 'WIKI-17', order: 6, text: '7. 批复分票', link: '/zh-CN/wiki/cargo-approval-allocation-and-change' },
    { id: 'cargo-portal-openapi-and-flags', section: 'WIKI-17', order: 8, text: '9. 代理门户', link: '/zh-CN/wiki/cargo-portal-openapi-and-flags' },
  ]
  const groups = buildWikiSidebar(entries, labels, 'zh-CN')
  assert.equal(groups.length, 6)
  assert.deepEqual(groups[0].items.map(sub => sub.text), [
    `第一节 ${labels.subgroups.intro.overview}`,
    `第二节 ${labels.subgroups.intro.presets}`,
  ])
  assert.deepEqual(groups[1].items.map(sub => sub.text), [
    `第一节 ${labels.subgroups.usage.platform}`,
    `第二节 ${labels.subgroups.usage.crmSupplyChain}`,
    `第三节 ${labels.subgroups.usage.erpCore}`,
    `第四节 ${labels.subgroups.usage.projectHr}`,
  ])
  assert.deepEqual(groups[1].items[0].items.map(item => item.text), [
    '第一小点 平台与工作台',
  ])
  assert.deepEqual(groups[2].items.map(sub => sub.text), [
    `第一节 ${labels.subgroups.authConsole.authCenter}`,
    `第二节 ${labels.subgroups.authConsole.consoleWorkspace}`,
  ])
  assert.deepEqual(groups[3].items.map(sub => sub.text), [
    `第一节 ${labels.subgroups.harnessTruth.harnessAi}`,
    `第二节 ${labels.subgroups.harnessTruth.platformFacts}`,
    `第三节 ${labels.subgroups.harnessTruth.domainFacts}`,
  ])
  assert.deepEqual(groups[4].items.map(sub => sub.text), [
    `第一节 ${labels.subgroups.erpTopic.fundamentals}`,
    `第二节 ${labels.subgroups.erpTopic.panorama}`,
    `第三节 ${labels.subgroups.erpTopic.coreFinanceOps}`,
  ])
  assert.deepEqual(groups[5].items.map(sub => sub.text), [
    `第一节 ${labels.subgroups.cargoArch.foundationPricing}`,
    `第二节 ${labels.subgroups.cargoArch.approvalFulfillment}`,
    `第三节 ${labels.subgroups.cargoArch.ecosystemGovernance}`,
  ])
  assert.equal(groups[5].items[0].items[0].text, '第一小点 三服务拆分')
  assert.equal(toChineseNumber(14), '十四')
  assert.equal(toChineseNumber(21), '二十一')
  assert.equal(stripLeadingIndex('0. 航空货运全景'), '航空货运全景')
  assert.equal(stripLeadingIndex('112 票证与成本'), '112 票证与成本')
})

test('wiki_published flag publishes explicit high-value operations and design references without publishing legacy entries', () => {
  const explicit = { ...document, id: 'observability', type: 'operations-guide', wiki_published: true }
  const pages = sitePages({ documents: [explicit] })
  assert.equal(pages.length, 4)
  assert.equal(pages[0].section, null)
})

test('Chinese-only design references publish localized entry pages that never masquerade as translations', () => {
  const architecture = { id: 'partner-mdm-architecture', type: 'design', source: 'docs/design/partner-mdm-architecture.md', wiki_published: true, language_scope: 'zh-CN', reason: '中文架构决策' }
  const pages = sitePages({ documents: [architecture] })
  assert.equal(pages.length, 4)
  assert.equal(pages[0].sourceOnly, undefined)
  for (const page of pages.slice(1)) {
    assert.equal(page.sourceOnly, true)
    assert.equal(page.source, architecture.source)
    assert.equal(page.route, `${page.locale}/design/partner-mdm-architecture`)
  }
  assert.equal(pages.some(page => page.source.endsWith('.en.md')), false)
  assert.equal(isReviewPending(architecture, 'en-US', '中文源', {}), false)
})

test('unwritten chapters never become sidebar placeholders and article order remains local to its section', () => {
  const entries = [{ section: 'WIKI-03', order: 2, id: 'b' }, { section: null, id: 'fact' }, { section: 'WIKI-03', order: 1, id: 'a' }]
  const groups = buildWikiSidebar(entries, { chapters: { 'WIKI-03': 'Usage', 'WIKI-13': 'Not written' }, truth: 'Facts' })
  assert.deepEqual(groups.map(group => group.text), ['Usage', 'Facts'])
  assert.deepEqual(groups[0].items.map(item => item.id), ['a', 'b'])
  assert.deepEqual(groups[1].items.map(item => item.id), ['fact'])
})

test('reviewed upstream license links stay local while unlisted files stay repository links', () => {
  const pages = sitePages({ documents: [document] })
  const body = '[license](../reference/upstream/flowable-8.0.0/LICENSE.txt)\n' +
    '[provenance](../reference/upstream/flowable-8.0.0/provenance.json)\n' +
    '[unlisted](../reference/upstream/flowable-8.0.0/private.log)'
  const result = rewriteLinks(body, document.source, pages, 'https://github.com/example/project')
  assert.ok(result.includes('[license](/reference/upstream/flowable-8.0.0/LICENSE.txt)'))
  assert.ok(result.includes('[provenance](/reference/upstream/flowable-8.0.0/provenance.json)'))
  assert.ok(result.includes('[unlisted](https://github.com/example/project/blob/main/docs/reference/upstream/flowable-8.0.0/private.log)'))
})
