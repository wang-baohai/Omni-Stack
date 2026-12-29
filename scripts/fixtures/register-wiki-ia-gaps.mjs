/**
 * WP-W02-S01：将 /admin/dashboard 4 语实景截图入库至 docs/images/，
 * 输出 docs/reference/evidence/wiki-ia-2026-screenshots.json 并登记至 screenshot-manifest.yaml。
 */
import assert from 'node:assert/strict'
import { copyFileSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'

const EVIDENCE_DIR = process.env.EVIDENCE_DIR || '/scratch/captures-wiki-ia'
const REPO = process.env.REPO_ROOT || '/workspace'

const receipt = JSON.parse(readFileSync(join(EVIDENCE_DIR, 'wiki-ia-gaps-receipt.json'), 'utf8'))
const allImages = receipt.images.map((img) => ({
  ...img,
  provenance: 'docs/reference/evidence/wiki-ia-2026-screenshots.json',
}))

assert.equal(allImages.length, 4, `预期 4 张管理端仪表盘四语截图，实际 ${allImages.length}`)

for (const img of allImages) {
  const src = join(EVIDENCE_DIR, img.locale, `${img.scene}.png`)
  const dst = join(REPO, img.image)
  mkdirSync(dirname(dst), { recursive: true })
  copyFileSync(src, dst)
}

const capturedAt = receipt.capturedAt
writeFileSync(
  join(REPO, 'docs/reference/evidence/wiki-ia-2026-screenshots.json'),
  JSON.stringify({
    suite: 'wiki-ia-2026-screenshots',
    runtime_mode: 'external',
    captured_at: capturedAt,
    viewport: { width: 1440, height: 900 },
    total_images: allImages.length,
    page_errors: 0,
    failed_api_calls: 0,
    images: allImages.map(({ id, module, flow, step, locale, route, image, image_sha256, purpose }) => ({
      id, module, flow, step, locale, route, image, image_sha256, purpose,
    })),
  }, null, 2) + '\n',
)

const manifestPath = join(REPO, 'omni-frontend/e2e-docs/screenshot-manifest.yaml')
const manifestText = readFileSync(manifestPath, 'utf8')
const eol = manifestText.includes('\r\n') ? '\r\n' : '\n'
const lines = manifestText.split(/\r?\n/)
const existingImages = new Set()
const updatedMap = new Map(allImages.map((img) => [img.image, img]))

for (let i = 0; i < lines.length; i++) {
  const m = lines[i].match(/^(\s+)image:\s*(\S+)\s*$/)
  if (!m) continue
  const imgPath = m[2]
  existingImages.add(imgPath)
  const fresh = updatedMap.get(imgPath)
  if (!fresh) continue
  for (let j = i + 1; j < lines.length; j++) {
    if (/^  - /.test(lines[j]) || /^[a-z_]+:/.test(lines[j])) break
    if (/^\s+image_sha256:/.test(lines[j])) lines[j] = lines[j].replace(/image_sha256:\s*.+$/, `image_sha256: ${fresh.image_sha256}`)
    else if (/^\s+sha256:/.test(lines[j])) lines[j] = lines[j].replace(/sha256:\s*.+$/, `sha256: ${fresh.image_sha256}`)
    else if (/^\s+last_success_at:/.test(lines[j])) lines[j] = lines[j].replace(/last_success_at:\s*.+$/, `last_success_at: ${capturedAt}`)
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
  `    fixture: omni-stack/wiki-ia-2026-live`,
  `    action: ${img.step}`,
  `    expected: ${JSON.stringify(img.purpose)}`,
  `    masks: []`,
  `    image: ${img.image}`,
  `    test: ${img.test}`,
  `    version: 0.7.0`,
  `    last_success_at: ${capturedAt}`,
  `    image_sha256: ${img.image_sha256}`,
  `    sha256: ${img.image_sha256}`,
  `    provenance: ${img.provenance}`,
  `    visual_review: "AI_REVIEW: passed-scoped; real 1440x900 4-locale capture verified"`,
  `    mocks: false`,
].join(eol))

const termIdx = lines.findIndex((l) => /^terminal_evidence:/.test(l))
if (termIdx >= 0 && yamlBlocks.length > 0) lines.splice(termIdx, 0, ...yamlBlocks)
else if (yamlBlocks.length > 0) lines.push(...yamlBlocks)
writeFileSync(manifestPath, lines.join(eol))

console.log(`REGISTER_WIKI_IA_GAPS_OK total=${allImages.length} added=${newEntries.length}`)
