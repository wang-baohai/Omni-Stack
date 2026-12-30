#!/usr/bin/env node
/**
 * fact-drift-check.mjs — 源码-文档与全仓版本唯一性事实防漂移检查器（WP-H01-S02）。
 *
 * 直接以 pom.xml、compose.apps.yaml、prometheus.yml、package.json、manifest.yaml
 * 为权威事实源，自动检测文档统计、监控目标与版本号漂移。
 *
 * 用法：
 *   node scripts/fact-drift-check.mjs [--root=<dir>] [--json]
 */
import { createHash } from 'node:crypto';
import { existsSync, readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import YAML from 'yaml';

const defaultRoot = process.env.OMNI_FACT_CHECK_ROOT
  || process.env.WP002_TEST_ROOT
  || resolve(dirname(fileURLToPath(import.meta.url)), '../../..');

const MANAGED_ARTIFACTS = [
  'omni-common-core',
  'omni-common',
  'omni-common-mybatis',
  'omni-common-redis',
  'omni-common-redis-reactive',
  'omni-common-operlog',
  'omni-common-job',
  'omni-common-mqlog',
  'omni-common-workflow',
  'omni-common-service',
  'omni-common-archunit',
  'archunit-junit5',
  'maven-checkstyle-plugin',
  'spotbugs-maven-plugin',
  'jacoco-maven-plugin',
  'springdoc-openapi-starter-webmvc-ui',
  'springdoc-openapi-starter-webmvc-api',
];

/** 计算规范化 LF SHA-256。 */
function lfSha256(content) {
  return createHash('sha256').update(content.replace(/\r\n?/g, '\n'), 'utf8').digest('hex');
}

function readUtf8(root, relPath) {
  const full = resolve(root, relPath);
  return existsSync(full) ? readFileSync(full, 'utf8') : null;
}

/** 解析父 POM 与各子模块 POM 的模块清单及直接依赖关系。 */
function inspectMaven(root, findings) {
  const parentPom = readUtf8(root, 'omni-backend/pom.xml');
  if (!parentPom) return null;

  const modules = [...parentPom.matchAll(/<module>\s*([^<\s]+)\s*<\/module>/g)].map((m) => m[1]);
  const runtimeServices = modules.filter((m) => !m.startsWith('omni-common') && m !== 'omni-db-migrator');
  const commonServiceConsumers = [];
  const mqlogConsumers = [];

  for (const mod of modules) {
    const pomText = readUtf8(root, `omni-backend/${mod}/pom.xml`);
    if (!pomText) {
      findings.push({
        code: 'POM_MODULE_MISSING',
        file: `omni-backend/${mod}/pom.xml`,
        message: `父 POM 声明模块 ${mod}，但子模块 pom.xml 不存在`,
      });
      continue;
    }

    // 检查直接依赖（排除自身 <artifactId> 声明）
    const depsMatch = pomText.match(/<dependencies>([\s\S]*?)<\/dependencies>/);
    const depsXml = depsMatch ? depsMatch[1] : '';
    if (/<artifactId>\s*omni-common-service\s*<\/artifactId>/.test(depsXml)) {
      commonServiceConsumers.push(mod);
    }
    if (/<artifactId>\s*omni-common-mqlog\s*<\/artifactId>/.test(depsXml)) {
      mqlogConsumers.push(mod);
    }

    // 单一版本权威检查：禁止子模块对受管依赖或插件硬编码版本号
    const blockRegex = /<(dependency|plugin)>([\s\S]*?)<\/\1>/g;
    for (const block of pomText.matchAll(blockRegex)) {
      const inner = block[2];
      const artifactMatch = inner.match(/<artifactId>\s*([^<\s]+)\s*<\/artifactId>/);
      const versionMatch = inner.match(/<version>\s*([^<\s]+)\s*<\/version>/);
      if (artifactMatch && versionMatch && MANAGED_ARTIFACTS.includes(artifactMatch[1])) {
        const ver = versionMatch[1];
        if (ver !== '${project.version}') {
          findings.push({
            code: 'POM_VERSION_OVERRIDE',
            file: `omni-backend/${mod}/pom.xml`,
            message: `子模块对父 POM 受管构件 ${artifactMatch[1]} 硬编码版本 ${ver}，违反单一版本权威原则`,
          });
        }
      }
    }
  }

  return {
    modules,
    runtimeServices,
    commonServiceConsumers,
    mqlogConsumers,
  };
}

/** 解析 compose.apps.yaml 的所有后端微服务业务端口与管理端口。 */
function inspectComposeApps(root) {
  const raw = readUtf8(root, 'compose.apps.yaml');
  if (!raw) return null;
  const doc = YAML.parse(raw);
  const services = doc?.services ?? {};
  const backendServices = [];

  for (const [name, cfg] of Object.entries(services)) {
    if (!name.startsWith('omni-') || name === 'omni-frontend' || name === 'omni-db-migrator') continue;
    const ports = Array.isArray(cfg?.ports) ? cfg.ports : [];
    let hostPort = null;
    for (const p of ports) {
      const str = String(p);
      const m = str.match(/:-\s*(\d+)\s*\}:8080$/) || str.match(/(?:^|:)(\d+):8080$/);
      if (m) {
        hostPort = Number(m[1]);
        break;
      }
    }
    const env = cfg?.environment ?? {};
    const mgmtRaw = env.MANAGEMENT_SERVER_PORT ?? env.MANAGEMENT_PORT ?? null;
    const managementPort = mgmtRaw !== null ? Number(String(mgmtRaw).replace(/[^0-9]/g, '')) : null;
    backendServices.push({ name, hostPort, managementPort });
  }

  return backendServices;
}

