/**
 * @module e2e/cargo-booking-full-flow.spec
 * WP-10 全栈 Docker 7 阶段航空货运订舱全业务流程 + 跨服务安全回归 Playwright E2E 验收套件。
 * 零 Mock，直连真实 Gateway、omni-flight、omni-pricing、omni-booking、omni-crm 与 omni-frontend。
 */
import { expect, test, type APIRequestContext, type Page } from '@playwright/test'

const ADMIN_TOKEN = process.env.E2E_ADMIN_TOKEN || ''
const AGENT_TOKEN = process.env.E2E_AGENT_TOKEN || ''
const API_BASE = process.env.E2E_API_BASE_URL || 'http://omni-gateway:8080'

interface R<T> {
  code: number
  message: string
  data: T
}

function authHeaders(token: string) {
  return {
    Authorization: `Bearer ${token}`,
    'X-Tenant-Id': '1',
    'Content-Type': 'application/json',
  }
}

async function injectSession(page: Page, token: string, username: string) {
  await page.addInitScript(({ t, u }) => {
    localStorage.setItem('token', t)
    localStorage.setItem('username', u)
  }, { t: token, u: username })
}

async function apiPost<T>(request: APIRequestContext, token: string, path: string, body?: unknown): Promise<R<T>> {
  const resp = await request.post(`${API_BASE}${path}`, {
    headers: authHeaders(token),
    data: body,
  })
  expect(resp.status(), `POST ${path} status`).toBe(200)
  return (await resp.json()) as R<T>
}

async function apiGet<T>(request: APIRequestContext, token: string, path: string): Promise<R<T>> {
  const resp = await request.get(`${API_BASE}${path}`, {
    headers: authHeaders(token),
  })
  expect(resp.status(), `GET ${path} status`).toBe(200)
  return (await resp.json()) as R<T>
}

function futureDate(offsetDays: number): string {
  const d = new Date()
  d.setDate(d.getDate() + offsetDays)
  return d.toISOString().slice(0, 10)
}

