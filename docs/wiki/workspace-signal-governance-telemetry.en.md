# Business Signal Card 4-Card Cap Governance, Concurrent A/B Bucketing & Zero-PII Beacon Telemetry

> In one sentence: The biggest risk of an IA redesign isn't how it looks on launch day—it's that three months later every business team wants to cram "our card is important too" onto the home screen. Using real source code, this article explains how Omni-Stack locks the 4-card cap and rejects vague requirement wording via compile- and unit-test-level enforcement, and validates whether the workspace redesign actually improves workflow efficiency using deterministic A/B bucketing + zero-PII Nginx beacons.

## 1. Guarding the Home Page with Code & Unit Tests: Why Verbal Agreements Fail

Almost every enterprise product has review minutes stating "no more than 4 cards on the home page," yet six months later there are 12. The root cause is simple: verbal guidelines have no machine gatekeeper.

Omni-Stack encodes signal card governance directly in omni-frontend/src/utils/workspace-signals.ts and enforces it in CI via unit tests in workspace-signals-governance.test.ts:

- Unique Capacity Limit (A3): WORKSPACE_SIGNAL_CARD_CAPACITY = 4. Total registry capacity equals the maximum first-screen render capacity—no "hidden secondary card pool" is allowed. Adding a 5th card requires retiring an existing card first, preventing zombie cards at the root.
- Pain-Point Admission Regex (A4): Every registered card must specify painPointStatement, painPointOwner, and painPointEvidenceRef. The validator uses regexes to reject vague slogans like "improve efficiency / easy to view / at a glance" and requires observable actions, frequencies, or exception terms (such as daily, overdue, pending, reconcile, troubleshoot, backlog).
- Mandatory Action Loop: Every card must declare a permission code ending with :overview:list and a real action route starting with /admin/, and maxMetrics must be 2 or 3 (prohibiting full ECharts dashboards or paginated tables inside first-screen cards).

![Personal workspace signal card zone: enforces the unit-tested 4-card registry cap with direct action links](../images/en-US/platform-workspace.png)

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

## 2. Concurrent A/B Deterministic Bucketing: Scientific Rollout with Zero Backend Changes

Once signal cards launch, how do you objectively verify whether showing signal cards gets users to business pages faster than the pure app catalog? The standard approach is a concurrent A/B experiment (treatment shows signal cards, control hides them).

To avoid adding an experiment database and remote bucketing RPC to the backend, Omni-Stack computes an FNV-1a 32-bit deterministic hash of ws-signal:${tenantId}:${userId} modulo 100 on the frontend:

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

This pure function under 20 lines guarantees three experimental properties simultaneously:

1. Cross-device stability: The same user in the same tenant always lands in the same bucket across desktop, laptop, and page refreshes—never causing cards to flicker in and out.
2. Monotonic ramp-up: As rolloutPercent increases from 20% to 50% to 100%, users already in the treatment group stay in treatment, preventing sample contamination.
3. Zero external dependencies: Pure math—works offline and is 100% reproducible in unit tests.

## 3. Zero-PII, Zero-Blocking Same-Origin Nginx Beacon Telemetry

With bucketing in place, the next step is measuring click-through conversion across signal_card, app_catalog, app_drawer, and recent_entry. Introducing a heavy analytics SDK or a new backend tracking microservice adds maintenance overhead and risks leaking usernames, document numbers, or other PII into logs.

Omni-Stack takes a deliberately restrained approach: the frontend calls native navigator.sendBeacon to a same-origin Nginx endpoint /_ws_beacon with minimal whitelisted query parameters; Nginx immediately returns 204 and writes structured access logs—zero backend code changes, zero navigation blocking.

```mermaid
flowchart LR
    CLICK["User Clicks Entry<br/>Card/Catalog/Drawer/Rec"] --> BUILD["buildWorkspaceBeaconUrl<br/>Whitelisted Params"]
    BUILD --> HASH["hashTelemetryUserId<br/>FNV-1a 8-char Digest"]
    HASH --> BEACON["navigator.sendBeacon<br/>Same-origin /_ws_beacon"]
    BEACON --> NGINX["Nginx /_ws_beacon<br/>204 + Structured Log"]
    BEACON -. "Silent catch" .-> NAV["Continue Routing<br/>Never Blocks UX"]
```

![Platform observability overview dashboard: combines same-origin beacon logs with platform metrics to evaluate real post-redesign efficiency](../images/en-US/monitor-platform.png)

Look at the core implementation: only seven whitelisted short parameters (v/s/m/c/b/t/u) are allowed, every identifier is cleaned via sanitizeToken, and the user ID is transformed into an 8-character hex one-way digest via hashTelemetryUserId—never carrying usernames, tokens, route queries, or business document IDs:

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

::: warning Security Red Line: Why Never Send Raw userId or URL Queries in Beacons?
Nginx access logs are typically aggregated into observability platforms queried by analytics teams. Forwarding raw usernames or full business URLs would leak document numbers, customer names, or identities into lower-classification analytics pipelines. Whitelisted short parameters plus an FNV-1a one-way digest allow deduplicated UV and retention analysis by u while strictly upholding the zero-PII boundary.
:::

## 4. Further Reading

- IA Overview: [Personal Workspace Information Architecture (IA) Evolution](workspace-ia-evolution.en.md)
- Navigation & Performance: [Unified App Drawer, 5 Domains / 16 Apps Grouping & Zero-Blocking Initial Load](workspace-navigation-and-perf.en.md)
- Illustrated Tutorial: [Platform Global & Workspace Usage Guide](usage-platform.en.md)
- Design Baseline: [Personal Workspace IA & Signal Card Governance Specification](../design/workspace-ia.md)
