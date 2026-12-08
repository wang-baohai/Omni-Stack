/**
 * 将 WP-POLISH-04（及 WP-POLISH-06-S01 首页图）采集的真实四语截图入库 docs/images/，
 * 生成 docs/reference/evidence/erp-wiki-polish-2026-12-08.json 并同步更新 screenshot-manifest.yaml。
 * 严格保留既有条目的 id / module / flow / step / states / role，仅刷新 SHA-256 与溯源证据，
 * 且同步更新共享同一图片路径的所有条目。
 */
import { createRequire } from 'node:module'
import { copyFileSync, existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'

const require = createRequire('/workspace/tools/omni-cli/package.json')
const YAML = require('yaml')

const root = '/workspace'
const captureDir = process.env.CAPTURE_DIR || '/evidence/captures-polish'
const receiptNames = (process.env.RECEIPT_NAMES || 'polish-workspace-asset-receipt.json,polish-crm-log-mq-receipt.json,polish-platform-entries-receipt.json')
  .split(',')
  .map((s) => s.trim())
  .filter(Boolean)
const evidenceRel = process.env.EVIDENCE_REL || 'docs/reference/evidence/erp-wiki-polish-2026-12-08.json'

const allImages = []
for (const name of receiptNames) {
  const full = join(captureDir, name)
  if (!existsSync(full)) throw new Error(`Missing receipt: ${full}`)
  const data = JSON.parse(readFileSync(full, 'utf8'))
  for (const img of data.images) {
    const srcPng = join(captureDir, img.locale, `${img.scene}.png`)
    const dstPng = resolve(root, img.image)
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
  plan: 'ERP-WIKI-POLISH-2026',
  captured_at: new Date().toISOString(),
  runtime_mode: 'external',
  viewport: { width: 1440, height: 900 },
  total_images: allImages.length,
  images: allImages,
}
writeFileSync(resolve(root, evidenceRel), JSON.stringify(evidenceObj, null, 2) + '\n', 'utf8')

const manifestPath = resolve(root, 'omni-frontend/e2e-docs/screenshot-manifest.yaml')
const manifest = YAML.parse(readFileSync(manifestPath, 'utf8'))
if (!Array.isArray(manifest.screenshots)) {
  throw new Error('Unexpected screenshot-manifest.yaml structure')
}

// 按 image 路径聚合所有共享条目索引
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
      manifest.screenshots[idx] = {
        ...prev,
        viewport: img.viewport,
        route: prev.route || img.route,
        test: img.test,
        evidence: evidenceRel,
        captured_at: img.captured_at,
        image_sha256: img.image_sha256,
      }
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
      purpose: img.purpose,
      image: img.image,
      test: img.test,
      evidence: evidenceRel,
      captured_at: img.captured_at,
      image_sha256: img.image_sha256,
    })
    indicesByImage.set(img.image, [manifest.screenshots.length - 1])
    addedEntries++
  }
}

writeFileSync(manifestPath, YAML.stringify(manifest, { lineWidth: 0 }), 'utf8')
console.log(`REGISTER_OK images=${allImages.length} updatedEntries=${updatedEntries} addedEntries=${addedEntries} evidence=${evidenceRel}`)