/** 校验 Prometheus 抓取目标是否完整覆盖 compose.apps.yaml 中的所有后端服务。 */
function inspectPrometheus(root, composeServices, findings) {
  const raw = readUtf8(root, 'observability/prometheus/prometheus.yml');
  if (!raw || !composeServices) return null;

  const doc = YAML.parse(raw);
  const scrapeConfigs = Array.isArray(doc?.scrape_configs) ? doc.scrape_configs : [];
  const platformJob = scrapeConfigs.find((job) => job?.job_name === 'omni-platform');
  const targets = [];
  for (const sc of platformJob?.static_configs ?? []) {
    if (Array.isArray(sc?.targets)) {
      for (const t of sc.targets) targets.push(String(t));
    }
  }
  const targetSet = new Set(targets);

  const expectedTargets = composeServices
    .filter((s) => Number.isInteger(s.managementPort))
    .map((s) => `${s.name}:${s.managementPort}`);

  for (const expected of expectedTargets) {
    if (!targetSet.has(expected)) {
      findings.push({
        code: 'PROMETHEUS_TARGET_MISSING',
        file: 'observability/prometheus/prometheus.yml',
        message: `Prometheus omni-platform 缺少抓取目标 ${expected}（已在 compose.apps.yaml 中定义）`,
      });
    }
  }

  const expectedSet = new Set(expectedTargets);
  for (const actual of targets) {
    if (!expectedSet.has(actual)) {
      findings.push({
        code: 'PROMETHEUS_TARGET_STALE',
        file: 'observability/prometheus/prometheus.yml',
        message: `Prometheus omni-platform 存在未在 compose.apps.yaml 声明的陈旧目标 ${actual}`,
      });
    }
  }

  return { targets, expectedTargets };
}

