# 製造実行サービス（omni-manufacturing）エンジニアリング事実

## 1. モジュール境界と実行プロパティ

| プロパティ | 現在値 |
|---|---|
| サービス識別子 / ポート | `omni-manufacturing` / HTTP `8112`（内部ガバナンス `19912`） |
| Java パッケージ / API プレフィックス | `com.omni.manufacturing` / `/api/manufacturing` |
| データベース / テナントテーブル接頭辞 | `omni_manufacturing` / `mfg_`（`sys_mq_message` はテナントインターセプト対象外） |
| 必須依存関係 | `platform`, `auth`, `base`, `master`, `inventory`, `procurement`, `sales`, `finance` |
| サービス間連携 | マスターデータの SKU マッピング、販売需要、購買輸送中供給を参照し、イベント経由で在庫の払出/完成入庫および財務の仕掛品（WIP）原価振替と連携 |
| 監査とセキュリティ | 書き込みエンドポイントに `@PreAuthorize` + `@OperLog` を宣言、`XssConfigProvider` SPI を組み込み、テナント分離 |

## 2. コアドメイン機能とガバナンス契約

- **基礎エンジニアリングデータ**：複数バージョンの部品表（BOM）、工程ルート、および作業区労務費/製造間接費レート（`mfg_work_center_rate`）を管理。
- **MRP 所要量計算と未マッピング明示警告**：販売受注需要、利用可能在庫、購買輸送中供給から正味所要量を算出して計画書を生成。ある購買品目が `omni-master` で未マッピングの場合でも計画実行全体をブロックせず、`ManufacturingPlanServiceImpl` が `@Slf4j` の `log.warn` を明示出力するとともに `PlanView.unmappedSupplyWarnings` に一覧を返却。フロントエンドの生産計画画面は閉じるボタン付きの `<el-alert type="warning">` として表示し、`/admin/master/source-mapping` へ直接リンク。
- **製造指図実行と原価集計**：計画からの製造指図発行に対応し、材料払出/ピッキング、工程実績報告、品質検査後の完成入庫、不良・廃棄登録、さらに指図別の実績材料費・労務費・製造間接費の集計および仕掛品（WIP）の財務総勘定元帳への振替までを網羅。

## 3. 権限とフロントエンドエントリ

- 権限ルート：`manufacturing`。
- フロントエンド独立ルート画面：`manufacturing:overview`（製造概要）、`manufacturing:plan`（生産計画）、`manufacturing:work-order`（製造指図）、`manufacturing:cost`（指図原価・トレーサビリティ）、`manufacturing:rate`（作業区レート）。

## 4. 関連ドキュメント

- マスターデータマッピングガバナンスは [マスターデータガバナンス仕様](design/mdm-governance.md)、在庫・財務との連携は [在庫サービス](inventory.jp.md) および [財務サービス](finance.jp.md) を参照。
