import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { copyFileSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { afterEach, describe, it } from 'node:test';
import { checkHooks, installHooks } from '../src/hooks.js';
import { findWorkspaceRoot } from '../src/workspace.js';

const workspaceRoot = findWorkspaceRoot(resolve(import.meta.dirname, '..'));
const tempDirs: string[] = [];

afterEach(() => {
  while (tempDirs.length > 0) {
    const dir = tempDirs.pop();
    if (dir) rmSync(dir, { recursive: true, force: true });
  }
});

describe('WP-H03-S02 controlled git hooks', () => {
  it('installs and verifies .githooks on an isolated git repo and blocks staged JWT secret', () => {
    const dir = mkdtempSync(join(tmpdir(), 'omni-hooks-test-'));
    tempDirs.push(dir);
    execFileSync('git', ['init'], { cwd: dir, stdio: 'pipe' });
    execFileSync('git', ['config', 'user.email', 'test@omni.local'], { cwd: dir, stdio: 'pipe' });
    execFileSync('git', ['config', 'user.name', 'Omni Test'], { cwd: dir, stdio: 'pipe' });

    mkdirSync(join(dir, '.githooks'), { recursive: true });
    mkdirSync(join(dir, 'tools', 'omni-cli', 'scripts'), { recursive: true });
    copyFileSync(join(workspaceRoot, '.githooks', 'pre-commit'), join(dir, '.githooks', 'pre-commit'));
    copyFileSync(join(workspaceRoot, '.githooks', 'commit-msg'), join(dir, '.githooks', 'commit-msg'));
    copyFileSync(
      join(workspaceRoot, 'tools', 'omni-cli', 'scripts', 'secret-scan.mjs'),
      join(dir, 'tools', 'omni-cli', 'scripts', 'secret-scan.mjs'),
    );

    const before = checkHooks(dir);
    assert.equal(before.preCommitExists, true);
    assert.equal(before.commitMsgExists, true);
    assert.equal(before.active, false);

    const after = installHooks(dir);
    assert.equal(after.active, true);
    assert.equal(after.configuredHooksPath, '.githooks');

    // 模拟暂存含伪造 JWT 的文本文件，验证 secret-scan --staged 必返回退出码 1（运行时拼接避免源码命中静态扫描）
    const fakeJwt = ['eyJhbGciOiJSUzI1NiIsInR5cCI6IkpXVCJ9', 'eyJzdWIiOiIxMjM0NTY3ODkwIiwidGVuYW50IjoxfQ', 'signaturepayload12345'].join('.');
    writeFileSync(join(dir, 'leak.txt'), `token=${fakeJwt}\n`, 'utf8');
    execFileSync('git', ['add', 'leak.txt'], { cwd: dir, stdio: 'pipe' });

    let failed = false;
    try {
      execFileSync('node', ['tools/omni-cli/scripts/secret-scan.mjs', '--staged'], {
        cwd: dir,
        encoding: 'utf8',
        stdio: 'pipe',
      });
    } catch (e: unknown) {
      const err = e as { status?: number; stdout?: string };
      assert.equal(err.status, 1);
      assert.match(err.stdout ?? '', /SECRET_SCAN_RESULT=HITS/);
      assert.doesNotMatch(err.stdout ?? '', new RegExp(fakeJwt));
      failed = true;
    }
    assert.equal(failed, true);
  });
});
