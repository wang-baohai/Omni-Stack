#!/usr/bin/env node
import { Command } from 'commander';
import { isAbsolute, resolve } from 'node:path';
import { loadCatalog, validateCatalogResources } from './catalog.js';
import { doctorExitCode, runDoctor } from './doctor.js';
import {
  planDevelopmentSelection,
  showDevelopmentStatus,
  showModuleLogs,
  startDevelopmentSelection,
  stopDevelopmentEnvironment,
  testModuleDependencies,
} from './development.js';
import { CliError } from './errors.js';
import { checkContracts, exportOpenApiContracts, generateFrontendContractTypes } from './contract.js';
import { checkHooks, installHooks } from './hooks.js';
import { formatCliJson } from './json-output.js';
import { renderCrudGeneration, validateExistingCrud } from './crud-generator.js';
import { parseVerifyScope, planVerification, runVerification } from './verify.js';
import { loadCrudSpec } from './crud-spec.js';
import { listPresetIds, resolvePreset } from './presets.js';
import { applyPresetGeneration, planPresetGeneration, validateGeneratedPreset } from './preset-generator.js';
import {
  applyServiceGeneration,
  GENERATOR_VERSION,
  planServiceGeneration,
  validateGeneratedService,
} from './service-generator.js';
import { renderServiceIntegration } from './service-integration-renderer.js';
import { applyRenderedIntegration } from './service-integration-transaction.js';
import type { CreateServiceOptions } from './types.js';
import { findWorkspaceRoot } from './workspace.js';

const program = new Command();
program.name('omni').description('Omni-Stack 项目脚手架 CLI').version(GENERATOR_VERSION);
program.option('--root <directory>', '工作区根目录');

const catalog = program.command('catalog').description('模块清单命令');
catalog.command('validate')
  .description('校验模块清单')
  .option('--json', '输出结构化 JSON 结果')
  .action((commandOptions: { json?: boolean }) => {
    const start = Date.now();
    const root = workspaceRoot();
    const value = loadCatalog(root);
    validateCatalogResources(root, value);
    const summary = `catalog valid: version=${value.version}, modules=${value.modules.length}`;
    if (commandOptions.json) {
      console.log(formatCliJson('catalog validate', true, summary, {
        durationMs: Date.now() - start,
        data: { version: value.version, modules: value.modules.length },
      }));
      return;
    }
    console.log(summary);
  });

const preset = program.command('preset').description('项目裁剪预设命令');
preset.command('list')
  .description('列出预设')
  .option('--json', '输出结构化 JSON 结果')
  .action((commandOptions: { json?: boolean }) => {
    const start = Date.now();
    const ids = listPresetIds(workspaceRoot());
    if (commandOptions.json) {
      console.log(formatCliJson('preset list', true, `presets=${ids.length}`, {
        durationMs: Date.now() - start,
        data: { presets: ids },
      }));
      return;
    }
    ids.forEach((id) => console.log(id));
  });
