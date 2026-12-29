# 4. 航空貨物の 4 層アーキテクチャ全体像、87 テーブル境界と 91 権限ガバナンス

前 3 編の基礎入門では、航空会社の「貨物専用機と旅客機ベリー、容積重量と請求重量、112 伝票モジュロ 7、無番号ブロック 120% 分票、CBA FBL/4、オフロード収益繰越」といった業界の仕組みを解説しました。本稿は**航空貨物特集（WIKI-17）**の全体総論アーキテクチャ編として、**L4 業務アーキテクチャ → L5 アプリケーションアーキテクチャ → L6 データアーキテクチャ → L7 技術アーキテクチャ** の順に、`omni-flight`（8115）+ `omni-pricing`（8116）+ `omni-booking`（8117）+ `omni-crm`（8104 格付け）+ `omni-workflow`（8103 運賃承認）にまたがる **87 業務テーブル、21 管理画面＋独立代理店ポータル、および 91 細粒度権限**の全体設計図を整理します。

---

## 1. L4 業務アーキテクチャ：5 大コア能力ドメインと 7 段階クローズドループマップ

航空貨物は**「希少な旅客機ベリー・貨物専用機の時空間キャパシティを最大限に収益化する」**精密な協調ビジネスです。Omni-Stack は航空会社の貨物能力を 5 つの自律業務ドメインへ分割しています。

| 業務能力ドメイン | 担当サービス | フロントエンド入口（21 管理画面 + ポータル） | 中核的な業務価値 |
|---|---|---|---|
| **1. キャパシティ・スケジュール領域** | `omni-flight`（8115） | 3 画面：キャパシティ概要、空港・継越ルール、運航動態と搭載量 | 貨物専用機／旅客機ベリー／RFS トラックの 7 機材テンプレートから毎日ローリングで 14 日分の動的レグを生成し、旅客機の乗客・手荷物重量を自動控除 |
| **2. 運賃エンジン v2・割当枠領域** | `omni-pricing`（8116） | 8 画面：運賃概要、運賃ポリシー、5 タブ契約割当枠、112 番号帯、6 タブ基礎設定、テンプレート・契約運賃、6 タブ TACT／特殊貨物／付帯費用、算定ワークベンチ・トレース | 2 階層テンプレート、契約承認公開（3 テーブル読み取りモデル）、6 段階ショートサーキット／9 段階フィルタ／12 種の算定式、3 ホップ為替、6 タブ診断、券面スイッチ、契約実績評価・デッドフレイト違約金、`.xlsx` 2 段階インポートを統括 |
| **3. ブッキング承認・変更領域** | `omni-booking`（8117） | 7 画面：ブッキング概要、スペースプリセット、ブッキング管理、5 パネル承認台、120% 無番号分票、変更承認、承認機能ルール | 12 段階直列厳格検証、無番号ブロックの `blnUld` ハードブロック、120% 弾力自動確定と超過分の `NN` 降格、4 戦略ハイブリッド変更の自動分割 |
| **4. プレマニフェスト CBA・オフロード振替領域** | `omni-booking`（8117） | 3 画面：プレマニフェスト管理（CBA）、貨物上屋オフロード・代替便振替、ULD 継越と保管容量 | `SS` 貨物を集約してインクリメント版の CBA スナップショットを発行し、IATA 標準 `FBL/4` 電文を生成。オフロード振替時の運賃を翌日 `pullGoodsFee` へ正確に繰越 |
| **5. 代理店エコシステム・与信管理領域** | `omni-booking` + `omni-crm` | 独立 `/agent-portal` + OpenAPI `/api/booking/open/**` | 代理店によるセルフブッキング・変更・画面内通知受領；`omni-crm` の代理店与信格付けとブラックリストを同期検証；`CARGO_AGENT` による管理側運賃・スペース制御 API への越境アクセスを厳禁 |

### 91 項目の細粒度権限とロール境界

航空貨物フルスタックでは合計 **91 項目の RBAC 権限**を統治しています（初期 66 項目 ＋ 運賃強化 `auth/0054` で追加された 4 メニューおよび 21 操作権限：`pricing:master:*`、`pricing:agreement:*`、`pricing:tact:*`、`pricing:extra:*`、`pricing:adjust:*`、`pricing:guide:*`、`pricing:rule:*`、`pricing:calc:*`、`pricing:quota:relief/penalty`、`pricing:import:execute` を網羅）。

- **`SUPER_ADMIN` / `CARGO_CONTROLLER`（スペース・運賃管理者）**：全 91 権限をフル付与。
- **`CARGO_AGENT`（外部貨物代理店）**：`/agent-portal` のセルフブッキング・マイ予約・変更申請のみ許可し、バックオフィス運賃やスペース承認 API へのアクセスはすべて `403` を返却します。

---

## 2. L5 アプリケーションアーキテクチャ：3+2 マイクロサービス協調、同期検証 × 非同期 Outbox トポロジー

