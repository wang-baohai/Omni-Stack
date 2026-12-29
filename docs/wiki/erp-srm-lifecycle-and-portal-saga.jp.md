# SRM サプライヤー全ライフサイクル、ポータル Saga と 4 層アーキテクチャ

製造業や現代のサプライチェーンにおいて、**SRM（サプライヤー関係管理）は調達チェーン全体の土台**です。未審査の不適格サプライヤーが受注できたり、外部サプライヤーがポータル登録時に社内バイヤーの所有権を改ざんできたりすれば、後続の購買発注（`omni-procurement`）、入庫検収（`omni-inventory`）、支払決済（`omni-finance`）に深刻な不正リスクが生じます。

本稿は**ERP 総合特集（WIKI-14）**におけるサプライヤーガバナンスドメインの深掘りアーキテクチャ編として、**L1–L7** に沿って `omni-srm`（8105）のライフサイクルステートマシン、**ポータル登録のサービス横断 Saga**、評価・リスクモデル、および子テーブルのデータ権限継承設計を解説します。

---

## 1. L1–L3 概念位置づけ、ポータル登録 Saga フローと設計判断

### 1.1 SRM・購買・固定資産の明確な役割分担

- **`omni-srm`（8105）の責務**：サプライヤー基本情報・資格・銀行口座、招待登録、サプライヤーセルフポータル（`/supplier-portal`）、登録審査ワークフロー連携、パフォーマンス評価テンプレートと採点、動的リスクスコアとブラックリスト／取引終了、および購買見積依頼（RFQ）への見積提出受付。
- **明確な境界**：購買依頼・PO・入庫検収は `omni-procurement`、固定資産台帳は `omni-asset`、承認エンジンは `omni-workflow` に帰属します。

### 1.2 サプライヤーポータルセルフ登録のサービス横断 Saga 業務フロー

通常のセルフ登録アカウントは既定で `USER` ロールしか持たず、社内管理画面へアクセスできない一方、招待検証を通過せずに正規サプライヤーを名乗ることも許されません。`omni-srm` と `omni-auth` は冪等な Saga によって安全なロール昇格とマスタ起票を完遂します。

```mermaid
sequenceDiagram
    autonumber
    actor Buyer as 社内バイヤー
    actor Vendor as 外部サプライヤーアカウント (USER ロール)
    participant SRM as omni-srm (8105)
    participant Auth as omni-auth (8100)
    participant WF as omni-workflow (8103)

    Buyer->>SRM: 1. サプライヤー招待状を発行（ワンタイム inviteToken 返却、DB には SHA-256 のみ保存）
    Vendor->>SRM: 2. inviteToken + 冪等 client requestId + 信用コードを添えて登録申請
    SRM->>SRM: 3. 招待状の期限・回数上限を検証（version で使用回数をアトミック加算）<br/>active_user_guard で同一アカウントの並行重複登録を遮断
    SRM->>SRM: 4. srm_supplier（社内 owner は空欄！）+ srm_supplier_enrollment を作成
    SRM->>Auth: 5. Saga ステップ：内部 API で当該アカウントへ SUPPLIER ロールを付与
    SRM->>SRM: 6. srm_supplier_portal_user 紐付けを作成 (tenant_id + user_id 一意)
    SRM->>WF: 7. supplier-onboarding 登録審査ワークフローを起動
    WF-->>SRM: 8. RocketMQ 経由で workflow.process.completed.v1 を受信 (srm_event_inbox 冪等処理)
    SRM->>SRM: 9. 承認通過 → サプライヤーを APPROVED へ昇格し見積・発注に参加可能化
```

> [!CAUTION]
> **ポータル身元と社内所有権の混同厳禁**：サプライヤーポータルのユーザー ID は `srm_supplier_portal_user` に**のみ**書き込み、`srm_supplier.owner_user_id / owner_unit_id` へ書き込むことは**厳禁**です。ポータル経由で新規登録されたサプライヤーの社内担当者は初期状態で空とし、社内購買管理者が引き取りまたは割り当てた後に初めて社内 owner を設定することで、外部サプライヤーが社内組織データへ越境アクセスするリスクを根絶します。

