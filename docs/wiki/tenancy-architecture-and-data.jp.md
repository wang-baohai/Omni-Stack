# 7. マルチテナントとデータ分離の 4 層アーキテクチャおよび 17 DB 分離マトリクス

これまでの 6 編では、身近な「共有ビルと入退室管理」の例えから、MyBatis-Plus インターセプターの実装、ゲートウェイ署名付きアサーション、行レベルデータ範囲、そしてバックグラウンド非同期コンテキストまでを解説しました。本稿は**マルチテナントとデータ分離特集（WIKI-06）**の全体アーキテクチャリファレンスとして、プラットフォーム全体を **L4 業務アーキテクチャ → L5 アプリケーションアーキテクチャ → L6 データアーキテクチャ → L7 技術アーキテクチャ** の順に整理し、全スタック **18 個の常駐サービス／17 個の業務データベース**における実際の分離戦略マトリクスと新規テナントプロビジョニングのオーケストレーションを網羅します。

---

## 1. L2 エンドツーエンド業務フロー：新規テナント開設から初回分離書き込みまで

多くのチームは「マルチテナント」を「テーブルに `tenant_id` カラムを追加するだけ」と誤解しがちです。しかし実際の SaaS やグループ企業導入において、新規企業が登録・開設されてから最初の業務伝票を永続化するまでには、**開設オーケストレーション → テナント選択ログイン → ゲートウェイアサーション発行 → インターセプターによる自動条件付与 → サービス間イベントでの明示的伝播** という 5 つのクローズドループ段階を経る必要があります。

```mermaid
sequenceDiagram
    autonumber
    actor Admin as プラットフォーム特権管理者
    participant Auth as omni-auth (8100)
    participant Outbox as sys_mq_message / RocketMQ
    participant Domain as 購読モジュール (Base/Workflow/CRM/SRM/Procurement)
    participant GW as omni-gateway (8102)
    participant Biz as 業務ドメインサービス (8104~8117)

    Admin->>Auth: POST 新規テナント作成（テンプレートテナント指定）
    Auth->>Auth: PROVISIONING に設定し、ロール・sys_permission・既定管理者を複製
    Auth->>Outbox: 同一トランザクションで tenant.provision-requested.v1 を書き込み
    Outbox-->>Domain: 初期化イベントを非同期配信
    Domain->>Domain: 既定設定とルーティングを冪等に初期化し受領証を記録
    Domain->>Outbox: tenant.provision-result.v1 を発行
    Auth->>Auth: 全必須受領証（sys_tenant_provision_receipt）を検証 → ACTIVE へ遷移
    Note over Auth: ACTIVE 未到達（PROVISIONING/FAILED）のテナントログインは即座に 409 を返却
    Admin->>GW: テナント管理者がログインし tenant_id を含む JWT を取得
    GW->>GW: 署名検証＋ブラックリスト照会、外部ヘッダー除去、X-Gateway-Assertion 発行
    GW->>Biz: X-Tenant-Id + X-Gateway-Assertion を透過転送
    Biz->>Biz: GatewayPreAuthenticationFilter → ServiceIdentityFilter → TenantLine + DataPermission
    Biz-->>GW: 現テナントかつ現データ範囲のレコードのみ返却し finally で ThreadLocal を解放
```

> [!IMPORTANT]
> **7 大 ERP 業務モジュールにおける新規テナント期首導入の境界**：`scaffold/catalog/modules.yaml` の定義に基づき、`auth / base / workflow / crm / srm / procurement` は `tenant.provision-requested.v1` によって非同期初期化を自動完了します。一方、`master / inventory / finance / sales / manufacturing / project / hr` は `none`（業務シードの自動投入なし）と明示宣言されているため、新規テナントが `ACTIVE` になった後、テナント管理者が「マスタ法人 → 勘定科目・帳簿 → 倉庫・品目 → 承認ルート」という正式な期首導入順序に沿って業務ベースラインを構成する必要があります。

---

## 2. L4 業務アーキテクチャ：4 重のテナント・データ権限防衛線

マルチテナント分離は単一のスイッチではなく、段階的に絞り込む 4 重の業務防衛線で構成されます。