/** 校验 docs/architecture.md 与实际 POM 依赖统计一致。 */
function inspectArchitectureDoc(root, mavenInfo, findings) {
  const content = readUtf8(root, 'docs/architecture.md');
  if (!content || !mavenInfo) return;

  for (const m of content.matchAll(/omni-common-service\s*的直接依赖覆盖\s*(\d+)\s*个业务服务/g)) {
    const claimed = Number(m[1]);
    if (claimed !== mavenInfo.commonServiceConsumers.length) {
      findings.push({
        code: 'ARCH_COMMON_SERVICE_COUNT_DRIFT',
        file: 'docs/architecture.md',
        message: `文档声明 omni-common-service 直接依赖覆盖 ${claimed} 个业务服务，但实际 POM 统计为 ${mavenInfo.commonServiceConsumers.length} 个`,
      });
    }
  }

  for (const m of content.matchAll(/omni-common-mqlog\s*直接出现在\s*(\d+)\s*个服务的\s*POM/g)) {
    const claimed = Number(m[1]);
    if (claimed !== mavenInfo.mqlogConsumers.length) {
      findings.push({
        code: 'ARCH_MQLOG_COUNT_DRIFT',
        file: 'docs/architecture.md',
        message: `文档声明 omni-common-mqlog 直接出现在 ${claimed} 个服务的 POM，但实际 POM 统计为 ${mavenInfo.mqlogConsumers.length} 个`,
      });
    }
  }
}

/** 校验 docs/observability.md 与 Compose/Prometheus 实际管理端口及目标数一致。 */
function inspectObservabilityDoc(root, composeServices, promInfo, findings) {
  const content = readUtf8(root, 'docs/observability.md');
  if (!content || !composeServices || !promInfo) return;

  const mgmtPorts = composeServices
    .map((s) => s.managementPort)
    .filter((p) => Number.isInteger(p))
    .sort((a, b) => a - b);

  if (mgmtPorts.length > 0) {
    const minPort = mgmtPorts[0];
    const maxPort = mgmtPorts[mgmtPorts.length - 1];
    for (const m of content.matchAll(/按\s*(\d+)\s*个服务分配\s*(\d+)[–-](\d+)/g)) {
      const claimedCount = Number(m[1]);
      const claimedMin = Number(m[2]);
      const claimedMax = Number(m[3]);
      if (claimedCount !== mgmtPorts.length || claimedMin !== minPort || claimedMax !== maxPort) {
        findings.push({
          code: 'OBS_MGMT_PORT_RANGE_DRIFT',
          file: 'docs/observability.md',
          message: `文档声明按 ${claimedCount} 个服务分配 ${claimedMin}–${claimedMax}，实际 compose.apps.yaml 为 ${mgmtPorts.length} 个服务 ${minPort}–${maxPort}`,
        });
      }
    }
  }

  for (const m of content.matchAll(/observability\/prometheus\/prometheus\.yml\s*共\s*(\d+)\s*个应用目标/g)) {
    const claimed = Number(m[1]);
    if (claimed !== promInfo.targets.length) {
      findings.push({
        code: 'OBS_TARGET_COUNT_DRIFT',
        file: 'docs/observability.md',
        message: `文档声明 prometheus.yml 共 ${claimed} 个应用目标，实际为 ${promInfo.targets.length} 个`,
      });
    }
  }
}

/** 校验 AGENTS.md 服务端口表与 compose.apps.yaml 一致。 */
function inspectAgentsPorts(root, composeServices, findings) {
  const content = readUtf8(root, 'AGENTS.md');
  if (!content || !composeServices) return;
  if (!content.includes('### Service Ports')) return;

  for (const svc of composeServices) {
    if (!Number.isInteger(svc.hostPort)) continue;
    const portRegex = new RegExp(`\\|\\s*${svc.hostPort}\\s*\\|`);
    if (!portRegex.test(content)) {
      findings.push({
        code: 'AGENTS_PORT_MISSING',
        file: 'AGENTS.md',
        message: `AGENTS.md Service Ports 缺少服务 ${svc.name} 的宿主端口 ${svc.hostPort}`,
      });
    }
  }
}

