# 固定資産エンジニアリング事実と実行境界

> 本書は `omni-asset` の現行サービス境界、6 つのコア業務テーブル、権限とデータ範囲、資産棚卸と財務除却連動、実物資産期首インポートおよび API 契約を維持管理します。中国語版を唯一の事実源とします。オリジナルの MVP 設計判断および履歴記録は [資産設計ベースライン](design/asset-design.jp.md) に保持され、日常の画面操作は [固定資産使用チュートリアル](wiki/usage-asset.jp.md) を参照してください。

---

## 1. サービスと永続化の境界

| 項目 | 現在値 |
|---|---|
| Maven モジュール / サービス名 | `omni-asset` |
| 業務ポート / 管理ポート | `8107` / `19907` |
| XXL-JOB エグゼキューター | `omni-asset` / `9907` |
| データベース | `omni_asset`（マイグレーション `0001`、`0003`–`0005`） |
| Gateway ルート | `/api/asset/**` → `lb://omni-asset`（`StripPrefix` なし） |
| 承認ランタイム | 独立した `omni-workflow`（Flowable または `omni-common-workflow` の導入は**禁止**） |
| 依存共通ライブラリ | `omni-common-service`、`omni-common-core`、`omni-common`、`omni-common-mybatis`、`omni-common-redis`、`omni-common-operlog`、`omni-common-job`、`omni-common-mqlog` |

### 1.1 ハード制約とセキュリティ境界

- **TenantLine 範囲**：`ast_*` テーブルのみインターセプトし、`sys_mq_message` は Outbox リレーのテナント横断スキャンを保証するためテナントインターセプトから必ず除外。
- **データ権限（DataScope）**：
  - 資産管理ビュー（台帳/割当/移管/処分/棚卸）は `owner_user_id` / `owner_unit_id` に基づいてフィルタリング；
  - 「マイ資産」、個人受領確認（accept）および返却（return）は `current_user_id` に強制バインド；
  - 移管（`ast_transfer`）、処分（`ast_disposal`）および棚卸（`ast_stocktake`）の子レコードは `ast_asset` との関連付けにより可視性を継承し、owner 列を持たない子テーブルへ owner SQL を追加することは厳禁。
- **アトミック占有ロック**：移管と処分は `ast_asset` 上の `active_operation_type` / `active_operation_id` アトミック占有ビットを共有し、承認キャンセルまたは却下時は同一トランザクション内で `previous_asset_status` を復元して占有ビットをクリアする必要あり。
- **金額転送規約**：`purchaseAmount`、`residualValue` および資産イベント価格などの全通貨 JSON フィールドは一律 **10 進文字列**で転送し、JSON Number の使用を禁止。

---

## 2. データモデル（6 つの `ast_*` テーブル＋Outbox / Inbox）

| テーブル名 | 由来マイグレーション | 責務 |
|---|---|---|
| `ast_asset` | `0001` | 固定資産カード台帳（購買トレース、ステータス、使用者、責任者、アトミック占有ビット、取得原価/残存価額を含む） |
| `ast_asset_event` | `0001` | 資産全ライフサイクルの不変イベントストリーム（入庫、割当、受領、返却、移管、処分、棚卸、期首） |
| `ast_transfer` | `0001` | 資産移管伝票および承認プロセス関連付け |
| `ast_disposal` | `0001` | 資産廃棄/処分伝票および承認プロセス関連付け |
| `ast_event_inbox` | `0001` | 購買入荷イベントおよびワークフロー完了イベント消費の冪等受信箱 |
| `ast_stocktake` | `0003` / `0004` | 固定資産棚卸伝票、棚卸差益/差損結論および関連財務除却伝票番号（`voucher_id`） |

---

## 3. コア業務フローと現行機能

1. **購買入荷からの自動カード起票（二重冪等）**：
   - 入荷イベント行が `qualityStatus = PASS && assetManaged = true` かつ `assetQuantity` が正確な正の整数である場合に限り一括で資産カードを生成；
   - Inbox イベント ID＋元入荷行/連番の二重冪等により再送時の重複カード起票を防止。
2. **実物資産の期首建帳（`0005-asset-opening`）**：
   - `POST /api/asset/asset/opening`（`asset:asset:opening` 権限が必要）経由での既存実物資産カードのインポートをサポート；
   - `AssetOpeningMasterClient` 経由で `omni-master` 法人主体の有効性を検証し、財務の固定資産期首記帳と帳簿実物照合向けに内部 API `GET /api/internal/asset/opening-cards/{id}`（`InternalAssetOpeningController`）を公開。
3. **受領、返却、移管および処分**：
   - 資産管理者が割当後、使用者が「マイ資産」で受領確認または返却申請を実施；
   - 移管（`ASSET_TRANSFER`）と処分（`ASSET_DISPOSAL`）は `omni-workflow` 承認を経由し、`active_operation_type/id` アトミック排他保護により同一資産に対する移管と処分の同時起票を防止。
4. **固定資産棚卸と財務除却連動（`0003` / `0004`）**：
   - 完全な固定資産棚卸クローズドループ（棚卸作成、棚卸結果登録、棚卸差損除却確定、明細照会）を実装済み；
   - 棚卸差損確定後、`FinanceAssetClient` 経由で同期的に `omni-finance` をトリガーして資産棚卸差損除却伝票を生成し、伝票参照を `ast_stocktake` へ書き戻す。フロントエンドは `StocktakeDialog.vue` と `src/api/asset-stocktake.ts` を提供。

---

## 4. API エンドポイント概要（外部 37＋内部 2）

| Controller | パスプレフィックスと責務 |
|---|---|
| `AssetOverviewController` | `/api/asset/overview/**` — 資産概要統計および分布 |
| `AssetController` | `/api/asset/asset/**` — 資産台帳、詳細、イベント履歴、割当、受領/返却、期首建帳 `POST /opening` |
| `AssetTransferController` | `/api/asset/transfer/**` — 移管伝票の作成、承認申請、取戻し、照会 |
| `AssetDisposalController` | `/api/asset/disposal/**` — 処分伝票の作成、承認申請、取戻し、照会 |
| `AssetStocktakeController` | `/api/asset/stocktake/**` — 4 つの棚卸エンドポイント（一覧、作成、棚卸結論の登録/確定、財務除却連動） |
| `AssetOptionsController` | `/api/asset/options/**` — 資産責任者/使用者/承認モデルの選択肢 |
| `InternalAssetOpeningController`（内部） | `GET /api/internal/asset/opening-cards/{id}` — `omni-finance` の実物資産期首カード照合用 |
| `InternalProcurementBackfillController`（内部） | 購買バックフィルおよび内部トレース照合用 |

---

## 5. フロントエンドエントリとソースナビゲーション

- フロントエンド画面は `omni-frontend/src/views/asset/` 配下に配置（概要、資産台帳および棚卸ダイアログ `StocktakeDialog.vue`、マイ資産、資産移管、資産処分）。API 定義は `src/api/asset*.ts`（`asset-stocktake.ts` を含む）。
- ソースエントリは [ソース索引](reference/source-map.jp.md)、完全な画面操作とスクリーンショットは [固定資産使用チュートリアル](wiki/usage-asset.jp.md) を参照。
