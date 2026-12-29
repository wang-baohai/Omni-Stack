# 업무 시그널 카드 4장 상한 거버넌스, 동기 A/B 버킷팅 및 무 PII 비콘 텔레메트리

> 한 줄 요약: IA 개편에서 가장 두려운 것은 출시 당일 디자인이 아니라, 3개월 뒤 각 업무 팀이 "우리 카드도 중요하다"며 홈 화면에 카드를 밀어 넣는 일입니다. 이 문서는 실제 소스코드를 바탕으로 Omni-Stack이 컴파일·단위 테스트 수준 강제 제약으로 4장 상한을 잠그고 모호한 요구 문구를 차단하는 방법과, 결정론적 A/B 버킷팅 + 무 PII Nginx 비콘으로 개편 효과를 검증하는 방식을 설명합니다.

## 1. 코드와 단위 테스트로 홈 화면 지키기: 왜 "구두 합의"는 실패하는가?

거의 모든 백오피스 제품에 "홈 화면 카드는 4장 이하"라는 리뷰 회의록이 있지만 반년 뒤에는 12장이 됩니다. 근본 원인은 구두 규칙에 기계적 문지기가 없기 때문입니다.

Omni-Stack은 시그널 카드 거버넌스를 omni-frontend/src/utils/workspace-signals.ts에 직접 구현하고 CI 단계의 단위 테스트 workspace-signals-governance.test.ts로 강제 검증합니다.

- 단일 용량 상한(A3): WORKSPACE_SIGNAL_CARD_CAPACITY = 4. 레지스트리 총 용량이 곧 첫 화면 최대 렌더링 용량이며 "숨겨진 2차 카드 풀"을 허용하지 않습니다. 5번째 카드를 추가하려면 기존 카드 1장을 먼저 내려야 하므로 좀비 카드를 원천 차단합니다.
- 페인포인트 진입 정규식(A4): 각 카드 등록 시 painPointStatement, painPointOwner, painPointEvidenceRef를 필수로 입력해야 합니다. 검증 함수는 "효율 향상 / 보기 편함 / 한눈에 파악 / improve efficiency" 같은 모호한 문구를 정규식으로 차단하고, 관측 가능한 행동·빈도·이상 상태어(daily, overdue, pending, 대조, 점검, 적체 등)를 포함하도록 강제합니다.
- 강제 행동 폐루프: 각 카드는 :overview:list로 끝나는 권한 코드와 /admin/으로 시작하는 실제 행동 라우트를 선언해야 하며, maxMetrics는 2 또는 3으로 제한됩니다(첫 화면 카드에 대형 ECharts 차트나 페이지네이션 테이블 삽입 금지).

![개인 워크스페이스 시그널 카드 영역: 레지스트리 단위 테스트로 강제되는 4카드 상한과 즉시 처리 진입점](../images/ko-KR/platform-workspace.png)

