# 財務サービス（omni-finance）エンジニアリング事実

## 1. モジュール境界と実行プロパティ

| プロパティ | 現在値 |
|---|---|
| サービス識別子 / ポート | `omni-finance` / HTTP `8110`（内部ガバナンス `19910`） |
| Java パッケージ / API プレフィックス | `com.omni.finance` / `/api/finance` |
| データベース / テナントテーブル接頭辞 | `omni_finance` / `fin_`（`sys_mq_message` はテナントインターセプト対象外） |
| 必須依存関係 | `platform`, `auth`, `base`, `master`, `workflow` |
| MQ 機能 | 購買・在庫・販売・製造・プロジェクト・人事からの業務記帳イベントを消費し、税務設定公開と財務クローズイベントを生成 |
| 監査とセキュリティ | 書き込みエンドポイントに `@PreAuthorize` + `@OperLog` を宣言、`XssConfigProvider` SPI を組み込み、テナントおよび帳簿分離 |

## 2. コアドメインモデルと業財不変条件

- **マルチ帳簿と基礎参照データ**：`fin_ledger`、`fin_account`（`AccountController`：`/api/finance/accounts`）、`fin_exchange_rate`（`MultiLedgerController`：`/api/finance/multibook/rates`）、`fin_tax_configuration`（`TaxConfigurationController`：`/api/finance/tax/configurations`）。
- **不変伝票と反対仕訳（赤伝）**：`fin_voucher` と `fin_voucher_line` は貸借一致（`totalDebit == totalCredit`）を強制し、記帳済み伝票の直接修正や物理削除を厳禁。訂正は `/api/finance/voucher/{id}/reverse` による反対仕訳伝票の生成のみ許可。
- **伝票駆動の自動記帳と例外リプレイ**：各業務ドメインのイベントは記帳ルールバージョンと冪等キー `sourceActionId` に基づき自動仕訳を生成。バリデーション失敗や締め済み期間への遅延イベントは `fin_posting_exception` 例外キューに入り、調査後に冪等リプレイ可能。
- **三者照合・債権債務決済・銀行消込**：購買請求書の三者照合（許容差ゼロの差異ブロックと承認再照合）、サプライヤー支払（Flowable 承認連携）、顧客売掛台帳と入金消込、銀行明細取込とキャッシュフローの自動/手動照合、外部税務領収書の照合。
- **棚卸差異会計と月次決算締め**：棚卸差異は一旦仮勘定補助元帳に計上し承認後に再分類。月次締め前に補助元帳と総勘定元帳の自動照合・未処理項目ブロック検査を実行し、締め後は不変スナップショット・試算表・財務三表を生成して会計期間をロック。

## 3. 権限とフロントエンドのページ入口

- 権限ルート：`finance`（トップ概要 `finance:overview`）、配下に 3 つのサブグループと 16 の独立業務画面を配置し、概要を含め合計 17 のメニュー画面があります：
  - **総勘定元帳・会計（`finance:gl`）**：`finance:voucher`、`finance:exception`、`finance:closing`、`finance:stocktake`、`finance:account`（`finance:account:list` / `finance:account:manage`）。
  - **債権債務・決済（`finance:ap-ar`）**：`finance:partner-finance`、`finance:credit-pool`、`finance:invoice-match`、`finance:supplier-payment`、`finance:ar`、`finance:payroll-payment`、`finance:project-finance`。
  - **資金・税務（`finance:treasury-tax`）**：`finance:bank-statement`、`finance:tax-receipt`、`finance:exchange-rate`、`finance:tax-config`。
- 財務取引先（`finance:partner-finance`）は共通の `PartnerOverviewDrawer` を再利用してマスターデータと財務補足を表示します。支払条件、取引先別為替レート、与信プールの入口と役割は第 5 章を参照してください。`finance:ar` は売掛と入金の 2 タブを備え、入金取消は独立した権限と失敗時の復旧手順を持ちます。メニューの定義は [menu.ts](../omni-frontend/src/constants/menu.ts) と [router/index.ts](../omni-frontend/src/router/index.ts) を基準とします。

