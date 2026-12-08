/**
 * ERP-WIKI 四语实景截图公共库（Docker Playwright external 模式）。
 * 支持已认证控制台页面与匿名公开入口页面（anonymous: true），自动遍历 zh-CN / en-US / ja-JP / ko-KR，
 * 强制浅色主题、校验 0 pageerror、0 原始 i18n 键、1440x900 分辨率并输出 PNG 与 SHA-256 溯源回执。
 */
import assert from 'node:assert/strict'
import { createHash } from 'node:crypto'
import { existsSync, mkdirSync, readdirSync, readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { createRequire } from 'node:module'

const require = createRequire(import.meta.url)

export const LOCALES = ['zh-CN', 'en-US', 'ja-JP', 'ko-KR']

export function loadPlaywright() {
  for (const candidate of [
    '/workspace/omni-frontend/node_modules/playwright',
    '/workspace/omni-frontend/node_modules/playwright-core',
    'playwright',
    'playwright-core',
  ]) {
    try {
      return require(candidate)
    } catch {
      // try next
    }
  }
  throw new Error('未找到 playwright 模块，请确认挂载了 omni-frontend/node_modules')
}

export function extractAdminToken(tokenPath) {
  const parsed = JSON.parse(readFileSync(tokenPath, 'utf8'))
  if (typeof parsed === 'string' && parsed.split('.').length === 3) return parsed
  for (const key of ['adminToken', 'accessToken', 'token', 'pilot', 'jwt']) {
    if (typeof parsed[key] === 'string' && parsed[key].split('.').length === 3) return parsed[key]
  }
  for (const val of Object.values(parsed)) {
    if (typeof val === 'string' && val.split('.').length === 3) return val
    if (val && typeof val === 'object') {
      for (const inner of Object.values(val)) {
        if (typeof inner === 'string' && inner.split('.').length === 3) return inner
      }
    }
  }
  throw new Error(`无法从 ${tokenPath} 提取 JWT 令牌`)
}

export function sha256(buf) {
  return createHash('sha256').update(buf).digest('hex')
}

const RAW_I18N_KEY_RE = /\b(?:common|workspace|masterPage|inventory|finance|salesPage|manufacturingPage|projectPage|hrPage|assetLedger|procurement)\.[A-Za-z][A-Za-z0-9_.]+\b/

/**
 * 在真实 Docker Playwright 中执行四语场景采集。
 */
export async function runCaptureSuite({ suiteName, scriptPath, scenes, requireToken = true }) {
  assert.ok(existsSync('/.dockerenv'), `${suiteName} 必须在 Docker 容器内运行`)
  const baseUrl = process.env.E2E_BASE_URL || 'http://omni-frontend:3000'
  const tokenPath = process.env.TOKEN_PATH || '/evidence/token-polish.json'
  const artifactDir = process.env.E2E_ARTIFACT_DIR || '/evidence/captures-polish'
  const token = requireToken ? extractAdminToken(tokenPath) : null

  const { chromium } = loadPlaywright()
  let executablePath
  if (existsSync('/ms-playwright')) {
    const dir = readdirSync('/ms-playwright').find((d) => d.startsWith('chromium-'))
    if (dir) {
      const candidate = join('/ms-playwright', dir, 'chrome-linux', 'chrome')
      if (existsSync(candidate)) executablePath = candidate
    }
  }
  const browser = await chromium.launch({ headless: true, executablePath, args: ['--no-sandbox'] })
  const receipt = {
    suite: suiteName,
    script: scriptPath,
    runtimeMode: 'external',
    baseUrl,
    capturedAt: new Date().toISOString(),
    viewport: { width: 1440, height: 900 },
    images: [],
    pageErrors: [],
    failedApiCalls: [],
  }

  async function settled(page) {
    await page.waitForLoadState('networkidle').catch(() => {})
    await page.waitForTimeout(450)
    for (const loader of await page.locator('.el-loading-mask:visible').all()) {
      await loader.waitFor({ state: 'hidden', timeout: 8000 }).catch(() => {})
    }
    await page.evaluate(() => document.fonts.ready)
  }

  async function createSessionContext(locale, anonymous) {
    const context = await browser.newContext({
      viewport: { width: 1440, height: 900 },
      locale,
      timezoneId: 'Asia/Shanghai',
      colorScheme: 'light',
    })
    context.setDefaultTimeout(25000)

    await context.route('**/api/**', async (route) => {
      const method = route.request().method()
      if (['GET', 'HEAD', 'OPTIONS'].includes(method)) return route.continue()
      return route.abort()
    })

    await context.addInitScript(({ jwt, lang, origin, isAnon }) => {
      if (location.origin !== origin) return
      localStorage.setItem('omni-lang', lang)
      localStorage.setItem('omni-theme', 'light')
      localStorage.setItem('vitepress-theme-appearance', 'light')
      if (!isAnon && jwt) {
        localStorage.setItem('token', jwt)
        localStorage.setItem('username', 'admin')
      } else {
        localStorage.removeItem('token')
        localStorage.removeItem('username')
      }
    }, { jwt: token, lang: locale, origin: baseUrl, isAnon: anonymous })

    const page = await context.newPage()
    return { context, page }
  }

  try {
    for (const locale of LOCALES) {
      const localeDir = join(artifactDir, locale)
      mkdirSync(localeDir, { recursive: true })

      const authScenes = scenes.filter((s) => !s.anonymous)
      const anonScenes = scenes.filter((s) => s.anonymous)

      for (const [isAnon, group] of [[false, authScenes], [true, anonScenes]]) {
        if (!group.length) continue
        const { context, page } = await createSessionContext(locale, isAnon)
        let activeScene = null
        page.on('pageerror', (err) => {
          receipt.pageErrors.push({ locale, scene: activeScene?.scene, message: err.message })
        })
        page.on('response', (res) => {
          const url = new URL(res.url())
          if (url.origin === baseUrl && url.pathname.startsWith('/api/') && res.status() >= 400) {
            if (!activeScene?.allowApi4xx) {
              receipt.failedApiCalls.push({ locale, scene: activeScene?.scene, path: url.pathname, status: res.status() })
            }
          }
        })

        for (const item of group) {
          activeScene = item
          await page.goto(`${baseUrl}${item.route}`, { waitUntil: 'domcontentloaded' })
          await settled(page)
          if (!isAnon && !item.allowLoginRedirect) {
            assert.ok(!/\/login(?:$|[?#])|\/menu-load-error/.test(page.url()), `[${locale}] ${item.scene} 被意外重定向至 ${page.url()}`)
          }

          if (item.prepare) {
            await item.prepare(page, locale)
            await settled(page)
          }

          const bodyText = await page.locator('body').innerText()
          const rawMatch = bodyText.match(RAW_I18N_KEY_RE)
          assert.ok(!rawMatch, `[${locale}] ${item.scene} 发现未翻译原始 i18n 键: ${rawMatch?.[0]}`)

          const filePath = join(localeDir, `${item.scene}.png`)
          const bytes = await page.screenshot({ path: filePath, fullPage: false, animations: 'disabled' })
          assert.equal(bytes.readUInt32BE(16), 1440, `${item.scene} 宽度不为 1440`)
          assert.equal(bytes.readUInt32BE(20), 900, `${item.scene} 高度不为 900`)

          receipt.images.push({
            id: `${item.scene}-${locale}`,
            scene: item.scene,
            module: item.module,
            flow: item.flow,
            step: item.step,
            locale,
            role: item.role || (isAnon ? 'anonymous' : 'admin'),
            route: item.route,
            viewport: { width: 1440, height: 900 },
            purpose: item.purpose,
            image: `docs/images/${locale}/${item.scene}.png`,
            test: scriptPath,
            image_sha256: sha256(bytes),
          })
        }

        await context.close()
      }
    }
  } finally {
    await browser.close()
  }

  assert.equal(receipt.pageErrors.length, 0, `捕获到 pageerror: ${JSON.stringify(receipt.pageErrors)}`)
  assert.equal(receipt.failedApiCalls.length, 0, `捕获到失败 API: ${JSON.stringify(receipt.failedApiCalls)}`)

  const receiptPath = join(artifactDir, `${suiteName}-receipt.json`)
  writeFileSync(receiptPath, JSON.stringify(receipt, null, 2) + '\n')
  console.log(`CAPTURE_OK suite=${suiteName} images=${receipt.images.length} receipt=${receiptPath}`)
}
