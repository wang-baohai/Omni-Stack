# 在庫サービス（omni-inventory）エンジニアリング事実

## 1. モジュール境界と実行プロパティ

| プロパティ | 現在値 |
|---|---|
| サービス識別子 / ポート | `omni-inventory` / HTTP `8109`（内部ガバナンス `19909`） |
| XXL-JOB エグゼキューター | `omni-inventory` / `9909`（`mqRelayHandler` と `warehouseReceiptRetryHandler` の 2 システムジョブを含む） |
| Java パッケージ / API プレフィックス | `com.omni.inventory` / `/api/inventory` |
| データベース / テナントテーブル接頭辞 | `omni_inventory` / `inv_`（`sys_mq_message` はテナントインターセプト対象外） |
| 必須依存関係 | `platform`, `auth`, `base`, `master` |
| MQ と同期呼び出し境界 | **`inventory-domain-event` トピックは存在しない**。実際の Outbox 配信トピックは `inventory-stock-movement-event`（財務自動伝票と購買記帳レシートを駆動）および `inventory-supplier-return-event`（購買返品レシートを駆動）であり、MQ コンシューマーは 2 個のみ（購買入荷/検品および購買返品）。**販売引当/出庫/販売返品と製造払出/完成入庫はすべて同期 HTTP Feign で連携し、MQ は経由しない** |
| 監査とセキュリティ | 書き込みエンドポイントに `@PreAuthorize` + `@OperLog` を宣言、`XssConfigProvider` SPI を組み込み、`TenantLine`（`inv_*`）を有効化、**`omni.service.data-scope.enabled=false`**（行レベルデータ権限インターセプトなし） |

## 2. コアドメインモデルと不変条件

- **倉庫・ロケーション参照データ**：`inv_warehouse` と `inv_location` は `WarehouseController`（`GET/POST/PUT /api/inventory/warehouses` および `/locations`）により管理。**ロケーションは現時点で参照マスターデータとしてのみ維持されており、帳簿/実在庫残高および入出庫原価計算のディメンションにはまだ組み込まれていない**。
- **在庫残高と移動加重平均原価**：コアテーブルは **`inv_stock_balance`** と不変の入出庫明細テーブル **`inv_stock_movement`**（冪等キー `sourceActionId` を保持）。残高は利用可能（`availableQty`）・検品待ち（`pendingQty`）・不合格（`rejectedQty`）の 3 つの物理数量バケットおよび在庫金額・移動加重平均単価を持ち、**`reservedQty` は独立した第 4 の物理バケットではなく `availableQty` 内部における販売注文の引当占有量**（自由利用可能数 = `availableQty - reservedQty`、現時点で製造指図引当はなし）。
- **マイナス在庫の禁止とゼロクリア出庫端数保護**：出庫と引当は行ロックと利用可能数量検証によりマイナス在庫を厳禁。在庫をゼロにする出庫で微小な端数が発生した場合、`<= 0.01` の端数を吸収して `omni_inventory_issue_rounding_total{result="absorbed"}` に計上し、上限超過または異常評価時は出庫を拒否して `inv_issue_valuation_exception` に登録するとともに、制御された過去評価再計算をサポート。
- **在庫期首インポート**：`inv_opening_batch` および内部エントリ `/api/internal/inventory/openings` を通じて財務主導の在庫期首建帳と統制照合を受け入れ。
- **在庫棚卸の二段階クローズドループ**：`inv_stocktake` は倉庫/ロット単位のスライス棚卸をサポートし、棚卸差益/差損確定後に直ちに棚卸移動明細を生成して財務未処理補助元帳（`fin_stocktake_pending`）へプッシュ、その後財務側で専用の `erp-stocktake-resolution` 承認フローを起動して再分類二次伝票を完了。
- **順序逆転検品の自動リトライ**：`warehouseReceiptRetryHandler` が `waiting_receipt` 状態にある順序逆転検品イベントを定期スキャンして自動で入庫を継続し、状態は `omni_inbox_operations_total{destination="inventory-warehouse-receipt"}` で観測可能。
- **数値精度**：すべての数量・単価・金額フィールドはデータベースで `DECIMAL` を使用し、JSON API では 10 進文字列として転送。

## 3. 権限とフロントエンドエントリ

- 権限ルート：`inventory`。
- フロントエンド独立ルート画面：`inventory:overview`（在庫概要）、`inventory:balance`（在庫残高）、`inventory:stocktake`（棚卸）、`inventory:receipt-status`（入庫記帳ステータス）、`inventory:warehouse`（倉庫・ロケーション、API 権限 `inventory:warehouse:list` / `inventory:warehouse:manage`）。

## 4. 関連ドキュメント

- 評価アルゴリズムと二段階棚卸は [在庫マルチバケット評価と棚卸クローズドループ](wiki/erp-inventory-valuation.jp.md)、日常の画面操作は [在庫管理使用チュートリアル](wiki/usage-inventory.jp.md)、MQ トランザクショナルアウトボックス規約は [MQ 信頼性](mq-reliability.jp.md) を参照。
