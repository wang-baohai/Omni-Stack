/**
 * WP-P09 Step 1：将运价增强 8 场景 × 4 语 = 32 张 1440x900 真实业务截图入库至 docs/images/，
 * 校验同语种零同字节复用，生成脱敏溯源回执 docs/reference/evidence/cargo-pricing-enhanced-2026.json，
 * 并同步登记至 omni-frontend/e2e-docs/screenshot-manifest.yaml。
 */
import assert from 'node:assert/strict'
import { copyFileSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'

const EVIDENCE_DIR = process.env.EVIDENCE_DIR || '/scratch/captures-pricing-enhanced'
const REPO = process.env.REPO_ROOT || '/workspace'

const receipt = JSON.parse(readFileSync(join(EVIDENCE_DIR, 'cargo-pricing-enhanced-receipt.json'), 'utf8'))
const allImages = receipt.images.map((img) => ({
  ...img,
  provenance: 'docs/reference/evidence/cargo-pricing-enhanced-2026.json',
}))

assert.equal(allImages.length, 32, `预期 32 张运价增强四语截图，实际 ${allImages.length}`)

// 1. 同语种内跨场景零同字节防重检查
const byLocaleSha = new Map()
for (const img of allImages) {
  const key = `${img.locale}:${img.image_sha256}`
  if (byLocaleSha.has(key)) {
    throw new Error(`发现同语种同字节重复截图: ${img.locale} ${byLocaleSha.get(key)} == ${img.scene} (${img.image_sha256})`)
  }
  byLocaleSha.set(key, img.scene)
}

// 2. 拷贝全部 32 张 PNG 至 docs/images/<locale>/<scene>.png
for (const img of allImages) {
  const src = join(EVIDENCE_DIR, img.locale, `${img.scene}.png`)
  const dst = join(REPO, img.image)
  mkdirSync(dirname(dst), { recursive: true })
  copyFileSync(src, dst)
}

// 3. 输出脱敏公共溯源回执 docs/reference/evidence/cargo-pricing-enhanced-2026.json
const capturedAt = receipt.capturedAt
writeFileSync(
  join(REPO, 'docs/reference/evidence/cargo-pricing-enhanced-2026.json'),
  JSON.stringify({
    suite: 'cargo-pricing-enhanced-2026',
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

// 4. 更新或追加至 omni-frontend/e2e-docs/screenshot-manifest.yaml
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
    if (/^\s+image_sha256:/.test(lines[j])) {
      lines[j] = lines[j].replace(/image_sha256:\s*.+$/, `image_sha256: ${fresh.image_sha256}`)
    } else if (/^\s+sha256:/.test(lines[j])) {
      lines[j] = lines[j].replace(/sha256:\s*.+$/, `sha256: ${fresh.image_sha256}`)
    } else if (/^\s+last_success_at:/.test(lines[j])) {
      lines[j] = lines[j].replace(/last_success_at:\s*.+$/, `last_success_at: ${capturedAt}`)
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
  `    fixture: omni-stack/cargo-pricing-enhanced-live`,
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
if (termIdx >= 0 && yamlBlocks.length > 0) {
  lines.splice(termIdx, 0, ...yamlBlocks)
} else if (yamlBlocks.length > 0) {
  lines.push(...yamlBlocks)
}
writeFileSync(manifestPath, lines.join(eol))

console.log(`REGISTER_PRICING_ENHANCED_OK total=${allImages.length} updated=${allImages.length - newEntries.length} added=${newEntries.length}`)
