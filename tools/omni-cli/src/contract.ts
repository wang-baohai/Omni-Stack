import { createHash } from 'node:crypto';
import { existsSync, globSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { basename, resolve } from 'node:path';
import YAML from 'yaml';

export interface OpenApiOperationSummary {
  method: string;
  path: string;
  operationId: string;
  controller: string;
  authority?: string;
  internal: boolean;
  returnType: string;
  requestBodyType?: string;
}

export interface ServiceContractSnapshot {
  serviceId: string;
  artifactId: string;
  endpointCount: number;
  sha256: string;
  document: Record<string, unknown>;
}

export interface ContractFinding {
  code: 'CONTRACT_MANIFEST_MISSING' | 'CONTRACT_SNAPSHOT_MISSING' | 'CONTRACT_SNAPSHOT_STALE' | 'FRONTEND_API_DRIFT';
  file: string;
  message: string;
}

export interface ContractCheckResult {
  ok: boolean;
  services: number;
  endpoints: number;
  frontendCallsScanned: number;
  findings: ContractFinding[];
}

function sha256(content: string): string {
  return createHash('sha256').update(content.replace(/\r\n?/g, '\n'), 'utf8').digest('hex');
}

function normalizePath(basePath: string, subPath: string): string {
  const joined = `${basePath}/${subPath}`.replace(/\/+/g, '/');
  if (joined === '' || joined === '/') return '/';
  return joined.startsWith('/') ? joined.replace(/\/$/, '') : `/${joined.replace(/\/$/, '')}`;
}

/** 提取注解中首个字符串路径（支持 value="..."、path="..."、{"..."} 或 "..."）。 */
function extractMappingPath(annotationArgs: string): string {
  const cleaned = annotationArgs.trim();
  if (!cleaned) return '';
  const named = cleaned.match(/(?:value|path)\s*=\s*\{?\s*"([^"]*)"/);
  if (named) return named[1] ?? '';
  const firstLiteral = cleaned.match(/^\{?\s*"([^"]*)"/);
  return firstLiteral ? (firstLiteral[1] ?? '') : '';
}

/** 线性 O(n) 扫描单个 Java Controller 文件的 Spring MVC 端点定义（零正则回溯）。 */
function parseControllerOperations(javaSource: string, fileName: string): OpenApiOperationSummary[] {
  const controllerName = basename(fileName, '.java');
  const clean = javaSource.replace(/\/\*[\s\S]*?\*\//g, '').replace(/\/\/[^\n]*/g, '');
  const lines = clean.split(/\r?\n/);

  let basePath = '';
  let classAuth: string | undefined;
  let insideClass = false;
  let pendingAnnotations: string[] = [];
  const operations: OpenApiOperationSummary[] = [];

  for (let i = 0; i < lines.length; i++) {
    const trimmed = lines[i]!.trim();
    if (!trimmed) continue;

    if (!insideClass) {
      if (trimmed.startsWith('@')) {
        pendingAnnotations.push(trimmed);
      } else if (/\bclass\s+[A-Za-z0-9_]+/.test(trimmed)) {
        const classHeader = pendingAnnotations.join(' ');
        const classMappingMatch = classHeader.match(/@RequestMapping\s*\(([^)]*)\)/);
        if (classMappingMatch) basePath = extractMappingPath(classMappingMatch[1] ?? '');
        classAuth = classHeader.match(/@PreAuthorize\s*\(\s*"([^"]+)"\s*\)/)?.[1];
        pendingAnnotations = [];
        insideClass = true;
      }
      continue;
    }

    if (trimmed.startsWith('@')) {
      pendingAnnotations.push(trimmed);
      continue;
    }

    if (pendingAnnotations.length > 0 && trimmed.startsWith('public ')) {
      // 收集可能跨行的签名直到遇到 `{` 或 `;`
      let sig = trimmed;
      let j = i;
      while (!sig.includes('{') && !sig.includes(';') && j + 1 < lines.length && j - i < 12) {
        j++;
        sig += ` ${lines[j]!.trim()}`;
      }
      const annBlock = pendingAnnotations.join(' ');
      pendingAnnotations = [];

      const sigMatch = sig.match(/^public\s+([A-Za-z0-9_<>, ?[\].]+?)\s+([a-zA-Z0-9_]+)\s*\(([\s\S]*?)\)\s*(?:throws\s+[^{;]+)?[{;]/);
      if (!sigMatch) continue;

      const returnType = (sigMatch[1] ?? 'Object').replace(/\s+/g, ' ').trim();
      const methodName = sigMatch[2] ?? 'handle';
      const params = sigMatch[3] ?? '';

      const httpMatch = annBlock.match(/@(Get|Post|Put|Delete|Patch)Mapping(?:\s*\(([^)]*)\))?/);
      let httpMethod = httpMatch?.[1]?.toUpperCase() ?? null;
      let subPath = httpMatch ? extractMappingPath(httpMatch[2] ?? '') : '';

      if (!httpMethod) {
        const reqMatch = annBlock.match(/@RequestMapping\s*\(([^)]*)\)/);
        if (!reqMatch) continue;
        const args = reqMatch[1] ?? '';
        const explicitMethod = args.match(/RequestMethod\.(GET|POST|PUT|DELETE|PATCH)/);
        httpMethod = explicitMethod?.[1] ?? 'GET';
        subPath = extractMappingPath(args);
      }

      const fullPath = normalizePath(basePath, subPath);
      const methodAuth = annBlock.match(/@PreAuthorize\s*\(\s*"([^"]+)"\s*\)/)?.[1] ?? classAuth;
      const bodyMatch = params.match(/@RequestBody(?:\([^)]*\))?\s+(?:@\w+(?:\([^)]*\))?\s+)*([A-Za-z0-9_<>, ?[\].]+?)\s+[a-zA-Z0-9_]+/);

      operations.push({
        method: httpMethod,
        path: fullPath,
        operationId: `${controllerName}.${methodName}`,
        controller: controllerName,
        ...(methodAuth ? { authority: methodAuth } : {}),
        internal: fullPath.startsWith('/api/internal/') || controllerName.includes('Internal'),
        returnType,
        ...(bodyMatch?.[1] ? { requestBodyType: bodyMatch[1].trim() } : {}),
      });
      i = j;
      continue;
    }

    // 遇到字段或私有声明则清空挂起注解
    if (trimmed.endsWith(';') || trimmed.endsWith('{')) {
      pendingAnnotations = [];
    }
  }

  return operations;
}