| 防衛レイヤー | 業務上の意味 | 制御・インターセプト対象 | 代表的な失効リスク |
|---|---|---|---|
| **防衛線 1：テナント開設ゲート** | `provisioning_status = 'ACTIVE'` のテナントのみログインとトークン発行を許可 | 初期化未完了または初期化失敗のテナント | 半初期化状態のテナントが不正な業務データを先行書き込みする |
| **防衛線 2：企業境界分離（Tenant）** | A 社と B 社のデータは相互に一切参照不可 | `TenantLineInnerInterceptor` または明示的 `WHERE tenant_id = ?` | テナントコンテキスト欠損時の既定値フォールバックや `tenant_id` 漏れによる越境参照 |
| **防衛線 3：組織・個人の行レベル範囲（DataScope）** | 同一企業内で `SELF / DEPT / DEPT_AND_BELOW / CUSTOM / TENANT / ALL` に従い閲覧行を制御 | `ServiceDataScopeAspect` + 各ドメインの `DataPermissionHandler` | 営業担当者が他部門の重要顧客を閲覧したり、権限を跨いで広いロール範囲が混用される |
| **防衛線 4：業務所有権と職務分離（Ownership & SoD）** | 本人タスク・マイ資産・個人ジョブおよび申請者自己承認禁止ルール | `verifyOwnership()` / `current_user_id` / SoD 申請者除外 | 同部門の同僚が他人の下書きを誤操作したり、自分の起票伝票を自ら承認してしまう |

---

## 3. L5 アプリケーションアーキテクチャ：サービス間テナントコンテキスト伝播トポロジー

入口の種類（ブラウザリクエスト、内部 Feign 呼び出し、MQ コンシューマー、XXL-JOB エグゼキュータ）によってテナントコンテキストを確立するコンポーネント経路は大きく異なるため、厳格に区別する必要があります。

```mermaid
flowchart TB
    subgraph Entry["4 種類の入口チャネル"]
        E1["ブラウザ / SPA リクエスト<br/>Bearer JWT"]
        E2["マイクロサービス内部呼び出し<br/>X-Internal-Token + X-Tenant-Id"]
        E3["RocketMQ コンシューマー<br/>Event Payload の明示的 tenantId"]
        E4["XXL-JOB エグゼキュータ<br/>UserJobMessage.tenantId / 全テナント走査"]
    end

    subgraph GW["ゲートウェイ改ざん防止層 (omni-gateway)"]
        G1["AuthFilter (order=-100)<br/>外部ヘッダー除去 + JWT 検証 + HMAC アサーション発行"]
        G2["TenantHeaderValidationFilter (order=100)<br/>/api/** で X-Tenant-Id 欠損を遮断 → HTTP 400"]
    end

    subgraph Svc["ドメインサービスのセキュリティ・永続化チェーン (omni-common-service)"]
        S1["GatewayPreAuthenticationFilter<br/>X-Gateway-Assertion 検証 (±300s)"]
        S2["ServiceIdentityFilter<br/>ServiceIdentityContext バインド (finally 解放)"]
        S3["@ServiceDataScope アスペクト<br/>permissionCode 単位で omni-auth から実範囲を解決"]
        S4["MyBatis-Plus インターセプトチェーン<br/>TenantLine → DataPermission → OptimisticLock → Pagination"]
    end

    E1 --> G1 --> G2 --> S1 --> S2 --> S3 --> S4
    E2 --> S2
    E3 -->|"明示引数渡し、またはイベントテナントでコンテキスト構築"| S4
    E4 -->|"システムタスクは全テナント走査 / 個人タスクは所有権検証"| S4
```

### 主要なアーキテクチャ上の差異（画一視してはならない点）

