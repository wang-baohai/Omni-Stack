import { execFileSync, spawnSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { CliError } from './errors.js';

export type VerifyScope = 'all' | 'backend' | 'frontend' | 'docs' | 'seed' | 'cli' | 'contract';

export interface VerifyOptions {
  changed?: boolean;
  base?: string;
  files?: string[];
  scope?: VerifyScope;
  dryRun?: boolean;
}

export interface VerifyStepPlan {
  id: string;
  scope: VerifyScope;
  description: string;
  command: string;
  args: string[];
  affectedModules?: string[];
}

export interface VerifyPlan {
  workspaceRoot: string;
  changedFiles: string[];
  scope: VerifyScope;
  steps: VerifyStepPlan[];
}

export interface VerifyStepResult {
  id: string;
  scope: VerifyScope;
  ok: boolean;
  exitCode: number;
  durationMs: number;
  detail: string;
}

export interface VerifyRunResult {
  ok: boolean;
  plan: VerifyPlan;
  results: VerifyStepResult[];
}

/** 读取父 POM 与直接子模块依赖图，用于将 omni-common-* 改动传递到受影响服务。 */
function loadBackendModuleGraph(workspaceRoot: string): {
  modules: string[];
  reverseDeps: Map<string, Set<string>>;
} {
  const pomPath = resolve(workspaceRoot, 'omni-backend', 'pom.xml');
  if (!existsSync(pomPath)) return { modules: [], reverseDeps: new Map() };
  const parentPom = readFileSync(pomPath, 'utf8');
  const modules = [...parentPom.matchAll(/<module>\s*([^<\s]+)\s*<\/module>/g)].map((m) => m[1]!).filter(Boolean);
  const reverseDeps = new Map<string, Set<string>>();
  for (const mod of modules) reverseDeps.set(mod, new Set());

  for (const mod of modules) {
    const childPomPath = resolve(workspaceRoot, 'omni-backend', mod, 'pom.xml');
    if (!existsSync(childPomPath)) continue;
    const childPom = readFileSync(childPomPath, 'utf8');
    const depsBlock = childPom.match(/<dependencies>([\s\S]*?)<\/dependencies>/)?.[1] ?? '';
    for (const target of modules) {
      if (target === mod) continue;
      if (new RegExp(`<artifactId>\\s*${target}\\s*</artifactId>`).test(depsBlock)) {
        reverseDeps.get(target)?.add(mod);
      }
    }
  }
  return { modules, reverseDeps };
}

/** 收集当前工作区已变更与未跟踪文件路径（相对仓库根，统一正斜杠）。 */
export function detectChangedFiles(workspaceRoot: string, baseRef?: string): string[] {
  const files = new Set<string>();
  const runGit = (args: string[]): string => {
    try {
      return execFileSync('git', args, {
        cwd: workspaceRoot,
        encoding: 'utf8',
        stdio: ['pipe', 'pipe', 'pipe'],
      });
    } catch {
      return '';
    }
  };

  if (baseRef) {
    for (const line of runGit(['diff', '--name-only', `${baseRef}...HEAD`]).split(/\r?\n/)) {
      if (line.trim()) files.add(line.trim().replaceAll('\\', '/'));
    }
  }
  for (const line of runGit(['diff', '--name-only']).split(/\r?\n/)) {
    if (line.trim()) files.add(line.trim().replaceAll('\\', '/'));
  }
  for (const line of runGit(['diff', '--cached', '--name-only']).split(/\r?\n/)) {
    if (line.trim()) files.add(line.trim().replaceAll('\\', '/'));
  }
  for (const line of runGit(['ls-files', '--others', '--exclude-standard']).split(/\r?\n/)) {
    if (line.trim()) files.add(line.trim().replaceAll('\\', '/'));
  }
  return [...files].sort();
}

/** 计算给定变更文件的最小验证计划（全部路由至本机 Docker 工具容器）。 */
export function planVerification(workspaceRoot: string, options: VerifyOptions = {}): VerifyPlan {
  const root = resolve(workspaceRoot);
  const scope: VerifyScope = options.scope ?? 'all';
  const changedFiles = options.files !== undefined
    ? options.files.map((f) => f.replaceAll('\\', '/'))
    : options.changed !== false
      ? detectChangedFiles(root, options.base)
      : [];

  const steps: VerifyStepPlan[] = [];
  const wants = (target: VerifyScope): boolean => scope === 'all' || scope === target;

  // 1. 后端模块影响面路由
  if (wants('backend')) {
    const { modules, reverseDeps } = loadBackendModuleGraph(root);
    const backendFiles = changedFiles.filter((f) => f.startsWith('omni-backend/'));
    if (scope === 'backend' && backendFiles.length === 0 && options.changed === false) {
      steps.push({
        id: 'backend-reactor',
        scope: 'backend',
        description: 'Docker backend 全量 Reactor 构建、单测与护栏检查',
        command: 'docker',
        args: ['compose', '-p', 'omni-stack-tools', '-f', 'compose.tools.yaml', 'run', '--rm', 'backend', './mvnw', 'clean', 'install'],
        affectedModules: modules,
      });
    } else if (backendFiles.length > 0) {
      const touchesRoot = backendFiles.some(
        (f) => f === 'omni-backend/pom.xml' || f.startsWith('omni-backend/config/'),
      );
      if (touchesRoot) {
        steps.push({
          id: 'backend-reactor',
          scope: 'backend',
          description: '父 POM 或静态护栏配置变更：执行全量后端 Reactor 验证',
          command: 'docker',
          args: ['compose', '-p', 'omni-stack-tools', '-f', 'compose.tools.yaml', 'run', '--rm', 'backend', './mvnw', 'clean', 'install'],
          affectedModules: modules,
        });
      } else {
        const directModules = new Set<string>();
        for (const f of backendFiles) {
          const mod = f.split('/')[1];
          if (mod && modules.includes(mod)) directModules.add(mod);
        }
        const impacted = new Set<string>(directModules);
        for (const mod of directModules) {
          if (mod.startsWith('omni-common')) {
            for (const dep of reverseDeps.get(mod) ?? []) impacted.add(dep);
          }
        }
        const sorted = [...impacted].sort();
        if (sorted.length > 0) {
          steps.push({
            id: 'backend-incremental',
            scope: 'backend',
            description: `后端增量验证（${sorted.length} 个受影响模块：${sorted.join(', ')}）`,
            command: 'docker',
            args: [
              'compose', '-p', 'omni-stack-tools', '-f', 'compose.tools.yaml',
              'run', '--rm', 'backend',
              './mvnw', '-pl', sorted.join(','), '-am', 'test', 'checkstyle:check', 'spotbugs:check',
            ],
            affectedModules: sorted,
          });
        }
      }
    }
  }

  // 2. 前端影响面路由
  if (wants('frontend')) {
    const frontendChanged = changedFiles.some((f) => f.startsWith('omni-frontend/'));
    if (frontendChanged || (scope === 'frontend' && options.changed === false)) {
      steps.push({
        id: 'frontend-quality',
        scope: 'frontend',
        description: 'Docker frontend 零债务 Lint、TypeScript 构建与单元测试',
        command: 'docker',
        args: [
          'compose', '-p', 'omni-stack-tools', '-f', 'compose.tools.yaml',
          'run', '--rm', 'frontend',
          'sh', '-c', 'npm run lint && npm run build && npm run test:unit',
        ],
      });
    }
  }

  // 3. Seed 与数据库事实门禁
  if (wants('seed')) {
    const seedOrDbChanged = changedFiles.some(
      (f) => f.startsWith('scripts/sql/seed/') || f.startsWith('database/'),
    );
    if (seedOrDbChanged || (scope === 'seed' && options.changed === false)) {
      steps.push({
        id: 'seed-and-fact-check',
        scope: 'seed',
        description: '校验 database/seed/manifest.yaml 摘要与平台事实一致性',
        command: 'docker',
        args: [
          'compose', '-p', 'omni-stack-tools', '-f', 'compose.tools.yaml',
          'run', '--rm', 'cli', 'node', 'scripts/fact-drift-check.mjs',
        ],
      });
    }
  }

  // 4. CLI / Scaffold / MCP / Eval 影响面路由
  if (wants('cli')) {
    const cliChanged = changedFiles.some(
      (f) => f.startsWith('tools/omni-cli/') || f.startsWith('scaffold/') || f.startsWith('ai/'),
    );
    if (cliChanged || (scope === 'cli' && options.changed === false)) {
      steps.push({
        id: 'cli-unit-tests',
        scope: 'cli',
        description: 'Docker cli 编译、契约单测与预设/适配器测试',
        command: 'docker',
        args: [
          'compose', '-p', 'omni-stack-tools', '-f', 'compose.tools.yaml',
          'run', '--rm', 'cli', 'npm', 'test',
        ],
      });
    }
  }

  // 5. OpenAPI 契约漂移检查（当契约清单存在且涉及后端控制器/DTO 或前端 API）
  if (wants('contract')) {
    const hasContractManifest = existsSync(resolve(root, 'contracts', 'openapi', 'manifest.yaml'));
    const contractRelevant = changedFiles.some(
      (f) => f.startsWith('contracts/openapi/')
        || f.includes('/controller/')
        || f.includes('/dto/')
        || f.startsWith('omni-frontend/src/api/'),
    );
    if (hasContractManifest && (contractRelevant || (scope === 'contract' && options.changed === false))) {
      steps.push({
        id: 'contract-drift-check',
        scope: 'contract',
        description: '校验 OpenAPI 3.0 快照与前端 API 契约一致性',
        command: 'docker',
        args: [
          'compose', '-p', 'omni-stack-tools', '-f', 'compose.tools.yaml',
          'run', '--rm', 'cli', 'npm', 'run', 'dev', '--', 'contract', 'check',
        ],
      });
    }
  }

  // 6. 文档、观测与事实一致性
  if (wants('docs')) {
    const docsChanged = changedFiles.some(
      (f) => f.startsWith('docs/')
        || f.startsWith('ai/')
        || f.startsWith('observability/')
        || f.startsWith('compose')
        || f === 'AGENTS.md'
        || /^README(\.[A-Za-z]{2})?\.md$/.test(f),
    );
    if (docsChanged || (scope === 'docs' && options.changed === false)) {
      steps.push({
        id: 'docs-and-drift',
        scope: 'docs',
        description: 'Docker cli 链接、事实防漂移与文档质量检查',
        command: 'docker',
        args: [
          'compose', '-p', 'omni-stack-tools', '-f', 'compose.tools.yaml',
          'run', '--rm', 'cli',
          'sh', '-c', 'node scripts/docs-quality.mjs --scope=links && node scripts/fact-drift-check.mjs',
        ],
      });
    }
  }

  // 7. 兜底安全扫描（始终在存在变更或全量范围时执行）
  if (changedFiles.length > 0 || scope === 'all') {
    steps.push({
      id: 'secret-scan',
      scope: 'cli',
      description: '执行 fail-closed 敏感信息扫描（git 暂存区）',
      command: 'docker',
      args: [
        'compose', '-p', 'omni-stack-tools', '-f', 'compose.tools.yaml',
        'run', '--rm', 'cli', 'node', 'scripts/secret-scan.mjs', '--staged',
      ],
    });
  }

  return { workspaceRoot: root, changedFiles, scope, steps };
}

/** 执行增量验证计划；dryRun=true 时仅返回计划不触发容器执行。 */
export function runVerification(workspaceRoot: string, options: VerifyOptions = {}): VerifyRunResult {
  const plan = planVerification(workspaceRoot, options);
  if (options.dryRun) {
    return { ok: true, plan, results: [] };
  }
  const results: VerifyStepResult[] = [];
  let allOk = true;
  for (const step of plan.steps) {
    const start = Date.now();
    const res = spawnSync(step.command, step.args, {
      cwd: plan.workspaceRoot,
      encoding: 'utf8',
      stdio: 'pipe',
    });
    const durationMs = Date.now() - start;
    const exitCode = res.status ?? 1;
    const ok = exitCode === 0;
    if (!ok) allOk = false;
    const snippet = `${res.stdout ?? ''}\n${res.stderr ?? ''}`.trim().slice(-400);
    results.push({
      id: step.id,
      scope: step.scope,
      ok,
      exitCode,
      durationMs,
      detail: ok ? 'PASS' : snippet || `exit code ${exitCode}`,
    });
    if (!ok) break;
  }
  return { ok: allOk, plan, results };
}

/** 校验用户传入的 --scope 参数合法性。 */
export function parseVerifyScope(raw?: string): VerifyScope {
  if (!raw) return 'all';
  const valid: VerifyScope[] = ['all', 'backend', 'frontend', 'docs', 'seed', 'cli', 'contract'];
  if (!valid.includes(raw as VerifyScope)) {
    throw new CliError(`不支持的 --scope: ${raw}，可选值：${valid.join(', ')}`);
  }
  return raw as VerifyScope;
}