## 4. 関連ドキュメント

- 共通規約は [バックエンドパターン](backend-patterns.jp.md)、[API 契約](api-contract.jp.md)、[ワークフローエンジン](workflow.jp.md) および [取引先マスタと業財与信アーキテクチャ](design/partner-mdm-architecture.md) を参照。

## 5. BP-MDM-2026 取引先支払条件・個別為替レート・与信プール

- **財務パラメータ基盤**：`fin_payment_term`（支払条件テンプレート）、`fin_partner_settlement_rule`（`ENTITY_DEFAULT` → `PARTNER_DEFAULT` → `PARTNER_ENTITY` 三階層継承）、`fin_partner_fx_rate`（汎用 `fin_exchange_rate` に優先する取引先別為替レート）を追加。`fin_ar_invoice` / `fin_ar_balance` に `payment_term_code` と `due_date` を追加。
- **与信エンジンと方針 A（前受バッファ口径）**：`fin_credit_pool`、`fin_credit_limit_request`、`fin_credit_ledger`（一意冪等キー `source_action_id` の追記専用台帳）、`fin_credit_invoice_alloc`、`fin_credit_reconciliation_log` を追加。`prepaid_balance` は与信利用可能額バッファとしてのみ機能し `fin_ar_balance.outstanding_amount` を相殺せず、請求占有時に `prepaid_occupied` へ凍結控除、入金消込時に按分復元、赤伝時に按分逆仕訳を行う。
- **入金取消ロールバック**：`POST /api/finance/ar/receipt/{id}/cancel`（権限 `finance:receipt:cancel`）と `GET /api/finance/ar/receipts` を追加し、同一トランザクションで売掛消込の巻戻し、`CreditControlService.rollbackOnReceiptCancel`（`RECEIPT_ROLLBACK` 記録・前受不足時 409）および総勘定元帳伝票の赤伝取消を実行。
- **行・法人データ権限**：`omni.service.data-scope.enabled: true` を有効化し、`FinanceDataPermissionHandler` と `FinanceLegalEntityScopeAspect` を `fin_credit_pool`・`fin_credit_ledger`・`fin_credit_limit_request`・`fin_credit_reconciliation_log`・`fin_partner_settlement_rule`・`fin_partner_fx_rate` の 6 テーブルに適用します。与信プール、台帳、限度額申請、照合ログは、認可済み法人と共有プール `*` を対象とします。限度額申請には申請者・組織の範囲も重ね、照合ログはプールの帰属を継承します。支払条件ルールと取引先別為替レートは認可済み法人のみを対象とし、取引先別為替レートでは `*` を認めません。制限付きユーザーはテナント階層の `PARTNER_DEFAULT` ルール（法人コード空）を読み取り専用で参照できますが、ルールの作成・更新は全量またはテナント範囲、あるいは対象法人が認可済みである必要があり、それ以外は 403 です。支払条件テンプレート・ルールと取引先別為替レートの照会、保守、取込は、コントローラーの `@PreAuthorize` とサービス入口の `@ServiceDataScope`（`finance:payment-term:list`、`finance:payment-term:manage`、`finance:partner-fx:list`、`finance:partner-fx:manage`、`finance:partner-fx:import`）で権限を解決します。内部請求・延滞時の支払条件解決と記帳時の為替換算は `FinanceSystemScope` で明示的にシステム範囲へ切り替え、`finally` でスナップショットを復元します。操作者のパラメータ保守範囲を継承せず、この 6 テーブルが他のすべての財務テーブルや入口を保護するという意味ではありません。
- **定期照合と承認**：XXL-JOB の `creditReconciliationJobHandler`（横断照合）および `creditTempLimitExpiryJobHandler`（一時枠期限回収）を登録し、与信枠調整申請は `omni-workflow` の `credit_limit` フロー経由で `CREDIT_LIMIT_APPROVER` ロールが承認。