1. **`omni-common-service` を導入する 14 のドメインサービス**：統一して `GatewayPreAuthenticationFilter` → `ServiceIdentityFilter` → `ServicePersistenceAutoConfiguration` のインターセプターチェーンを使用し、正当な `ServiceIdentityContext` が欠損している場合は即座にフェイルクローズ（Fail-Closed）します。
2. **`omni-auth`（8100）**：汎用 `TenantLine` プラグインを搭載せず、ログインや主要クエリを明示的な `WHERE tenant_id = #{tenantId}` SQL で制約します。また独自の `DataPermissionHandler` および `sys_tenant_provision_receipt` オーケストレーションテーブルを保守します。
3. **`omni-base`（8101）**：辞書、操作ログ、MQ クエリ、個人タスクはいずれも明示的な `tenantId` パラメータまたはリクエストヘッダーでフィルタリングします。`MyJobController` は `@PreAuthorize` ではなく、行単位の `verifyOwnership()` で `createBy == currentUser` を検証します。
4. **`omni-workflow`（8103）**：独立した `Tenant → Optimistic → Pagination` チェーンを構成し、`wf_*` 業務テーブルのみをインターセプトします。Flowable ネイティブの `ACT_*` テーブルはエンジン内蔵のテナントフィールドを用い、生 JDBC の `SELECT ... FOR UPDATE` 公開ロックでは業務層側で明示的にテナント検証を行う必要があります。
5. **`omni-gateway`（8102）**：WebFlux + `omni-common-redis-reactive` ベースで業務 DB には直接接続せず、JWT 検証、リアクティブ型ブラックリスト照会、クライアント偽装ヘッダーの除去、および HMAC アサーション発行のみを担います。

---

## 4. L6 データアーキテクチャ：全スタック 18 サービス／17 業務 DB の分離マトリクスと ER モデル

### 4.1 18 常駐サービスのテナントおよび DataScope 権威マトリクス

下表はリポジトリ実設定（`application.yml`、`TenantTablePolicy`、各ドメインの `DataPermissionHandler`）に準拠しています。

| サービス | 業務 DB | `TenantLine` 状態と対象プレフィックス | 明示除外テーブル（TenantLine 対象外） | `data-scope` と行レベルフィルタマッピング |
|---|---|---|---|---|
| `omni-auth` | `omni_auth` | 明示 SQL `tenant_id`（グローバルプラグインなし） | `sys_tenant`、`oauth2_registered_client`（グローバルカタログ） | 独自ハンドラー；オンラインユーザーは Redis + DB を併用しテナント・組織を照合 |
| `omni-base` | `omni_base` | 明示 `tenantId` パラメータ／ヘッダーで絞り込み | `sys_user_job_type`（共有種別カタログ）、`sys_mq_message` | 個人タスクは行単位 `verifyOwnership()`；ログ・MQ はテナント単位の絞り込みを強制 |
| `omni-gateway` | 業務 DB なし | JWT + `TenantHeaderValidationFilter` のみ | — | DB なし；外部身元ヘッダーを除去し `X-Gateway-Assertion` を発行 |
| `omni-workflow` | `omni_workflow` | 独立インターセプター、`wf_*` のみ対象 | `ACT_*`（Flowable エンジン表）、`sys_mq_message` | テナント＋起票者／現担当者（assignee）で精密フィルタ |
| `omni-crm` | `omni_crm` | `enabled=true`、`crm_*` のみ対象 | `sys_mq_message` | `enabled=true`；`owner_user_id` / `owner_unit_id` |
| `omni-srm` | `omni_srm` | `enabled=true`、`srm_*` のみ対象 | `sys_mq_message` | `enabled=true`；仕入先・評価親表は `owner_*`、子表は親表経由で継承；ポータルからの内部 owner 書き込み厳禁 |
| `omni-procurement` | `omni_procurement` | `enabled=true`、`proc_*` のみ対象 | `sys_mq_message` | `enabled=true`；購買依頼は `requester_*`、RFQ/PO/GR は `owner_*`、明細は継承；品目・分類はテナント共有 |
| `omni-asset` | `omni_asset` | `enabled=true`、`ast_*` のみ対象 | `sys_mq_message` | `enabled=true`；管理ビューは `owner_*`；マイ資産は `current_user_id` 固定；移動・処分・棚卸は `ast_asset` から継承 |
| `omni-master` | `omni_master` | `enabled=true`、`md_*` のみ対象 | `sys_mq_message` | `enabled=true`；`MasterDataPermissionHandler` が認可法人と行範囲で取引先法人紐付け・変更申請をフィルタ |
| `omni-inventory` | `omni_inventory` | `enabled=true`、`inv_*` のみ対象 | `sys_mq_message` | `enabled=false`；機能権限、倉庫・法人境界および伝票ステートマシンで制御 |
| `omni-finance` | `omni_finance` | `enabled=true`、`fin_*` のみ対象 | `sys_mq_message` | `enabled=true`；`FinanceDataPermissionHandler` が 6 つの与信・決済パラメータ表を対象とし認可法人（共有プール `*` 含む）でフィルタ |
| `omni-sales` | `omni_sales` | `enabled=true`、`sales_*` のみ対象 | `sys_mq_message` | `enabled=false`；機能権限、法人境界および販売 4 重防衛線で制御 |
| `omni-manufacturing` | `omni_manufacturing` | `enabled=true`、`manufacturing_*` のみ対象 | `sys_mq_message` | `enabled=false`；機能権限、工場・法人および製造指図ステータスで制御 |
| `omni-project` | `omni_project` | `enabled=true`、`prj_*` のみ対象 | `sys_mq_message` | `enabled=true`；プロジェクトメンバー表と連携して可視プロジェクト・タスクを絞り込み；サービス間採算照会は HMAC 署名付き `ProjectProfitDelegation` で伝播 |
| `omni-hr` | `omni_hr` | `enabled=true`、`hr_*` のみ対象 | `sys_mq_message` | `enabled=true`；`@HrAnyDataScope` による複数権限の和集合；給与 3 表は `ALL/TENANT` に限定；非 HR ロールは本人および直属部下に縮小 |
| `omni-flight` | `omni_flight` | `enabled=true`、`flt_*` のみ対象 | `sys_mq_message` | `enabled=false`；便・空港・機材は航空会社テナント共通の輸送力基盤として機能権限で制御 |
| `omni-pricing` | `omni_pricing` | `enabled=true`、`prc_*` のみ対象 | `sys_mq_message` | `enabled=false`；運賃・契約・割当枠・AWB 採番範囲は機能権限＋代理店コード境界で制御 |
| `omni-booking` | `omni_booking` | `enabled=true`、`bkg_*` のみ対象 | `sys_mq_message` | `enabled=true`；社内担当者の組織・担当者範囲および代理店ポータルの `agent_code` 強制分離に対応 |

