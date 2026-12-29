# CRM 営業パイプライン、6 層セキュリティ防衛線と 4 層アーキテクチャ

大規模企業のデジタル全体図において、CRM（顧客関係管理）は「リード獲得から入金回収まで（L2C / O2C）」の最上流に位置します。プリセールス段階でリード・顧客マスタ・商談金額に所有権境界や権限分離、フェーズ監査が欠けていれば、後続の受注処理（`omni-sales`）、与信管理（`omni-finance`）、および航空貨物代理店ランク管理（`omni-booking`）はいずれも信頼できる起点データを失ってしまいます。

本稿は**ERP 総合特集（WIKI-14）**における顧客関係ドメインの深掘りアーキテクチャ編として、**L1 概念と境界 → L2 業務フロー → L3 設計思想 → L4 業務アーキテクチャ → L5 アプリケーションアーキテクチャ → L6 データアーキテクチャ → L7 技術アーキテクチャ** の順に `omni-crm`（8104）の設計全体像と 6 層多層防御アーキテクチャを解説します。

---

## 1. L1–L3 概念位置づけ、エンドツーエンド業務フローと設計境界

### 1.1 なぜ CRM は「プリセールス〜受注確定」までに絞り、契約・受注・請求を扱わないのか？

Omni-Stack は意図的に**プリセールスファネル（CRM）**と**履行・決済（Sales / Finance）**を疎結合に分離しています。

- **`omni-crm`（8104）の責務**：リード登録と重複検出 → フォローアップ活動 → リード転換 → 顧客・担当者 360 プロファイル → 商談フェーズ推進 → 受注／失注クローズ、および航空貨物向け代理店格付け連携。
- **明確に CRM のスコープ外とする領域**：受注伝票、出荷出庫、3 ウェイマッチング、請求書発行、入金消込（それぞれ `omni-sales` と `omni-finance` に帰属）。

この境界線により「CRM のテーブル群の中に中途半端な ERP 受注システムが生えてくる」肥大化を防ぎ、CRM 自身が軽快に営業パイプラインを進化させられるようにしています。

### 1.2 エンドツーエンド業務フロー：リード転換のアトミック閉ループ

```mermaid
flowchart LR
    L["1. リード登録 (crm_lead)<br/>tenant_config の重複ポリシーで検査"] --> A["2. 営業活動 (crm_activity)<br/>Lead/Customer/Opp へポリモーフィック紐付け"]
    A --> C["3. リード転換 (crm_lead_conversion)<br/>単一トランザクションで顧客+担当者+任意商談を冪等生成"]
    C --> Cust["4. 顧客 360 プロファイル<br/>crm_customer + crm_contact"]
    C --> Opp["5. 商談推進 (crm_opportunity)<br/>crm_pipeline_stage に従いフェーズ遷移"]
    Opp --> Hist["6. 不変フェーズ履歴<br/>crm_opportunity_stage_history"]
    Opp --> Result["7. 受注 / 失注クローズ<br/>（下流の取引先・販売ドメインへ同期）"]
```

---

## 2. L4 業務アーキテクチャ：7 大集約能力と権限責務分担

| 業務集約 | コア業務能力 | 対象ロールと権限制御 |
|---|---|---|
| **リード管理（Lead）** | リード登録、重複検出（`leadDuplicatePolicy`）、共有プール／担当者配分、1 回限りの冪等転換 | マーケティング／インサイドセールス／SDR；行レベルは `owner_user_id / owner_unit_id` で制約 |
| **顧客・担当者（Customer）** | 顧客マスタ、複数担当者、顧客 360 集約ビュー、貨物代理店ランク連携 | 営業担当／キーアカウントマネージャ；通常 PUT での `owner` 直接変更を禁止 |
| **商談・パイプライン（Opportunity & Pipeline）** | 複数営業パイプライン設定、フェーズ確度と予測金額集計、フェーズ推進および受注／失注監査 | 営業マネージャ／事業部長；パイプラインおよびフェーズ定義はテナント共有リソース |
| **フォローアップ活動（Activity）** | 架電・訪問・メールの計画・完了・取消。`root_type + root_id` によるポリモーフィック紐付け | 書き込み前に必ず対象ルートレコードの存在・同一テナント・現ユーザーのアクセス権限を検証 |
| **所有権変更監査（Ownership Audit）** | 担当者移管をすべて不変テーブル `crm_owner_change_log` に記録 | 退職引継ぎや営業間の案件重複トラブルを防止 |

---

## 3. L5 アプリケーションアーキテクチャ：独立マイクロサービス境界とエンジン非侵入

```mermaid
flowchart LR
    UI["omni-frontend<br/>views/crm/**"] --> GW["omni-gateway :8102<br/>JWT 署名検証 + X-Gateway-Assertion"]
    GW -->|"/api/crm/** (StripPrefix なし)"| CRM["omni-crm :8104<br/>管理口 19904 · エグゼキュータ 9904"]
    CRM -->|"OpenFeign + X-Internal-Token"| Auth["omni-auth :8100<br/>ユーザー/組織/DataScope/XSS 設定"]
    CRM --> DB[("omni_crm MySQL")]
    CRM --> Redis[("Redis DB 0<br/>Auth XSS キャッシュキーを共有")]
    CRM --> Outbox["sys_mq_message<br/>(mqRelayHandler で配信)"] --> MQ["RocketMQ"]
    MQ --> Base["omni-base :8101<br/>@OperLog 操作ログ集約"]
```

