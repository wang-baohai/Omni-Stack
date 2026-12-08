# マスターデータサービス（omni-master）エンジニアリング事実

## 1. モジュール境界と実行プロパティ

| プロパティ | 現在値 |
|---|---|
| サービス識別子 / ポート | `omni-master` / HTTP `8108`（内部ガバナンス `19908`） |
| Java パッケージ / API プレフィックス | `com.omni.master` / `/api/master` |
| データベース / テナントテーブル接頭辞 | `omni_master` / `md_`（`sys_mq_message` はテナントインターセプト対象外） |
| 所属ワークベンチ業務ドメイン | `platform-gov`（プラットフォーム＆ガバナンス） |
| 必須依存関係 | `platform`, `auth`, `base` |
| MQ 機能 | コンシューマーグループ `omni-master-sync-group`、`crm-domain-event`・`srm-domain-event`・`procurement-domain-event` を購読 |
| 監査とセキュリティ | 書き込みエンドポイントに `@PreAuthorize` + `@OperLog` を宣言、`XssConfigProvider` SPI を組み込み、JWT テナント分離 |

## 2. コアドメインモデルとデータテーブル

- `md_legal_entity`：法人組織マスターデータ（機能通貨と有効/無効ステータスを含む）。パイロット法人は `LE-PILOT-01`。
- `md_sku` & `md_unit_conversion`：モジュール横断の標準 SKU と計量単位換算。`base_unit`・`from_unit`・`to_unit` は辞書 `proc_material_unit`、`category_code` は辞書 `md_sku_category` で統制され、サーバー側の `MasterRequests` で大文字コードの正規表現バリデーションを強制。
- `md_partner` & `md_partner_role`：統一取引先マスターデータ。単一エンティティが `CUSTOMER` と `SUPPLIER` の両ロールを同時に保持可能。
- `md_source_mapping` & `md_match_review`：Hub-and-Spoke ソースマッピングテーブル（CRM 顧客、SRM サプライヤー、購買品目から `md_partner` / `md_sku` への権威バインディングを記録）および競合手動レビューキュー（税番号やコードの競合は自動的に `PENDING` へ遷移し、既存マスターデータをサイレント上書きしない）。
- `md_sync_inbox`：RocketMQ 消費の冪等性インボックス。ユニークインデックス `(tenant_id, event_id)` により重複配信を防止。

## 3. 権限とフロントエンドエントリ

- 権限ルート：`master`（メニュー：`master:overview`、`master:legal-entity`、`master:sku`、`master:partner`、`master:source-mapping`）。
- 主要書き込み API：`POST /api/master/source-mappings/import` がフロントエンドのソースマッピング画面に接続済み（一括/単件の補完登録および URL クエリパラメータによるプリフィルに対応）。

## 4. 主要エンジニアリング制約と関連ドキュメント

- `crm_customer`・`srm_supplier`・`proc_material` を解体してクロス DB で強制統合することは厳禁。RocketMQ イベント駆動 + `md_sync_inbox` 冪等収束により権威マッピングを統一維持する。
- MQ メッセージ消費時は `ServiceIdentityContext` を明示的に設定し、`finally` ブロックで必ず `clear()` すること。
- 詳細なガバナンス境界は [マスターデータガバナンス仕様](design/mdm-governance.md)、共通開発制約は [バックエンドパターン](backend-patterns.jp.md) および [システムアーキテクチャ](architecture.jp.md) を参照。
