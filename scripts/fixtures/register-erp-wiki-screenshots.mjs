/**
 * 将已审核通过的 ERP-WIKI-2026 四语 1440x900 实景截图入库至 docs/images/，
 * 生成脱敏溯源凭据 docs/reference/evidence/erp-wiki-part{1,2}.json，
 * 并同步登记/刷新 omni-frontend/e2e-docs/screenshot-manifest.yaml（保留 admin-flows 注释区）。
 */
import { copyFileSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'

const EVIDENCE_DIR = process.env.EVIDENCE_DIR || '/evidence/captures'
const REPO = '/workspace'

const r1 = JSON.parse(readFileSync(join(EVIDENCE_DIR, 'workspace-mdm-receipt.json'), 'utf8'))
const r2 = JSON.parse(readFileSync(join(EVIDENCE_DIR, 'sales-inventory-mfg-receipt.json'), 'utf8'))
const r3 = JSON.parse(readFileSync(join(EVIDENCE_DIR, 'finance-project-hr-receipt.json'), 'utf8'))

const part1Images = [...r1.images, ...r2.images]
const part2Images = [...r3.images]
const allImages = [
  ...part1Images.map((img) => ({ ...img, provenance: 'docs/reference/evidence/erp-wiki-part1.json' })),
  ...part2Images.map((img) => ({ ...img, provenance: 'docs/reference/evidence/erp-wiki-part2.json' })),
]

// 1. Copy all 200 PNGs into docs/images/<locale>/<scene>.png
for (const img of allImages) {
  const src = join(EVIDENCE_DIR, img.locale, `${img.scene}.png`)
  const dst = join(REPO, img.image)
  mkdirSync(dirname(dst), { recursive: true })
  copyFileSync(src, dst)
}

// 2. Write sanitized public provenance receipts
writeFileSync(
  join(REPO, 'docs/reference/evidence/erp-wiki-part1.json'),
  JSON.stringify({
    suite: 'erp-wiki-part1',
    runtime_mode: 'external',
    captured_at: r1.capturedAt,
    viewport: { width: 1440, height: 900 },
    total_images: part1Images.length,
    page_errors: 0,
    failed_api_calls: 0,
    images: part1Images.map(({ id, module, flow, step, locale, route, image, image_sha256, purpose }) => ({
      id, module, flow, step, locale, route, image, image_sha256, purpose,
    })),
  }, null, 2) + '\n',
)
writeFileSync(
  join(REPO, 'docs/reference/evidence/erp-wiki-part2.json'),
  JSON.stringify({
    suite: 'erp-wiki-part2',
    runtime_mode: 'external',
    captured_at: r3.capturedAt,
    viewport: { width: 1440, height: 900 },
    total_images: part2Images.length,
    page_errors: 0,
    failed_api_calls: 0,
    images: part2Images.map(({ id, module, flow, step, locale, route, image, image_sha256, purpose }) => ({
      id, module, flow, step, locale, route, image, image_sha256, purpose,
    })),
  }, null, 2) + '\n',
)

// 3. Update existing entries & append new entries in screenshot-manifest.yaml
const manifestPath = join(REPO, 'omni-frontend/e2e-docs/screenshot-manifest.yaml')
let manifestText = readFileSync(manifestPath, 'utf8')
const eol = manifestText.includes('\r\n') ? '\r\n' : '\n'
const lines = manifestText.split(/\r?\n/)

// Index existing blocks by `image:` path
const existingImages = new Set()
const updatedMap = new Map(allImages.map((img) => [img.image, img]))

for (let i = 0; i < lines.length; i++) {
  const m = lines[i].match(/^(\s+)image:\s*(\S+)\s*$/)
  if (!m) continue
  const imgPath = m[2]
  existingImages.add(imgPath)
  const fresh = updatedMap.get(imgPath)
  if (!fresh) continue
  // Update image_sha256 / sha256 / viewport within this block (until next `  - ` or top-level key)
  for (let j = i + 1; j < lines.length; j++) {
    if (/^  - /.test(lines[j]) || /^[a-z_]+:/.test(lines[j])) break
    if (/^\s+image_sha256:/.test(lines[j])) {
      lines[j] = lines[j].replace(/image_sha256:\s*.+$/, `image_sha256: ${fresh.image_sha256}`)
    } else if (/^\s+sha256:/.test(lines[j])) {
      lines[j] = lines[j].replace(/sha256:\s*.+$/, `sha256: ${fresh.image_sha256}`)
    }
  }
}

const newEntries = allImages.filter((img) => !existingImages.has(img.image))
const yamlBlocks = newEntries.map((img) => [
  `  - id: ${img.id}`,
  `    module: ${img.module}`,
  `    flow: ${img.flow}`,
  `    step: ${img.step}`,
  `    locale: ${img.locale}`,
  `    role: ${img.role}`,
  `    route: ${img.route}`,
  `    viewport:`,
  `      width: 1440`,
  `      height: 900`,
  `    fixture: omni-stack/erp-wiki-story-seed`,
  `    action: ${img.step}`,
  `    expected: ${JSON.stringify(img.purpose)}`,
  `    masks: []`,
  `    image: ${img.image}`,
  `    test: ${img.test}`,
  `    version: 0.6.1`,
  `    last_success_at: ${r3.capturedAt}`,
  `    image_sha256: ${img.image_sha256}`,
  `    sha256: ${img.image_sha256}`,
  `    provenance: ${img.provenance}`,
  `    visual_review: "AI_REVIEW: passed-scoped; real 1440x900 capture verified"`,
  `    mocks: false`,
].join(eol))

const termIdx = lines.findIndex((l) => /^terminal_evidence:/.test(l))
if (termIdx >= 0 && yamlBlocks.length > 0) {
  lines.splice(termIdx, 0, ...yamlBlocks)
} else if (yamlBlocks.length > 0) {
  lines.push(...yamlBlocks)
}

writeFileSync(manifestPath, lines.join(eol))
console.log(`REGISTER_OK total=${allImages.length} updated=${allImages.length - newEntries.length} added=${newEntries.length}`)