---

## 2. L4 業務アーキテクチャ：6 大業務集約とライフサイクルステートマシン

| 業務集約 | 中核責務 | 主要な業務ルール |
|---|---|---|
| **サプライヤーマスタ（Supplier）** | 登録審査、分類・格付け、一時停止／再開、ブラックリスト登録／解除、取引終了、担当者移管 | 統一社会信用コード（`credit_code`）は正規化後にテナント内一意；有効な主担当者と既定銀行口座はそれぞれ最大 1 件 |
| **パフォーマンス評価（Evaluation）** | 評価テンプレート、評価軸、定期評価シート、項目別採点 | 評価シートの `owner` はサプライヤーから継承し、サプライヤー移管時に同一トランザクションで同期（過去の採点内容は改変しない） |
| **動的リスク（Risk）** | リスク指標種別、評価基準、閾値設定、指標入力、総合リスク評価 | リスク設定テーブルはテナント共有リソースとして機能権限で制御し、社内 owner フィルタは適用しない |
| **招待とポータル（Portal）** | ワンタイム招待トークン、登録 Saga 台帳、ポータルアカウント紐付け | 既定の `USER` ロールは登録申請のみ可能；ポータルプロファイルや評価閲覧には `SUPPLIER` ロール＋有効な `srm_supplier_portal_user` 紐付けの両方が必須 |
| **協業見積（Quotation）** | `omni-procurement` からの見積依頼を受領し、ポータルから見積スナップショットと明細を提出 | 見積依頼台帳を永続記録し、金額は精度劣化を防ぐため十進数文字列で送受信 |
| **冪等受信トレイ（Inbox）** | Workflow 承認完了イベントおよび購買連携イベントを受信 | `srm_event_inbox` でイベント一意キーにより重複排除 |

---

## 3. L5 アプリケーションアーキテクチャ：サービス間連携トポロジーと Flowable ゼロ原則

```mermaid
flowchart TB
    UI["omni-frontend<br/>社内 SRM メニュー + /supplier-portal"] --> GW["omni-gateway :8102"]
    GW -->|"/api/srm/**"| SRM["omni-srm :8105<br/>管理口 19905 · エグゼキュータ 9905"]
    SRM -->|"OpenFeign + X-Internal-Token"| Auth["omni-auth :8100<br/>SUPPLIER ロール付与 / DataScope"]
    SRM -->|"内部 API で supplier-onboarding を起動"| WF["omni-workflow :8103"]
    PROC["omni-procurement :8106"] <-->|"サプライヤー検証 / 見積依頼・回答連携"| SRM
    ASSET["omni-asset :8107"] -->|"APPROVED サプライヤー候補を照会"| SRM
    SRM --> DB[("omni_srm MySQL")]
    WF -->|"workflow.process.completed.v1"| MQ["RocketMQ"] --> SRM
```

- `omni-srm` への `omni-common-workflow` 導入は厳禁であり、承認ランタイムは完全に `omni-workflow` へ委譲します。
- `omni-procurement` および `omni-asset` とは内部統制 HTTP＋Outbox/Inbox 非同期イベントで連携し、DB を跨ぐ外部キーは張りません。

---

## 4. L6 データアーキテクチャ：18 コアテーブル ER モデルと一意制約ガード

