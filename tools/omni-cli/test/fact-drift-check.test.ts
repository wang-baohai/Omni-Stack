import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { afterEach, describe, it } from 'node:test';
import { findWorkspaceRoot } from '../src/workspace.js';

const workspaceRoot = findWorkspaceRoot(resolve(import.meta.dirname, '..'));
const scriptPath = join(workspaceRoot, 'tools', 'omni-cli', 'scripts', 'fact-drift-check.mjs');

const cleanupDirs: string[] = [];

afterEach(() => {
  while (cleanupDirs.length > 0) {
    const dir = cleanupDirs.pop();
    if (dir) rmSync(dir, { recursive: true, force: true });
  }
});

interface DriftResult {
  exitCode: number;
  json: {
    ok: boolean;
    findings: Array<{ code: string; file: string; message: string }>;
  };
}

function runCheck(root: string): DriftResult {
  try {
    const stdout = execFileSync('node', [scriptPath, `--root=${root}`, '--json'], {
      encoding: 'utf8',
      timeout: 30_000,
    });
    return { exitCode: 0, json: JSON.parse(stdout) };
  } catch (e: unknown) {
    const err = e as { status?: number; stdout?: string };
    return { exitCode: err.status ?? 1, json: JSON.parse(err.stdout ?? '{}') };
  }
}

/** 构造一个零漂移的最小隔离仓库夹具。 */
function createCleanFixture(): string {
  const dir = mkdtempSync(join(tmpdir(), 'omni-fact-drift-'));
  cleanupDirs.push(dir);
  const write = (rel: string, content: string): void => {
    const full = join(dir, ...rel.split('/'));
    mkdirSync(resolve(full, '..'), { recursive: true });
    writeFileSync(full, content, 'utf8');
  };

  const seedSql = 'INSERT INTO sys_permission VALUES (1);\n';
  const seedSha = createHash('sha256').update(seedSql).digest('hex');

  write('omni-backend/pom.xml', `<project><modules>
    <module>omni-common-service</module>
    <module>omni-auth</module>
    <module>omni-crm</module>
  </modules></project>`);
  write('omni-backend/omni-common-service/pom.xml', '<project><dependencies></dependencies></project>');
  write('omni-backend/omni-auth/pom.xml', '<project><dependencies></dependencies></project>');
  write('omni-backend/omni-crm/pom.xml', `<project><dependencies>
    <dependency><groupId>com.omni</groupId><artifactId>omni-common-service</artifactId></dependency>
  </dependencies></project>`);

  write('compose.apps.yaml', `services:
  omni-auth:
    ports:
      - 127.0.0.1:\${OMNI_AUTH_HOST_PORT:-8100}:8080
    environment:
      MANAGEMENT_SERVER_PORT: "19900"
  omni-crm:
    ports:
      - 127.0.0.1:\${OMNI_CRM_HOST_PORT:-8104}:8080
    environment:
      MANAGEMENT_SERVER_PORT: "19904"
`);
  write('observability/prometheus/prometheus.yml', `scrape_configs:
  - job_name: omni-platform
    static_configs:
      - targets:
          - omni-auth:19900
          - omni-crm:19904
`);
  write('docs/architecture.md', 'omni-common-service 的直接依赖覆盖 1 个业务服务。');
  write('docs/observability.md', '按 2 个服务分配 19900–19904，observability/prometheus/prometheus.yml 共 2 个应用目标。');
  write('AGENTS.md', '### Service Ports\n| Auth | 8100 |\n| CRM | 8104 |\n');
  write('tools/omni-cli/package.json', JSON.stringify({ version: '0.6.1' }));
  write('tools/omni-cli/src/service-generator.ts', "export const GENERATOR_VERSION = '0.6.1';\n");
  write('ai/skills/demo/SKILL.md', '---\nname: demo\n---\n');
  write('ai/manifest.yaml', 'version: 1\nassets:\n  - id: demo\n    path: ai/skills/demo/SKILL.md\n');
  write('scripts/sql/seed/auth.sql', seedSql);
  write('database/seed/manifest.yaml', `version: "1.0"\nsources:\n  - id: auth\n    resource: scripts/sql/seed/auth.sql\n    sha256: "${seedSha}"\n`);

  return dir;
}

describe('WP-H01-S02 fact-drift-check', () => {
  it('passes cleanly on synchronized fixture', () => {
    const dir = createCleanFixture();
    const res = runCheck(dir);
    assert.equal(res.exitCode, 0);
    assert.equal(res.json.ok, true);
    assert.equal(res.json.findings.length, 0);
  });

  it('detects Prometheus missing target and observability doc drift', () => {
    const dir = createCleanFixture();
    writeFileSync(join(dir, 'observability/prometheus/prometheus.yml'), `scrape_configs:
  - job_name: omni-platform
    static_configs:
      - targets:
          - omni-auth:19900
`);
    writeFileSync(join(dir, 'docs/observability.md'), '按 1 个服务分配 19900–19900，observability/prometheus/prometheus.yml 共 1 个应用目标。');
    const res = runCheck(dir);
    assert.equal(res.exitCode, 1);
    const codes = new Set(res.json.findings.map((f) => f.code));
    assert.ok(codes.has('PROMETHEUS_TARGET_MISSING'));
    assert.ok(codes.has('OBS_MGMT_PORT_RANGE_DRIFT'));
  });

  it('detects architecture doc dependency count drift and CLI version drift', () => {
    const dir = createCleanFixture();
    writeFileSync(join(dir, 'docs/architecture.md'), 'omni-common-service 的直接依赖覆盖 99 个业务服务。');
    writeFileSync(join(dir, 'tools/omni-cli/package.json'), JSON.stringify({ version: '9.9.9' }));
    const res = runCheck(dir);
    assert.equal(res.exitCode, 1);
    const codes = new Set(res.json.findings.map((f) => f.code));
    assert.ok(codes.has('ARCH_COMMON_SERVICE_COUNT_DRIFT'));
    assert.ok(codes.has('CLI_VERSION_DRIFT'));
  });

  it('detects child POM version override and seed SHA-256 drift', () => {
    const dir = createCleanFixture();
    writeFileSync(
      join(dir, 'omni-backend/omni-crm/pom.xml'),
      `<project><dependencies>
        <dependency><groupId>com.omni</groupId><artifactId>omni-common-service</artifactId><version>2.0.0</version></dependency>
      </dependencies></project>`,
    );
    writeFileSync(join(dir, 'scripts/sql/seed/auth.sql'), 'INSERT INTO sys_permission VALUES (2);\n');
    const res = runCheck(dir);
    assert.equal(res.exitCode, 1);
    const codes = new Set(res.json.findings.map((f) => f.code));
    assert.ok(codes.has('POM_VERSION_OVERRIDE'));
    assert.ok(codes.has('SEED_DIGEST_DRIFT'));
  });

  it('passes with zero findings on real repository after drift remediation', () => {
    const res = runCheck(workspaceRoot);
    assert.equal(res.exitCode, 0, JSON.stringify(res.json.findings, null, 2));
    assert.equal(res.json.ok, true);
  });
});
