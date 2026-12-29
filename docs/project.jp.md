# プロジェクト管理サービス（omni-project）エンジニアリング事実

## 1. モジュール境界と実行プロパティ

| プロパティ | 現在値 |
|---|---|
| サービス識別子 / ポート | omni-project / HTTP 8113（内部ガバナンス 19913） |
| Java パッケージ / API プレフィックス | com.omni.project / /api/project |
| データベース / テナントテーブル接頭辞 | omni_project / prj_（sys_mq_message ゼロ、MQ Outbox に非依存） |
| 必須依存関係 | platform, auth, base（finance・procurement・sales とは同期内部 API 経由で疎結合連携） |
| 監査とセキュリティ | 書き込みエンドポイントに @PreAuthorize を宣言、XssConfigProvider SPI を組み込み、TenantLine（`prj_*`）および ProjectDataPermissionHandler 行レベルデータ権限（プロジェクトメンバー表と組み合わせてフィルタリング）を有効化；現時点で omni-common-operlog を未導入（@OperLog ゼロ） |

## 2. コアドメインモデルと業財連携

- プロジェクト台帳、タスク分解およびメンバー/予算の境界：プロジェクト立上げ、開始/終了期間、WBS タスク分解を管理。プロジェクトメンバー管理および予算管理は現時点でバックエンド API のみ提供しており、フロントエンドのタスク一覧画面は「上段プロジェクト一覧＋下段選択中プロジェクトのタスク表」の上下レイアウトを採用。
- プロジェクト工数は管理原価（総勘定元帳伝票は自動生成しない）：メンバーが工数を登録して確定（confirmTimesheet）する際、システムは当期レートを prj_rate_snapshot スナップショット表に固定してプロジェクト労務管理原価を算出。工数確定は omni-finance へ自動記帳をプッシュせず、その voucherId は常に null。
- サービス横断 HMAC 損益委任と 4 層権限トリミング：
  - 購買発注明細、販売受注明細、財務のプロジェクト仮払/経費精算支払（finance:project-finance）はいずれも projectId を関連付け可能；
  - プロジェクト損益ビューは omni-common-service が提供する HMAC 署名委任メカニズム ProjectProfitDelegation 経由で財務損益集計 API をサービス横断呼び出し。バックエンドは呼び出し元の保有権限（finance:project-profit:read / 明細権限 / voucher:list などの 4 層）に従い返却フィールドと伝票一覧を厳格にトリミング；
  - フロントエンドのプロジェクト損益画面はプロジェクト選択と会計期間入力（デフォルト 2026-11）による照会をサポートし、総勘定元帳根拠の収益/費用伝票と管理口径の工数原価を区別して表示。

## 3. 権限とフロントエンドエントリ

- 権限ルート：project（project:create、project:task:create、`project:timesheet:*` などを含む）。
- フロントエンド独立ルート画面：project:overview（プロジェクトと工数）、project:list（プロジェクト台帳・タスク）、project:timesheet（プロジェクト工数）、project:profit（プロジェクト損益）。

下図は、プロジェクト台帳・工数計算・プロジェクト収益のショートカットを集約したプロジェクト管理概要画面です。

![プロジェクト管理概要画面](images/ja-JP/project-overview.png)

## 4. 関連ドキュメント

- 業財連携と二重口径損益は [プロジェクト会計：WBS・管理口径工数と HMAC 4 層損益トリミング](wiki/erp-project-profitability.jp.md)、財務プロジェクト経費支払は [財務サービス](finance.jp.md)、日常の画面操作は [プロジェクト管理使用チュートリアル](wiki/usage-project.jp.md) を参照。
