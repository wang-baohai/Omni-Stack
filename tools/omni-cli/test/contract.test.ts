import assert from 'node:assert/strict';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { afterEach, describe, it } from 'node:test';
import { checkContracts, exportOpenApiContracts, generateFrontendContractTypes } from '../src/contract.js';

const tempDirs: string[] = [];

afterEach(() => {
  while (tempDirs.length > 0) {
    const dir = tempDirs.pop();
    if (dir) rmSync(dir, { recursive: true, force: true });
  }
});

function createContractFixture(): string {
  const dir = mkdtempSync(join(tmpdir(), 'omni-contract-'));
  tempDirs.push(dir);
  const write = (rel: string, content: string): void => {
    const full = join(dir, ...rel.split('/'));
    mkdirSync(join(full, '..'), { recursive: true });
    writeFileSync(full, content, 'utf8');
  };

  write('omni-backend/pom.xml', '<project><modules><module>omni-demo</module></modules></project>');
  write(
    'omni-backend/omni-demo/src/main/java/com/omni/demo/controller/DemoController.java',
    `package com.omni.demo.controller;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/demo/items")
public class DemoController {
    @GetMapping("/{id}")
    public R<DemoVO> getById(@PathVariable Long id) { return null; }

    @PostMapping
    @PreAuthorize("hasAuthority('demo:item:create')")
    public R<Long> create(@RequestBody CreateDemoRequest req) { return null; }
}
`,
  );
  write(
    'omni-frontend/src/api/demo.ts',
    `import request from '@/utils/request'
export const getDemo = (id: string) => request.get(\`/demo/items/\${id}\`)
export const createDemo = (data: unknown) => request.post('/demo/items', data)
`,
  );
  return dir;
}

describe('WP-H04 OpenAPI 3.0 contract exporter & drift detector', () => {
  it('exports deterministic OpenAPI 3.0 snapshots, generates TS types, and passes clean check', () => {
    const dir = createContractFixture();
    const exported = exportOpenApiContracts(dir);
    assert.equal(exported.snapshots.length, 1);
    assert.equal(exported.snapshots[0]?.endpointCount, 2);

    const gen = generateFrontendContractTypes(dir);
    assert.equal(gen.filesWritten, 2);

    const check = checkContracts(dir);
    assert.equal(check.ok, true, JSON.stringify(check.findings));
    assert.equal(check.frontendCallsScanned, 2);
  });

  it('detects stale backend snapshot and frontend API path/method drift', () => {
    const dir = createContractFixture();
    exportOpenApiContracts(dir);

    // 1. 修改后端接口路径不刷新快照 → CONTRACT_SNAPSHOT_STALE
    writeFileSync(
      join(dir, 'omni-backend/omni-demo/src/main/java/com/omni/demo/controller/DemoController.java'),
      `package com.omni.demo.controller;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/demo/items-v2")
public class DemoController {
    @GetMapping("/{id}")
    public R<DemoVO> getById(@PathVariable Long id) { return null; }
}
`,
      'utf8',
    );
    const check = checkContracts(dir);
    assert.equal(check.ok, false);
    const codes = new Set(check.findings.map((f) => f.code));
    assert.ok(codes.has('CONTRACT_SNAPSHOT_STALE'));
    assert.ok(codes.has('FRONTEND_API_DRIFT'));
  });
});