preset.command('validate <preset-or-file>').description('校验正式预设或自定义 YAML 及依赖闭包')
  .option('--output <directory>', '同时校验已生成的预设工程')
  .action((presetId: string, commandOptions: { output?: string }) => {
  const root = workspaceRoot();
  const moduleCatalog = loadCatalog(root);
  validateCatalogResources(root, moduleCatalog);
  const resolved = resolvePreset(root, moduleCatalog, presetId);
  if (commandOptions.output) {
    const lock = validateGeneratedPreset(resolveOutput(root, commandOptions.output), resolved.preset.id);
    console.log(`generated preset valid: ${lock.preset.id}@${lock.preset.version}, modules=${lock.modules.length}`);
  }
  console.log(`preset valid: ${resolved.preset.id}, modules=${resolved.resolvedModules.join(',')}`);
});
preset.command('explain <preset-or-file>').description('解释正式预设或自定义 YAML').action((presetId: string) => {
  const root = workspaceRoot();
  const resolved = resolvePreset(root, loadCatalog(root), presetId);
  console.log(`${resolved.preset.displayName} (${resolved.preset.id}@${resolved.preset.version})`);
  console.log(resolved.preset.description);
  console.log(`explicit: ${resolved.explicitModules.join(', ')}`);
  console.log(`resolved: ${resolved.resolvedModules.join(', ')}`);
});
preset.command('create <preset-or-file>')
  .description('在新目录原子生成裁剪后的工程')
  .requiredOption('--output <directory>', '输出目录（必须不存在或为空）')
  .option('--dry-run', '仅显示资源与裁剪计划，不写入文件')
  .action((presetId: string, commandOptions: { output: string; dryRun?: boolean }) => {
    const root = workspaceRoot();
    const plan = planPresetGeneration(root, presetId, commandOptions.output);
    console.log(`${commandOptions.dryRun ? 'DRY-RUN' : 'CREATE'} preset ${plan.resolved.preset.id}@${plan.resolved.preset.version}`);
    console.log(`target: ${plan.targetDirectory}`);
    console.log(`modules: ${plan.resolved.resolvedModules.join(', ')}`);
    console.log(`backend: ${plan.summary.backendModules.join(', ')}`);
    console.log(`compose: ${plan.summary.composeServices.join(', ')}`);
    console.log(`ports: ${plan.summary.ports.join(', ')}`);
    console.log(`databases: ${plan.summary.databases.join(', ')}`);
    console.log(`permissions: ${plan.summary.permissionRoots.join(', ') || '-'}`);
    console.log(`memory: minimum=${plan.summary.minimumMemoryMb}MB, recommended=${plan.summary.recommendedMemoryMb}MB`);
    console.log(`omit: ${plan.omittedModules.join(', ') || '-'}`);
    if (commandOptions.dryRun) {
      console.log('未写入文件；移除 --dry-run 后创建。');
      return;
    }
    const lock = applyPresetGeneration(root, plan);
    console.log(`preset created: ${lock.preset.id}@${lock.preset.version}, modules=${lock.modules.length}`);
  });
preset.command('diff <left> <right>').description('比较两个预设').action((left: string, right: string) => {
  const root = workspaceRoot();
  const moduleCatalog = loadCatalog(root);
  const leftModules = new Set(resolvePreset(root, moduleCatalog, left).resolvedModules);
  const rightModules = new Set(resolvePreset(root, moduleCatalog, right).resolvedModules);
  const onlyLeft = [...leftModules].filter((id) => !rightModules.has(id));
  const onlyRight = [...rightModules].filter((id) => !leftModules.has(id));
  console.log(`only ${left}: ${onlyLeft.join(', ') || '-'}`);
  console.log(`only ${right}: ${onlyRight.join(', ') || '-'}`);
});

program.command('doctor')
  .description('检查本地开发环境与工作区')
  .option('--json', '输出结构化 JSON 结果')
  .action((commandOptions: { json?: boolean }) => {
    printDoctorChecks(workspaceRoot(), commandOptions.json === true);
  });

/** 统一的 doctor 输出：只打印变量名与首行脱敏摘要，SKIP 不影响退出码。 */
function printDoctorChecks(root: string, asJson = false): void {
  const start = Date.now();
  const checks = runDoctor(root);
  const exitCode = doctorExitCode(checks);
  if (asJson) {
    console.log(formatCliJson('doctor', exitCode === 0, `checks=${checks.length}, exitCode=${exitCode}`, {
      exitCode,
      durationMs: Date.now() - start,
      data: { checks },
    }));
    process.exitCode = exitCode;
    return;
  }
  for (const check of checks) {
    const marker = check.status === 'skip' ? 'SKIP' : check.passed ? 'PASS' : 'FAIL';
    console.log(`${marker} ${check.name}: ${check.detail}`);
    if (!check.passed && check.hint !== undefined) console.log(`  HINT ${check.hint}`);
  }
  process.exitCode = exitCode;
}

function parseTail(value: string): number {
  const parsed = Number(value);
  if (!Number.isInteger(parsed) || parsed < 0) throw new CliError('--tail 必须是非负整数');
  return parsed;
}

