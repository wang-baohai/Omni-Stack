# マスターデータサービス（omni-master）エンジニアリング事実

## 1. モジュール境界と実行プロパティ

| プロパティ | 現在値 |
|---|---|
| サービス識別子 / ポート | `omni-master` / HTTP `8108`（内部ガバナンス `19908`） |
| Java パッケージ / API プレフィックス | `com.omni.master` / `/api/master` |
| データベース / テナントテーブル接頭辞 | `omni_master` / `md_`（`sys_mq_message` はテナントインターセプト対象外） |
| 所属ワークベンチ業務ドメイン | `platform-gov`（プラットフォーム＆ガバナンス） |
| 必須依存関係 | `platform`, `auth`, `base` |
| MQ 機能 | 3 つの独立コンシューマーグループ：`omni-master-crm-sync-group`（`crm-domain-event`）、`omni-master-srm-sync-group`（`srm-domain-event`）、`omni-master-proc-sync-group`（`procurement-domain-event`）、および `omni-master-workflow-group`（`workflow-domain-event`）。`master-domain-event` と `operlog-topic` を生産 |
| 監査とセキュリティ | 書き込みエンドポイントに `@PreAuthorize` + `@OperLog` を宣言、`@ServiceDataScope` 行レベルおよび法人データ権限を有効化、`XssConfigProvider` SPI を組み込み、PII マスキングを `master:pii:view` で制御、JWT テナント分離 |

## 2. コアドメインモデルとデータテーブル

- `md_legal_entity`：法人組織マスターデータ（機能通貨と有効/無効ステータスを含む）。パイロット法人は `LE-PILOT-01`。
- `md_sku` & `md_unit_conversion`：モジュール横断の標準 SKU と計量単位換算。`base_unit`・`from_unit`・`to_unit` は辞書 `proc_material_unit`、`category_code` は辞書 `md_sku_category` で統制され、サーバー側の `MasterRequests` で大文字コードの正規表現バリデーションを強制。
- `md_partner` & `md_partner_role`：統一取引先マスターデータ。単一エンティティが `CUSTOMER` と `SUPPLIER` の両ロールを同時に保持可能。
- `md_source_mapping` & `md_match_review`：Hub-and-Spoke ソースマッピングテーブル（CRM 顧客、SRM サプライヤー、購買品目から `md_partner` / `md_sku` への権威バインディングを記録）および競合手動レビューキュー（税番号やコードの競合は自動的に `PENDING` へ遷移し、既存マスターデータをサイレント上書きしない）。
- `md_sync_inbox`：RocketMQ 消費の冪等性インボックス。ユニークインデックス `(tenant_id, event_id)` により重複配信を防止。

## 3. 権限とフロントエンドエントリ

- 権限ルート：`master`（メニュー：`master:overview`、`master:legal-entity`、`master:sku`、`master:partner`、`master:partner-review`、`master:partner-policy`、`master:partner-group`、`master:source-mapping`）。
- 主要書き込み API：`POST /api/master/source-mappings/import` がフロントエンドのソースマッピング画面に接続済み（一括/単件の補完登録および URL クエリパラメータによるプリフィルに対応）。

## 4. 主要エンジニアリング制約と関連ドキュメント

- `crm_customer`・`srm_supplier`・`proc_material` を解体してクロス DB で強制統合することは厳禁。RocketMQ イベント駆動 + `md_sync_inbox` 冪等収束により権威マッピングを統一維持する。
- MQ メッセージ消費や内部バックグラウンド呼び出しはブラウザーリクエストの身元を継承しません。明示的に管理された経路は `ServiceIdentityContext` / `MasterSystemScope` を使用し、`finally` でコンテキストを復元またはクリアします。この事実から、すべての MQ 入口が自動的に保護されているとは推論できません。
- 詳細なガバナンス境界は [マスターデータガバナンス仕様](design/mdm-governance.md) および [取引先マスタと業財与信アーキテクチャ](design/partner-mdm-architecture.md)、共通開発制約は [バックエンドパターン](backend-patterns.jp.md) および [システムアーキテクチャ](architecture.jp.md) を参照。

## 5. BP-MDM-2026 企業取引先・ガバナンス・与信拡張

- **新規テーブル**：`md_partner_policy`（ガバナンスポリシー）、`md_partner_change_request` / `md_partner_change_log`（重要変更承認と項目差分）、`md_partner_legal_entity`（取引先×法人×ロール紐付け）、`md_partner_address`、`md_partner_tax_profile`、`md_partner_bank_account`、`md_partner_qualification`、`md_partner_ext_code`、`md_partner_group` / `md_partner_group_member`。`md_partner` に信用コード、国内外区分、略称、補助コード、直交三状態、内部取引先、取引先分類、事業セグメント列を追加。
- **主要 API**：`/api/master/partners/{id}/legal-entities`、`/addresses`、`/tax-profiles`、`/bank-accounts`、`/qualifications`、`/ext-codes`、`/overview`；`/api/master/partner-groups/**`；`/api/master/partner-policies/**`；`/api/master/partner-changes/**`（申請・一覧・取下げ・財務補完・変更履歴）；`/api/master/partners/{id}/blacklist` と `/restore-blacklist`；`/enterprise-suggest`・`/verify`・`/preflight-duplicate`。
- **行レベルデータ権限と PII マスキング**：`omni.service.data-scope.enabled: true` を有効化し、`MasterDataPermissionHandler` と `MasterLegalEntityScopeAspect` を `md_partner_legal_entity` および `md_partner_change_request` の行・法人範囲の絞り込みに適用します。`@ServiceDataScope` を宣言した入口だけがこの権限チェーンに入るため、すべての取引先保守入口が自動的に保護されるとは判断できません。税番号・電話・銀行口座・メールは `MasterPiiMasker` が `master:pii:view` に従ってマスクします（内部サービス認証は平文を取得）。
- **内部契約**：`InternalMasterDataController`（`/api/internal/master`）は `GET /skus/{id}/summary`、`GET /inventory-identity`、`GET /inventory-opening-scope`、`GET /partners/{id}/summary`、`GET /partners/{id}/legal-entity-binding`（`creditPoolMode`・`creditGroupId`・既定税務/銀行スナップショットを含む）、`POST /partners/batch-summary`、`GET /partners/{id}/active-reference-count`、`GET /source-mappings/resolve`、`GET /partner-groups/{groupId}/member-ids` を提供します。`InternalLegalEntityController`（`/api/internal/master/legal-entities`）は `GET /{id}/summary`、`/{id}/access`、`/financial-access`、`/access-by-code`、`/authorized-codes` を提供します。sales/procurement/finance はこれらの契約を審査・データ範囲・与信ルーティングに利用します。旧略記の `/batch-summary` や `/groups/{groupId}/member-ids` は実際のエンドポイントではありません。
- **イベントと可観測性**：`master-domain-event`（v2 エンベロープ：`master.partner.updated.v1`、`master.partner.internal-synced.v1`、`master.partner.approved.v1` 等）を生産し、低カーディナリティ指標 `omni_master_partner_sync_total{domain,action}`、`omni_master_partner_review_pending`、`omni_master_partner_change_total{mode,result}` を公開。