```mermaid
erDiagram
    srm_supplier ||--o{ srm_supplier_contact : "連絡先を保有"
    srm_supplier ||--o{ srm_supplier_qualification : "資格証憑を保有"
    srm_supplier ||--o{ srm_supplier_bank_account : "銀行口座を保有"
    srm_supplier ||--o{ srm_evaluation : "評価対象となる"
    srm_supplier ||--o{ srm_risk_indicator : "リスク指標を追跡"
    srm_supplier ||--o{ srm_risk_assessment : "総合リスクを評価"
    srm_supplier ||--o{ srm_supplier_enrollment : "登録申請を経由"
    srm_supplier ||--o{ srm_supplier_portal_user : "ポータルユーザー紐付け"
    srm_supplier ||--o{ srm_quotation : "見積を提出"
    srm_evaluation_template ||--o{ srm_evaluation_dimension : "評価軸を定義"
    srm_evaluation_template ||--o{ srm_evaluation : "テンプレートを使用"
    srm_evaluation ||--o{ srm_evaluation_item : "項目別採点"
    srm_quotation ||--o{ srm_quotation_line : "見積明細を保有"

    srm_supplier {
        bigint id PK
        bigint tenant_id
        varchar supplier_no UK
        varchar credit_code UK "テナント内で正規化一意"
        varchar status "DRAFT/PENDING/APPROVED/SUSPENDED/BLACKLISTED/ELIMINATED"
        bigint owner_user_id "社内専用（ポータル経由は NULL 可）"
        bigint owner_unit_id
        int version
    }
    srm_supplier_invite {
        bigint id PK
        bigint tenant_id
        varchar token_sha256 UK "平文トークンは保存禁止"
        int used_count
        int max_uses
        int version "使用回数をアトミック加算"
    }
    srm_supplier_portal_user {
        bigint id PK
        bigint tenant_id UK
        bigint user_id UK
        bigint supplier_id FK
        tinyint status
    }
```

### 堅牢なデータベースガード設計

1. **唯一の主担当者・既定銀行口座の保証**：`tenant_id + primary_supplier_guard` 生成列の一意インデックスにより、脆弱なメモリロックに頼らず DB 層で「同一サプライヤーあたり主担当者・既定口座は最大 1 件」を保証します。
2. **招待トークンの平文ゼロ保存**：元の `inviteToken` は発行レスポンス時に 1 回だけ返却し、DB には `SHA-256` ダイジェストのみを保存します。使用時は `version` 付き条件更新で使用回数をアトミックにインクリメントします。
3. **単一アカウントのアクティブ登録ガード**：`srm_supplier_enrollment` は `(tenant_id, request_id)` による冪等性に加え、`active_user_guard` によって同一ユーザーが未完了の登録申請を並行多重送信するのを遮断します。

---

## 5. L7 技術アーキテクチャ：子テーブルの DataScope 継承とネストコンテキスト復元

### 5.1 なぜ子テーブルへ安易に `owner_user_id` を追加してはいけないのか？

SRM における認可ルートは `srm_supplier` と `srm_evaluation` の**2 テーブルのみ**であり、この 2 つだけが `owner_user_id / owner_unit_id` を持ちます。連絡先・資格・銀行口座・リスク指標・見積ヘッダーはいずれも `EXISTS (SELECT 1 FROM srm_supplier ...)` 経由で親テーブルの可視範囲を継承し、評価明細は `srm_evaluation` から、見積明細は `srm_quotation → srm_supplier` の 2 段階で継承します。

これにより「サプライヤーの担当者移管のたびに 8 枚の子テーブルの owner カラムを一斉更新する」といった破滅的な書き込み増幅や不整合を回避できます。

### 5.2 インターセプトチェーンとネストコンテキストの安全な復元

- **固定インターセプト順序**：`TenantLine(srm_* のみ) → DataPermission → OptimisticLock → Pagination` とし、`sys_mq_message` は明示除外します。
- **ネストされたスコープの安全復元**：内部処理が一時的にポータルコンテキストや特定権限スコープへ切り替える場合、`SrmPermissionScopeExecutor` と `SrmPortalScope` は `finally` ブロックで直前階層のスコープへ厳密に復元し、最外層のフィルターおよびアスペクトが最終的な `clear()` を行うことで、スレッドプール再利用時の残留をゼロにします。

---

## 関連記事

- [SRM・サプライヤーポータル操作チュートリアル](./usage-srm.jp.md)
- [購買フルチェーン（P2P）アーキテクチャと承認境界](./erp-procurement-p2p-boundaries.jp.md)
- [承認ワークフロー 4 層アーキテクチャとデータモデル](./workflow-architecture-and-data.jp.md)
- [SRM エンジニアリング事実文書](../srm.jp.md)
