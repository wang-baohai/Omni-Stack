#!/usr/bin/env node
/**
 * WP-1 截图注册与审计脚本：
 * 将本轮新增的 16 张航空货运增补操作细节图（4 场景 × 4 语）与 48 张非 UI 引用材料高清实证图（12 场景 × 4 语）
 * 合计 64 张 PNG 核验去重后入库至 docs/images/{zh-CN,en-US,ja-JP,ko-KR}/，
 * 同步写入 omni-frontend/e2e-docs/screenshot-manifest.yaml、docs/reference/evidence/wiki-readability-evidence-2026.json
 * 与 docs/plans/wiki-readability-ia-overhaul/evidence-gap-matrix.csv。
 */
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const YAML = require('/workspace/tools/omni-cli/node_modules/yaml');

const ROOT = '/workspace';
const LOCALES = ['zh-CN', 'en-US', 'ja-JP', 'ko-KR'];
const CAPTURED_AT = '2026-12-25 13:50:00';

const sha256 = (buf) => crypto.createHash('sha256').update(buf).digest('hex');

const ITEMS = [
  // 4 组航空货运增补实景 UI
  { dir: '/scratch/captures-v2/cargo-extra', file: 'cargo-tariff-calculate-detail.png', module: 'cargo-tutorial', flow: 'cargo-extra-ops', test: 'scripts/fixtures/capture-cargo-extra-ops.mjs', fixture: 'live-docker-cargo-extra' },
  { dir: '/scratch/captures-v2/cargo-extra', file: 'booking-reservation-detail-drawer.png', module: 'cargo-tutorial', flow: 'cargo-extra-ops', test: 'scripts/fixtures/capture-cargo-extra-ops.mjs', fixture: 'live-docker-cargo-extra' },
  { dir: '/scratch/captures-v2/cargo-extra', file: 'booking-pull-goods-dialog.png', module: 'cargo-tutorial', flow: 'cargo-extra-ops', test: 'scripts/fixtures/capture-cargo-extra-ops.mjs', fixture: 'live-docker-cargo-extra' },
  { dir: '/scratch/captures-v2/cargo-extra', file: 'cargo-agent-portal-detail.png', module: 'cargo-tutorial', flow: 'cargo-extra-ops', test: 'scripts/fixtures/capture-cargo-extra-ops.mjs', fixture: 'live-docker-cargo-extra' },
  // 12 组非 UI 终端/源码/配置实证卡片
  { dir: '/scratch/captures-v2/evidence', file: 'evidence-docker-compose-ps.png', module: 'platform', flow: 'wiki-reference-evidence', test: 'scripts/fixtures/capture-wiki-reference-evidence.mjs', fixture: 'live-docker-and-repo-source' },
  { dir: '/scratch/captures-v2/evidence', file: 'evidence-omni-cli-presets.png', module: 'platform', flow: 'wiki-reference-evidence', test: 'scripts/fixtures/capture-wiki-reference-evidence.mjs', fixture: 'live-docker-and-repo-source' },
  { dir: '/scratch/captures-v2/evidence', file: 'evidence-backend-pom-modules.png', module: 'platform', flow: 'wiki-reference-evidence', test: 'scripts/fixtures/capture-wiki-reference-evidence.mjs', fixture: 'live-docker-and-repo-source' },
  { dir: '/scratch/captures-v2/evidence', file: 'evidence-common-mybatis-chain.png', module: 'platform', flow: 'wiki-reference-evidence', test: 'scripts/fixtures/capture-wiki-reference-evidence.mjs', fixture: 'live-docker-and-repo-source' },
  { dir: '/scratch/captures-v2/evidence', file: 'evidence-common-redis-boundary.png', module: 'platform', flow: 'wiki-reference-evidence', test: 'scripts/fixtures/capture-wiki-reference-evidence.mjs', fixture: 'live-docker-and-repo-source' },
  { dir: '/scratch/captures-v2/evidence', file: 'evidence-common-mqlog-outbox.png', module: 'platform', flow: 'wiki-reference-evidence', test: 'scripts/fixtures/capture-wiki-reference-evidence.mjs', fixture: 'live-docker-and-repo-source' },
  { dir: '/scratch/captures-v2/evidence', file: 'evidence-common-operlog-aspect.png', module: 'platform', flow: 'wiki-reference-evidence', test: 'scripts/fixtures/capture-wiki-reference-evidence.mjs', fixture: 'live-docker-and-repo-source' },
  { dir: '/scratch/captures-v2/evidence', file: 'evidence-gateway-routes-security.png', module: 'platform', flow: 'wiki-reference-evidence', test: 'scripts/fixtures/capture-wiki-reference-evidence.mjs', fixture: 'live-docker-and-repo-source' },
  { dir: '/scratch/captures-v2/evidence', file: 'evidence-harness-quality-gates.png', module: 'platform', flow: 'wiki-reference-evidence', test: 'scripts/fixtures/capture-wiki-reference-evidence.mjs', fixture: 'live-docker-and-repo-source' },
  { dir: '/scratch/captures-v2/evidence', file: 'evidence-cargo-booking-flags-sql.png', module: 'cargo-tutorial', flow: 'wiki-reference-evidence', test: 'scripts/fixtures/capture-wiki-reference-evidence.mjs', fixture: 'live-docker-and-repo-source' },
  { dir: '/scratch/captures-v2/evidence', file: 'evidence-erp-outbox-topology.png', module: 'platform', flow: 'wiki-reference-evidence', test: 'scripts/fixtures/capture-wiki-reference-evidence.mjs', fixture: 'live-docker-and-repo-source' },
  { dir: '/scratch/captures-v2/evidence', file: 'evidence-observability-slo-alerts.png', module: 'platform', flow: 'wiki-reference-evidence', test: 'scripts/fixtures/capture-wiki-reference-evidence.mjs', fixture: 'live-docker-and-repo-source' },
];