<!-- omni:source path="omni-frontend/src/utils/workspace-signals.ts" -->
```typescript
export function validateSignalRegistry(cards: readonly WorkspaceSignalCardDefinition[]): void {
  if (cards.length > WORKSPACE_SIGNAL_CARD_CAPACITY) {
    throw new Error(
      `signal card count ${cards.length} exceeds unique capacity limit ${WORKSPACE_SIGNAL_CARD_CAPACITY}`,
    )
  }

  const seenIds = new Set<string>()
  for (const card of cards) {
    if (seenIds.has(card.id)) {
      throw new Error(`duplicate signal card id: ${card.id}`)
    }
    seenIds.add(card.id)

    if (!card.permissionCode.endsWith(':overview:list')) {
      throw new Error(`signal card ${card.id} permissionCode must end with :overview:list`)
    }
    if (!card.actionRoute.startsWith('/admin/')) {
      throw new Error(`signal card ${card.id} actionRoute must start with /admin/`)
    }
    if (card.maxMetrics !== 2 && card.maxMetrics !== 3) {
      throw new Error(`signal card ${card.id} maxMetrics must be 2 or 3`)
    }

    const statement = card.painPointStatement.trim()
    if (statement.length < 12 || statement.length > 160) {
      throw new Error(`signal card ${card.id} painPointStatement length out of range: ${statement.length}`)
    }
    if (FORBIDDEN_VAGUE_PAIN_POINT_PATTERN.test(statement)) {
      throw new Error(`signal card ${card.id} painPointStatement contains vague wording`)
    }
    if (!OBSERVABLE_PAIN_POINT_PATTERN.test(statement)) {
      throw new Error(`signal card ${card.id} painPointStatement lacks observable action or frequency`)
    }
    if (card.painPointOwner.trim() === '') {
      throw new Error(`signal card ${card.id} missing painPointOwner`)
    }
    if (!EVIDENCE_REF_PATTERN.test(card.painPointEvidenceRef.trim())) {
      throw new Error(`signal card ${card.id} invalid painPointEvidenceRef: ${card.painPointEvidenceRef}`)
    }
  }
}
```

## 2. 동기 A/B 결정론적 버킷팅: 백엔드 변경 없는 과학적 점진 배포

시그널 카드 출시 후 "시그널 카드 노출"이 "순수 앱 카탈로그 진입"보다 실제로 사용자를 업무 처리 화면으로 더 빠르게 이끄는지 객관적으로 판단하려면 동기 A/B 실험(treatment 노출, control 비노출)이 필요합니다.

백엔드에 실험 설정 DB와 원격 버킷팅 RPC를 추가하지 않기 위해, Omni-Stack은 프런트엔드에서 ws-signal:${tenantId}:${userId}에 대한 FNV-1a 32-bit 결정론적 해시를 100으로 나눈 나머지를 사용합니다.

<!-- omni:source path="omni-frontend/src/utils/workspace-signals.ts" -->
```typescript
export function isSignalCardBucketed(
  tenantId: number,
  userId: number,
  rolloutPercent: number,
): boolean {
  if (!Number.isFinite(tenantId) || !Number.isFinite(userId)) return false
  if (!Number.isFinite(rolloutPercent) || rolloutPercent <= 0) return false
  if (rolloutPercent >= 100) return true

  const input = `ws-signal:${tenantId}:${userId}`
  let hash = 0x811c9dc5
  for (let i = 0; i < input.length; i += 1) {
    hash ^= input.charCodeAt(i)
    hash = Math.imul(hash, 0x01000193) >>> 0
  }
  return hash % 100 < rolloutPercent
}
```

20줄 미만의 이 순수 함수는 세 가지 실험 공학 성질을 동시에 만족합니다.

1. 기기 간 일관성: 같은 테넌트의 같은 사용자는 사무실 PC, 노트북, 새로고침 이후에도 항상 같은 버킷에 배정되어 카드가 깜빡이며 사라지는 현상이 없습니다.
2. 단조 확장: rolloutPercent를 20% → 50% → 100%로 점진 확대해도 이미 실험군에 속한 사용자는 계속 실험군에 남아 표본 오염을 방지합니다.
3. 외부 의존성 제로: 순수 수학 계산이라 오프라인에서도 동작하며 단위 테스트로 정확히 재현할 수 있습니다.

## 3. 무 PII·무차단 동일 출처 Nginx 비콘 텔레메트리

실험 버킷팅 다음 단계는 signal_card, app_catalog, app_drawer, recent_entry 4개 진입면의 클릭 전환율을 수집하는 것입니다. 무거운 트래킹 SDK나 별도 백엔드 수집 마이크로서비스를 도입하면 유지보수 비용이 늘고 사용자명·전표번호 같은 PII(개인식별정보)가 로그에 섞일 위험이 커집니다.

