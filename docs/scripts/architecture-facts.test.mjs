import assert from 'node:assert/strict'
import { existsSync, globSync, readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { test } from 'node:test'
import { fileURLToPath } from 'node:url'
import YAML from 'yaml'

const root = resolve(dirname(fileURLToPath(import.meta.url)), '../..')
const read = (path) => readFileSync(resolve(root, path), 'utf8').replace(/\r\n?/g, '\n')
const cells = (line) => line.split('|').slice(1, -1).map((cell) => cell.trim().replace(/^`|`$/g, ''))

test('architecture module map follows Maven modules, backend ports, databases and Outbox includes', () => {
  const architecture = read('docs/architecture.md')
  const modules = [...read('omni-backend/pom.xml').matchAll(/<module>([^<]+)<\/module>/g)].map((match) => match[1])
  assert.equal(modules.length, 29, '父 POM 子模块数量变化时必须同步架构与 AGENTS')
  assert.ok(architecture.includes('父 reactor 含 29 个子模块'))
  const backend = modules.filter((name) => name !== 'omni-db-migrator' && !/^omni-common(?:-|$)/.test(name))
  assert.equal(backend.length, 18)
  const rows = architecture.split('\n').filter((line) => /^\| `?omni-[a-z-]+`? \| 81\d\d \|/.test(line)).map(cells)
  assert.deepEqual(rows.map((row) => row[0]).sort(), backend.sort(), '架构服务表必须与父 POM 的常驻服务一致')
  for (const name of backend) {
    const port = read(`omni-backend/${name}/src/main/resources/application.yml`).match(/^server:\s*\n\s+port: (\d+)/m)?.[1]
    assert.ok(port, `${name}: 未找到服务端口`)
    assert.equal(rows.find((row) => row[0] === name)?.[1], port, `${name}: 架构端口与 application.yml 不一致`)
  }
  const agents = read('AGENTS.md')
  for (const [name, port] of rows) {
    const label = name === 'omni-crm' ? 'CRM' : name === 'omni-srm' ? 'SRM' : name === 'omni-hr' ? 'HR' : name.slice(5).replace(/^./, (c) => c.toUpperCase())
    assert.match(agents, new RegExp(`^\\| ${label}\\s*\\| ${port}\\s*\\|$`, 'm'), `AGENTS 服务端口表缺少 ${name} 或端口过时`)
  }
  const catalog = read('omni-backend/omni-db-migrator/src/main/java/com/omni/dbmigrator/migration/MigrationTargetCatalog.java')
  const targets = [...catalog.matchAll(/target\("([^"]+)", "([^"]+)", (true|false)\)/g)].map((match) => ({ id: match[1], database: match[2], vendor: match[3] === 'true' }))
  assert.equal(targets.length, 19)
  assert.equal(targets.filter((target) => !target.vendor).length, 17)
  for (const target of targets) {
    assert.match(architecture, new RegExp(`^\\| ${target.id} \\| ${target.database} \\|`, 'm'), `架构数据库表缺少 ${target.id}/${target.database}`)
  }
  const outbox = []
  for (const target of targets.filter((entry) => !entry.vendor && !['nacos', 'xxl-job'].includes(entry.id))) {
    const path = `database/changelog/${target.id}/db.changelog-${target.id}.yaml`
    if (read(path).includes('common/db.changelog-common-mq.yaml')) outbox.push(target.id)
  }
  assert.equal(outbox.length, 14, 'Outbox 直接接入服务数量变化时必须核对架构事实')
  assert.ok(architecture.includes(`为 ${outbox.join('、')}（14 个）`), '架构中的实际 Outbox 业务库清单与迁移引用不一致')
})

test('gateway route count and exact whitelist match configuration and documentation', () => {
  const gateway = YAML.parse(read('omni-backend/omni-gateway/src/main/resources/application.yml'))
  const webflux = gateway.spring.cloud.gateway.server.webflux
  assert.equal(webflux.discovery.locator.enabled, false)
  const routes = webflux.routes
  assert.equal(routes.length, 32, 'Gateway 路由数量变化时必须同步 API 契约')
  assert.equal(routes.filter((route) => route.uri === 'no://op').length, 12)
  const contract = read('docs/api-contract.md')
  assert.ok(contract.includes(`有 ${routes.length} 个显式路由`))
  for (const route of routes) {
    const row = contract.split('\n').find((line) => line.startsWith(`| \`${route.id}\` |`) || line.startsWith(`| ${route.id} |`))
    assert.ok(row, `API 契约缺少 Gateway 路由 ${route.id}`)
    const [, path, target] = cells(row)
    assert.equal(path, route.predicates[0].replace(/^Path=/, ''), `${route.id}: 路径与配置不一致`)
    assert.equal(target, route.uri, `${route.id}: 上游目标与配置不一致`)
  }
  const source = read('omni-backend/omni-gateway/src/main/java/com/omni/gateway/filter/AuthFilter.java')
  const list = (name) => [...source.match(new RegExp(`${name} = List\\.of\\(([\\s\\S]*?)\\);`))?.[1].matchAll(/"([^"]+)"/g) || []].map((match) => match[1])
  const exact = list('PUBLIC_EXACT_PATHS')
  const prefix = list('PUBLIC_PREFIX_PATHS')
  assert.equal(exact.length, 7)
  const whitelist = contract.split('### 5.3 AuthFilter 白名单路径')[1]?.split(/(?:\*\*)?租户头兜底(?:\*\*)?/)[0] || ''
  const documentedExact = whitelist.match(/精确匹配：([^\n]+)/)?.[1] || ''
  const documentedPrefix = whitelist.match(/前缀匹配：([^\n]+)/)?.[1] || ''
  const extractPaths = (text) => {
    const backticked = [...text.split('。')[0].matchAll(/`([^`]+)`/g)].map((match) => match[1])
    if (backticked.length > 0) return backticked
    return [...text.split('。')[0].matchAll(/\/[A-Za-z0-9_./*-]+/g)].map((match) => match[0])
  }
  assert.deepEqual(extractPaths(documentedExact), exact, 'AuthFilter 精确白名单漂移')
  assert.deepEqual(extractPaths(documentedPrefix), prefix, 'AuthFilter 前缀白名单漂移')
})

test('architecture document and frontend patterns follow actual stores and five domain groupings', () => {
  const actualStores = globSync('src/stores/*.ts', { cwd: resolve(root, 'omni-frontend') }).map((path) => path.replace('src/stores/', '').replace(/\.ts$/, '')).sort()
  const architecture = read('docs/architecture.md')
  const frontend = read('docs/frontend-patterns.md')
  const documentedStores = [...frontend.split('\n').filter((line) => line.startsWith('| [') && line.includes('../omni-frontend/src/stores/')).map((line) => line.match(/src\/stores\/([^.)]+)/)?.[1])].sort()
  assert.deepEqual(documentedStores, actualStores, 'Store 新增或删除必须同步前端事实文档')
  assert.equal(actualStores.length, 5)
  const storeSection = architecture.split('## 5. 依赖关系图')[0]
  assert.ok(storeSection.includes(`${actualStores.length} 个 setup store`) || storeSection.includes(`${actualStores.length} 个 Pinia store`), '架构必须声明当前 store 数量')
  for (const store of actualStores) assert.ok(frontend.includes(`../omni-frontend/src/stores/${store}.ts`), `前端事实缺少 store ${store}`)
  const domains = read('omni-frontend/src/utils/workspace-domains.ts')
  const actualDomains = [...domains.matchAll(/id: '([a-z-]+)',[\s\S]*?moduleCodes: \[([^\]]*)\]/g)].map((match) => ({ id: match[1], modules: [...match[2].matchAll(/'([^']+)'/g)].map((code) => code[1]) }))
  assert.deepEqual(actualDomains.map((domain) => domain.id), ['finance-tax', 'supply-sales', 'cargo-ops', 'mfg-project', 'hr-org', 'platform-gov', 'other'])
  const summary = actualDomains.filter((domain) => domain.modules.length > 0).map((domain) => `${domain.id} [${domain.modules.join(', ')}]`).join(' / ')
  assert.ok(frontend.includes(summary), `前端事实的六域模块映射与 workspace-domains.ts 不一致，实际为：${summary}`)
})

test('source index covers every backend application entry and active platform documentation is present', () => {
  const sourceMap = read('docs/reference/source-map.md')
  for (const path of globSync('omni-backend/*/src/main/java/com/omni/*/*Application.java', { cwd: root })) {
    assert.ok(sourceMap.includes(`../../${path}`), `源码索引缺少应用入口 ${path}`)
  }
  for (const id of ['partner-mdm-architecture', 'mdm-governance', 'workspace-ia']) {
    const manifest = YAML.parse(read('docs/docs-manifest.yaml'))
    const entry = manifest.documents.find((document) => document.id === id)
    assert.ok(entry, `核心设计基线 ${id} 未纳入清单`)
    assert.equal(entry.wiki_published, true)
    assert.equal(entry.language_scope, 'zh-CN')
    assert.ok(entry.reason?.trim(), `${id}: 中文范围必须说明理由`)
    assert.equal(existsSync(resolve(root, entry.source)), true)
  }
})