```mermaid
flowchart TB
    subgraph Entry["フロントエンドおよび外部接続"]
        AdminUI["ワークスペース cargo-ops (21 管理画面)"]
        PortalUI["独立代理店ポータル /agent-portal"]
        OpenAPI["外部フォワーダー ERP /api/booking/open/**"]
    end

    GW["omni-gateway :8102<br/>外部 3 ルート + 内部遮断 3 ルート (no://op 404)"]

    subgraph Cargo["航空貨物 3 コアサービス"]
        FLT["omni-flight :8115<br/>flt_* 7 テーブル<br/>flightScheduleGenerateHandler"]
        PRC["omni-pricing :8116<br/>prc_* 52 テーブル<br/>運賃定期ジョブ 3 種 + 2 層キャッシュ"]
        BKG["omni-booking :8117<br/>bkg_* 28 テーブル<br/>12 段階検証 + 5 パネル + CBA + オフロード"]
    end

    subgraph Platform["プラットフォーム連携サービス"]
        CRM["omni-crm :8104<br/>crm_customer_rating 与信格付け"]
        WF["omni-workflow :8103<br/>PRICING_AGREEMENT / DELETE 承認"]
        MQ["RocketMQ + XXL-JOB"]
    end

    AdminUI --> GW
    PortalUI --> GW
    OpenAPI --> GW
    GW --> FLT
    GW --> PRC
    GW --> BKG

    BKG -->|"同期 Feign: 空港/RFS/MCT/運航動態"| FLT
    BKG -->|"同期 Feign: 商品/番号帯/算定 v2"| PRC
    BKG -->|"同期 Feign: ブラックリスト/与信格付け"| CRM
    PRC -->|"同期 Feign: 契約承認を冪等起動"| WF

    FLT -->|"Outbox: flight.dynamic.changed.v1"| MQ --> BKG
    BKG -->|"Outbox: booking.quota.usage.v1"| MQ --> PRC
    WF -->|"Outbox: workflow-domain-event"| MQ --> PRC
```

### 4 つの XXL-JOB 業務定期タスク + 3 サービスの Outbox リレー

- **`omni-flight`**：`flightScheduleGenerateHandler`（既定毎日 `00:30` に 14 日間 126 レグをローリング生成）+ `mqRelayHandler`。
- **`omni-pricing`**：`guideGenerateJobHandler`（ガイド運賃一括生成）、`quotaFlightAdjustJobHandler`（便変更時の契約割当枠自動再計算）、`quotaCheckCalcJobHandler`（契約実績評価およびデッドフレイト違約金の定期集計）+ `mqRelayHandler`。
- **`omni-booking`**：`mqRelayHandler`（契約割当枠使用量および業務イベントの配信）。

---

## 3. L6 データアーキテクチャ：87 業務テーブルの階層集約とコア ER モデル

航空貨物の 3 つの独立 DB は合計 **87 業務テーブル**（`omni_flight` 7 テーブル + `omni_pricing` 52 テーブル + `omni_booking` 28 テーブル）で構成されます。すべてプレフィックス別に各自の `TenantLine` テナントインターセプターへ組み込みつつ、`sys_mq_message` と `sys_tenant_provision_receipt` は明示的に除外しています。

| 独立 DB と規模 | マイグレーション進化とサブドメイン構成 |
|---|---|
| **`omni_flight`（7 テーブル）** | 空港・共有カットオフ（2）、RFS 路線・継越 MCT（2）、機材テンプレート・14 日間動的搭載量（3） |
| **`omni_pricing`（52 テーブル、`0001`〜`0007`）** | 基礎商品／ポリシー／段階表／番号帯／原価（7）、ポリモーフィックグループ／ULD 基準重量／地域精度／30 日 3 ホップ為替（12）、2 階層テンプレート／契約全ライフサイクル／3 テーブル公開読み取りモデル（11）、TACT／特殊貨物／付帯費用／個別調整／ガイド運賃／4 ルール（13）、算定 v2 トレース／異常キュー／累計プール（3）、5 タブ実績評価／調整減免／違約金（6） |
| **`omni_booking`（28 テーブル）** | ルールおよび 6 機能スイッチ（7）、便スペースプール・初期化ログ（3）、ブッキング親伝票／区間／添付／履歴／変更申請（6）、CBA プレマニフェスト発行・`FBL/4` 電文（5）、ULD／AWB 保管容量・オフロード振替（4）、代理店ポータル・受信トレイ（3） |

### コア集約とサービス間関連（ER）

