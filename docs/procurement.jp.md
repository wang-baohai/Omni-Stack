# 購買実行エンジニアリング事実と実行境界

> 本書は `omni-procurement` の現行サービス境界、テーブル構造、権限マトリクス、コアフロー、サービス間連携および API 契約を維持管理します。中国語版を唯一の事実源とします。オリジナルの MVP 設計背景および過去の設計判断は [購買設計ベースライン](design/procurement-design.jp.md) に保持され、日常操作および画面手順は [購買管理使用チュートリアル](wiki/usage-procurement.jp.md) を参照してください。

---

## 1. サービスと永続化の境界

| 項目 | 現在値 |
|---|---|
| Maven モジュール / サービス名 | `omni-procurement` |
| 業務ポート / 管理ポート | `8106` / `19906` |
| XXL-JOB エグゼキューター | `omni-procurement` / `9906` |
| データベース | `omni_procurement`（マイグレーション `0001`–`0012`） |
| Gateway ルート | `/api/procurement/**` → `lb://omni-procurement`（`StripPrefix` なし） |
| 承認ランタイム | 独立した `omni-workflow`（`omni-procurement` への Flowable または `omni-common-workflow` 導入は**禁止**） |
| 依存共通ライブラリ | `omni-common-service`、`omni-common-core`、`omni-common`、`omni-common-mybatis`、`omni-common-redis`、`omni-common-operlog`、`omni-common-job`、`omni-common-mqlog` |

### 1.1 マルチテナントとデータ権限境界

- `TenantLineInnerInterceptor` は **`proc_*` テーブルのみをインターセプト**します。`sys_mq_message` や `erp_tax_configuration_projection` などのシステム/投影テーブルはそれぞれの規則に従い、Outbox はテナントインターセプト対象外としてリレーのテナント横断スキャンを保証します。
- **集約単位の DataScope**：
  - 購買依頼（`proc_requisition`）は申請者/申請組織（`requester_user_id` / `requester_unit_id`）でフィルタリング；
  - 見積依頼（`proc_rfq`）、購買発注（`proc_purchase_order`）、入荷検収（`proc_goods_receipt`）および購買返品（`proc_purchase_return`）は担当者/担当組織（`owner_user_id` / `owner_unit_id`）でフィルタリング；
  - すべての明細行テーブルは所属する集約ルート経由で可視性を継承し、owner 列を持たない子テーブルへ owner SQL を組み立てることは厳禁；
  - 品目（`proc_material`）、品目分類（`proc_material_category`）、承認ルート（`proc_approval_route`）およびテナント設定はテナント共有リソース。

---

## 2. データモデルの進化（マイグレーション `0001`–`0012`）

MVP 基本テーブル（品目、分類、購買依頼、承認ルート、RFQ/招待/見積スナップショット、PO、GR、Inbox）に加え、`0004`–`0012` マイグレーションでエンタープライズ向け購買機能一式が実装されました：

| マイグレーション | 追加機能およびテーブル/フィールド |
|---|---|
| `0004-direct-purchase` | 直接購買発注（`RFQ_AWARD` / `DIRECT` / `REPLACEMENT` / `OPENING` の 4 種の PO 発生元をサポート） |
| `0005-purchase-return` | 購買返品伝票 `proc_purchase_return` および明細テーブル（返品返金・交換に対応） |
| `0006-contract` | 購買契約 `proc_contract`（バックエンド CRUD/状態遷移 API は稼働済み、フロントエンド独立管理画面は未整備） |
| `0007-stock-posting` | 在庫記帳レシート投影 `proc_stock_posting`（フロントエンドは入荷/返品画面で `StockPostingResults` により表示） |
| `0008-receipt-quality-actors` | 独立検品操作者の証跡記録（入荷と検品の職務分離 SoD を支援） |
| `0009-closed-order-replacement` | クローズ済み購買発注に対して交換返品を起票した際、`REPLACEMENT` 補充下書き発注を自動生成（削除禁止） |
| `0010-order-line-project` | 全経路での明細行 `project_id` 帰属および `(materialId, projectId)` 行一意制約 |
| `0011-order-line-tax` | 購買発注明細の税務スナップショットおよび財務税務設定の読み取り専用投影 `erp_tax_configuration_projection` |
| `0012-order-opening` | 未決購買発注の期首インポート（`POST /api/procurement/purchase-order/opening`） |

---

## 3. コア業務ルールと現行機能

1. **購買発注の 4 種類の発生元**：
   - `RFQ_AWARD`：見積依頼の業者選定から生成；
   - `DIRECT`：`POST /api/procurement/purchase-order/direct` による直接起票（事前 RFQ 不要）；
   - `REPLACEMENT`：クローズ済み購買発注で交換返品を実行した際にシステムが自動生成する補充下書き発注。**直接削除は不可**；
   - `OPENING`：`POST /api/procurement/purchase-order/opening` の期首インポートにより生成される未決購買発注。
