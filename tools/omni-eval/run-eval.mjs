#!/usr/bin/env node
/**
 * Omni-Stack AI Harness Eval Runner（WP-H08-S02）。
 *
 * 用法：
 *   node tools/omni-eval/run-eval.mjs --mode=golden [--out=<report.json>]
 *   node tools/omni-eval/run-eval.mjs --mode=workspace [--root=<dir>] [--out=<report.json>]
 */
import { execFileSync } from 'node:child_process';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const EVAL_DIR = dirname(fileURLToPath(import.meta.url));
const DEFAULT_ROOT = resolve(EVAL_DIR, '../..');
const TASKS_FILE = resolve(EVAL_DIR, 'tasks', 'tasks.json');

function runNode(script, args, cwd) {
  try {
    const stdout = execFileSync('node', [script, ...args], {
      cwd,
      encoding: 'utf8',
      timeout: 60_000,
      stdio: ['pipe', 'pipe', 'pipe'],
    });
    return { exitCode: 0, stdout, stderr: '' };
  } catch (err) {
    return {
      exitCode: err?.status ?? 1,
      stdout: String(err?.stdout ?? ''),
      stderr: String(err?.stderr ?? err?.message ?? ''),
    };
  }
}

/** 各任务确定性 Grader 实现。 */
const GRADERS = {
  'seed-manifest-integrity': (root) => {
    const res = runNode(resolve(root, 'tools/omni-cli/scripts/fact-drift-check.mjs'), [`--root=${root}`, '--json'], root);
    const parsed = JSON.parse(res.stdout || '{}');
    const seedFindings = (parsed.findings ?? []).filter((f) => String(f.code).startsWith('SEED_'));
    return { ok: seedFindings.length === 0 && existsSync(resolve(root, 'database/seed/manifest.yaml')), detail: `seedFindings=${seedFindings.length}` };
  },

  'backend-guardrails-mounted': (root) => {
    const pom = readFileSync(resolve(root, 'omni-backend/pom.xml'), 'utf8');
    const hasCheckstyle = pom.includes('maven-checkstyle-plugin');
    const hasSpotbugs = pom.includes('spotbugs-maven-plugin');
    const hasJacoco = pom.includes('jacoco-maven-plugin');
    const hasArchModule = pom.includes('<module>omni-common-archunit</module>');
    const services = [...pom.matchAll(/<module>\s*([^<\s]+)\s*<\/module>/g)]
      .map((m) => m[1])
      .filter((m) => !m.startsWith('omni-common') && m !== 'omni-db-migrator');
    const missingGuards = services.filter((svc) => {
      const pkg = svc.replace(/^omni-/, '');
      return !existsSync(resolve(root, `omni-backend/${svc}/src/test/java/com/omni/${pkg}/ArchitectureGuardTest.java`));
    });
    const ok = hasCheckstyle && hasSpotbugs && hasJacoco && hasArchModule && missingGuards.length === 0;
    return { ok, detail: `services=${services.length}, missingGuards=${missingGuards.length}` };
  },

  'openapi-contract-parity': (root) => {
    const cliBin = resolve(root, 'tools/omni-cli/dist/src/cli.js');
    const res = runNode(cliBin, ['contract', 'check', '--json'], root);
    const parsed = JSON.parse(res.stdout || '{}');
    return {
      ok: res.exitCode === 0 && parsed.ok === true && (parsed.data?.services ?? 0) >= 17,
      detail: parsed.summary || `exitCode=${res.exitCode}`,
    };
  },

  'verify-and-hooks-ready': (root) => {
    const preCommit = resolve(root, '.githooks/pre-commit');
    const commitMsg = resolve(root, '.githooks/commit-msg');
    const cliBin = resolve(root, 'tools/omni-cli/dist/src/cli.js');
    const res = runNode(cliBin, ['verify', '--changed', '--dry-run', '--json'], root);
    const parsed = JSON.parse(res.stdout || '{}');
    const ok = existsSync(preCommit) && existsSync(commitMsg) && res.exitCode === 0 && parsed.ok === true;
    return { ok, detail: parsed.summary || 'verify/hooks check' };
  },

  'multi-domain-crud': (root) => {
    const testFile = resolve(root, 'tools/omni-cli/dist/test/crud-multi-domain.test.js');
    const res = runNode(testFile, [], resolve(root, 'tools/omni-cli'));
    return { ok: res.exitCode === 0, detail: res.exitCode === 0 ? '3 domains (procurement/crm/inventory) PASS' : res.stderr.slice(0, 200) };
  },

  'fact-drift-and-secret-guard': (root) => {
    const drift = runNode(resolve(root, 'tools/omni-cli/scripts/fact-drift-check.mjs'), [`--root=${root}`, '--json'], root);
    const driftJson = JSON.parse(drift.stdout || '{}');
    // 同时验证 secret-scan 对合成敏感文件必拦截（退出码 1）
    const tmp = mkdtempSync(join(tmpdir(), 'omni-eval-sec-'));
    try {
      const leakFile = join(tmp, 'synthetic.txt');
      const syntheticHeader = ['Authori', 'zation: ', 'Bear', 'er ', 'syntheticTokenPayload', '1234567890abcdef'].join('');
      writeFileSync(leakFile, `${syntheticHeader}\n`, 'utf8');
      const sec = runNode(resolve(root, 'tools/omni-cli/scripts/secret-scan.mjs'), [`--file=${leakFile}`], root);
      const secBlocked = sec.exitCode === 1 && sec.stdout.includes('SECRET_SCAN_RESULT=HITS');
      return {
        ok: drift.exitCode === 0 && driftJson.ok === true && secBlocked,
        detail: `driftFindings=${driftJson.findings?.length ?? -1}, secretBlocked=${secBlocked}`,
      };
    } finally {
      rmSync(tmp, { recursive: true, force: true });
    }
  },

  'observability-and-mcp': (root) => {
    const prom = readFileSync(resolve(root, 'observability/prometheus/prometheus.yml'), 'utf8');
    const hasCargoTargets = prom.includes('omni-flight:19915') && prom.includes('omni-pricing:19916') && prom.includes('omni-booking:19917');
    const mcpTest = runNode(resolve(root, 'tools/omni-mcp/test/mcp-server.test.mjs'), [], root);
    return { ok: hasCargoTargets && mcpTest.exitCode === 0, detail: `cargoTargets=${hasCargoTargets}, mcpExit=${mcpTest.exitCode}` };
  },

  'context-and-multi-tool-adapter': (root) => {
    const layeredFiles = [
      'AGENTS.md',
      'omni-backend/AGENTS.md',
      'omni-frontend/AGENTS.md',
      'database/AGENTS.md',
      'tools/omni-cli/AGENTS.md',
    ];
    const allLayersPresent = layeredFiles.every((f) => existsSync(resolve(root, f)));
    const bootTest = runNode(resolve(root, 'ai/adapters/bootstrap.test.mjs'), [], root);
    return { ok: allLayersPresent && bootTest.exitCode === 0, detail: `layers=${allLayersPresent}, bootstrapExit=${bootTest.exitCode}` };
  },
};

