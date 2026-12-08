# 販売サービス（omni-sales）エンジニアリング事実

## 1. モジュール境界と実行プロパティ

| プロパティ | 現在値 |
|---|---|
| サービス識別子 / ポート | `omni-sales` / HTTP `8111`（内部ガバナンス `19911`） |
| Java パッケージ / API プレフィックス | `com.omni.sales` / `/api/sales` |
| データベース / テナントテーブル接頭辞 | `omni_sales` / `sal_`（`sys_mq_message` はテナントインターセプト対象外） |
| 必須依存関係 | `platform`, `auth`, `base`, `crm`, `master`, `inventory`, `finance` |
| サービス間連携 | Feign でマスターデータの取引先・SKU マッピングを解決し、Outbox MQ で在庫引当/出庫および財務売掛と連携 |
| 監査とセキュリティ | 書き込みエンドポイントに `@PreAuthorize` + `@OperLog` を宣言、`XssConfigProvider` SPI を組み込み、テナント分離 |

## 2. コアドメインフローと障害復旧契約

- **見積から受注への変換**：CRM 商談/顧客、パイロット法人、標準 SKU を参照した見積書（`sal_quote`）の作成と、確定後の正式販売注文（`sal_order`）の生成をサポート。
- **マスターデータマッピング厳格検証と HTTP 409 復旧ガイド**：見積から受注へ変換する際、CRM 顧客が `omni-master` に `ACTIVE` な取引先マッピングを持つか厳格に検証。未登録の場合、バックエンドは HTTP 409 と構造化エラーコード `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<sourceId>` を返却し、フロントエンドの見積画面はプリフィル済み `/admin/master/source-mapping` へワンクリック遷移するダイアログを表示。マッピング補完後、同じ見積書でリトライして成功可能。
- **出荷履行と販売返品**：受注確定後に在庫引当および出荷出庫（`sal_fulfillment`）を駆動し、元出庫アクション ID に基づく顧客返品に対応するとともに、財務売掛請求と赤伝取消を連動トリガー。

## 3. 権限とフロントエンドエントリ

- 権限ルート：`sales`。
- フロントエンド独立ルート画面：`sales:overview`（販売概要）、`sales:quote`（販売見積書）、`sales:order`（販売注文・出荷履行）。

## 4. 関連ドキュメント

- マスターデータマッピングとイベント同期境界は [マスターデータガバナンス仕様](design/mdm-governance.md)、CRM 上流フローは [CRM ドメインドキュメント](crm.jp.md) を参照。