/** 扫描父 POM 返回全部 Servlet 微服务（排除 common 库、db-migrator 与 WebFlux gateway）。 */
export function discoverServletServices(workspaceRoot: string): string[] {
  const pomPath = resolve(workspaceRoot, 'omni-backend', 'pom.xml');
  if (!existsSync(pomPath)) return [];
  const pom = readFileSync(pomPath, 'utf8');
  return [...pom.matchAll(/<module>\s*([^<\s]+)\s*<\/module>/g)]
    .map((m) => m[1]!)
    .filter((mod) => !mod.startsWith('omni-common') && mod !== 'omni-db-migrator' && mod !== 'omni-gateway')
    .sort();
}

/** 为单个微服务构建确定性、键排序的 OpenAPI 3.0.3 文档对象。 */
export function buildServiceOpenApi(workspaceRoot: string, artifactId: string): ServiceContractSnapshot {
  const serviceId = artifactId.replace(/^omni-/, '');
  const controllerFiles = globSync(`omni-backend/${artifactId}/src/main/java/**/*Controller.java`, {
    cwd: workspaceRoot,
  }).sort();

  const allOps: OpenApiOperationSummary[] = [];
  for (const rel of controllerFiles) {
    const content = readFileSync(resolve(workspaceRoot, rel), 'utf8');
    allOps.push(...parseControllerOperations(content, rel));
  }

  allOps.sort((a, b) => a.path.localeCompare(b.path) || a.method.localeCompare(b.method) || a.operationId.localeCompare(b.operationId));

  const paths: Record<string, Record<string, unknown>> = {};
  for (const op of allOps) {
    const pathItem = (paths[op.path] ??= {});
    const pathParams = [...op.path.matchAll(/\{([^}]+)\}/g)].map((pm) => ({
      name: pm[1],
      in: 'path',
      required: true,
      schema: { type: 'string' },
    }));
    pathItem[op.method.toLowerCase()] = {
      operationId: op.operationId,
      tags: [op.controller],
      ...(pathParams.length > 0 ? { parameters: pathParams } : {}),
      ...(op.requestBodyType
        ? {
            requestBody: {
              required: true,
              content: {
                'application/json': {
                  schema: { type: 'object', description: op.requestBodyType },
                },
              },
            },
          }
        : {}),
      responses: {
        '200': {
          description: op.returnType,
          content: {
            'application/json': {
              schema: { type: 'object', description: op.returnType },
            },
          },
        },
      },
      'x-omni-internal': op.internal,
      ...(op.authority ? { 'x-omni-authority': op.authority } : {}),
    };
  }

  const document = {
    openapi: '3.0.3',
    info: {
      title: `Omni-Stack ${serviceId} API`,
      version: '1.0.0',
      'x-omni-service': artifactId,
      'x-omni-date-format': 'yyyy-MM-dd HH:mm:ss',
      'x-omni-decimal-transport': 'string',
    },
    paths,
  };

  const serialized = `${JSON.stringify(document, null, 2)}\n`;
  return {
    serviceId,
    artifactId,
    endpointCount: allOps.length,
    sha256: sha256(serialized),
    document,
  };
}