const dev = program.command('dev').description('轻量本地开发环境命令');
dev.command('up')
  .description('启动预设或模块的最小依赖组合')
  .option('--preset <preset>', '正式预设 ID')
  .option('--module <module>', '模块 ID')
  .option('--mode <mode>', '显式运行模式 lite|full（默认按预设/模块推断）')
  .option('--project-name <name>', 'Compose project 名（多行并行隔离必需）')
  .option('--set <assignment...>', '覆盖宿主端口或命名卷名，形如 OMNI_MYSQL_HOST_PORT=23306')
  .option('--build', '启动前强制重新构建镜像（默认已开启，保留为兼容选项）')
  .option('--no-build', '跳过镜像构建；仅当已证明现存镜像与当前生成物一致时可用')
  .option('--observability', '同时启动本地指标、Trace、日志和告警栈')
  .action((commandOptions: {
    preset?: string; module?: string; mode?: string; projectName?: string;
    set?: string[]; build?: boolean; observability?: boolean;
  }) => {
    const root = workspaceRoot();
    const selection = planDevelopmentSelection(root, {
      preset: commandOptions.preset,
      module: commandOptions.module,
      mode: commandOptions.mode as 'lite' | 'full' | undefined,
    });
    console.log(`development ${selection.kind}: ${selection.id}`);
    console.log(`mode: ${selection.lite ? 'lite' : 'full'}`);
    console.log(`modules: ${selection.moduleIds.join(', ')}`);
    console.log(`services: ${selection.services.join(', ')}`);
    console.log(`observability: ${commandOptions.observability === true ? 'on' : 'off'}`);
    if (selection.lite) console.log('degraded: XXL-JOB=off, MQ relay/consumers=off, Outbox writes=on');
    startDevelopmentSelection(
      root, selection,
      // WP-011 S16 修正：生成 Compose 使用不带 project 作域的非固定镜像标签（omni-*:latest），
      // 不同 project 之间会互相覆盖并静默复用。dev up 默认强制构建，防止“拿别的项目镜像当作本行交付物”；
      // 确实需要复用时可显式 --no-build。
      commandOptions.build !== false,
      commandOptions.observability === true,
      { projectName: commandOptions.projectName, overrides: commandOptions.set ?? [] },
    );
  });
dev.command('down')
  .description('停止当前开发栈，默认保留命名卷')
  .option('--project-name <name>', 'Compose project 名')
  .option('--volumes', '同时删除命名卷（不可恢复）')
  .option('--confirm-delete-volumes', '确认删除命名卷')
  .action((commandOptions: {
    projectName?: string; volumes?: boolean; confirmDeleteVolumes?: boolean;
  }) => {
    stopDevelopmentEnvironment(
      workspaceRoot(),
      commandOptions.volumes === true,
      commandOptions.confirmDeleteVolumes === true,
      commandOptions.projectName,
    );
  });
dev.command('status')
  .description('显示所有开发 profile 的容器状态')
  .option('--project-name <name>', 'Compose project 名')
  .action((commandOptions: { projectName?: string }) => {
    showDevelopmentStatus(workspaceRoot(), commandOptions.projectName);
  });
dev.command('doctor').description('检查本地开发环境与工作区').action(() => {
  printDoctorChecks(workspaceRoot());
});
dev.command('logs')
  .description('查看指定模块服务日志')
  .requiredOption('--module <module>', '模块 ID')
  .option('--follow', '持续跟踪日志')
  .option('--tail <lines>', '只显示最近 N 行')
  .option('--project-name <name>', 'Compose project 名')
  .action((commandOptions: {
    module: string; follow?: boolean; tail?: string; projectName?: string;
  }) => {
    showModuleLogs(
      workspaceRoot(), commandOptions.module, commandOptions.follow === true,
      commandOptions.tail === undefined ? undefined : parseTail(commandOptions.tail),
      commandOptions.projectName,
    );
  });

const test = program.command('test').description('模块验证命令');
test.command('deps')
  .description('运行指定模块及 Maven reactor 依赖测试')
  .requiredOption('--module <module>', '模块 ID')
  .action((commandOptions: { module: string }) => {
    testModuleDependencies(workspaceRoot(), commandOptions.module);
  });