2. **発注クローズ（Close）**：`POST /api/procurement/purchase-order/{id}/close` により一部入荷済みまたは継続実行しない購買発注をクローズし、関連する財務予算占有を解放。
3. **購買返品と交換自動補充**：`PurchaseReturnController` 経由で返品伝票を作成・提出・推進し、在庫と双方向 MQ 連携（`procurement.supplier-return.requested.v1` を送信し、`InventorySupplierReturnConsumer` レシートを消費）。元発注がクローズ済みかつ交換を選択した場合、`REPLACEMENT` 下書き PO を自動作成。
4. **独立検品と職務分離（SoD）**：入荷確定と検品合格/不合格を分離制御し、検品 API には独立権限 `procurement:goods-receipt:quality` を要求。独立検品が有効なテナントでは、同一操作者が入荷確定と検品結論の双方を実行することを禁止（`same_actor` / `actor_unverified` 拒否は `omni_procurement_receipt_quality_denials_total` に計上）。
5. **サービス横断の厳格検証**：
   - **Master 取引先ガバナンス連携**：`RfqServiceImpl` と `PurchaseOrderServiceImpl` は見積依頼送信・発注作成・確定前にサプライヤーの法人紐付けとブラックリスト状態をリアルタイム検証；
   - **Finance 予算連携**：`FinanceBudgetClient` 経由で購買予算の引当およびクローズ/キャンセル時の解放を実行；
   - **Project 帰属検証**：発注明細に `project_id` がある場合、`ProjectOrderClient` でプロジェクト帰属を検証し `(materialId, projectId)` 行一意性制約を適用；
   - **税務設定の凍結**：`erp_tax_configuration_projection` から有効な税率と課税基準を発注明細へ凍結。
6. **購買契約の境界**：`ContractController` は完全なバックエンド契約 API と権限検証を提供済みですが、フロントエンドには独立した契約管理画面がまだ開設されていません。

---

## 4. API と権限契約の概要

現在 `omni-procurement` は **63 個の外部エンドポイント**（9 外部 Controller）および **9 個の内部エンドポイント**（5 内部 Controller、`X-Internal-Token` + `X-Tenant-Id` 経由のみアクセス可能で Gateway `no://op` により遮断）を含みます：

| 外部 Controller | 対象機能と主要権限 |
|---|---|
| `OverviewController` | 購買概要と返品エントリ集約（`procurement:overview:list`） |
| `MaterialController` | 品目カタログと分類メンテナンス（`procurement:material:*`） |
| `ApprovalRouteController` | 購買依頼承認ルート設定（`procurement:approval-route:*`） |
| `RequisitionController` | 購買依頼 CRUD、申請/取戻し/承認リトライ（`procurement:requisition:*`） |
| `RfqController` | 見積依頼、招待サプライヤー、比較見積と業者選定（`procurement:rfq:*`） |
| `PurchaseOrderController` | PO 一覧/詳細、直接購買 `/direct`、確定、クローズ `/{id}/close`、期首 `/opening`（`procurement:purchase-order:*`） |
| `GoodsReceiptController` | 入荷作成/確定、独立検品合格/不合格（`procurement:goods-receipt:create/confirm/quality`）および記帳レシート照会 |
| `PurchaseReturnController` | 購買返品伝票の作成/確定/交換補充および記帳結果（`procurement:purchase-return:*`） |
| `ContractController` | 購買契約バックエンド API（`procurement:contract:*`） |

**内部 Controller（5 個 / 9 エンドポイント）**：`InternalRfqInvitationController`（SRM ポータルの招待照会用）、`InternalAssetCandidateController`（Asset の資産カード候補照会用）、`InternalPurchaseOrderController`（Finance の三点照合と買掛照合用）、`InternalOpenSupplyController`（Manufacturing MRP の輸送中購買供給照会用）、`InternalSupplierPerformanceController`（SRM のサプライヤー購買履行統計照会用）。

---

## 5. サービス間 MQ 契約（配信 15 種 / 消費 7 種）

- **Outbox 配信**（`ReliableMessageRelay.send(..., tenantId, eventId)` 経由で `sys_mq_message` に書き込み）：購買依頼（`submitted`/`approved`/`rejected`/`cancelled`）、見積依頼（`sent`/`awarded`）、購買発注（`created`/`confirmed`）、入荷および倉庫検品（`goods-receipt.confirmed`/`quality-passed`、`warehouse-receipt.confirmed`/`quality-released`/`quality-rejected`）、サプライヤー返品要求（`supplier-return.requested.v1`）およびテナント初期化結果の計 **15 種のイベント**を網羅。
- **消費関数（7 個）**：ワークフロー完了イベント（`WorkflowProcessCompletedConsumer`）、SRM ポータル見積提出（`QuotationSubmittedConsumer`）、在庫記帳レシート（`ProcStockPostingConsumer`）、在庫サプライヤー返品完了（`InventorySupplierReturnConsumer`）、マスターデータ/財務税務設定投影、およびテナント開設要求イベントを消費。すべてのコンシューマーはローカル Inbox または一意キーにより冪等性を保証。

---

## 6. フロントエンドエントリとソースナビゲーション

- フロントエンド画面は `omni-frontend/src/views/procurement/` 配下に配置（概要、品目カタログ、購買依頼、購買依頼承認ルール、見積比較、購買発注、入荷確定；**購買返品エントリは概要画面下部と伝票フローに統合され、記帳レシートは `StockPostingResults.vue` を再利用**）。
- ソースエントリは [ソース索引](reference/source-map.jp.md)、完全な画面手順は [購買管理使用チュートリアル](wiki/usage-procurement.jp.md) を参照。
