# 5. マスタデータ 4 層アーキテクチャとデータモデル（業務 / アプリケーション / データ / 技術）

これまでの記事では、入門・設計動機・権限境界・イベント収束の観点からマスタデータガバナンスの「なぜ」を解説しました。本稿ではアーキテクトの視点から、`omni-master`（8108）および BP-MDM-2026 取引先・与信統合体系を、**業務アーキテクチャ → アプリケーションアーキテクチャ → データアーキテクチャ → 技術アーキテクチャ**の 4 層全体像として展開します。

## 1. 業務アーキテクチャ（L4）：ケイパビリティマップと直交ガバナンス境界

Omni-Stack はマスタデータの業務ケイパビリティを **4 つのコアガバナンスドメイン + 譲れない 1 本の財務与信境界**に集約しています。

```mermaid
flowchart TB
    subgraph CAP["omni-master 4 大業務ケイパビリティドメイン"]
        C1["法人主体ドメイン<br/>自社法人 / 基軸通貨 / INT-* 内部取引先"]
        C2["標準品目 SKU ドメイン<br/>統一コード / 統制単位辞書 / 単位換算"]
        C3["統一取引先 BP ドメイン<br/>共通主体 / 複数ロール / 法人ビュー / 6 種の子リソース / グループ"]
        C4["ガバナンス・収束ドメイン<br/>事前重複チェック / ポリシーエンジン / 項目 Diff 承認 / ソースマッピング競合レビュー"]
    end
    subgraph EXT["クロスドメイン協調と明確な非帰属境界"]
        E1["CRM / SRM<br/>各自のリード・ポータル・評価および行レベル帰属を保持"]
        E2["omni-finance<br/>与信枠プールと Append-Only 取引台帳を専有"]
        E3["omni-workflow<br/>2 段階取引開始審査と重要項目変更の BPMN 承認を担当"]
    end
    C3 --- E1
    C3 --- E2
    C4 --- E3
```

### 取引先の直交 3 ステータス取引開始マトリクス

「承認差戻し」と「取引停止」や「ブラックリスト登録」の状態が互いに上書きし合うのを防ぐため、システムは**直交 3 ステータス**を独立してモデリングしています。

| 次元 | ステータス列挙 | 業務上の意味 | 取引発注をブロックするか |
|---|---|---|---|
| `approval_status` | `DRAFT` / `PENDING` / `APPROVED` / `REJECTED` | 取引開始または変更承認の進捗 | `APPROVED` 以外は取引を有効化不可 |
| `business_status` | `ACTIVE` / `SUSPENDED` / `INACTIVE` | 日常取引の有効・停止状態 | `ACTIVE` 以外は新規伝票をブロック |
| `blacklisted` | `0`（正常）/ `1`（ブラックリスト） | 独立したリスク管理ブラックリストフラグ | `1` の場合、すべての新規販売・購買伝票を強制ブロック |
| 法人ビュー `cooperation_status` | `ACTIVE` / `SUSPENDED` / `TERMINATED` | 特定の自社法人に対する取引姿勢 | 該当法人のみブロックし、他法人には影響しない |

## 2. アプリケーションアーキテクチャ（L5）：ハブ＆スポークと同期／非同期トポロジー

- **同期チャネル（取引防衛線）**：`omni-sales` が見積を確定する前や `omni-procurement` が購買発注を発行する前に、内部 OpenFeign を介して `omni-master` をリアルタイム呼び出しし、取引先ロール・法人紐付け・ブラックリスト状態を検証します。また `omni-sales` は `omni-finance` を同期呼び出しし、`sourceActionId` に基づいて与信枠を冪等に凍結します。
- **非同期チャネル（マスタデータ収束）**：`omni-crm`（`crm-domain-event`）、`omni-srm`（`srm-domain-event`）、`omni-procurement` は各自の DB の `sys_mq_message` Transactional Outbox を通じて変更を配信し、`omni-master` は `md_sync_inbox` の一意キー重複排除で収束します。マスタの変更はさらに `master-domain-event` を通じて下流のキャッシュや読み取り専用フラグへ逆方向ブロードキャストされます。
- **フロントエンド再利用アーキテクチャ**：`omni-frontend` は `PartnerCreateWizard`、`PartnerOverviewDrawer`、`PartnerFieldDiffViewer` をモジュール横断の共通コンポーネントとして抽出し、CRM 顧客画面・SRM 仕入先画面・マスタデータハブで同一の取引先 360 体験を共有しています。
- **切り出し可能な自律境界**：軽量プリセット（例：`crm` 単独プリセット）で `omni-master` を含めずデプロイする場合、`omni-crm` のマスタデータクライアントはオプショナル注入によって自動的に自律モードへ縮退し、軽量プリセットの起動を一切阻害しません。

## 3. データアーキテクチャ（L6）：SAP BP 3 層 ER と一意性生成列ガード

