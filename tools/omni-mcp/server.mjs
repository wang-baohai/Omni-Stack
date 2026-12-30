#!/usr/bin/env node
/**
 * Omni-Stack 项目级 MCP Server（WP-H06-S02）。
 *
 * 协议：MCP JSON-RPC 2.0 over stdio（支持 initialize / notifications/initialized / ping / tools/list / tools/call）。
 * 安全约束：
 * - 默认只读；仅 omni_seed_manifest(mode="refresh") 允许显式受控写入；
 * - 严格限制工作区边界，拒绝路径穿越；
 * - 对日志与外部响应自动脱敏 JWT / Bearer / 密码字段。
 */
import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, resolve, sep } from 'node:path';
import { createInterface } from 'node:readline';
import { fileURLToPath } from 'node:url';

const SCRIPT_DIR = dirname(fileURLToPath(import.meta.url));
const WORKSPACE_ROOT = resolve(process.env.OMNI_WORKSPACE_ROOT || resolve(SCRIPT_DIR, '../..'));
const CLI_DIST_BIN = resolve(WORKSPACE_ROOT, 'tools', 'omni-cli', 'dist', 'src', 'cli.js');
const FACT_SCRIPT = resolve(WORKSPACE_ROOT, 'tools', 'omni-cli', 'scripts', 'fact-drift-check.mjs');

const PROTOCOL_VERSION = '2024-11-05';
const SERVER_INFO = { name: 'omni-stack-mcp', version: '0.1.0' };

