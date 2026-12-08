# 在庫サービス（omni-inventory）エンジニアリング事実

## 1. モジュール境界と実行プロパティ

| プロパティ | 現在値 |
|---|---|
| サービス識別子 / ポート | `omni-inventory` / HTTP `8109`（内部ガバナンス `19909`） |
| Java パッケージ / API プレフィックス | `com.omni.inventory` / `/api/inventory` |
| データベース / テナントテーブル接頭辞 | `omni_inventory` / `inv_`（`sys_mq_message` はテナントインターセプト対象外） |
| 必須依存関係 | `platform`, `auth`, `base`, `master` |
| MQ 機能 | プロデューサー `inventory-domain-event`（Transactional Outbox）。コンシューマーは購買入荷、販売引当/出庫、製造払出/完成イベントと連携 |
| 監査とセキュリティ | 書き込みエンドポイントに `@PreAuthorize` + `@OperLog` を宣言、`XssConfigProvider` SPI を組み込み、テナント分離 |

## 2. コアドメインモデルと不変条件

- **倉庫・ロケーション参照データ**：`inv_warehouse` と `inv_location`。`WarehouseController`（`GET/POST/PUT /api/inventory/warehouses` および `/locations`）により統制された管理 API とフロントエンド独立メニュー `inventory:warehouse` を提供。
- **在庫残高と移動加重平均原価**：`inv_balance` は利用可能（`availableQty`）、検品待ち（`pendingQty`）、引当済（`reservedQty`）、不合格（`rejectedQty`）および在庫金額/移動加重平均単価を区別。すべての残高変動には不変の入出庫明細 `inv_movement`（冪等キー `sourceActionId` 付き）を必ず伴う。
- **マイナス在庫の禁止**：出庫と引当は行ロックと利用可能数量チェックにより過剰引当を防止し、利用可能在庫が負数になる減算を禁止。
- **棚卸と差異処理**：`inv_stocktake` は実地棚卸と帳簿の差異を記録し、確定後に棚卸移動明細を生成して財務ドメイン（`fin_stocktake_pending`）へイベントを送信し、承認・再分類を実施。
- **数値精度**：すべての数量・単価・金額フィールドはデータベースで `DECIMAL` を使用し、JSON API では 10 進文字列として転送。

## 3. 権限とフロントエンドエントリ

- 権限ルート：`inventory`。
- フロントエンド独立ルート画面：`inventory:overview`（在庫概要）、`inventory:balance`（在庫残高）、`inventory:stocktake`（棚卸）、`inventory:receipt-status`（入庫記帳ステータス）、`inventory:warehouse`（倉庫・ロケーション、API 権限 `inventory:warehouse:list` / `inventory:warehouse:manage`）。

## 4. 関連ドキュメント

- 共通開発規約は [バックエンドパターン](backend-patterns.jp.md) および [API 契約](api-contract.jp.md)、MQ トランザクショナルアウトボックス規約は [MQ 信頼性](mq-reliability.jp.md) を参照。
