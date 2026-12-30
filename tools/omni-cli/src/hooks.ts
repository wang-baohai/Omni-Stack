import { execFileSync } from 'node:child_process';
import { existsSync } from 'node:fs';
import { resolve } from 'node:path';
import { CliError } from './errors.js';

export interface HooksStatus {
  hooksDirExists: boolean;
  preCommitExists: boolean;
  commitMsgExists: boolean;
  configuredHooksPath: string | null;
  active: boolean;
}

const REQUIRED_HOOKS = ['pre-commit', 'commit-msg'] as const;

function readGitHooksPath(workspaceRoot: string): string | null {
  try {
    const out = execFileSync('git', ['config', '--get', 'core.hooksPath'], {
      cwd: workspaceRoot,
      encoding: 'utf8',
      stdio: ['pipe', 'pipe', 'pipe'],
    }).trim();
    return out.length > 0 ? out : null;
  } catch {
    return null;
  }
}

/** 只读检查 .githooks 资产与 git core.hooksPath 激活状态。 */
export function checkHooks(workspaceRoot: string): HooksStatus {
  const root = resolve(workspaceRoot);
  const hooksDir = resolve(root, '.githooks');
  const hooksDirExists = existsSync(hooksDir);
  const preCommitExists = existsSync(resolve(hooksDir, 'pre-commit'));
  const commitMsgExists = existsSync(resolve(hooksDir, 'commit-msg'));
  const configuredHooksPath = readGitHooksPath(root);
  const active = hooksDirExists && preCommitExists && commitMsgExists && configuredHooksPath === '.githooks';

  return {
    hooksDirExists,
    preCommitExists,
    commitMsgExists,
    configuredHooksPath,
    active,
  };
}

/** 安装版本受控的 .githooks（配置 git core.hooksPath=.githooks）。 */
export function installHooks(workspaceRoot: string): HooksStatus {
  const root = resolve(workspaceRoot);
  for (const name of REQUIRED_HOOKS) {
    if (!existsSync(resolve(root, '.githooks', name))) {
      throw new CliError(`缺少受控钩子脚本：.githooks/${name}`);
    }
  }
  try {
    execFileSync('git', ['config', 'core.hooksPath', '.githooks'], {
      cwd: root,
      encoding: 'utf8',
      stdio: ['pipe', 'pipe', 'pipe'],
    });
  } catch (err) {
    const msg = err instanceof Error ? err.message : String(err);
    throw new CliError(`配置 git core.hooksPath 失败: ${msg}`);
  }
  return checkHooks(root);
}
