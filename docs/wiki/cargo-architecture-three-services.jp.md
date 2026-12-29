# 5. 3 サービス分割・144 テーブル境界・スケジュールとスペース同期

> 航空貨物を初めて学ぶ方へ：「貨物専用機と旅客機ベリー、容積重量と請求重量、112 伝票モジュロ 7、無番号ブロック 120% 分票、CBA FBL/4、オフロード収益繰越」といった業界基礎にまだ馴染みがない場合は、まず本章冒頭の 3 篇の基礎入門を読んでから本稿のマイクロサービス設計へ進むのがおすすめです：[1. 航空貨物入門と IATA 共通言語](cargo-fundamentals-basics.jp.md) → [2. 予約・承認が複雑な理由と計算直感](cargo-fundamentals-mechanics.jp.md) → [3. 航空貨物のデジタル進化と将来展望](cargo-fundamentals-evolution.jp.md)。

物理面・ビジネス面の双方から見ると、航空貨物業務は性質の異なる 3 つのワークロードにまたがります。**上流スケジュール**（専用機・ベリー・RFS テンプレートに基づき 14 日分の販売可能キャパシティを日次バッチ更新する参照中心の負荷）、**運賃と伝票番号帯**（段階運賃・契約クォータ・112 番号帯の即時強整合チェックと独立リリースが必要な負荷）、そして**予約・承認と搭載クローズ**（高並行短トランザクション・厳格なステートマシン・監査証跡が求められる負荷）です。これらを単一モノリスと単一 DB に押し込むと、深夜の 14 日間バッチ排班が日中の高頻度ブッキングとテーブルロック競合を起こし、運賃改定のたびにブッキング中核の停止デプロイを強いられます。

そのため Omni-Stack は `omni-flight`（8115）＋ `omni-pricing`（8116）＋ `omni-booking`（8117）＋ `omni-crm`（8104 増分与信）の 3 サービス協調アーキテクチャを採用し、全 **144 業務テーブル＋5 件の MySQL 8 リアルタイム可用性ビュー**（運力再構築後の `flt_*` 41 表 ＋ 運賃エンジン v2 強化後の `prc_*` 52 表 ＋ 全モードスペース管理強化後の `bkg_*` 51 表と 5 ビュー、別途 `crm_customer_rating` を含む）をドメイン自治で分割したうえで、「同期 OpenFeign ＋ 非同期 Outbox/Inbox」によって疎結合かつ強整合なクローズドループを実現しています。

## 一、なぜ 3 つの独立マイクロサービスに分割するのか

| マイクロサービス | ポート（HTTP / 管理 / Job） | DB・テーブル接頭辞 | 変更頻度と I/O 特性 | 主な責務 |
|---|---|---|---|---|
| omni-flight | 8115 / 19915 / 9915 | omni_flight / `flt_*`（41 表、`0001`〜`0006`） | 日次バッチ生成＋航季ガント編排公開、参照中心 | SSOT 2 表動態（$C_n^2$ 論理区間＋8 状態マージ）、空港/RFS/MCT、機材貨物ドア、IATA 航季と SCR-SSIM、80% 実行率、閉ループ路線・日次プール、5 モードガント編排と 3 ファイル ZIP |
| omni-pricing | 8116 / 19916 / 9916 | omni_pricing / `prc_*`（52 表、`0001`〜`0007`） | ポリシー／テンプレート契約は低頻度承認公開、2 層キャッシュ即時算定・番号帯検証は高頻度 | ポリモーフィックグループ／基準重量／3 ホップ為替、2 階層テンプレートと契約承認（3 テーブル読み取りモデル）、TACT／特殊貨物／付帯費用／個別調整／ガイド運賃、算定エンジン v2 と 6 タブ診断、5 タブ実績評価と違約金、112 伝票番号帯 |
| omni-booking | 8117 / 19917 / 9917 | omni_booking / `bkg_*`（51 表＋5 リアルタイムビュー、`0001`〜`0010`） | 高並行短トランザクション、厳格なステートマシンと監査証跡 | 4 層リアルタイム可用性ビュー、15 営業権限/ルール表、12 段階検証（15 項目精緻化）、5 パネル承認（4 次元容重比・万元限界利益）、実 SQL 120% 配分、4 戦略変更、全モード CBA/FBL/4、オフロード、超大型貨物、チャータートラック・ポータル |
| omni-crm（増分） | 8104 / 19904 / 9904 | omni_crm / crm_customer_rating（+1 表） | 顧客与信の一元ガバナンス、同期参照のみ | 代理店の与信格付けとブラックリストのリアルタイム照会 |

```mermaid
flowchart LR
    GW["omni-gateway (8102)<br/>外部 3 ルート + 内部遮断 3 ルート"] --> FLT["omni-flight (8115)<br/>flt_* 41 テーブル"]
    GW --> PRC["omni-pricing (8116)<br/>prc_* 52 テーブル"]
    GW --> BKG["omni-booking (8117)<br/>bkg_* 51 テーブル + 5 リアルタイムビュー"]
    FLT -- "Outbox: flight.dynamic.changed.v1" --> BKG
    BKG -- "Outbox: booking.quota.usage.v1" --> PRC
    PRC -- "同期 Feign + Outbox コールバック" --> WF["omni-workflow (8103)<br/>PRICING_AGREEMENT / DELETE"]
    BKG -- "同期 Feign (X-Internal-Token)" --> FLT
    BKG -- "同期 Feign (X-Internal-Token)" --> PRC
    BKG -- "同期 Feign: customer-rating" --> CRM["omni-crm (8104)<br/>crm_customer_rating"]
```