```mermaid
erDiagram
    md_legal_entity ||--o| md_partner : "INT-* 内部取引先を同期"
    md_partner ||--o{ md_partner_role : "ロールを保有 (CUSTOMER/SUPPLIER)"
    md_partner ||--o{ md_partner_legal_entity : "法人ビューを保持"
    md_legal_entity ||--o{ md_partner_legal_entity : "スコープを規定"
    md_partner ||--o{ md_partner_address : "住所を保持"
    md_partner ||--o{ md_partner_tax_profile : "税務情報を保持"
    md_partner ||--o{ md_partner_bank_account : "銀行口座を保持"
    md_partner ||--o{ md_partner_qualification : "資格情報を保持"
    md_partner ||--o{ md_partner_ext_code : "外部コードを保持"
    md_partner_group ||--o{ md_partner_group_member : "メンバーを含む"
    md_partner ||--o{ md_partner_group_member : "グループに所属"
    md_partner ||--o{ md_source_mapping : "CRM/SRM ID をマッピング"
    md_partner ||--o{ md_partner_change_request : "承認用 Diff を保持"
```

### コアテーブル帰属とデータ不変条件

| テーブル名 | 所属サービス | 主要な一意性ガードとデータ不変条件 |
|---|---|---|
| `md_partner` | `omni-master` | `active_credit_code_guard` ストアド生成列（`deleted=0` かつ国内主体の正規化済み大文字・空白除去信用コードのみを一意制約の対象とし、論理削除は一意キーを占有しない）；`active_internal_entity_guard` が内部取引先の一意性を保護 |
| `md_partner_role` | `omni-master` | `(tenant_id, partner_id, role_code)` が一意；クロスドメインでは自ドメインのロールのみ追加・更新でき、他ドメインのロールは削除不可 |
| `md_partner_legal_entity` | `omni-master` | `active_ple_guard = partner_id:legal_entity_id:role_code` が一意；`owner_user_id` / `owner_unit_id` と `version` 楽観ロックを保持 |
| `md_partner_address` / `tax_profile` / `ext_code` | `omni-master` | 生成列ガードにより、同一用途の既定住所は最大 1 件、既定税務プロファイルは最大 1 件、外部コードは `ext_system:legal_entity_id:ext_code` でテナント内一意を保証 |
| `md_source_mapping` / `md_sync_inbox` | `omni-master` | `(tenant_id, source_domain, source_type, source_id)` の一意マッピング；`event_id` の一意インデックスにより MQ 消費の完全な冪等性を保証 |
| `fin_credit_pool` / `fin_credit_ledger` | `omni-finance` | **与信枠プールはマスタデータではなく財務に帰属**させることで、受注時の枠凍結、請求時の FIFO 引当、赤伝取消、消込解放および売掛債権を同一 MySQL ACID ローカルトランザクションに収め、`fin_credit_ledger` は厳格な Append-Only として改変を禁止 |

## 4. 技術アーキテクチャ（L7）：セキュリティ分離、マスキング、同時実行制御とガバナンス防衛線

1. **マルチテナントおよび行レベル法人分離**：`omni-master` は MyBatis-Plus の `TenantLine` を有効化してすべての `md_*` テーブルをインターセプトします（`sys_mq_message` は除外）。法人会計ビュー `md_partner_legal_entity` と変更申請 `md_partner_change_request` には `MasterDataPermissionHandler` を重ね、認可された法人および行レベル範囲でフィルタリングする一方、共通ヘッダーテーブル `md_partner` / `md_sku` はテナント内共有で読み取り可能に保ちます。
2. **PII 機微情報のマスキングガード**：`MasterPiiMasker` が担当者の携帯電話番号および `md_partner_bank_account.account_no` を一元的にインターセプトします。`master:pii:view` 権限を保有するアカウントのみ平文表示を申請でき、監査証跡が残されます。通常クエリではデフォルトでマスキングされます。
3. **Flowable 非侵入の承認オーケストレーション**：`omni-master` には Flowable エンジン依存を導入せず、内部 OpenFeign 経由で `omni-workflow` 上の `partner_onboarding_two_stage` および `partner_change_approval` フローを起動します。`workflow.process.completed.v1` イベントを受信した後、項目レベルの Diff をアトミックに適用します。
4. **同時実行制御とドリフト防止**：取引先および法人ビューの更新には `version` 楽観ロックを採用して同時更新による上書きを防止します。ソースマッピングとイベント受信トレイはいずれも DB の一意インデックスでリトライ時の揺らぎに耐え、全項目とサービス間契約は `omni-cli` の品質ゲートが継続的に巡回してドリフトを防ぎます。

## 関連記事

- 権威あるアーキテクチャ意思決定原文（中国語仕様）：[クロスドメイン取引先・与信アーキテクチャ意思決定](../design/partner-mdm-architecture.md) · [マスタデータガバナンス仕様](../design/mdm-governance.md)
- マスタデータのエンジニアリング事実リファレンス：[マスタデータ（omni-master）](../master.jp.md)
- 画面操作チュートリアルに戻る：[マスタデータ・参照データガバナンスチュートリアル](usage-master.jp.md)