- **`omni-common-workflow` を導入しない**：Flowable エンジンを CRM に組み込むことは厳禁です。CRM はプリセールスパイプラインと内部状態遷移に専念します。
- **`omni_auth` DB を直接参照しない**：永続化するのは `userId / unitId` の数値のみとし、表示名や組織範囲はすべて OpenFeign の内部統制 API 経由で解決します。

---

## 4. L6 データアーキテクチャ：10 個のコア業務テーブル ER モデルと項目規約

```mermaid
erDiagram
    crm_pipeline ||--o{ crm_pipeline_stage : "フェーズを定義"
    crm_lead ||--o| crm_lead_conversion : "1 回限り転換"
    crm_lead_conversion }o--|| crm_customer : "生成または紐付け"
    crm_lead_conversion }o--|| crm_contact : "生成または紐付け"
    crm_lead_conversion }o--o| crm_opportunity : "任意で商談生成"
    crm_customer ||--o{ crm_contact : "担当者を保有"
    crm_customer ||--o{ crm_opportunity : "商談を保有"
    crm_opportunity ||--o{ crm_opportunity_stage_history : "フェーズ履歴を記録"
    crm_customer ||--o{ crm_owner_change_log : "担当者移管を監査"

    crm_lead {
        bigint id PK
        bigint tenant_id
        varchar lead_no UK
        bigint owner_user_id
        bigint owner_unit_id
        int version
        tinyint deleted
    }
    crm_customer {
        bigint id PK
        bigint tenant_id
        varchar customer_no UK
        bigint owner_user_id
        bigint owner_unit_id
        int version
    }
    crm_opportunity {
        bigint id PK
        bigint tenant_id
        varchar opportunity_no UK
        bigint customer_id FK
        bigint stage_id FK
        decimal amount "DECIMAL(18,2)"
        varchar currency_code "ISO 4217"
        bigint owner_user_id
        bigint owner_unit_id
        int version
    }
    crm_activity {
        bigint id PK
        bigint tenant_id
        varchar root_type "LEAD/CUSTOMER/OPPORTUNITY"
        bigint root_id
        bigint owner_user_id
    }
```

### 項目・採番の厳格な制約

- **採番方式**：`lead_no / customer_no / opportunity_no` は DB 自動採番またはスノーフレーク ID に基づきテナント内一意に生成し、`SELECT MAX(id) + 1` のような競合しやすい採番を厳禁とします。
- **金額と日時**：金額は `DECIMAL(18,2)` / `BigDecimal` に固定し、通貨は ISO 4217 の 3 文字コードを使用します。日時は `yyyy-MM-dd HH:mm:ss` で統一します。
- **通常 PUT による中核状態の改変禁止**：通常の更新 API は `owner_user_id`、`status`、`stage_id` の直接変更を一律無視または拒否し、専用の担当者移管・リード転換・フェーズ推進コマンドエンドポイント経由でのみ遷移させます。

---

## 5. L7 技術アーキテクチャ：6 層多層防御セキュリティとフェイルクローズ（Fail-Closed）

CRM はマルチテナント＋行レベルデータ権限（DataScope）の標準リファレンス実装であり、すべてのリクエストは迂回不可能な 6 つのセキュリティ関門を通過します。

```text
1. Gateway RS256 JWT 検証 + 外部ヘッダー除去 + X-Gateway-Assertion 発行
2. omni-common-service: GatewayPreAuthenticationFilter + ServiceIdentityFilter
3. Controller: @PreAuthorize("crm:xxx:action") による機能権限検証
4. Aspect: @ServiceDataScope(permissionCode) が Auth へ現在操作の有効範囲をリアルタイム照会
5. MyBatis-Plus インターセプトチェーン: TenantLine(crm_* のみ) → DataPermission(owner_*) → OptimisticLock → Pagination
6. Service 書き込み防衛線: CrmRecordAccessGuard による明示的な行レベル書き込み所有権チェック + 楽観ロック version
```

### フェイルクローズの鉄則（決して緩めて通さない）

- 正当なテナントコンテキストが欠損している場合 → 即座に `401` を返却します。
- 有効な DataScope が欠損している場合 → SQL に `1 = 0`（`id = -1`、0 件表示）を自動注入します。
- `omni-auth` が到達不能な場合 → 即座に `503` を返却し、**フィルタなしの全件クエリへ縮退させることは厳禁**です。
- 外部リクエスト経路での生の `selectById / updateById / deleteById` 呼び出しを禁止し、Outbox リレーの正常走査を保証するため `sys_mq_message` は 2 層の権限インターセプターから明示的に除外しています。

---

## 関連記事

- [CRM 営業パイプライン操作チュートリアル](./usage-crm.jp.md)
- [マルチテナントとデータ分離の 4 層アーキテクチャ](./tenancy-architecture-and-data.jp.md)
- [ERP 全体マップと 7 サービス業財閉ループ](./erp-architecture-panorama.jp.md)
- [CRM エンジニアリング事実文書](../crm.jp.md)
