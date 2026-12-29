# 業務シグナルカード 4 枚上限ガバナンス、同期 A/B バケッティングとゼロ PII ビーコン計測

> この記事を一言で：IA 再構築で最も怖いのはリリース当日の見た目ではなく、3 か月後に各業務チームが「うちのカードも重要だ」とトップ画面へ詰め込み始めることです。本稿では実ソースコードをもとに、Omni-Stack がコンパイル・単体テストレベルの強制制約で 4 枚上限を固定し曖昧な要望文言を遮断する方法と、決定論的 A/B バケッティング＋ゼロ PII の Nginx ビーコンで改版効果を科学的に検証する仕組みを解説します。

## 1. コードと単体テストでトップ画面を守る：なぜ「口頭合意」ではダメなのか？

ほぼすべての業務システムに「トップ画面のカードは 4 枚まで」というレビュー議事録がありますが、半年後には 12 枚になりがちです。根本原因は、口頭ルールに機械的な番人がいないことです。

Omni-Stack はシグナルカードのガバナンスを omni-frontend/src/utils/workspace-signals.ts に直接実装し、CI の単体テスト workspace-signals-governance.test.ts で強制ゲートをかけています。

- 単一容量上限（A3）：WORKSPACE_SIGNAL_CARD_CAPACITY = 4。レジストリ総容量がそのまま初回描画の上限であり、「非表示の二次カードプール」は一切認めません。5 枚目を追加するには既存カードを 1 枚廃止する必要があり、ゾンビカードを根本から防ぎます。
- 課題登録正規表現（A4）：各カード登録時に painPointStatement、painPointOwner、painPointEvidenceRef が必須です。検証関数は「効率向上／見やすい／一目瞭然／improve efficiency」といった曖昧な文言を正規表現で弾き、観測可能な行動・頻度・異常語（daily、overdue、pending、照合、調査、滞留など）を含むことを強制します。
- 必須アクション閉ループ：各カードは :overview:list で終わる権限コードと /admin/ で始まる実アクションルートを宣言し、maxMetrics は 2 または 3 に限定されます（初回カード内への ECharts 大型グラフやページングテーブル埋め込みを禁止）。

![パーソナルワークスペースのシグナルカード表示領域：登録簿の単体テストで守られる最大 4 カード制限と直達アクション入口](../images/ja-JP/platform-workspace.png)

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

## 2. 同期 A/B 決定論的バケッティング：バックエンド変更ゼロの科学的ロールアウト

シグナルカード導入後、「シグナルカード表示」が「純粋なアプリカタログ入口」より本当に速く業務画面へ到達させるかを客観評価する標準手法が同期 A/B 実験（treatment は表示、control は非表示）です。

バックエンドに実験設定 DB やリモート割当 RPC を増やさないため、Omni-Stack はフロントエンドで ws-signal:${tenantId}:${userId} の FNV-1a 32-bit 決定論的ハッシュを 100 で割った余りを使います。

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

20 行未満のこの純粋関数は、3 つの実験要件を同時に満たします。

1. 端末横断の安定性：同一テナントの同一ユーザーはデスクトップ、ノート PC、再読込後も常に同じバケットに入り、「更新したらカードが消えた」というちらつきが起きません。
2. 単調な段階拡大：rolloutPercent を 20% → 50% → 100% へ引き上げても、すでに実験群にいるユーザーは実験群に留まり続け、サンプル汚染を防ぎます。
3. 外部依存ゼロ：純粋な数値計算のためオフラインでも動作し、単体テストで完全再現できます。

## 3. ゼロ PII・ゼロブロッキングの同一オリジン Nginx ビーコン計測

バケッティングの次は、signal_card、app_catalog、app_drawer、recent_entry の 4 入口のクリック転換を計測します。重い計測 SDK や専用バックエンドサービスを増やすと保守コストが膨らみ、ユーザー名や伝票番号などの PII（個人識別情報）を誤ってログへ出す危険も高まります。

Omni-Stack の解決策は極めて抑制的です。フロントエンドがブラウザ標準の navigator.sendBeacon で同一オリジン Nginx エンドポイント /_ws_beacon に最小限の短パラメータを送信し、Nginx が即座に 204 を返して構造化アクセスログへ記録する——バックエンド変更ゼロ、画面遷移ブロックゼロです。

```mermaid
flowchart LR
    CLICK["入口をクリック<br/>カード/一覧/ドロワー/履歴"] --> BUILD["buildWorkspaceBeaconUrl<br/>許可短パラメータ + 洗浄"]
    BUILD --> HASH["hashTelemetryUserId<br/>FNV-1a 8桁一方向要約"]
    HASH --> BEACON["navigator.sendBeacon<br/>同オリジン /_ws_beacon"]
    BEACON --> NGINX["Nginx /_ws_beacon<br/>204 応答 + 構造化ログ"]
    BEACON -. "静かに catch" .-> NAV["通常の画面遷移を実行<br/>計測失敗で業務停止なし"]
```

![プラットフォーム可観測性概要画面：同一オリジンのビーコンログと基盤メトリクスを合わせて入口刷新後の実効率を評価する](../images/ja-JP/monitor-platform.png)

コア実装では v/s/m/c/b/t/u の 7 つのホワイトリスト短パラメータのみを許可し、全識別子を sanitizeToken でサニタイズ、ユーザー ID は hashTelemetryUserId で 8 桁 16 進の一方向ダイジェストへ変換します。ユーザー名、トークン、ルート query、業務伝票番号は一切含めません。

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

::: warning セキュリティ境界：なぜビーコンに平文の userId や URL Query を含めてはいけないのか？
Nginx アクセスログは通常、分析チームが参照する可観測性基盤へ集約されます。平文のユーザー名や完全な業務 URL を通すと、伝票番号や顧客名、個人身元が低機密の分析パイプラインへ漏えいします。ホワイトリスト短パラメータ＋FNV-1a 一方向ダイジェストにより、u による重複除外 UV とリテンション集計を実現しつつゼロ PII 境界を厳守します。
:::

## 4. 関連記事

- IA 全体像：[パーソナルワークスペース情報アーキテクチャ（IA）の進化](workspace-ia-evolution.jp.md)
- ナビゲーションと性能：[統一アプリドロワー、5 ドメイン 16 アプリ分類と初回ゼロブロッキング読込](workspace-navigation-and-perf.jp.md)
- 画像付きチュートリアル：[プラットフォーム全体とワークスペース利用ガイド](usage-platform.jp.md)
- 設計ベースライン：[パーソナルワークスペース IA およびシグナルカードガバナンス仕様](../design/workspace-ia.md)