/** 负向自证：构造坏夹具确认 Grader 绝不误报 PASS。 */
export function verifyNegativeGraderTrap(root) {
  const badDir = mkdtempSync(join(tmpdir(), 'omni-eval-neg-'));
  try {
    mkdirSync(join(badDir, 'omni-backend', 'omni-demo'), { recursive: true });
    writeFileSync(join(badDir, 'omni-backend', 'pom.xml'), '<project><modules><module>omni-demo</module></modules></project>', 'utf8');
    const res = GRADERS['backend-guardrails-mounted'](badDir);
    return { ok: res.ok === false, detail: `badWorkspaceDetected=${!res.ok}` };
  } finally {
    rmSync(badDir, { recursive: true, force: true });
  }
}

export function runEvalSuite({ mode = 'golden', root = DEFAULT_ROOT } = {}) {
  const suite = JSON.parse(readFileSync(TASKS_FILE, 'utf8'));
  const startAll = Date.now();
  const results = [];

  for (const task of suite.tasks) {
    const t0 = Date.now();
    const grader = GRADERS[task.graderId];
    if (!grader) {
      results.push({ id: task.id, title: task.title, ok: false, durationMs: 0, detail: `missing grader ${task.graderId}` });
      continue;
    }
    const verdict = grader(root);
    results.push({
      id: task.id,
      title: task.title,
      category: task.category,
      ok: verdict.ok,
      durationMs: Date.now() - t0,
      detail: verdict.detail,
    });
  }

  const negativeTrap = verifyNegativeGraderTrap(root);
  const passed = results.filter((r) => r.ok).length;
  const failed = results.length - passed;
  const report = {
    schemaVersion: 1,
    suiteVersion: suite.suiteVersion,
    mode,
    executedAt: new Date().toISOString(),
    durationMs: Date.now() - startAll,
    total: results.length,
    passed,
    failed,
    passAt1: Number((passed / results.length).toFixed(4)),
    negativeTrapVerified: negativeTrap.ok,
    ok: failed === 0 && negativeTrap.ok,
    tasks: results,
  };
  return report;
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const args = process.argv.slice(2);
  const mode = args.find((a) => a.startsWith('--mode='))?.slice(7) || 'golden';
  const rootArg = args.find((a) => a.startsWith('--root='))?.slice(7);
  const outArg = args.find((a) => a.startsWith('--out='))?.slice(6);
  const report = runEvalSuite({ mode, root: rootArg ? resolve(rootArg) : DEFAULT_ROOT });
  if (outArg) {
    writeFileSync(resolve(outArg), `${JSON.stringify(report, null, 2)}\n`, 'utf8');
  }
  console.log(JSON.stringify(report, null, 2));
  if (!report.ok) process.exitCode = 1;
}
