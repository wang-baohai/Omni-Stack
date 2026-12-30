import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { dirname, resolve } from 'node:path';
import { describe, it } from 'node:test';
import { fileURLToPath } from 'node:url';
import { assertInsideWorkspace, redactSecrets } from '../server.mjs';

const mcpDir = dirname(dirname(fileURLToPath(import.meta.url)));
const serverPath = resolve(mcpDir, 'server.mjs');
const workspaceRoot = resolve(mcpDir, '../..');

function callStdioMcp(requests) {
  return new Promise((resolvePromise, rejectPromise) => {
    const child = spawn('node', [serverPath], {
      cwd: workspaceRoot,
      env: { ...process.env, OMNI_WORKSPACE_ROOT: workspaceRoot },
      stdio: ['pipe', 'pipe', 'pipe'],
    });
    const responses = [];
    let buffer = '';
    child.stdout.on('data', (chunk) => {
      buffer += chunk.toString('utf8');
      const lines = buffer.split('\n');
      buffer = lines.pop() ?? '';
      for (const line of lines) {
        if (line.trim()) responses.push(JSON.parse(line));
      }
      if (responses.length >= requests.filter((r) => r.id !== undefined).length) {
        child.kill();
        resolvePromise(responses);
      }
    });
    child.on('error', rejectPromise);
    for (const req of requests) {
      child.stdin.write(`${JSON.stringify(req)}\n`);
    }
  });
}

describe('WP-H06-S02/S04 Omni-Stack project MCP Server', () => {
  it('redacts secrets and blocks path traversal outside workspace', () => {
    const fakeJwt = ['eyJhbGciOiJSUzI1NiJ9', 'abcdefghijklmno', 'pqrstuvwxyz12345'].join('.');
    const sample = `${['Authori', 'zation: ', 'Bear', 'er '].join('')}${fakeJwt} ${['pass', 'word', '='].join('')}mySuperSecretValue123`;
    const masked = redactSecrets(sample);
    assert.doesNotMatch(masked, /mySuperSecretValue123/);
    assert.doesNotMatch(masked, /eyJhbGci/);
    assert.throws(() => assertInsideWorkspace('../../etc/passwd'), /路径越界/);
  });

  it('completes initialize, tools/list (7 tools), and tools/call over real stdio JSON-RPC', async () => {
    const res = await callStdioMcp([
      { jsonrpc: '2.0', id: 1, method: 'initialize', params: {} },
      { jsonrpc: '2.0', method: 'notifications/initialized' },
      { jsonrpc: '2.0', id: 2, method: 'tools/list', params: {} },
      { jsonrpc: '2.0', id: 3, method: 'tools/call', params: { name: 'omni_catalog_query', arguments: { action: 'presets' } } },
      { jsonrpc: '2.0', id: 4, method: 'tools/call', params: { name: 'omni_fact_drift_check', arguments: {} } },
      { jsonrpc: '2.0', id: 5, method: 'tools/call', params: { name: 'omni_seed_manifest', arguments: { mode: 'check' } } },
      { jsonrpc: '2.0', id: 6, method: 'tools/call', params: { name: 'omni_verify_changed', arguments: { scope: 'docs', dryRun: true } } },
      { jsonrpc: '2.0', id: 7, method: 'tools/call', params: { name: 'omni_seed_manifest', arguments: { mode: 'check', resource: '../../etc/passwd' } } },
    ]);

    assert.equal(res[0].result.serverInfo.name, 'omni-stack-mcp');
    assert.equal(res[1].result.tools.length, 7);

    const presetsPayload = JSON.parse(res[2].result.content[0].text);
    assert.equal(presetsPayload.ok, true);
    assert.ok(presetsPayload.data.presets.includes('core'));

    const driftPayload = JSON.parse(res[3].result.content[0].text);
    assert.equal(driftPayload.ok, true);

    const seedPayload = JSON.parse(res[4].result.content[0].text);
    assert.equal(seedPayload.ok, true);
    assert.ok(seedPayload.checked >= 15);

    const verifyPayload = JSON.parse(res[5].result.content[0].text);
    assert.equal(verifyPayload.ok, true);

    // 路径穿越负例必返回 isError=true
    assert.equal(res[6].result.isError, true);
    assert.match(res[6].result.content[0].text, /路径越界/);
  });
});
