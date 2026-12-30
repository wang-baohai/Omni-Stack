import assert from 'node:assert/strict';
import { resolve } from 'node:path';
import { describe, it } from 'node:test';
import { parseVerifyScope, planVerification } from '../src/verify.js';
import { findWorkspaceRoot } from '../src/workspace.js';

const workspaceRoot = findWorkspaceRoot(resolve(import.meta.dirname, '..'));

describe('WP-H03-S01 omni verify --changed routing', () => {
  it('routes single backend service change to incremental Maven verification', () => {
    const plan = planVerification(workspaceRoot, {
      files: ['omni-backend/omni-crm/src/main/java/com/omni/crm/CrmApplication.java'],
    });
    const backendStep = plan.steps.find((s) => s.id === 'backend-incremental');
    assert.ok(backendStep);
    assert.deepEqual(backendStep.affectedModules, ['omni-crm']);
    assert.ok(backendStep.args.includes('-pl'));
    assert.ok(backendStep.args.includes('omni-crm'));
    assert.ok(plan.steps.some((s) => s.id === 'secret-scan'));
    assert.equal(plan.steps.some((s) => s.id === 'frontend-quality'), false);
  });

  it('expands omni-common-service change to dependent business modules', () => {
    const plan = planVerification(workspaceRoot, {
      files: ['omni-backend/omni-common-service/src/main/java/com/omni/common/service/Demo.java'],
    });
    const backendStep = plan.steps.find((s) => s.id === 'backend-incremental');
    assert.ok(backendStep);
    assert.ok(backendStep.affectedModules!.includes('omni-common-service'));
    assert.ok(backendStep.affectedModules!.includes('omni-crm'));
    assert.ok(backendStep.affectedModules!.includes('omni-pricing'));
    assert.ok(backendStep.affectedModules!.length >= 15);
  });

  it('triggers full reactor verification when parent pom or checkstyle config changes', () => {
    const plan = planVerification(workspaceRoot, {
      files: ['omni-backend/config/checkstyle/checkstyle.xml'],
    });
    assert.ok(plan.steps.some((s) => s.id === 'backend-reactor'));
  });

  it('routes frontend, seed, and docs changes to their minimal container gates', () => {
    const fePlan = planVerification(workspaceRoot, { files: ['omni-frontend/src/api/crm.ts'] });
    assert.ok(fePlan.steps.some((s) => s.id === 'frontend-quality'));
    assert.equal(fePlan.steps.some((s) => s.scope === 'backend'), false);

    const seedPlan = planVerification(workspaceRoot, { files: ['scripts/sql/seed/auth.sql'] });
    assert.ok(seedPlan.steps.some((s) => s.id === 'seed-and-fact-check'));

    const docsPlan = planVerification(workspaceRoot, { files: ['docs/architecture.md'] });
    assert.ok(docsPlan.steps.some((s) => s.id === 'docs-and-drift'));
  });

  it('rejects invalid scope values', () => {
    assert.throws(() => parseVerifyScope('unknown'), /不支持的 --scope/);
  });
});