### 4.2 テナント・組織ツリー・行レベルデータ権限のコアデータモデル（ER）

```mermaid
erDiagram
    sys_tenant ||--o{ sys_tenant_provision_receipt : "初期化受領証を追跡"
    sys_tenant ||--o{ sys_org_unit : "組織ツリーを保有"
    sys_tenant ||--o{ sys_user : "アカウントを保有"
    sys_tenant ||--o{ sys_role : "ロールを定義"
    sys_tenant ||--o{ sys_permission : "権限ツリーを複製"
    sys_user ||--o{ sys_user_role : "ロール割当"
    sys_role ||--o{ sys_user_role : "付与先ユーザー"
    sys_role ||--o{ sys_role_permission : "権限を付与"
    sys_role ||--o{ sys_role_data_scope_unit : "カスタム対象組織"
    sys_user ||--o{ sys_user_role_scope : "ワークフロー組織紐付け"

    sys_tenant {
        bigint id PK
        varchar tenant_code UK
        varchar provisioning_status "PROVISIONING/ACTIVE/FAILED"
    }
    sys_tenant_provision_receipt {
        bigint id PK
        bigint tenant_id FK
        varchar module_code
        varchar status "SUCCESS/FAILED"
    }
    sys_org_unit {
        bigint id PK
        bigint tenant_id FK
        bigint parent_id
        varchar org_path "階層パスプレフィックス"
        tinyint status
    }
    sys_role {
        bigint id PK
        bigint tenant_id FK
        varchar role_code
        varchar data_scope "SELF/DEPT/DEPT_AND_BELOW/CUSTOM/TENANT/ALL"
    }
    sys_role_data_scope_unit {
        bigint role_id FK
        bigint unit_id FK
    }
```

### 4.3 マルチテナントキャッシュキーおよび非 DB 分離契約

