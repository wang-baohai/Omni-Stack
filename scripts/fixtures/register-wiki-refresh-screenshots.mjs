/**
 * 将 Wiki 截图焕新工程（阶段 1 + 阶段 2 SRM/采购/资产 + 阶段 4 终版补采）采集的四语 PNG 统一入库 docs/images/，
 * 生成脱敏证据 docs/reference/evidence/wiki-screenshots-refresh-2026-12-23.json，
 * 并同步更新 omni-frontend/e2e-docs/screenshot-manifest.yaml（同时保持 sha256 与 image_sha256 一致）。
 */
import { createRequire } from 'node:module'
import { copyFileSync, existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'

const require = createRequire('/workspace/tools/omni-cli/package.json')
const YAML = require('yaml')

const root = '/workspace'
const captureRoot = process.env.CAPTURE_ROOT || '/evidence'
const receiptSpecs = (process.env.RECEIPT_PATHS || [
  'stage1/wiki-refresh-stage1-receipt.json',
  'stage2-srm/wiki-refresh-srm-receipt.json',
  'stage2-procurement/wiki-refresh-procurement-receipt.json',
  'stage2-asset/wiki-refresh-asset-receipt.json',
].join(',')).split(',').map((s) => s.trim()).filter(Boolean)

const evidenceRel = process.env.EVIDENCE_REL || 'docs/reference/evidence/wiki-screenshots-refresh-2026-12-23.json'

const allImages = []
for (const rel of receiptSpecs) {
  const full = join(captureRoot, rel)
  if (!existsSync(full)) {
    throw new Error(`Missing receipt: ${full}`)
  }
  const receiptDir = dirname(full)
  const data = JSON.parse(readFileSync(full, 'utf8'))
  for (const img of data.images) {
    const srcPng = join(receiptDir, img.locale, `${img.scene}.png`)
    const dstPng = resolve(root, img.image)
    if (!existsSync(srcPng)) {
      throw new Error(`Missing captured PNG: ${srcPng}`)
    }
    mkdirSync(dirname(dstPng), { recursive: true })
    copyFileSync(srcPng, dstPng)
    allImages.push({
      ...img,
      captured_at: data.capturedAt,
      runtime_mode: data.runtimeMode,
      base_url: data.baseUrl,
    })
  }
}

const evidenceObj = {
  plan: 'WIKI-SCREENSHOTS-REFRESH-2026-12-23',
  captured_at: new Date().toISOString(),
  runtime_mode: 'external',
  total_images: allImages.length,
  images: allImages,
}
writeFileSync(resolve(root, evidenceRel), JSON.stringify(evidenceObj, null, 2) + '\n', 'utf8')

const manifestPath = resolve(root, 'omni-frontend/e2e-docs/screenshot-manifest.yaml')
const manifest = YAML.parse(readFileSync(manifestPath, 'utf8'))
if (!Array.isArray(manifest.screenshots)) {
  throw new Error('Unexpected screenshot-manifest.yaml structure')
}

const indicesByImage = new Map()
manifest.screenshots.forEach((item, idx) => {
  const list = indicesByImage.get(item.image) || []
  list.push(idx)
  indicesByImage.set(item.image, list)
})

let updatedEntries = 0
let addedEntries = 0

for (const img of allImages) {
  const indices = indicesByImage.get(img.image)
  if (indices && indices.length > 0) {
    for (const idx of indices) {
      const prev = manifest.screenshots[idx]
      const updated = {
        ...prev,
        viewport: img.viewport,
        route: prev.route || img.route,
        test: img.test,
        evidence: evidenceRel,
        captured_at: img.captured_at,
        image_sha256: img.image_sha256,
      }
      if ('sha256' in updated) {
        updated.sha256 = img.image_sha256
      }
      manifest.screenshots[idx] = updated
      updatedEntries++
    }
  } else {
    manifest.screenshots.push({
      id: img.id,
      module: img.module,
      flow: img.flow,
      step: img.step,
      locale: img.locale,
      role: img.role,
      route: img.route,
      viewport: img.viewport,
      fixture: 'omni-stack/erp-full-wiki-refresh-2026-12-23',
      version: '0.6.1',
      purpose: img.purpose,
      image: img.image,
      test: img.test,
      evidence: evidenceRel,
      captured_at: img.captured_at,
      image_sha256: img.image_sha256,
    })
    addedEntries++
  }
}

writeFileSync(manifestPath, YAML.stringify(manifest, { lineWidth: 0 }), 'utf8')
console.log(`REGISTER_OK copied=${allImages.length} updated=${updatedEntries} added=${addedEntries} total=${manifest.screenshots.length}`)