const manifestPath = path.join(ROOT, 'omni-frontend/e2e-docs/screenshot-manifest.yaml');
const manifestRaw = fs.readFileSync(manifestPath, 'utf8');
const doc = YAML.parseDocument(manifestRaw);
const seq = doc.get('screenshots', true);
const existingIdxById = new Map();
seq.items.forEach((item, idx) => existingIdxById.set(item.get('id'), idx));

const evidenceEntries = [];
const gapRows = ['scene,kind,locale,image_path,sha256,width,height,status'];
let added = 0;
let updated = 0;

for (const locale of LOCALES) {
  const seenSha = new Map();
  for (const item of ITEMS) {
    const srcPath = path.join(item.dir, locale, item.file);
    if (!fs.existsSync(srcPath)) {
      console.error(`MISSING_CAPTURE: ${srcPath}`);
      process.exit(1);
    }
    const buf = fs.readFileSync(srcPath);
    const hash = sha256(buf);
    if (seenSha.has(hash)) {
      console.error(`DUPLICATE_SHA_IN_LOCALE(${locale}): ${item.file} == ${seenSha.get(hash)}`);
      process.exit(1);
    }
    seenSha.set(hash, item.file);

    const width = buf.readUInt32BE(16);
    const height = buf.readUInt32BE(20);
    const relImg = `docs/images/${locale}/${item.file}`;
    fs.mkdirSync(path.dirname(path.join(ROOT, relImg)), { recursive: true });
    fs.copyFileSync(srcPath, path.join(ROOT, relImg));

    const baseName = item.file.replace(/\.png$/, '');
    const id = `${baseName}--${locale}`;
    const entryObj = {
      id,
      module: item.module,
      flow: item.flow,
      step: baseName,
      locale,
      image: relImg,
      image_sha256: hash,
      sha256: hash,
      viewport: `${width}x${height}`,
      version: '2026-12-25',
      fixture: item.fixture,
      test: item.test,
      captured_at: CAPTURED_AT,
      last_success_at: CAPTURED_AT,
    };

    if (existingIdxById.has(id)) {
      seq.items[existingIdxById.get(id)] = doc.createNode(entryObj);
      updated += 1;
    } else {
      seq.items.push(doc.createNode(entryObj));
      existingIdxById.set(id, seq.items.length - 1);
      added += 1;
    }

    evidenceEntries.push({
      id,
      locale,
      image: relImg,
      sha256: hash,
      width,
      height,
      bytes: buf.length,
      source_script: item.test,
      captured_at: CAPTURED_AT,
    });
    gapRows.push(`${baseName},${item.flow},${locale},${relImg},${hash},${width},${height},DONE`);
  }
}

fs.writeFileSync(manifestPath, doc.toString({ lineWidth: 0 }), 'utf8');
fs.writeFileSync(
  path.join(ROOT, 'docs/reference/evidence/wiki-readability-evidence-2026.json'),
  JSON.stringify({
    generated_at: CAPTURED_AT,
    suite: 'wiki-readability-ia-overhaul-2026',
    total: evidenceEntries.length,
    entries: evidenceEntries,
  }, null, 2) + '\n',
  'utf8',
);
fs.writeFileSync(
  path.join(ROOT, 'docs/plans/wiki-readability-ia-overhaul/evidence-gap-matrix.csv'),
  gapRows.join('\n') + '\n',
  'utf8',
);

console.log(`REGISTER_V2_OK total=${evidenceEntries.length} added=${added} updated=${updated}`);
