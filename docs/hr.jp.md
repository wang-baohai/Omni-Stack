# 人事サービス（omni-hr）エンジニアリング事実

## 1. モジュール境界と実行プロパティ

| プロパティ | 現在値 |
|---|---|
| サービス識別子 / ポート | `omni-hr` / HTTP `8114`（内部ガバナンス `19914`） |
| Java パッケージ / API プレフィックス | `com.omni.hr` / `/api/hr` |
| データベース / テナントテーブル接頭辞 | `omni_hr` / `hr_`（`sys_mq_message` はテナントインターセプト対象外） |
| 所属ワークベンチ業務ドメイン | `hr-org`（人事＆組織） |
| 必須依存関係 / オプションモジュール | `platform`, `auth`, `base`, `workflow` / オプション `finance` |
| MQ 機能 | `workflow-domain-event` を消費し、休暇承認完了コールバックを処理 |
| 監査とセキュリティ | `@PreAuthorize` + `@OperLog` + `HrDataPermissionHandler` 行レベルデータ権限、`XssConfigProvider` SPI を組み込み |

## 2. コアドメインモデルと境界

- **従業員台帳とアカウントの明示マッピング**：`hr_employee` とプラットフォームアカウント `sys_user` は明示的な関連テーブル `hr_account_mapping` で紐付け、責務を分離（従業員の人事ライフサイクルはシステムログインアカウントと独立）。
- **階層型行レベルデータ権限**：ロール別に最小権限と行レベル分離を実施——`EMPLOYEE` は本人の勤怠/休暇のみアクセス可能、`DEPT_LEADER` は自部門の従業員台帳および勤怠/休暇を閲覧可能、`HR_ADMIN` はテナント内の全 HR メニューとデータにアクセス可能。
- **休暇申請と Flowable 承認**：休暇申請は `erp-hr-leave-approval` プロセスモデル（直属上長承認と回避ルールを含む）と連携し、承認結果は `workflow-domain-event` 経由で非同期に休暇申請および休暇残数へ書き戻される。
- **勤怠と給与連携**：勤怠集計および外部給与計算入力バッチの確定を管理し、確定後は `omni-finance` の給与支払フロー（`finance:payroll-payment`）へ引き継いで承認支払と総勘定元帳記帳を完了。

## 3. 権限とフロントエンドエントリ

- 権限ルート：`hr`。
- フロントエンド独立ルート画面：`hr:overview`（人事概要）、`hr:employee`（従業員台帳）、`hr:attendance`（勤怠管理）、`hr:leave`（休暇・残数）、`hr:payroll`（給与・入力バッチ）。

## 4. 関連ドキュメント

- 承認ワークフローエンジンは [ワークフローエンジン](workflow.jp.md)、給与支払と財務記帳は [財務サービス](finance.jp.md) を参照。