| 媒体・シナリオ | キー名／分離契約 | 無効化・オリジン参照ルール |
|---|---|---|
| 辞書選択肢キャッシュ | `dict:type:{tenantId}:{typeCode}` | 辞書の追加・変更・削除時に即座に `tenantId + typeCode` で無効化；フロントエンドの `useDictOptions` もテナント軸を保持 |
| XSS 防御スイッチ・ルール | `xss:enabled:{tenantId}`、`xss:rules:{tenantId}` | `XssConfigServiceImpl` の書き込み操作で両キーを能動削除することを必須とし、TTL 自然失効への依存を厳禁 |
| JWT トークンブラックリスト | `jti`（グローバル一意のトークン ID）単位で保存 | ログアウトや強制ログアウト時に即時書き込み、残存 TTL をトークン有効期限に同期 |
| オンラインユーザー状態 | `online:{userId}`（値 `username\|jti`） | 照会および強制ログアウト時は必ずユーザー表を参照しテナント帰属と組織範囲を検証 |
| Transactional Outbox | `sys_mq_message.tenant_id` 明示カラム | `ReliableMessageRelay.send(binding, payload, tenantId)` で明示引数を強制；リレーは全テナント走査、管理照会は `tenantId` 絞り込みを厳守 |

---

## 5. L7 技術アーキテクチャ：インターセプター順序、スレッド解放と頻出地雷のガード

### 5.1 MyBatis-Plus インターセプターの厳格な登録順序

データ権限を有効にするすべての Servlet サービスでは、`MybatisPlusInterceptor` 内部の登録順が次の要件を満たしている必要があります。

```text
1. TenantLineInnerInterceptor       (最初に tenant_id = ? を付与)
2. DataPermissionInterceptor        (次に owner_user_id / owner_unit_id / 認可法人条件を付与)
3. OptimisticLockerInnerInterceptor (書き込み操作で version を検証)
4. PaginationInnerInterceptor       (最後に COUNT 集計と LIMIT 書き換えを実行)
```

もし `PaginationInnerInterceptor` を `DataPermissionInterceptor` より前に登録すると、ページネーションの `COUNT(*)` から行レベル条件が欠落し、画面上は「全 500 件」と表示されながら現在ページには 3 件しか出ない不具合や、テナント内データ総数の漏洩につながります。

### 5.2 ThreadLocal メモリリークとスレッド再利用汚染の防止

Servlet コンテナ（Tomcat／Undertow）および非同期スレッドプールはワーカースレッドを再利用するため、以下のコンテキストホルダーはすべて `try { set(); proceed(); } finally { clear(); }` パターンを徹底しています。

- `ServiceIdentityContext`（現在の信頼済みユーザーおよびテナント）
- `ServiceDataScopeContext`（当該メソッドで解決された `InternalDataScopeDTO`）
- `TenantInfoHolder`（`omni-workflow` のテナントコンテキスト）

### 5.3 テナント越境と子テーブル継承に関する 4 つのコード禁止事項

1. **owner カラムを持たない子テーブルへ強引に `owner_user_id` を付与しない**：`srm_supplier_contact`、`proc_po_line`、`ast_transfer_item` などの子テーブルは、`EXISTS (SELECT 1 FROM parent ...)` または集約ルート経由のクエリによって可視性を継承しなければならず、便宜的にカラムを付け足すことは厳禁です。
2. **`TenantLine` に `sys_mq_message` をインターセプトさせない**：バックグラウンドの `mqRelayHandler` にはブラウザ由来のテナントコンテキストが存在しないため、`sys_mq_message` を対象に含めるとテナント 2・3・4 の非同期メッセージが永遠に `PENDING` のまま滞留します。
3. **非同期処理・スケジュールジョブで ThreadLocal テナントを暗黙参照しない**：すべての MQ ペイロードおよび `UserJobMessage` は `tenantId` を明示的にシリアライズし、コンシューマーやジョブエグゼキュータは `tenantId > 0` を検証してから永続化します。
4. **クライアント送信の `X-Tenant-Id` を信頼できる情報源として扱わない**：Gateway を迂回して下流サービスへ直接アクセスする試みは、すべて `GatewayPreAuthenticationFilter` の HMAC アサーション検証で拒否されます（401/403 を返却）。

---

## 関連記事

- [マルチテナント入門と分離](./tenancy-principles.jp.md)
- [行レベルデータ範囲の制御](./tenancy-permissions.jp.md)
- [キャッシュ・MQ・タスクにおけるテナント分離](./tenancy-background.jp.md)
- [統一認証とコンソール 4 層アーキテクチャ・データモデル](./auth-console-architecture-and-data.jp.md)
