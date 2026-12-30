import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { resolve } from 'node:path';
import { describe, it } from 'node:test';
import { loadSchema } from '../src/schema.js';
import { findWorkspaceRoot } from '../src/workspace.js';

const workspaceRoot = findWorkspaceRoot(resolve(import.meta.dirname, '..'));
const cliBin = resolve(workspaceRoot, 'tools', 'omni-cli', 'dist', 'src', 'cli.js');

describe('WP-H06-S01 unified CLI --json output schema', () => {
  it('validates catalog validate, preset list, and verify --dry-run JSON outputs against cli-output.schema.json', () => {
    const validate = loadSchema(workspaceRoot, 'cli-output.schema.json');
    const commands: string[][] = [
      ['catalog', 'validate', '--json'],
      ['preset', 'list', '--json'],
      ['verify', '--changed', '--dry-run', '--json'],
    ];

    for (const args of commands) {
      const stdout = execFileSync('node', [cliBin, ...args], {
        cwd: workspaceRoot,
        encoding: 'utf8',
        timeout: 30_000,
      });
      const parsed = JSON.parse(stdout);
      assert.equal(validate(parsed), true, `Schema failed for ${args.join(' ')}: ${JSON.stringify(validate.errors)}`);
      assert.equal(parsed.schemaVersion, 1);
      assert.equal(parsed.ok, true);
    }
  });
});