/** 导出全部 Servlet 服务 OpenAPI 3.0.3 快照及 contracts/openapi/manifest.yaml。 */
export function exportOpenApiContracts(workspaceRoot: string): {
  snapshots: ServiceContractSnapshot[];
  manifestPath: string;
} {
  const root = resolve(workspaceRoot);
  const outDir = resolve(root, 'contracts', 'openapi');
  mkdirSync(outDir, { recursive: true });

  const artifacts = discoverServletServices(root);
  const snapshots = artifacts.map((artifactId) => buildServiceOpenApi(root, artifactId));

  for (const snap of snapshots) {
    writeFileSync(resolve(outDir, `${snap.serviceId}.json`), `${JSON.stringify(snap.document, null, 2)}\n`, 'utf8');
  }

  const manifest = {
    version: 1,
    openapiVersion: '3.0.3',
    digestAlgorithm: 'SHA-256',
    totalServices: snapshots.length,
    totalEndpoints: snapshots.reduce((sum, s) => sum + s.endpointCount, 0),
    services: snapshots.map((s) => ({
      id: s.serviceId,
      artifactId: s.artifactId,
      file: `contracts/openapi/${s.serviceId}.json`,
      endpoints: s.endpointCount,
      sha256: s.sha256,
    })),
  };

  const manifestPath = resolve(outDir, 'manifest.yaml');
  writeFileSync(manifestPath, YAML.stringify(manifest, { lineWidth: 0 }), 'utf8');
  return { snapshots, manifestPath };
}

/** 从 contracts/openapi/*.json 生成前端只读 TypeScript 契约声明。 */
export function generateFrontendContractTypes(workspaceRoot: string): { filesWritten: number } {
  const root = resolve(workspaceRoot);
  const openApiDir = resolve(root, 'contracts', 'openapi');
  const targetDir = resolve(root, 'omni-frontend', 'src', 'types', 'generated');
  mkdirSync(targetDir, { recursive: true });

  const jsonFiles = globSync('contracts/openapi/*.json', { cwd: root }).sort();
  const exports: string[] = [];

  for (const rel of jsonFiles) {
    const serviceId = basename(rel, '.json');
    const pascal = serviceId
      .split('-')
      .map((s) => s.charAt(0).toUpperCase() + s.slice(1))
      .join('');
    const doc = JSON.parse(readFileSync(resolve(root, rel), 'utf8')) as {
      paths?: Record<string, Record<string, { operationId?: string }>>;
    };
    const entries: string[] = [];
    for (const [p, methods] of Object.entries(doc.paths ?? {})) {
      for (const method of Object.keys(methods)) {
        entries.push(`  '${method.toUpperCase()} ${p}': '${methods[method]?.operationId ?? ''}'`);
      }
    }
    const content = [
      `// 自动生成，请勿手工修改。权威来源：contracts/openapi/${serviceId}.json`,
      `export interface ${pascal}ApiEndpoints {`,
      ...entries,
      '}',
      '',
    ].join('\n');
    writeFileSync(resolve(targetDir, `${serviceId}.d.ts`), content, 'utf8');
    exports.push(`export type { ${pascal}ApiEndpoints } from './${serviceId}'`);
  }

  writeFileSync(
    resolve(targetDir, 'index.d.ts'),
    `// 自动生成，请勿手工修改。\n${exports.join('\n')}\n`,
    'utf8',
  );
  return { filesWritten: jsonFiles.length + 1 };
}

/** 将模板 URL（如 /crm/leads/${id}/convert）规范为 OpenAPI 匹配正则。 */
function pathTemplateToRegex(openApiPath: string): RegExp {
  const escaped = openApiPath
    .replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
    .replace(/\\\{[^}]+\\\}/g, '[^/]+');
  return new RegExp(`^${escaped}$`);
}

