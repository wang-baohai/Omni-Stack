# 販売サービス（omni-sales）エンジニアリング事実

## 1. モジュール境界と実行プロパティ

| プロパティ | 現在値 |
|---|---|
| サービス識別子 / ポート | `omni-sales` / HTTP `8111`（内部ガバナンス `19911`） |
| Java パッケージ / API プレフィックス | `com.omni.sales` / `/api/sales` |
| データベース / テナントテーブル接頭辞 | `omni_sales` / `sal_`（`sys_mq_message` はテナントインターセプト対象外） |
| 必須依存関係 | `platform`, `auth`, `base`, `crm`, `master`, `inventory`, `finance` |
| サービス間連携 | **Outbox 業務イベント送信ゼロ**；上流の読み取り専用投影トピック 3 種（マスターデータ／財務税務設定など）のみ消費し、在庫引当・出庫・販売返品、マスターデータ取引先検証、財務延滞・与信凍結はすべて**同期 OpenFeign** で実行；財務売掛請求は `omni-finance` が内部 API 経由で販売履行伝票を能動取得して生成 |
| 監査とセキュリティ | 書き込みエンドポイントに `@PreAuthorize` + `@OperLog` を宣言、`XssConfigProvider` SPI を組み込み、`TenantLine`（`sal_*`）を有効化、**`omni.service.data-scope.enabled=false`**（行レベルデータ権限インターセプトなし、機能権限・法人権限・業務ガードで統制） |

## 2. コアドメインフローと障害復旧契約

- **税込見積とプロジェクト帰属**：CRM 商談/顧客、対象法人、標準 SKU および任意の明細行 `project_id` を参照して税込見積書（`sal_quote`、`erp_tax_configuration_projection` に基づき税率スナップショットを凍結）を作成し、確定後に正式販売注文（`sal_order`）を生成。
- **マスターデータマッピング厳格検証と HTTP 409 復旧ガイド（トリガー時点は見積作成時）**：**`createQuote()`**（受注変換時点ではなく見積書作成段階）で CRM 顧客が `omni-master` に `ACTIVE` な取引先マッピングを持つか厳格に検証。未登録の場合、バックエンドは HTTP 409 と構造化エラーコード `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<sourceId>` を返却し、フロントエンドの見積画面はプリフィル済み `/admin/master/source-mapping` へワンクリック遷移するダイアログを表示してマッピング補完後の再送信を案内。
- **在庫引当/解除、出荷出庫と販売返品**：受注確定後に同期 Feign で `omni-inventory` を呼び出し、在庫引当・解除・出荷出庫（`sal_fulfillment`）および元出庫アクション ID に基づく顧客販売返品を実行。出庫原価伝票は `omni-inventory` が非同期 Outbox で財務を駆動し、販売売掛請求および赤字売掛は `omni-finance` が能動取得して税務レシートと連携するため、販売側は Outbox 経由で売掛を自動プッシュしない。
- **未決販売注文の期首インポート（`0007`）**：`POST /api/sales/order/opening`（`sales:order:opening` 権限が必要）により過去の未決販売注文をインポートし、財務全帳簿の期首切替照合に組み込み可能。

## 3. BP-MDM-2026 受注四重防御と与信凍結連携

1. **法人アクセスガード**：`createQuote()` と `confirmQuote()` は現在ユーザーの対象法人に対する権限を強制検証（パイロット迂回なし）；
2. **取引先審査・法人紐付けガード**：受注変換時に同期的に `omni-master` を呼び出し、取引先がブラックリスト非該当・承認済み・稼働中かつ対象法人への紐付けが有効であることを照合；
3. **延滞売掛ハードブロック**：受注変換前に `omni-finance` 経由で、受注ブロックポリシーに該当する延滞売掛が顧客に存在しないことを検証；
4. **同期与信凍結・ロールバック補償・販売返品時の解除**：
   - `confirmQuote()` は非内部取引先（`isInternal != 1`）に対して見積単位の決定論的冪等キー `SO_FREEZE:Q{quoteId}:{confirmRequestId}` で `omni-finance` に与信事前チェック・凍結を要求し、`sal_order.credit_frozen = 1` を記録したうえで `TransactionSynchronization` によるローカルトランザクションのロールバック補償解除を登録；
   - `FulfillmentServiceImpl.returnGoods()`（かつ注文が `credit_frozen == 1`）の場合に限り `SO_RETURN_UNFREEZE:{orderId}:{actionId}` で与信解除を呼び出し、在庫引当（`reserve`）では一切解除しない。

## 4. 権限とフロントエンドエントリ

- 権限ルート：`sales`（期首インポート権限 `sales:order:opening` を含む）。
- フロントエンド独立ルート画面：`sales:overview`（販売概要）、`sales:quote`（販売見積書）、`sales:order`（販売注文・出荷履行）。

## 5. 関連ドキュメント

- マスターデータマッピングと取引先与信統制は [マスターデータガバナンス仕様](design/mdm-governance.md) および [取引先マスタと業財与信アーキテクチャ](design/partner-mdm-architecture.md)、CRM 上流フローは [CRM ドメインドキュメント](crm.jp.md)、日常の画面操作は [販売管理使用チュートリアル](wiki/usage-sales.jp.md) を参照。
