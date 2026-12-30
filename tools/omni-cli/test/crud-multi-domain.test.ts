import assert from 'node:assert/strict';
import { resolve } from 'node:path';
import { describe, it } from 'node:test';
import { renderCrudGeneration } from '../src/crud-generator.js';
import { findWorkspaceRoot } from '../src/workspace.js';

const workspaceRoot = findWorkspaceRoot(resolve(import.meta.dirname, '..'));

describe('WP-H07 multi-domain CRUD generalization across omni-common-service modules', () => {
  for (const [label, specRel, expectedPkg, expectedEntity] of [
    ['procurement', 'scaffold/specs/material-brand.yaml', 'com.omni.procurement', 'ProcMaterialBrand'],
    ['crm', 'scaffold/specs/crm-campaign.yaml', 'com.omni.crm', 'CrmMarketingCampaign'],
    ['inventory', 'scaffold/specs/inventory-bin-zone.yaml', 'com.omni.inventory', 'InventoryBinZone'],
  ] as const) {
    it(`renders guardrail-compliant full-stack CRUD slice for ${label}`, () => {
      const rendered = renderCrudGeneration(workspaceRoot, specRel);
      assert.equal(rendered.plan.unchanged, false);
      assert.ok(rendered.changes.length >= 25);

      const entityChange = rendered.changes.find((c) => c.target.endsWith(`/${expectedEntity}.java`));
      assert.ok(entityChange, `missing entity ${expectedEntity}.java`);
      assert.match(entityChange.after, /serialVersionUID = 1L/);
      assert.doesNotMatch(entityChange.after, /@Autowired/);

      const controllerChange = rendered.changes.find((c) => c.target.endsWith('Controller.java'));
      assert.ok(controllerChange);
      assert.match(controllerChange.after, /@PreAuthorize/);
      assert.match(controllerChange.after, /@OperLog/);
      assert.doesNotMatch(controllerChange.after, /import .*\.\*;/);

      const contractTest = rendered.changes.find((c) => c.target.endsWith('GeneratedContractTest.java'));
      assert.ok(contractTest);
      assert.match(contractTest.after, new RegExp(`package ${expectedPkg.replaceAll('.', '\\.')}\\.generated;`));
      if (label !== 'procurement') {
        assert.doesNotMatch(contractTest.after, /com\.omni\.procurement/);
      }
    });
  }
});