program.command('verify')
  .description('按 git 变更自动推导最小受影响集合并在 Docker 工具容器执行增量验证')
  .option('--changed', '按当前 git 变更与未跟踪文件推导范围（默认启用）')
  .option('--no-changed', '忽略 git diff，按 --scope 执行全量计划')
  .option('--base <ref>', '与指定 git ref（如 origin/main）比对变更')
  .option('--scope <scope>', '验证范围：all|backend|frontend|docs|seed|cli|contract', 'all')
  .option('--dry-run', '仅输出增量验证计划，不执行容器命令')
  .option('--json', '输出结构化 JSON 结果')
  .action((commandOptions: {
    changed?: boolean; base?: string; scope?: string; dryRun?: boolean; json?: boolean;
  }) => {
    const root = workspaceRoot();
    const scope = parseVerifyScope(commandOptions.scope);
    const verifyOpts = {
      scope,
      changed: commandOptions.changed !== false,
      dryRun: commandOptions.dryRun === true,
      ...(commandOptions.base !== undefined ? { base: commandOptions.base } : {}),
    };
    const start = Date.now();
    if (commandOptions.dryRun) {
      const plan = planVerification(root, verifyOpts);
      if (commandOptions.json) {
        console.log(formatCliJson('verify', true, `dry-run steps=${plan.steps.length}`, {
          durationMs: Date.now() - start,
          data: { mode: 'dry-run', plan },
        }));
        return;
      }
      console.log(`DRY-RUN verify (scope=${plan.scope}, changedFiles=${plan.changedFiles.length}, steps=${plan.steps.length})`);
      for (const step of plan.steps) {
        console.log(`  [${step.id}] ${step.description}`);
        console.log(`    $ ${step.command} ${step.args.join(' ')}`);
      }
      return;
    }
    const run = runVerification(root, verifyOpts);
    if (commandOptions.json) {
      console.log(formatCliJson('verify', run.ok, `steps=${run.results.length}, ok=${run.ok}`, {
        exitCode: run.ok ? 0 : 1,
        durationMs: Date.now() - start,
        data: { plan: run.plan, results: run.results },
      }));
    } else {
      for (const r of run.results) {
        console.log(`${r.ok ? 'PASS' : 'FAIL'} [${r.id}] (${r.durationMs}ms) ${r.detail}`);
      }
    }
    if (!run.ok) process.exitCode = 1;
  });

const contract = program.command('contract').description('OpenAPI 3.0 契约导出、类型生成与前后端漂移校验');
contract.command('export')
  .description('离线导出全部 Servlet 微服务 OpenAPI 3.0.3 快照及清单')
  .option('--json', '输出结构化 JSON 结果')
  .action((commandOptions: { json?: boolean }) => {
    const start = Date.now();
    const res = exportOpenApiContracts(workspaceRoot());
    const endpoints = res.snapshots.reduce((sum, s) => sum + s.endpointCount, 0);
    const summary = `exported OpenAPI contracts: services=${res.snapshots.length}, endpoints=${endpoints}`;
    if (commandOptions.json) {
      console.log(formatCliJson('contract export', true, summary, {
        durationMs: Date.now() - start,
        data: {
          services: res.snapshots.map((s) => ({ id: s.serviceId, endpoints: s.endpointCount, sha256: s.sha256 })),
          manifestPath: res.manifestPath,
        },
      }));
      return;
    }
    console.log(summary);
  });
contract.command('gen-types')
  .description('依据 OpenAPI 契约快照生成前端只读 TypeScript 声明')
  .option('--json', '输出结构化 JSON 结果')
  .action((commandOptions: { json?: boolean }) => {
    const start = Date.now();
    const res = generateFrontendContractTypes(workspaceRoot());
    const summary = `generated frontend contract types: files=${res.filesWritten}`;
    if (commandOptions.json) {
      console.log(formatCliJson('contract gen-types', true, summary, {
        durationMs: Date.now() - start,
        data: res,
      }));
      return;
    }
    console.log(summary);
  });