```mermaid
erDiagram
    flt_dynamic_leg ||--o{ bkg_flight_quota : "Outbox 経由で初期化"
    bkg_flight_quota ||--o{ bkg_flight_sp_sale : "販売ポリシー開閉を制御"
    prc_agreement ||--o{ prc_rate_published : "承認時に読み取りモデルを公開"
    prc_rate_published ||--o{ prc_freight_calc_log : "算定エンジン v2 が評価"
    bkg_reservation ||--o{ bkg_segment : "区間明細を保有"
    bkg_reservation ||--o{ bkg_reservation : "120% 親ブロックから子分票へ展開"
    bkg_reservation ||--o{ bkg_change_request : "4 戦略により変更"
    bkg_reservation ||--o{ bkg_cba_publish_content : "CBA にスナップショット保存"
    bkg_cba_publish ||--o{ bkg_cba_msg_log : "IATA FBL/4 電文を出力"
    bkg_reservation ||--o{ bkg_pull_goods_item : "翌日 pullGoodsFee へ繰越"

    bkg_reservation {
        bigint id PK
        bigint tenant_id
        varchar booking_no UK
        char awb_type "A=無番号大口枠, B=有番号"
        varchar active_awb_key UK "有効 112 伝票番号の並行衝突防止"
        varchar bln_uld "無番号 SS 承認時の必須 ULD 構成"
        decimal chargeable_weight
        decimal total_freight
        varchar status "NN/SS/CANCELLED"
    }
    prc_rate_published {
        bigint id PK
        bigint tenant_id
        bigint agreement_id FK
        varchar origin_code
        varchar dest_code
        datetime publish_time "冪等公開ラッチ"
    }
    prc_freight_calc_log {
        bigint id PK
        bigint tenant_id
        varchar trace_no UK "6 タブ診断トレース番号"
        varchar hit_source "AGREEMENT/TACT_N/ADJUST_ZQ"
        decimal final_freight
    }
```

---

## 4. L7 技術アーキテクチャ：高並行算定キャッシュ、トランザクション境界と 6 大テナントスイッチ

### 4.1 算定エンジン v2 の高可用性 3 本柱（`omni-pricing`）

1. **2 層キャッシュ + シングル・フライト + サーキットブレーカー（`PricingTwoLevelCache`）**：3 テーブルの公開読み取りモデルを Caffeine L1 + Redis L2（雪崩防止のためジッター付き TTL）でキャッシュし、同時キャッシュミスは `CompletableFuture` によるシングル・フライトで合流させます。**Redis 障害が 5 回連続した場合は自動で 30 秒間サーキットブレーク**してローカル計算へ縮退し、Redis の揺らぎが航空会社のブッキング基幹を止めないようにしています。更新時は DB トランザクションの `afterCommit` 後に Redis Pub/Sub（`prc:cache:evict`）で全ノードへ即時無効化を配信します。
2. **国内券面スイッチのリアルタイム同期（`FaceChargeSwitchService`）**：Redis Pub/Sub（`prc:switch:face_charge:sync`）とローカル `AtomicBoolean` の二重協調により、控除前に金額精度 `scale` を固定し為替換算額を連動再計算します。
3. **ドリフトゼロの継越按分と異常自己修復**：複数区間継越の運賃は `IncomePreallocationKeeper` が比率按分し、端数差異をすべて最終区間へ正確に集約します。為替欠損（`NO_FX_RATE`）や運賃未命中により失敗した場合は `prc_rate_abnormal` へ退避し、設定補完後にワンクリック再算定して `RESOLVED` へ復旧できます。

### 4.2 ブッキング中核の強整合性と監査境界（`omni-booking`）

1. **有効伝票番号の一意重複防止**：`bkg_reservation.active_awb_key` が DB レベルで同一 112 伝票番号の並行重複起票を遮断し、前段に IATA モジュロ 7 検証と `omni-pricing` の番号帯帰属リアルタイム検証を重ねています。
2. **`Propagation.REQUIRES_NEW` 独立トランザクションによる失敗証跡保全**：変更承認や変更実行で業務例外が発生し主トランザクションがロールバックされた際も、独立した新規トランザクションで失敗理由と文脈を `bkg_history` へ永続化し、事後の 100% 監査追跡を保証します。
3. **6 項目のテナント単位機能スイッチ（`bkg_config_flag`、既定すべて `0`）**：出発済み便の継続確定（`SPC_BOOKING_FLIGHT_DEP_SS`）、販売ポリシー外部検証、代理店票証スキップ／内部番号帯置換、およびブッキング・変更申請の外部 `omni-workflow` 連携有無を航空会社テナントごとに動的切替でき、Flowable 非侵入カーネルのまま柔軟に拡張できます。

---

## 関連記事

- [5. 3 サービス分割・87 テーブル境界・スケジュールとスペース同期](./cargo-architecture-three-services.jp.md)
- [6. 12 段階直列検証エンジンと即時段階算定](./cargo-validation-and-pricing-engine.jp.md)
- [7. 5 パネル承認、120% 無番号分票と 4 戦略変更](./cargo-approval-allocation-and-change.jp.md)
- [8. CBA プレマニフェスト発行、FBL/4 電文とオフロード翌日収益](./cargo-cba-fbl-and-pull-goods.jp.md)
- [9. 代理店ポータル、OpenAPI と 6 項目のテナント機能スイッチ](./cargo-portal-openapi-and-flags.jp.md)
- [航空貨物ブッキング領域エンジニアリング事実](../cargo-booking.jp.md)
