import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { describe, it } from 'node:test';
import { fileURLToPath } from 'node:url';
import { runEvalSuite, verifyNegativeGraderTrap } from '../run-eval.mjs';

const evalDir = dirname(dirname(fileURLToPath(import.meta.url)));
const repoRoot = resolve(evalDir, '../..');

describe('WP-H08-S01/S02 AI Harness Eval Suite', () => {
  it('contains 8 well-formed tasks matching schema constraints', () => {
    const suite = JSON.parse(readFileSync(resolve(evalDir, 'tasks/tasks.json'), 'utf8'));
    assert.equal(suite.tasks.length, 8);
    for (const task of suite.tasks) {
      assert.match(task.id, /^E\d{2}$/);
      assert.ok(task.redLines.length >= 1);
    }
  });

  it('passes all 8 golden tasks and rejects synthetic bad workspace', () => {
    const neg = verifyNegativeGraderTrap(repoRoot);
    assert.equal(neg.ok, true);

    const report = runEvalSuite({ mode: 'golden', root: repoRoot });
    assert.equal(report.total, 8);
    assert.equal(report.passed, 8, JSON.stringify(report.tasks, null, 2));
    assert.equal(report.failed, 0);
    assert.equal(report.passAt1, 1);
    assert.equal(report.ok, true);
  });
});
