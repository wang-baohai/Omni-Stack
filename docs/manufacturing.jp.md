# 製造実行サービス（omni-manufacturing）エンジニアリング事実

## 1. モジュール境界と実行プロパティ

| プロパティ | 現在値 |
|---|---|
| サービス識別子 / ポート | `omni-manufacturing` / HTTP `8112`（内部ガバナンス `19912`） |
| Java パッケージ / API プレフィックス | `com.omni.manufacturing` / `/api/manufacturing` |
| データベース / テナントテーブル接頭辞 | `omni_manufacturing` / **`manufacturing_`**（全 17 業務テーブルが `manufacturing_` 接頭辞を使用、`mfg_` ではない） |
| 必須依存関係 / オプションモジュール | `platform`, `auth`, `base`, `master`, `inventory`, `procurement` / オプション `finance`, `sales` |
| サービス間連携と MQ 境界 | **MQ ゼロ / `sys_mq_message` ゼロ / Outbox ゼロ**；すべてのサービス間連携（マスターデータ SKU マッピング参照、`InternalOpenSupplyController` からの購買輸送中供給取得、在庫払出/完成入庫の呼び出し、財務 WIP 工程/廃棄記帳の呼び出し）はすべて**同期 OpenFeign** |
| 監査とセキュリティ | 書き込みエンドポイントに `@PreAuthorize` を宣言、`XssConfigProvider` SPI を組み込み、`TenantLine`（`manufacturing_*`）を有効化、**`omni.service.data-scope.enabled=false`**；**現時点で `omni-common-operlog` を未導入（`@OperLog` ゼロ）** |

## 2. コアドメイン機能とガバナンス契約

- **基礎エンジニアリングデータ（フロント/バックエンド境界）**：複数バージョンの部品表（BOM）、工程ルート、および作業区労務費/製造間接費レート（`manufacturing_work_center_rate`）を管理。なお、**BOM メンテナンスと製造指図の材料戻入は現時点でバックエンド API のみ提供**しており、フロントエンド画面は製造概要・生産計画・製造指図・指図原価・作業区レートに焦点を当てている。
- **MRP 所要量計算と未マッピングフォールバック警告**：販売需要、利用可能在庫、購買輸送中供給から正味所要量を算出して計画書を生成。購買輸送中品目が `omni-master` で未マッピングの場合でも**当該輸送中供給をスキップせず**、`(materialCode, unit)` によるフォールバック照合へ退行するとともに、`ManufacturingPlanServiceImpl` が `log.warn` を出力して `PlanView.unmappedSupplyWarnings` に警告一覧を返却（注：警告バナーは当該レスポンスのみで返却され DB 永続化されないため、画面リロードで消える）。
- **製造指図実行、実績報告単位と独立検品**：
  - 材料払出/ピッキング、工程実績報告（**工数入力単位は分**）、検品完成入庫、廃棄登録をカバー；
  - 独立製造検品パイロットスイッチ `OMNI_INDEPENDENT_MANUFACTURING_QUALITY_TENANT_ID` をサポートし、有効化されたテナントでは完成検品操作者と製造指図操作者の職務分離を強制検証（`same_actor` / `actor_unverified` は拒否し `omni_manufacturing_quality_decisions_total` に計上）。
- **WIP 二重口径集計と `voucherId` 適用範囲**：
  - 原価イベントは `MATERIAL`（払出）、`OPERATION`（工程実績労務費/製造間接費）、`SCRAP`（廃棄）、`COMPLETION`（完成入庫）の 4 種類に分かれ WIP 二重口径で集計。工程/廃棄の財務記帳失敗時はブロックして復旧用の痕跡を残す；
  - **財務伝票番号 `voucherId` を書き戻すのは `OPERATION` と `SCRAP` イベントのみ**であり、`MATERIAL` と `COMPLETION` の `voucherId` は常に `null`（関連する棚卸資産伝票は在庫サービスの記帳で生成）。またフロントエンドの指図原価画面では `voucherId` はプレーンテキスト表示のみで、クリック遷移リンクは提供しない。

## 3. 権限とフロントエンドエントリ

- 権限ルート：`manufacturing`。
- フロントエンド独立ルート画面：`manufacturing:overview`（製造実行）、`manufacturing:plan`（生産計画）、`manufacturing:work-order`（製造指図）、`manufacturing:cost`（指図原価・トレーサビリティ）、`manufacturing:rate`（作業区レート）。

## 4. 関連ドキュメント

- 業財連携メカニズムは [製造・プロジェクト・人事の業財連携](wiki/erp-mfg-project-hr-integration.jp.md)、日常の画面操作は [生産製造使用チュートリアル](wiki/usage-manufacturing.jp.md)、在庫・財務との連携は [在庫サービス](inventory.jp.md) および [財務サービス](finance.jp.md) を参照。