contract.command('check')
  .description('校验 OpenAPI 快照新鲜度并扫描前端 API 契约漂移')
  .option('--no-frontend', '仅校验后端 OpenAPI 快照新鲜度，不扫描前端 API')
  .option('--json', '输出结构化 JSON 结果')
  .action((commandOptions: { frontend?: boolean; json?: boolean }) => {
    const start = Date.now();
    const res = checkContracts(workspaceRoot(), { checkFrontend: commandOptions.frontend !== false });
    const summary = `contract check: services=${res.services}, endpoints=${res.endpoints}, frontendCalls=${res.frontendCallsScanned}, findings=${res.findings.length}`;
    if (commandOptions.json) {
      console.log(formatCliJson('contract check', res.ok, summary, {
        exitCode: res.ok ? 0 : 1,
        durationMs: Date.now() - start,
        data: { services: res.services, endpoints: res.endpoints, frontendCallsScanned: res.frontendCallsScanned },
        findings: res.findings,
        nextActions: res.ok ? [] : ['运行 omni contract export 同步契约快照并核对前端 API 路径与 HTTP 方法'],
      }));
    } else {
      console.log(summary);
      for (const f of res.findings) console.error(`  [${f.code}] ${f.file}: ${f.message}`);
    }
    if (!res.ok) process.exitCode = 1;
  });
contract.command('diff')
  .description('输出当前后端源码与已提交 OpenAPI 契约快照的差异摘要')
  .option('--json', '输出结构化 JSON 结果')
  .action((commandOptions: { json?: boolean }) => {
    const start = Date.now();
    const res = checkContracts(workspaceRoot(), { checkFrontend: false });
    const summary = `contract diff: services=${res.services}, staleOrMissing=${res.findings.length}`;
    if (commandOptions.json) {
      console.log(formatCliJson('contract diff', res.ok, summary, {
        exitCode: res.ok ? 0 : 1,
        durationMs: Date.now() - start,
        findings: res.findings,
      }));
    } else {
      console.log(summary);
      for (const f of res.findings) console.log(`  [${f.code}] ${f.file}: ${f.message}`);
    }
    if (!res.ok) process.exitCode = 1;
  });

const hooks = program.command('hooks').description('受控 Git Hooks 管理命令');
hooks.command('check')
  .description('只读校验 .githooks 与 git core.hooksPath 状态')
  .option('--json', '输出结构化 JSON 结果')
  .action((commandOptions: { json?: boolean }) => {
    const start = Date.now();
    const status = checkHooks(workspaceRoot());
    if (commandOptions.json) {
      console.log(formatCliJson('hooks check', status.active, `hooks active=${status.active}`, {
        exitCode: status.active ? 0 : 1,
        durationMs: Date.now() - start,
        data: status,
      }));
    } else {
      console.log(`hooks active=${status.active} configuredPath=${status.configuredHooksPath ?? '<unset>'}`);
    }
    if (!status.active) process.exitCode = 1;
  });
hooks.command('install')
  .description('启用版本受控 .githooks（配置 git core.hooksPath=.githooks）')
  .option('--json', '输出结构化 JSON 结果')
  .action((commandOptions: { json?: boolean }) => {
    const start = Date.now();
    const status = installHooks(workspaceRoot());
    if (commandOptions.json) {
      console.log(formatCliJson('hooks install', status.active, `hooks installed: ${status.configuredHooksPath}`, {
        durationMs: Date.now() - start,
        data: status,
      }));
    } else {
      console.log(`hooks installed: core.hooksPath=${status.configuredHooksPath}`);
    }
  });