function normalizeFrontendUrl(rawUrl: string): string {
  const withoutQuery = rawUrl.split('?')[0] ?? rawUrl;
  const replacedParams = withoutQuery.replace(/\$\{[^}]+\}/g, '{param}');
  if (replacedParams.startsWith('/api/')) return replacedParams.replace(/\/$/, '');
  if (replacedParams.startsWith('/')) return `/api${replacedParams}`.replace(/\/$/, '');
  return `/api/${replacedParams}`.replace(/\/$/, '');
}

/** 校验 OpenAPI 快照新鲜度并扫描前端 API 文件的契约一致性。 */
export function checkContracts(workspaceRoot: string, options: { checkFrontend?: boolean } = {}): ContractCheckResult {
  const root = resolve(workspaceRoot);
  const manifestPath = resolve(root, 'contracts', 'openapi', 'manifest.yaml');
  const findings: ContractFinding[] = [];

  if (!existsSync(manifestPath)) {
    findings.push({
      code: 'CONTRACT_MANIFEST_MISSING',
      file: 'contracts/openapi/manifest.yaml',
      message: '缺少 contracts/openapi/manifest.yaml，请先执行 omni contract export',
    });
    return { ok: false, services: 0, endpoints: 0, frontendCallsScanned: 0, findings };
  }

  const manifest = YAML.parse(readFileSync(manifestPath, 'utf8')) as {
    services?: Array<{ id: string; artifactId: string; file: string; sha256: string }>;
  };
  const artifacts = discoverServletServices(root);
  const liveSnapshots = artifacts.map((a) => buildServiceOpenApi(root, a));
  const manifestMap = new Map((manifest.services ?? []).map((s) => [s.id, s]));

  const endpointMatchers: Array<{ method: string; regex: RegExp; path: string }> = [];
  let totalEndpoints = 0;

  for (const snap of liveSnapshots) {
    totalEndpoints += snap.endpointCount;
    const entry = manifestMap.get(snap.serviceId);
    const onDiskPath = resolve(root, 'contracts', 'openapi', `${snap.serviceId}.json`);
    if (!entry || !existsSync(onDiskPath)) {
      findings.push({
        code: 'CONTRACT_SNAPSHOT_MISSING',
        file: `contracts/openapi/${snap.serviceId}.json`,
        message: `服务 ${snap.artifactId} 缺少已提交的 OpenAPI 契约快照，请执行 omni contract export`,
      });
    } else {
      const diskSha = sha256(readFileSync(onDiskPath, 'utf8'));
      if (diskSha !== snap.sha256 || entry.sha256 !== snap.sha256) {
        findings.push({
          code: 'CONTRACT_SNAPSHOT_STALE',
          file: `contracts/openapi/${snap.serviceId}.json`,
          message: `服务 ${snap.artifactId} 后端接口已变更，但 OpenAPI 快照未同步刷新（请运行 omni contract export）`,
        });
      }
    }

    const doc = snap.document as { paths?: Record<string, Record<string, unknown>> };
    for (const [p, methods] of Object.entries(doc.paths ?? {})) {
      for (const method of Object.keys(methods)) {
        endpointMatchers.push({ method: method.toUpperCase(), regex: pathTemplateToRegex(p), path: p });
      }
    }
  }

  let frontendCallsScanned = 0;
  if (options.checkFrontend !== false) {
    const apiFiles = globSync('omni-frontend/src/api/*.ts', { cwd: root }).sort();
    const callRegex = /\brequest\.(get|post|put|delete|patch)\s*(?:<[^>]*>)?\s*\(\s*(['"`])(\/[^'"`\n]+)\2/g;
    for (const rel of apiFiles) {
      const content = readFileSync(resolve(root, rel), 'utf8');
      for (const match of content.matchAll(callRegex)) {
        const method = (match[1] ?? 'GET').toUpperCase();
        const rawUrl = match[3] ?? '';
        // 跳过动态拼接前缀（如 ${baseUrl}）
        if (rawUrl.startsWith('${')) continue;
        frontendCallsScanned++;
        const normalized = normalizeFrontendUrl(rawUrl);
        const matched = endpointMatchers.some((m) => m.method === method && m.regex.test(normalized));
        if (!matched) {
          findings.push({
            code: 'FRONTEND_API_DRIFT',
            file: rel,
            message: `前端调用 ${method} ${normalized} 未匹配任何后端 OpenAPI 契约端点`,
          });
        }
      }
    }
  }

  return {
    ok: findings.length === 0,
    services: liveSnapshots.length,
    endpoints: totalEndpoints,
    frontendCallsScanned,
    findings,
  };
}