/** 校验 CLI 单一版本源、AI 清单路径与 Seed 摘要完整性。 */
function inspectVersionAndManifests(root, findings) {
  const cliPkgRaw = readUtf8(root, 'tools/omni-cli/package.json');
  const svcGenRaw = readUtf8(root, 'tools/omni-cli/src/service-generator.ts');
  if (cliPkgRaw && svcGenRaw) {
    const cliPkg = JSON.parse(cliPkgRaw);
    const verMatch = svcGenRaw.match(/export const GENERATOR_VERSION\s*=\s*'([^']+)'/);
    if (verMatch && cliPkg.version !== verMatch[1]) {
      findings.push({
        code: 'CLI_VERSION_DRIFT',
        file: 'tools/omni-cli/src/service-generator.ts',
        message: `GENERATOR_VERSION (${verMatch[1]}) 与 tools/omni-cli/package.json version (${cliPkg.version}) 不一致`,
      });
    }
  }

  const aiManifestRaw = readUtf8(root, 'ai/manifest.yaml');
  if (aiManifestRaw) {
    const aiManifest = YAML.parse(aiManifestRaw);
    for (const asset of aiManifest?.assets ?? []) {
      if (!asset?.path) continue;
      if (!existsSync(resolve(root, asset.path))) {
        findings.push({
          code: 'AI_ASSET_MISSING',
          file: 'ai/manifest.yaml',
          message: `ai/manifest.yaml 登记的资产路径不存在：${asset.path}`,
        });
      }
    }
  }

  const seedManifestRaw = readUtf8(root, 'database/seed/manifest.yaml');
  if (seedManifestRaw) {
    const seedManifest = YAML.parse(seedManifestRaw);
    for (const src of seedManifest?.sources ?? []) {
      if (!src?.resource || !src?.sha256) continue;
      const content = readUtf8(root, src.resource);
      if (content === null) {
        findings.push({
          code: 'SEED_FILE_MISSING',
          file: 'database/seed/manifest.yaml',
          message: `种子清单引用的 SQL 不存在：${src.resource}`,
        });
        continue;
      }
      const actual = lfSha256(content);
      if (actual !== String(src.sha256).toLowerCase()) {
        findings.push({
          code: 'SEED_DIGEST_DRIFT',
          file: src.resource,
          message: `种子文件 ${src.resource} 的 LF SHA-256 (${actual}) 与 database/seed/manifest.yaml (${src.sha256}) 不一致`,
        });
      }
    }
  }
}

/** 执行全部事实防漂移检查。 */
export function checkFactDrift(root = defaultRoot) {
  const findings = [];
  const mavenInfo = inspectMaven(root, findings);
  const composeServices = inspectComposeApps(root);
  const promInfo = inspectPrometheus(root, composeServices, findings);
  inspectArchitectureDoc(root, mavenInfo, findings);
  inspectObservabilityDoc(root, composeServices, promInfo, findings);
  inspectAgentsPorts(root, composeServices, findings);
  inspectVersionAndManifests(root, findings);

  return {
    ok: findings.length === 0,
    root,
    summary: {
      mavenModules: mavenInfo?.modules.length ?? 0,
      runtimeServices: mavenInfo?.runtimeServices.length ?? 0,
      commonServiceConsumers: mavenInfo?.commonServiceConsumers.length ?? 0,
      mqlogConsumers: mavenInfo?.mqlogConsumers.length ?? 0,
      prometheusTargets: promInfo?.targets.length ?? 0,
      findingCount: findings.length,
    },
    findings,
  };
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const args = process.argv.slice(2);
  const rootArg = args.find((a) => a.startsWith('--root='))?.slice(7);
  const asJson = args.includes('--json');
  const result = checkFactDrift(rootArg ? resolve(rootArg) : defaultRoot);

  if (asJson) {
    console.log(JSON.stringify(result, null, 2));
  } else {
    console.log(
      `fact-drift-check: modules=${result.summary.mavenModules}, runtimeServices=${result.summary.runtimeServices}, `
      + `commonService=${result.summary.commonServiceConsumers}, mqlog=${result.summary.mqlogConsumers}, `
      + `prometheusTargets=${result.summary.prometheusTargets}, findings=${result.summary.findingCount}`,
    );
    for (const f of result.findings) {
      console.error(`  [${f.code}] ${f.file}: ${f.message}`);
    }
  }
  if (!result.ok) process.exitCode = 1;
}