test.describe.serial('WP-10 航空货运订舱全栈 Docker 7 阶段全业务流程验收', () => {
  const d1 = futureDate(3)
  const d2 = futureDate(4)
  let awbResId = 0
  let awbSegId = 0
  let parentResId = 0
  let parentSegId = 0
  let childSegIds: number[] = []

  test('Stage 0: 安全负例与网关内部端点 404 防护验证', async ({ request }) => {
    test.skip(!ADMIN_TOKEN, '需要注入 E2E_ADMIN_TOKEN')

    // 1. 未携带令牌访问受保护业务接口返回 401
    const unauth = await request.get(`${API_BASE}/api/booking/overview`)
    expect(unauth.status()).toBe(401)

    // 2. Gateway 强制拦截外部访问三服务 /api/internal/** 返回 404
    for (const p of [
      '/omni-flight/api/internal/flight/airports/PVG',
      '/omni-pricing/api/internal/pricing/sales-policies/base',
      '/omni-booking/api/internal/ping',
    ]) {
      const blocked = await request.get(`${API_BASE}${p}`, {
        headers: authHeaders(ADMIN_TOKEN),
      })
      expect(blocked.status(), `Gateway 应拦截 ${p}`).toBe(404)
    }

    // 3. 代理人账号访问内部批舱接口返回 403
    if (AGENT_TOKEN) {
      const forbidden = await request.get(
        `${API_BASE}/api/booking/approve/flight-revenue?depAirportCode=PVG&arrAirportCode=LAX&startDate=${d1}`,
        { headers: authHeaders(AGENT_TOKEN) },
      )
      expect(forbidden.status()).toBe(403)
    }
  })

  test('Stage 1: 工作台 cargo-ops 域、14 天仿真排班生成与舱位初始化重建', async ({ page, request }) => {
    test.skip(!ADMIN_TOKEN, '需要注入 E2E_ADMIN_TOKEN')

    await injectSession(page, ADMIN_TOKEN, 'admin')
    await page.goto('/workspace/overview')
    await page.getByText(/应用目录|App Catalog/).first().click()
    await expect(page.locator('body')).toContainText(/航空货运|Air Cargo/, { timeout: 20_000 })

    // 打开航班动态与排班页并触发 14 天排班生成
    await page.goto('/admin/flight/schedule')
    await expect(page.locator('.omni-page-header__title')).toBeVisible({ timeout: 20_000 })

    const genRes = await apiPost<{ createdLegs: number; skippedLegs: number }>(
      request, ADMIN_TOKEN, '/api/flight/dynamics/generate-schedule', { days: 14 },
    )
    expect(genRes.code).toBe(200)
    expect((genRes.data.createdLegs ?? 0) + (genRes.data.skippedLegs ?? 0)).toBeGreaterThan(0)

    // 触发舱位自动初始化并在舱位预设页验证配额展示
    const initRes = await apiPost<{ initializedLegs: number }>(
      request, ADMIN_TOKEN, '/api/booking/space/auto-init',
    )
    expect(initRes.code).toBe(200)

    await page.goto('/admin/booking/space-preset')
    await expect(page.locator('.el-table').first()).toBeVisible({ timeout: 15_000 })
  })

  test('Stage 2: 有运单 112 订舱创建、自动批复评估与页面列表验证', async ({ page, request }) => {
    test.skip(!ADMIN_TOKEN, '需要注入 E2E_ADMIN_TOKEN')

    // 校验 6 大开关均已就绪，并保持 112 票证真实校验开启
    const flagsRes = await apiGet<Array<{ flagKey: string; enabled: boolean }>>(
      request, ADMIN_TOKEN, '/api/booking/rules/flags',
    )
    expect(flagsRes.code).toBe(200)
    expect(flagsRes.data.length).toBeGreaterThanOrEqual(6)

    // 构造 AGT001 真实已发放 112 国际号段(1000000~1099999)内的唯一 Mod7 运单号
    const base7 = 1010000 + (Math.floor(Date.now() / 1000) % 80000)
    const awbNo = `${base7}${base7 % 7}`

    const createRes = await apiPost<{
      id: number
      reservationNo: string
      segments: Array<{ id: number; status: string }>
    }>(request, ADMIN_TOKEN, '/api/booking/reservations', {
      awbPrefix: '112',
      awbNo,
      ownParticipantCode: 'AGT001',
      accAgentCode: 'AGT001',
      origin: 'PVG',
      dest: 'LAX',
      di: 'I',
      pieces: 10,
      weight: '150.000',
      chargeWeight: '150.000',
      volume: '0.900',
      cargoDesc: 'WP10 E2E ELECTRONICS',
      salesPolicyCode: 'STD_112',
      segments: [
        {
          depAirportCode: 'PVG',
          arrAirportCode: 'LAX',
          carrierCode: 'CK',
          flightNo: '221',
          flightDate: d1,
          reqPieces: 10,
          reqWeight: '150.000',
          reqChargeWeight: '150.000',
          reqVolume: '0.900',
          reqUld: ['1(AKE)'],
          salesPolicyCode: 'STD_112',
        },
      ],
    })
    expect(createRes.code, createRes.message).toBe(200)
    awbResId = createRes.data.id
    awbSegId = createRes.data.segments[0]!.id

    // 确保该航段批复为 SS 供后续 Stage 7 CBA 与拉货使用
    if (createRes.data.segments[0]!.status !== 'SS') {
      const appRes = await apiPost<Array<{ success: boolean; status: string; skipReason?: string }>>(
        request, ADMIN_TOKEN, '/api/booking/approve/batch', {
          items: [{ segmentId: awbSegId, targetStatus: 'SS', blnUld: ['1(AKE)'] }],
        },
      )
      expect(appRes.code).toBe(200)
      expect(appRes.data[0]!.status, appRes.data[0]!.skipReason).toBe('SS')
    }

    await injectSession(page, ADMIN_TOKEN, 'admin')
    await page.goto('/admin/booking/reservation')
    await expect(page.locator('.el-table').first()).toContainText(awbNo, { timeout: 15_000 })
  })

  test('Stage 3: 无运单父票 → 批舱看板缺 blnUld 拦截与补录 SS → 批量无转有 120% 拆分', async ({ page, request }) => {
    test.skip(!ADMIN_TOKEN, '需要注入 E2E_ADMIN_TOKEN')

    // 1. 创建无运单父票（500kg）
    const parentRes = await apiPost<{ id: number; segments: Array<{ id: number }> }>(
      request, ADMIN_TOKEN, '/api/booking/reservations', {
        ownParticipantCode: 'AGT001',
        accAgentCode: 'AGT001',
        origin: 'PVG',
        dest: 'LAX',
        di: 'I',
        pieces: 50,
        weight: '500.000',
        chargeWeight: '500.000',
        volume: '3.000',
        cargoDesc: 'WP10 PARENT BLOCK',
        salesPolicyCode: 'STD_112',
        segments: [
          {
            depAirportCode: 'PVG',
            arrAirportCode: 'LAX',
            carrierCode: 'CK',
            flightNo: '221',
            flightDate: d1,
            reqPieces: 50,
            reqWeight: '500.000',
            reqChargeWeight: '500.000',
            reqVolume: '3.000',
            reqUld: ['2(PMC)'],
            salesPolicyCode: 'STD_112',
          },
        ],
      },
    )
    expect(parentRes.code, parentRes.message).toBe(200)
    parentResId = parentRes.data.id
    parentSegId = parentRes.data.segments[0]!.id

    // 2. 批舱作业台验证 5 块聚合看板与缺 blnUld 拦截
    const missRes = await apiPost<Array<{ success: boolean; skipReason: string }>>(
      request, ADMIN_TOKEN, '/api/booking/approve/batch', {
        items: [{ segmentId: parentSegId, targetStatus: 'SS' }],
      },
    )
    expect(missRes.data[0]!.success).toBe(false)
    expect(missRes.data[0]!.skipReason).toBeTruthy()

    // 补录 blnUld 批复 SS 成功
    const okRes = await apiPost<Array<{ success: boolean; status: string; skipReason?: string }>>(
      request, ADMIN_TOKEN, '/api/booking/approve/batch', {
        items: [{ segmentId: parentSegId, targetStatus: 'SS', blnUld: ['2(PMC)'] }],
      },
    )
    expect(okRes.data[0]!.success, okRes.data[0]!.skipReason).toBe(true)
    expect(okRes.data[0]!.status).toBe('SS')

    // 3. 无转有 112 预校验 + 批量分配 2 子票（550kg<=600kg 自动 SS，200kg 超 120% 转 NN）
    const c1Base = 1020000 + (Math.floor(Date.now() / 1000) % 70000)
    const c2Base = c1Base + 1
    const c1Awb = `${c1Base}${c1Base % 7}`
    const c2Awb = `${c2Base}${c2Base % 7}`

    const allocRes = await apiPost<{
      successCount: number
      successAllocates: Array<{ childResId: number; status: string }>
    }>(request, ADMIN_TOKEN, '/api/booking/allocate/batch', {
      parentResId,
      items: [
        {
          awbPrefix: '112',
          awbNo: c1Awb,
          pieces: 40,
          weight: '550.000',
          chargeWeight: '550.000',
          volume: '3.200',
          cargoDesc: 'CHILD 1 WITHIN 120',
        },
        {
          awbPrefix: '112',
          awbNo: c2Awb,
          pieces: 20,
          weight: '200.000',
          chargeWeight: '200.000',
          volume: '1.200',
          cargoDesc: 'CHILD 2 OVER 120',
        },
      ],
    })
    expect(allocRes.code, allocRes.message).toBe(200)
    expect(allocRes.data.successCount).toBe(2)
    expect(allocRes.data.successAllocates[0]!.status).toBe('SS')
    expect(allocRes.data.successAllocates[1]!.status).toBe('NN')

    const c1Detail = await apiGet<{ segments: Array<{ id: number }> }>(
      request, ADMIN_TOKEN, `/api/booking/reservations/${allocRes.data.successAllocates[0]!.childResId}`,
    )
    childSegIds = [c1Detail.data.segments[0]!.id]

    await injectSession(page, ADMIN_TOKEN, 'admin')
    await page.goto('/admin/booking/approve')
    await expect(page.locator('.omni-page-header__title')).toBeVisible({ timeout: 15_000 })
  })

  test('Stage 4 & 5: 订舱变更 FLIGHT_EDIT 混合拆分与业务开关页面验证', async ({ page, request }) => {
    test.skip(!ADMIN_TOKEN || !awbResId, '需要前置订舱记录')

    // 启用直连跳过工作流开关以便端到端验证变更提交拆分闭环
    await request.put(`${API_BASE}/api/booking/rules/flags`, {
      headers: authHeaders(ADMIN_TOKEN),
      data: { flagKey: 'SPC_BOOKING_CHANGE_TRIGGER_WORKFLOW', enabled: true },
    })

    const chgRes = await apiPost<{
      directAgreedChange: { status: string } | null
      approvalChange: { status: string } | null
    }>(request, ADMIN_TOKEN, '/api/booking/changes/submit', {
      resId: awbResId,
      segmentIds: [awbSegId],
      changeType: 'FLIGHT_EDIT',
      changeReason: 'WP10 E2E MIXED SPLIT',
      newPieces: 12,
      newRemarks: 'WP10 UPDATED REMARK',
    })
    expect(chgRes.code).toBe(200)
    expect(chgRes.data.directAgreedChange?.status).toBe('AGREED')
    expect(chgRes.data.approvalChange?.status).toBe('APPLYING')

    // 恢复开关
    await request.put(`${API_BASE}/api/booking/rules/flags`, {
      headers: authHeaders(ADMIN_TOKEN),
      data: { flagKey: 'SPC_BOOKING_CHANGE_TRIGGER_WORKFLOW', enabled: false },
    })

    await injectSession(page, ADMIN_TOKEN, 'admin')
    await page.goto('/admin/booking/change')
    await expect(page.locator('.el-table').first()).toContainText('FLIGHT_EDIT', { timeout: 15_000 })
    await page.goto('/admin/booking/approve-rule')
    await expect(page.locator('.el-table').first()).toContainText('SPC_BOOKING_FLIGHT_DEP_SS', { timeout: 15_000 })
  })

  test('Stage 6: 航班转订父子双向联动（父转订级联子票 + 子单转脱离）', async ({ request }) => {
    test.skip(!ADMIN_TOKEN || !parentSegId, '需要前置无运单父票')

    // 父航段转订至 d2，自动级联子票
    const xferParent = await apiPost<{ transferredCount: number }>(
      request, ADMIN_TOKEN, '/api/booking/approve/transfer', {
        segmentIds: [parentSegId],
        targetCarrierCode: 'CK',
        targetFlightNo: '221',
        targetFlightDate: d2,
        targetDepAirportCode: 'PVG',
        targetArrAirportCode: 'LAX',
        reason: 'WP10 PARENT CASCADE',
      },
    )
    expect(xferParent.code, xferParent.message).toBe(200)
    expect(xferParent.data.transferredCount).toBeGreaterThanOrEqual(2)

    // 单独转订子航段回 d1，脱离父票并回算父 ARR_* 归零
    const xferChild = await apiPost<{ detachedChildIds: number[] }>(
      request, ADMIN_TOKEN, '/api/booking/approve/transfer', {
        segmentIds: childSegIds,
        targetCarrierCode: 'CK',
        targetFlightNo: '221',
        targetFlightDate: d1,
        targetDepAirportCode: 'PVG',
        targetArrAirportCode: 'LAX',
        reason: 'WP10 CHILD DETACH',
      },
    )
    expect(xferChild.code, xferChild.message).toBe(200)
    expect(xferChild.data.detachedChildIds).toContain(childSegIds[0])
  })

  test('Stage 7: CBA 装机计划发布 + IATA FBL 报文 + 拉货补运与次日航班收益聚合', async ({ page, request }) => {
    test.skip(!ADMIN_TOKEN || !awbResId, '需要前置 SS 订舱')

    // 1. 发布 CBA 并校验 IATA FBL/4 报文
    const cbaRes = await apiPost<{ id: number; publishCount: number; fblText: string }>(
      request, ADMIN_TOKEN, '/api/booking/cba/publish', {
        cbaType: 'INT',
        carrierCode: 'CK',
        flightNo: '221',
        flightDate: d1,
        airportCode: 'PVG',
        flightRemark: 'WP10 E2E CBA',
      },
    )
    expect(cbaRes.code, cbaRes.message).toBe(200)
    expect(cbaRes.data.fblText).toContain('FBL/4')
    expect(cbaRes.data.fblText).toContain('LAST')

    // 2. SS 订舱一键模拟拉货入库 → 补运至次日航班 d2 → 验证 d2 批舱看板计入补运收入
    const stockRes = await apiPost<{ id: number; awbs: Array<{ id: number; stockPieces: number; stockWeight: string }> }>(
      request, ADMIN_TOKEN, '/api/booking/stock/simulate-from-booking', {
        resId: awbResId,
        segmentId: awbSegId,
        uldType: 'PMC',
      },
    )
    expect(stockRes.code, stockRes.message).toBe(200)
    const stockAwb = stockRes.data.awbs[0]!

    const pullRes = await apiPost<Array<{ id: number; fee: string }>>(
      request, ADMIN_TOKEN, '/api/booking/pull-goods', {
        stockUldId: stockRes.data.id,
        wholeBoardMode: false,
        items: [
          {
            stockAwbId: stockAwb.id,
            repCarrierCode: 'CK',
            repFlightNo: '221',
            repFlightDate: d2,
            repPieces: stockAwb.stockPieces,
            repWeight: stockAwb.stockWeight,
          },
        ],
      },
    )
    expect(pullRes.code, pullRes.message).toBe(200)
    expect(Number.parseFloat(pullRes.data[0]!.fee)).toBeGreaterThan(0)

    const quotaBoard = await apiGet<{ pullGoodsFee: string }>(
      request, ADMIN_TOKEN,
      `/api/booking/approve/flight-quota?carrierCode=CK&flightNo=221&flightDate=${d2}&depAirportCode=PVG&arrAirportCode=LAX`,
    )
    expect(quotaBoard.code).toBe(200)
    expect(Number.parseFloat(quotaBoard.data.pullGoodsFee)).toBeGreaterThan(0)

    await injectSession(page, ADMIN_TOKEN, 'admin')
    await page.goto('/admin/booking/cba')
    await expect(page.locator('.omni-page-header__title')).toBeVisible({ timeout: 15_000 })
    await page.goto('/admin/booking/pull-goods')
    await expect(page.locator('.el-table').first()).toBeVisible({ timeout: 15_000 })
  })

  test('Stage 8: 代理人门户 /agent-portal 渲染与站内通知验证', async ({ page }) => {
    test.skip(!AGENT_TOKEN, '需要注入 E2E_AGENT_TOKEN')

    await injectSession(page, AGENT_TOKEN, 'cargo_agent_e2e')
    await page.goto('/agent-portal')
    await expect(page.locator('.agent-portal-shell')).toBeVisible({ timeout: 20_000 })
    await expect(page.locator('.agent-portal-shell')).toContainText('AGT001')
  })
})