const generate = program.command('generate').description('代码生成命令');
generate.command('crud')
  .description('从安全声明生成标准单表全栈 CRUD（默认 dry-run）')
  .requiredOption('--spec <file>', 'CRUD YAML 声明文件')
  .option('--dry-run', '只读渲染并显示变更计划')
  .option('--apply', '执行跨文件原子写入')
  .option('--check', '仅校验声明，不渲染或写入')
  .action((commandOptions: { spec: string; dryRun?: boolean; apply?: boolean; check?: boolean }) => {
    const root = workspaceRoot();
    if (commandOptions.check === true) {
      const spec = loadCrudSpec(root, commandOptions.spec);
      console.log(`crud spec valid: ${spec.moduleId}:${spec.aggregateName}, fields=${spec.fields.length}`);
      return;
    }
    if (commandOptions.apply === true && commandOptions.dryRun === true) {
      throw new CliError('--apply 与 --dry-run 不能同时使用');
    }
    const rendered = renderCrudGeneration(root, commandOptions.spec);
    console.log(`${commandOptions.apply === true ? 'APPLY' : 'DRY-RUN'} CRUD ${rendered.plan.aggregateKey}`);
    if (rendered.plan.unchanged) {
      const lock = validateExistingCrud(root, commandOptions.spec);
      console.log(`unchanged: files=${lock.files.length}, template=${lock.templateVersion}`);
      return;
    }
    rendered.plan.operations.forEach((operation) => {
      console.log(`  ${operation.kind.toUpperCase()} ${operation.target} - ${operation.description}`);
    });
    rendered.plan.warnings.forEach((warning) => console.log(`  WARN ${warning}`));
    if (commandOptions.apply !== true) {
      console.log(`ready: ${rendered.changes.length} file changes; 未写入工作区，确认后追加 --apply。`);
      return;
    }
    const result = applyRenderedIntegration(root, rendered);
    console.log(`crud applied: files=${result.files}`);
    result.cleanupWarnings.forEach((warning) => console.log(`  WARN ${warning}`));
  });

program.command('create-service <service-id>')
  .description('生成新微服务接入包（默认仅预览）')
  .option('--package <java-package>', 'Java 包名')
  .option('--display-name <name>', '模块显示名称')
  .option('--api-prefix <path>', 'API 路径前缀')
  .option('--service-port <port>', '服务端口', parsePort)
  .option('--management-port <port>', '管理端口', parsePort)
  .option('--xxl-port <port>', 'XXL-JOB 执行器端口', parsePort)
  .option('--database <name>', '数据库名')
  .option('--table-prefix <prefix>', '业务表前缀')
  .option('--oper-log', '启用操作日志')
  .option('--job', '启用 XXL-JOB')
  .option('--mq', '启用可靠消息（自动启用 XXL-JOB）')
  .option('--data-scope', '启用数据权限（必须同时声明表）')
  .option('--data-scope-table <table...>', 'DataScope 业务表清单')
  .option('--output <directory>', '生成包输出目录')
  .option('--apply', '执行原子写入')
  .action((serviceId: string, commandOptions: Record<string, unknown>) => {
    const root = workspaceRoot();
    const options = toCreateServiceOptions(commandOptions);
    const plan = planServiceGeneration(root, serviceId, options);
    console.log(`${options.apply ? 'APPLY' : 'DRY-RUN'} create ${plan.spec.artifactId}`);
    console.log(`target: ${plan.targetDirectory}`);
    console.log(`ports: service=${plan.spec.servicePort}, management=${plan.spec.managementPort}${plan.spec.enableJob ? `, xxl=${plan.spec.xxlPort}` : ''}`);
    plan.files.forEach((file) => console.log(`  CREATE ${file.path}`));
    console.log(`  CREATE omni-service.lock.json`);
    if (!options.apply) {
      console.log('未写入文件；确认后追加 --apply。');
      return;
    }
    const result = applyServiceGeneration(plan);
    console.log(result === 'created' ? '服务生成包已原子写入。' : '输入和生成文件均未变化。');
  });

const service = program.command('service').description('服务生成包命令');
service.command('validate <service-id>')
  .description('校验已生成服务包的锁文件和内容哈希')
  .requiredOption('--output <directory>', '生成包目录')
  .action((serviceId: string, commandOptions: { output: string }) => {
    const target = resolveOutput(workspaceRoot(), commandOptions.output);
    const lock = validateGeneratedService(target);
    if (lock.spec.serviceId !== serviceId) throw new CliError(`锁文件 service-id 为 ${lock.spec.serviceId}，与 ${serviceId} 不一致`);
    console.log(`service valid: ${serviceId}, files=${lock.files.length}, template=${lock.templateVersion}`);
  });
