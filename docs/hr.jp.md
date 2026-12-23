# 人事サービス（omni-hr）エンジニアリング事実

## 1. モジュール境界と実行プロパティ

| プロパティ | 現在値 |
|---|---|
| サービス識別子 / ポート | `omni-hr` / HTTP `8114`（内部ガバナンス `19914`） |
| Java パッケージ / API プレフィックス | `com.omni.hr` / `/api/hr` |
| データベース / テナントテーブル接頭辞 | `omni_hr` / `hr_`（**`sys_mq_message` ゼロ**、MQ コンシューマー専用で Outbox 送信なし） |
| 所属ワークベンチ業務ドメイン | `hr-org`（人事＆組織） |
| 必須依存関係 / オプションモジュール | `platform`, `auth`, `base`, `workflow` / オプション `finance` |
| MQ 機能 | `workflow-domain-event` のみを消費し、休暇承認完了コールバックを処理 |
| 監査とセキュリティ | `@PreAuthorize` + `HrDataPermissionHandler` + `@HrAnyDataScope` 行レベルデータ権限、`XssConfigProvider` SPI を組み込み；**現時点で `omni-common-operlog` を未導入（`@OperLog` ゼロ）** |

## 2. コアドメインモデルと境界

- **従業員台帳とアカウントの明示マッピング（範囲境界）**：`hr_employee` とプラットフォームアカウント `sys_user` は明示的な関連テーブル `hr_account_mapping` で紐付け、責務を分離。注意点として、**現時点の従業員管理は登録と照会のみをサポートしており、従業員編集・異動・退職 API は未提供で、従業員一覧画面にもアカウントマッピング列は表示されない**。
- **階層型行レベルデータ権限と `DEPT_LEADER` 絞り込みルール**：
  - `@HrAnyDataScope` により複数権限コードの和集合解決をサポートし、**給与 3 テーブル（`hr_payroll_input_batch`、`hr_payroll_batch`、`hr_payroll_handoff`）のデータ範囲は `ALL` / `TENANT` に厳格制限**；
  - サービス層 `HrServiceImpl` において、非 HR 管理者ロール（`DEPT_LEADER` を含む）の従業員および勤怠/休暇の閲覧範囲は部門全体の自動開放ではなく**本人＋直属部下（`manager_user_id` により判定）**へ厳格に絞り込まれる。機微な報酬/身分フィールドは `HR_ADMIN` または `hr:employee:sensitive` 権限保有者にのみ返却。
- **休暇申請と Flowable 専用承認**：休暇申請は専用の統制プロセスモデル `erp-hr-leave-approval` と連携し、起票前に当該モデルが `PUBLISHED` 状態であることを要求（`DRAFT` モデルは自動起動不可）。承認は `ERP_LEAVE_MANAGER`（有効な直属上長かつ本人・代理申請者でない者）を優先割当し、不在または回避時は同一組織の権限保有者 `ERP_LEAVE_HR` へ振り替え、結果は `workflow-domain-event` 経由で非同期に休暇申請および休暇残数へ書き戻される。
- **給与三段階および三指紋改ざん防止チェーン**：給与処理は入力凍結後に直接支払へ引き継ぐのではなく、3 組の SHA-256 フィンガープリントで連結された改ざん防止の三段階を厳格に辿る：
  1. **入力封止（`hr_payroll_input_batch`）**：勤怠と休暇データを集計して不変の入力バッチとして封止し、`sourceSha256` を算出；
  2. **外部給与計算結果のインポートと承認（`hr_payroll_batch`）**：外部給与計算エンジンが生成した支給/控除/差引支給結果をインポートし、`contentSha256` を算出して内部承認を実行；
  3. **財務計上への引継ぎ（`hr_payroll_handoff`）**：`requestSha256` を携えて `omni-finance` へ同期引継ぎし未払給与計上伝票を生成、その後財務側 `finance:payroll-payment` から給与支払承認と支払記帳伝票を起票。

## 3. 権限とフロントエンドエントリ

- 権限ルート：`hr`（`hr:employee:sensitive`、`hr:leave:self`、`hr:leave:balance:manage`、`hr:payroll:*` などを含む）。
- フロントエンド独立ルート画面：`hr:overview`（従業員と勤怠）、`hr:employee`（従業員台帳）、`hr:attendance`（勤怠管理）、`hr:leave`（休暇・残数）、`hr:payroll`（給与・計算入力）。

## 4. 関連ドキュメント

- 承認ワークフローエンジンは [ワークフローエンジン](workflow.jp.md#62-erp-専用休暇モデル)、給与三段階と財務記帳は [製造・プロジェクト・人事の業財連携](wiki/erp-mfg-project-hr-integration.jp.md) および [財務サービス](finance.jp.md)、日常の画面操作は [人事管理使用チュートリアル](wiki/usage-hr.jp.md) を参照。