クラウドコンソールのワークスペース「アプリカタログ」では、これら 3 サービスが独立した cargo-ops（航空貨物） ドメイン配下に統合されており、現場担当者はマイクロサービス境界を意識せずワンストップで業務を回せます。

![ワークスペースのアプリカタログにおける航空貨物 3 サービス集約ビュー](../images/ja-JP/cargo-workspace-catalog.png)

## 二、テナント分離・Gateway 防御線・内部チャネル境界

1. 業務テーブル接頭辞単位の TenantLine 適用：3 サービスはそれぞれ `flt_*`、`prc_*`、`bkg_*` のみに tenant_id 条件を自動付与します。sys_mq_message と sys_tenant_provision_receipt は明示的に対象外とし、Outbox リレー mqRelayHandler の横断スキャンとテナント初期化レシートの全体参照を保証します。
2. Gateway の外部公開と内部ゼロ露出：omni-gateway は `/api/flight/**`、`/api/pricing/**`、`/api/booking/**` の 3 外部ルートを公開しつつ、block-internal-flight、block-internal-pricing、block-internal-booking（no://op ＋ HTTP 404）で外部からの `/api/internal/**` アクセスを完全遮断します。内部 Feign 呼び出しはすべて X-Internal-Token を付与し各サービス側で検証します。
3. セキュリティと監査ベースライン：全外部更新エンドポイントに @PreAuthorize（計 **114 細粒度権限**：旧 66 権限 ＋ `auth/0054` 運賃強化 4 メニュー 21 権限 ＋ `auth/0055` 運力・スペース強化 9 メニュー 14 権限、管理画面 30 ページを網羅、`SUPER_ADMIN` と `CARGO_CONTROLLER` へ全量付与、`CARGO_AGENT` へはゼロ付与）と @OperLog を宣言し、XssConfigProvider SPI を実装して 3 層 XSS 防御へ統合しています。

## 三、14 日間スケジュールから 95 便スペースプールへの非同期初期化チェーン

航空貨物のキャパシティ準備は XXL-JOB と Transactional Outbox を組み合わせ、分散 XA トランザクションを完全に排除しています。

```mermaid
sequenceDiagram
    participant JOB as XXL-JOB<br/>flightScheduleGenerateHandler
    participant FLT as omni-flight (omni_flight)
    participant RELAY as Outbox リレー<br/>mqRelayHandler
    participant BKG as omni-booking (omni_booking)

    JOB->>FLT: 毎日 00:30 に起動（または画面から手動実行）
    FLT->>FLT: 7 機材テンプレートから今後 14 日間レグを冪等生成 (126 レグ)
    FLT->>FLT: 同一ローカル TX で sys_mq_message へ書込<br/>(flight.dynamic.changed.v1)
    RELAY-->>BKG: RocketMQ 経由で非同期配信（少なくとも 1 回）
    BKG->>BKG: bkg_event_inbox 一意キーで重複排除
    BKG->>BKG: bkg_preset_sp_switch と結合し<br/>bkg_flight_quota (95 便) + bkg_flight_sp_sale (400 開閉) を初期化
    BKG->>BKG: bkg_flight_init_log に初期化監査履歴を記録
```

- 上流の動的スケジュール画面：flightScheduleGenerateHandler が機材最大搭載量（貨物機 B77F 102000 kg / 612 m³、旅客機ベリー A359 は旅客 280 名・手荷物 4200 kg を自動控除）に基づき今後 14 日分のレグをローリング生成し、画面からのワンクリック補完や臨時機材変更にも対応します。

![運航動態とシミュレーション排班の実画面：14 日間 126 レグとワンクリック生成入口](../images/ja-JP/flight-schedule.png)

- 下流のスペースプールとポリシー開閉画面：omni-booking は bkg_event_inbox による冪等重複排除後にスペースプールとポリシー開閉を自動生成します。緊急機材変更やプリセット方針改定時は「スペースプリセットと再構築」から便単位・空港単位で手動再構築も可能です。

![スペースプリセットと再構築の実画面：自動初期化後の日次便スペースクォータと開放ポリシーを表示](../images/ja-JP/booking-space-preset.png)

## 四、同期 Feign と非同期 Outbox の使い分け原則

| 連携シナリオ | 通信方式 | 選定理由 |
|---|---|---|
| スケジュール変更 → スペースプール初期化/更新 | 非同期 Outbox（flight.dynamic.changed.v1） | バッチ高スループット処理であり、ブッキング側の一時的な負荷変動で運航公開をブロックさせないため |
| ブッキング確定 → 契約クォータ使用量の書き戻し | 非同期 Outbox（booking.quota.usage.v1） | prc_event_inbox で冪等消費し、高並行ブッキング中に契約集計行ロックが足かせになるのを防ぐため |
| 起票時の伝票番号帯・運賃・カットオフ・CRM 与信検証 | 同期 OpenFeign | オーバーブッキング防止・禁輸・ブラックリスト・正確算定に直結し、その場での強整合判定が不可欠なため |

## 関連ドキュメント

- 次章：[6. 12 段階直列検証エンジンと即時段階算定](cargo-validation-and-pricing-engine.jp.md)
- 運力・スペース深掘り：[9. 運力 SSOT・航季 SCR-SSIM・5 モードガント編排と 4 層リアルタイム残枠ビュー](cargo-capacity-season-scr-and-gantt.jp.md)
- 画面実践：[航空貨物チュートリアル（一）：便キャパシティと運賃クォータの準備](usage-cargo-capacity-pricing.jp.md)
- 権威リファレンス：[航空貨物ブッキング領域エンジニアリング事実](../cargo-booking.jp.md)