service.command('integrate <service-id>')
  .description('只读渲染服务包接入当前 monorepo 的全部变更')
  .requiredOption('--source <directory>', '已生成并通过校验的服务包目录')
  .option('--apply', '执行跨文件原子写入；默认只读 dry-run')
  .action((serviceId: string, commandOptions: { source: string; apply?: boolean }) => {
    const rendered = renderServiceIntegration(workspaceRoot(), commandOptions.source, serviceId);
    const plan = rendered.plan;
    console.log(`INTEGRATION PLAN ${serviceId}`);
    console.log(`source: ${plan.sourceDirectory}`);
    plan.operations.forEach((operation) => console.log(`  ${operation.kind.toUpperCase()} ${operation.target} - ${operation.description}`));
    plan.warnings.forEach((warning) => console.log(`  WARN ${warning}`));
    if (!plan.ready) {
      plan.conflicts.forEach((conflict) => console.log(`  CONFLICT ${conflict}`));
      process.exitCode = 2;
      return;
    }
    console.log(`rendered: ${rendered.changes.length} file changes`);
    rendered.changes.forEach((change) => {
      const beforeLines = change.before?.split(/\r?\n/).length ?? 0;
      const afterLines = change.after.split('\n').length;
      console.log(`  ${change.mode.toUpperCase()} ${change.target} (${afterLines - beforeLines >= 0 ? '+' : ''}${afterLines - beforeLines} lines)`);
    });
    if (commandOptions.apply !== true) {
      console.log(`ready: ${plan.operations.length} operations; renderer is read-only and wrote no files.`);
      console.log('未写入工作区；确认后追加 --apply。');
      return;
    }
    const result = applyRenderedIntegration(workspaceRoot(), rendered);
    console.log(`integration applied: files=${result.files}`);
    result.cleanupWarnings.forEach((warning) => console.log(`  WARN ${warning}`));
  });

function workspaceRoot(): string {
  const options = program.opts<{ root?: string }>();
  return findWorkspaceRoot(options.root ?? process.cwd());
}

function parsePort(value: string): number {
  if (!/^\d+$/.test(value)) throw new CliError(`端口必须是整数：${value}`);
  return Number(value);
}

function toCreateServiceOptions(options: Record<string, unknown>): CreateServiceOptions {
  return {
    ...(typeof options.package === 'string' ? { javaPackage: options.package } : {}),
    ...(typeof options.displayName === 'string' ? { displayName: options.displayName } : {}),
    ...(typeof options.apiPrefix === 'string' ? { apiPrefix: options.apiPrefix } : {}),
    ...(typeof options.servicePort === 'number' ? { servicePort: options.servicePort } : {}),
    ...(typeof options.managementPort === 'number' ? { managementPort: options.managementPort } : {}),
    ...(typeof options.xxlPort === 'number' ? { xxlPort: options.xxlPort } : {}),
    ...(typeof options.database === 'string' ? { databaseName: options.database } : {}),
    ...(typeof options.tablePrefix === 'string' ? { tablePrefix: options.tablePrefix } : {}),
    ...(options.operLog === true ? { operLog: true } : {}),
    ...(options.job === true ? { job: true } : {}),
    ...(options.mq === true ? { mq: true } : {}),
    ...(options.dataScope === true ? { dataScope: true } : {}),
    ...(Array.isArray(options.dataScopeTable) ? { dataScopeTable: options.dataScopeTable as string[] } : {}),
    ...(typeof options.output === 'string' ? { output: options.output } : {}),
    ...(options.apply === true ? { apply: true } : {}),
  };
}

function resolveOutput(root: string, output: string): string {
  return isAbsolute(output) ? resolve(output) : resolve(root, output);
}

program.parseAsync(process.argv).catch((error: unknown) => {
  if (error instanceof CliError) {
    console.error(`ERROR: ${error.message}`);
    process.exitCode = error.exitCode;
    return;
  }
  console.error(error);
  process.exitCode = 1;
});