Omni-Stack의 해법은 극도로 절제되어 있습니다. 프런트엔드가 브라우저 네이티브 navigator.sendBeacon으로 동일 출처 Nginx 엔드포인트 /_ws_beacon에 최소한의 단축 파라미터만 보내고, Nginx가 즉시 204를 반환하며 구조화 액세스 로그를 기록합니다 — 백엔드 코드 수정 제로, 라우팅 차단 제로.

```mermaid
flowchart LR
    CLICK["워크스페이스 진입 클릭<br/>카드/목록/서랍/최근방문"] --> BUILD["buildWorkspaceBeaconUrl<br/>허용 단축 파라미터 + 정제"]
    BUILD --> HASH["hashTelemetryUserId<br/>FNV-1a 8자리 단방향 요약"]
    HASH --> BEACON["navigator.sendBeacon<br/>동일 출처 /_ws_beacon"]
    BEACON --> NGINX["Nginx /_ws_beacon<br/>204 응답 + 구조화 로그"]
    BEACON -. "조용한 catch" .-> NAV["정상 라우트 이동 수행<br/>실패해도 업무 무차단"]
```

![플랫폼 관측 모니터링 개요 화면: 동일 출처 비컨 로그와 플랫폼 지표를 결합해 진입점 개편 후 실제 효율을 평가](../images/ko-KR/monitor-platform.png)

핵심 구현은 v/s/m/c/b/t/u 7개 화이트리스트 단축 파라미터만 허용하고, 모든 식별자를 sanitizeToken으로 정제하며, 사용자 ID는 hashTelemetryUserId로 8자리 16진 단방향 다이제스트로 변환합니다. 사용자명, 토큰, 라우트 query, 업무 전표번호는 일절 싣지 않습니다.

<!-- omni:source path="omni-frontend/src/utils/workspace-telemetry.ts" -->
```typescript
export function buildWorkspaceBeaconUrl(payload: WorkspaceClickPayload): string | null {
  if (!Number.isFinite(payload.tenantId) || !Number.isFinite(payload.userId)) return null
  const moduleCode = sanitizeToken(payload.moduleCode)
  if (moduleCode === '') return null

  const params = new URLSearchParams()
  params.set('v', '1')
  params.set('s', payload.surface)
  params.set('m', moduleCode)
  if (payload.cardId) {
    const cardId = sanitizeToken(payload.cardId)
    if (cardId !== '') params.set('c', cardId)
  }
  params.set('b', payload.bucket)
  params.set('t', String(Math.trunc(payload.tenantId)))
  params.set('u', hashTelemetryUserId(payload.tenantId, payload.userId))
  return `/_ws_beacon?${params.toString()}`
}
```

::: warning 보안 레드라인: 왜 비콘에 평문 userId나 URL Query를 넣으면 안 되나요?
Nginx 액세스 로그는 대개 분석 팀이 조회하는 관측 플랫폼으로 중앙 수집됩니다. 평문 사용자명이나 전체 업무 URL을 전달하면 전표번호, 고객명, 신원 정보가 낮은 보안 등급의 분석 파이프라인으로 유출될 수 있습니다. 화이트리스트 단축 파라미터와 FNV-1a 단방향 다이제스트를 통해 u 기준 중복 제거 UV와 실험 유지율을 집계하면서도 무 PII 원칙을 엄격히 지킵니다.
:::

## 4. 함께 읽기

- IA 개요: [개인 워크스페이스 정보 아키텍처(IA) 진화](workspace-ia-evolution.kr.md)
- 내비게이션 및 성능: [통합 앱 서랍, 5도메인 16앱 분류 및 첫 화면 무차단 로딩](workspace-navigation-and-perf.kr.md)
- 그림 튜토리얼: [플랫폼 전역 및 워크스페이스 사용 가이드](usage-platform.kr.md)
- 설계 기준선: [개인 워크스페이스 IA 및 시그널 카드 거버넌스 명세](../design/workspace-ia.md)