const REDACT_PATTERNS = [
  [/Bearer\s+[A-Za-z0-9._~-]{12,}/gi, 'Bearer [REDACTED]'],
  [/eyJ[A-Za-z0-9_-]{15,}\.[A-Za-z0-9_-]{15,}\.[A-Za-z0-9_-]{10,}/g, '[REDACTED_JWT]'],
  [/(password|passwd|secret|token)\s*[:=]\s*['"]?[^\s'",;]{8,}/gi, '$1=[REDACTED]'],
];

/** 对输出文本脱敏，防止密钥/令牌回显。 */
export function redactSecrets(text) {
  let out = String(text ?? '');
  for (const [re, replacement] of REDACT_PATTERNS) {
    out = out.replace(re, replacement);
  }
  return out;
}

/** 校验目标路径严格位于当前工作区内。 */
export function assertInsideWorkspace(relativePath) {
  const full = resolve(WORKSPACE_ROOT, relativePath);
  if (full !== WORKSPACE_ROOT && !full.startsWith(`${WORKSPACE_ROOT}${sep}`)) {
    throw new Error(`路径越界拒绝访问：${relativePath}`);
  }
  return full;
}

function runNodeJson(script, args = []) {
  try {
    const stdout = execFileSync('node', [script, ...args], {
      cwd: WORKSPACE_ROOT,
      encoding: 'utf8',
      timeout: 60_000,
      stdio: ['pipe', 'pipe', 'pipe'],
    });
    return { exitCode: 0, output: JSON.parse(stdout) };
  } catch (err) {
    const stdout = err?.stdout ? String(err.stdout) : '';
    try {
      return { exitCode: err?.status ?? 1, output: JSON.parse(stdout) };
    } catch {
      return { exitCode: err?.status ?? 1, output: { ok: false, error: redactSecrets(err?.stderr || err?.message || 'command failed') } };
    }
  }
}

function lfSha256(content) {
  return createHash('sha256').update(content.replace(/\r\n?/g, '\n'), 'utf8').digest('hex');
}

/** 工具目录定义。 */
export const TOOLS = [
  {
    name: 'omni_catalog_query',
    description: '只读查询 Omni-Stack 模块清单、预设列表或指定预设的依赖闭包。',
    inputSchema: {
      type: 'object',
      properties: {
        action: { type: 'string', enum: ['validate', 'presets', 'explain'], default: 'presets' },
        preset: { type: 'string', description: '当 action=explain 时指定的预设名（如 core/crm/erp-full）' },
      },
    },
  },
  {
    name: 'omni_verify_changed',
    description: '按 git diff 推导最小受影响验证计划（默认 dryRun=true 只读预览）。',
    inputSchema: {
      type: 'object',
      properties: {
        scope: { type: 'string', enum: ['all', 'backend', 'frontend', 'docs', 'seed', 'cli', 'contract'], default: 'all' },
        dryRun: { type: 'boolean', default: true },
      },
    },
  },
  {
    name: 'omni_fact_drift_check',
    description: '执行源码-文档与全仓版本唯一性防漂移检查（POM/Compose/Prometheus/Seed/CLI）。',
    inputSchema: { type: 'object', properties: {} },
  },
  {
    name: 'omni_contract_diff',
    description: '校验 OpenAPI 3.0 快照新鲜度及前端 API 路径/方法漂移。',
    inputSchema: {
      type: 'object',
      properties: {
        checkFrontend: { type: 'boolean', default: true },
      },
    },
  },
  {
    name: 'omni_seed_manifest',
    description: '校验或显式刷新 database/seed/manifest.yaml 中的种子文件 LF SHA-256 摘要。',
    inputSchema: {
      type: 'object',
      properties: {
        mode: { type: 'string', enum: ['check', 'refresh'], default: 'check' },
        resource: { type: 'string', description: '可选：仅检查或刷新指定种子相对路径' },
      },
    },
  },
  {
    name: 'omni_docker_inspect',
    description: '只读查询本地 omni-stack 容器健康状态、镜像 ID 一致性或脱敏尾部日志。',
    inputSchema: {
      type: 'object',
      properties: {
        projectName: { type: 'string', default: 'omni-stack' },
        service: { type: 'string', description: '可选：查看指定服务的最近 50 行脱敏日志' },
      },
    },
  },
  {
    name: 'omni_observability_query',
    description: '只读查询本地 Prometheus 抓取目标/告警状态（需本地观测栈已启用）。',
    inputSchema: {
      type: 'object',
      properties: {
        endpoint: { type: 'string', enum: ['targets', 'alerts'], default: 'targets' },
        prometheusUrl: { type: 'string', default: 'http://127.0.0.1:9090' },
      },
    },
  },
];

/** 执行工具分发。 */
export async function executeTool(name, args = {}) {
  switch (name) {
    case 'omni_catalog_query': {
      const action = args.action ?? 'presets';
      if (action === 'validate') return runNodeJson(CLI_DIST_BIN, ['catalog', 'validate', '--json']).output;
      if (action === 'explain') {
        const preset = String(args.preset ?? 'core');
        if (!/^[a-z0-9-]+$/.test(preset)) throw new Error(`非法 preset 名称：${preset}`);
        const stdout = execFileSync('node', [CLI_DIST_BIN, 'preset', 'explain', preset], {
          cwd: WORKSPACE_ROOT,
          encoding: 'utf8',
          timeout: 30_000,
        });
        return { ok: true, preset, detail: stdout.trim() };
      }
      return runNodeJson(CLI_DIST_BIN, ['preset', 'list', '--json']).output;
    }

    case 'omni_verify_changed': {
      const scope = String(args.scope ?? 'all');
      const dryRun = args.dryRun !== false;
      const cliArgs = ['verify', '--changed', `--scope=${scope}`, '--json'];
      if (dryRun) cliArgs.push('--dry-run');
      return runNodeJson(CLI_DIST_BIN, cliArgs).output;
    }

    case 'omni_fact_drift_check': {
      return runNodeJson(FACT_SCRIPT, [`--root=${WORKSPACE_ROOT}`, '--json']).output;
    }

    case 'omni_contract_diff': {
      const cliArgs = ['contract', 'check', '--json'];
      if (args.checkFrontend === false) cliArgs.push('--no-frontend');
      return runNodeJson(CLI_DIST_BIN, cliArgs).output;
    }

    case 'omni_seed_manifest': {
      const mode = args.mode ?? 'check';
      if (args.resource) assertInsideWorkspace(String(args.resource));
      const manifestPath = assertInsideWorkspace('database/seed/manifest.yaml');
      if (!existsSync(manifestPath)) throw new Error('database/seed/manifest.yaml 不存在');
      let raw = readFileSync(manifestPath, 'utf8');
      const entries = [...raw.matchAll(/resource:\s*([^\s]+)\r?\n\s+sha256:\s*"?([0-9a-f]{64})"?/g)];
      const mismatches = [];
      let refreshed = 0;

      for (const m of entries) {
        const resPath = m[1];
        const expected = m[2];
        if (args.resource && resPath !== args.resource) continue;
        const full = assertInsideWorkspace(resPath);
        if (!existsSync(full)) {
          mismatches.push({ resource: resPath, expected, actual: '<missing>' });
          continue;
        }
        const actual = lfSha256(readFileSync(full, 'utf8'));
        if (actual !== expected) {
          if (mode === 'refresh') {
            raw = raw.replace(m[0], m[0].replace(expected, actual));
            refreshed++;
          } else {
            mismatches.push({ resource: resPath, expected, actual });
          }
        }
      }
      if (mode === 'refresh' && refreshed > 0) {
        writeFileSync(manifestPath, raw, 'utf8');
      }
      return { ok: mismatches.length === 0, mode, checked: entries.length, refreshed, mismatches };
    }

    case 'omni_docker_inspect': {
      const projectName = String(args.projectName ?? 'omni-stack');
      if (!/^[a-z0-9-]+$/.test(projectName)) throw new Error(`非法 projectName：${projectName}`);
      try {
        if (args.service) {
          const svc = String(args.service);
          if (!/^[a-z0-9-]+$/.test(svc)) throw new Error(`非法 service 名称：${svc}`);
          const logs = execFileSync('docker', ['compose', '-p', projectName, 'logs', '--tail', '50', svc], {
            cwd: WORKSPACE_ROOT,
            encoding: 'utf8',
            timeout: 15_000,
          });
          return { ok: true, projectName, service: svc, logs: redactSecrets(logs) };
        }
        const psOut = execFileSync('docker', ['compose', '-p', projectName, '--profile', 'full', 'ps', '--format', 'json'], {
          cwd: WORKSPACE_ROOT,
          encoding: 'utf8',
          timeout: 15_000,
        });
        const containers = psOut.split(/\r?\n/).filter(Boolean).map((line) => JSON.parse(line));
        return { ok: true, projectName, count: containers.length, containers };
      } catch (err) {
        return { ok: false, projectName, error: redactSecrets(err?.message || 'docker unavailable') };
      }
    }

    case 'omni_observability_query': {
      const base = String(args.prometheusUrl ?? 'http://127.0.0.1:9090');
      if (!/^http:\/\/(127\.0\.0\.1|localhost|prometheus)(:\d+)?$/.test(base)) {
        throw new Error(`仅允许查询本机或内部 Prometheus 地址：${base}`);
      }
      const endpoint = args.endpoint === 'alerts' ? 'alerts' : 'targets';
      try {
        const res = await fetch(`${base}/api/v1/${endpoint}`, { signal: AbortSignal.timeout(5000) });
        const json = await res.json();
        return { ok: res.ok, endpoint, data: json };
      } catch (err) {
        return { ok: false, endpoint, error: `本地观测栈未启动或不可达：${redactSecrets(err?.message)}` };
      }
    }

    default:
      throw new Error(`未知 MCP 工具：${name}`);
  }
}

/** 处理单条 JSON-RPC 2.0 请求。 */
export async function handleJsonRpc(msg) {
  const { id, method, params } = msg ?? {};
  if (method === 'notifications/initialized') return null;
  if (method === 'ping') return { jsonrpc: '2.0', id, result: {} };

  if (method === 'initialize') {
    return {
      jsonrpc: '2.0',
      id,
      result: {
        protocolVersion: PROTOCOL_VERSION,
        capabilities: { tools: {} },
        serverInfo: SERVER_INFO,
      },
    };
  }

  if (method === 'tools/list') {
    return { jsonrpc: '2.0', id, result: { tools: TOOLS } };
  }

  if (method === 'tools/call') {
    try {
      const payload = await executeTool(params?.name, params?.arguments ?? {});
      return {
        jsonrpc: '2.0',
        id,
        result: {
          content: [{ type: 'text', text: JSON.stringify(payload, null, 2) }],
          isError: payload?.ok === false,
        },
      };
    } catch (err) {
      return {
        jsonrpc: '2.0',
        id,
        result: {
          content: [{ type: 'text', text: redactSecrets(err instanceof Error ? err.message : String(err)) }],
          isError: true,
        },
      };
    }
  }

  return {
    jsonrpc: '2.0',
    id,
    error: { code: -32601, message: `Method not found: ${method}` },
  };
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const rl = createInterface({ input: process.stdin, crlfDelay: Infinity });
  rl.on('line', async (line) => {
    const trimmed = line.trim();
    if (!trimmed) return;
    try {
      const req = JSON.parse(trimmed);
      const resp = await handleJsonRpc(req);
      if (resp !== null) process.stdout.write(`${JSON.stringify(resp)}\n`);
    } catch (err) {
      process.stdout.write(
        `${JSON.stringify({ jsonrpc: '2.0', id: null, error: { code: -32700, message: redactSecrets(err?.message) } })}\n`,
      );
    }
  });
}
