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

## 3. 権限とフロントエンド 3 グループエントリ

- 権限ルート：`finance`（トップ概要 `finance:overview`）、配下に 3 つのサブグループと 14 の独立業務画面を配置：
  - **総勘定元帳・会計（`finance:gl`）**：`finance:voucher`、`finance:exception`、`finance:closing`、`finance:stocktake`、`finance:account`（`finance:account:list` / `finance:account:manage`）。
  - **債権債務・決済（`finance:ap-ar`）**：`finance:invoice-match`、`finance:supplier-payment`、`finance:ar`、`finance:payroll-payment`、`finance:project-finance`。
  - **資金・税務（`finance:treasury-tax`）**：`finance:bank-statement`、`finance:tax-receipt`、`finance:exchange-rate`、`finance:tax-config`。

## 4. 関連ドキュメント

- 共通規約は [バックエンドパターン](backend-patterns.jp.md)、[API 契約](api-contract.jp.md) および [ワークフローエンジン](workflow.jp.md) を参照。
