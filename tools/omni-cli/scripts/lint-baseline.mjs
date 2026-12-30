/**
 * WP-H01-S03 收敛：前端零债务 lint 基线工具。
 *
 * 历史说明：WP-011 曾因未跟踪旧脚本存在 lint 债务而允许分层基线豁免。
 * 当前源仓已验证 `eslint . --max-warnings 0` 零错误零警告，
 * 本模块保留 captureLint / lintFingerprint 签名兼容既有黄金脚本，同时提供严格零债务断言 assertZeroLintDebt。
 */
import { spawnSync } from 'node:child_process';

/** 捕获 lint 输出。 */
export function captureLint(frontendRoot) {
  const result = spawnSync('npm', ['run', 'lint'], {
    cwd: frontendRoot,
    encoding: 'utf8',
    shell: process.platform === 'win32',
    maxBuffer: 32 * 1024 * 1024,
  });
  return `${result.stdout ?? ''}\n${result.stderr ?? ''}`;
}

/** 严格零债务断言：源仓与生成工程均不得残留任何 ESLint error 或 warning。 */
export function assertZeroLintDebt(frontendRoot, label = 'frontend') {
  const output = captureLint(frontendRoot);
  const fingerprints = lintFingerprint(output, frontendRoot);
  if (fingerprints.length > 0) {
    throw new Error(`${label} 存在 ${fingerprints.length} 条 ESLint 违规（零债务门禁拒绝豁免）:\n${fingerprints.join('\n')}`);
  }
  return fingerprints;
}

/**
 * 提取“相对路径|行:列|规则”指纹集合（stylish 表头行切换当前文件）。
 * 传入 root 时路径相对化，以便不同根目录（源仓 vs 生成物）的基线可互相比对。
 */
export function lintFingerprint(output, root) {
  const set = [];
  let current = '';
  const prefix = root ? root.replace(/\\/g, '/') : '';
  for (const line of output.split(/\r?\n/)) {
    const trimmed = line.trim();
    if (/^[A-Za-z]:[\\/]|^\//.test(trimmed) && /\.(ts|vue|js|tsx|mts)$/.test(trimmed)) {
      current = trimmed.replace(/\\/g, '/');
      continue;
    }
    const matched = trimmed.match(/^(\d+):(\d+)\s+(?:error|warning)\s+.*\s+([\w@/.-]+)$/);
    if (!matched) continue;
    let path = current;
    if (prefix && path.startsWith(prefix)) path = path.slice(prefix.length + 1);
    set.push(`${path}|${matched[1]}:${matched[2]}|${matched[3]}`);
  }
  return set;
}
