# 8. 分散スケジュールジョブの 4 層アーキテクチャ、サービス横断エグゼキュータと 2 DB 整合性

これまでの 7 編では、身近な目覚まし時計の例えから XXL-JOB のトリガー機構、システムタスクと個人タスクの二軌モデル、そしてワークスペースでの操作手順までを解説しました。本稿は**分散スケジュールジョブ特集（WIKI-13）**の全体アーキテクチャリファレンスとして、**L4 業務アーキテクチャ → L5 アプリケーションアーキテクチャ → L6 データアーキテクチャ → L7 技術アーキテクチャ** の順にプラットフォーム全体のスケジュール構成図、2 DB 間の補償ステートマシン、および拡張開発の鉄則を整理します。

---

## 1. L4 業務アーキテクチャ：システムタスク × 個人タスクの二軌ケイパビリティマトリクス

エンタープライズ基盤において、「プラットフォーム運用のバックグラウンドジョブ」と「業務担当者が自分用に設定するリマインダー／エクスポートジョブ」を同じスケジュールテーブルに混在させると、権限境界の破綻を招きます。Omni-Stack はスケジュール機能を物理的にも権限的にも完全に分離した 2 本のトラックに分けています。

| 比較軸 | トラック A：システムタスク（System Job） | トラック B：個人タスク（User Job / マイタスク） |
|---|---|---|
| **対象者と所有権** | プラットフォーム運用および各業務マイクロサービスのバックグラウンドバッチ（各サービスに帰属） | 一般テナント従業員がワークスペースからセルフ作成する定期通知・業務支援ジョブ（`tenantId + createBy` に帰属） |
| **登録方式** | コードに `@XxlJob` + `@SystemJobMeta` の二重アノテーションを宣言し、起動時に自動走査・登録 | ユーザーが「マイワークスペース」でフォーム入力し、`omni-base` がローカル DB 書き込みと `XxlJobAdminClient` 登録を実行 |
| **権限ガード** | 管理 API で `job:system-job:list/manage` を厳格検証 | **`@PreAuthorize` の付与厳禁**；すべてのエンドポイントで行単位の `MyJobController.verifyOwnership(id, tenantId, username)` を強制 |
| **XXL-JOB Handler** | ジョブごとに独立した `handlerName`（サービスのエグゼキュータ AppName で分離） | **すべての個人タスクが単一の入口 `userJobExecuteHandler` を共有**し、JSON `executorParam` 内の `jobType` でルーティング |
| **ログ保存先** | XXL-JOB Admin のスケジュールログを直接参照 | `omni_base.sys_user_job_log` に記録し、親ジョブの所有権に基づきワークスペースへ表示 |

### プラットフォーム組み込みシステムタスク全一覧

| 所属サービス | エグゼキュータ Handler（`@XxlJob`） | スケジュール責務と業務上の役割 |
|---|---|---|
| **14 の Outbox サービス**（共通） | `mqRelayHandler` | 10 秒ごと（`0/10 * * * * ?`）に各自の DB の `sys_mq_message` を走査し、Transactional Outbox の高信頼非同期配信を駆動 |
| **`omni-base`（8101）** | `operLogArchiveHandler` | コールドデータの操作ログを定期アーカイブし、ホットテーブルの肥大化を抑えて監査クエリ性能を維持 |
| **`omni-inventory`（8109）** | `warehouseReceiptRetryHandler` | 入庫待ちまたは異常保留状態の倉庫検品後続イベントを走査し、自動リトライ復旧を実行 |
| **`omni-finance`（8110）** | `creditReconciliationJobHandler`、`creditTempLimitExpiryJobHandler` | 取引先与信枠プールの残高整合性を定期照合し、期限切れの一時与信枠を自動回収 |
| **`omni-flight`（8115）** | `flightScheduleGenerateHandler` | ダイヤ期テンプレートに基づき、向こう 14 日分の動的フライトインスタンスと搭載許容量ベースラインをローリング生成 |
| **`omni-pricing`（8116）** | `guideGenerateJobHandler`、`quotaFlightAdjustJobHandler`、`quotaCheckCalcJobHandler` | 運賃ガイド表の自動一括生成、便変更に伴う契約割当枠の再計算、および代理店契約実績の定期集計 |

---

## 2. L5 アプリケーションアーキテクチャ：XXL-JOB Admin とマイクロサービスエグゼキュータの協調トポロジー

スケジューラセンター（XXL-JOB Admin 3.3.1）は「時刻到達時の HTTP トリガー送信とコールバックログ収集」のみを担当し、**業務コードを一切保持せず、個人タスクの所有権ソースでもありません**。すべての業務実行は `omni-common-job` を導入した各マイクロサービスプロセス内へ分散配置されます。

```mermaid
flowchart TB
    subgraph Admin["XXL-JOB Admin (3.3.1 スケジューラセンター)"]
        Sched["Cron スケジュールエンジン / ルーティング戦略 / フェイルオーバー"]
        RegCenter["エグゼキュータ登録簿 (xxl_job_group)"]
        AdminAPI["Admin HTTP API (Cookie セッション認証)"]
    end

    subgraph Base["omni-base (8101 · スケジュール統治・個人タスクハブ)"]
        SysCtrl["SystemJobController<br/>job:system-job:*"]
        MyCtrl["MyJobController<br/>verifyOwnership() 行単位所有権検証"]
        UserSvc["UserJobServiceImpl<br/>リモート先行 / 精密補償"]
        Exec["userJobExecuteHandler (共有入口)"]
        Router["UserJobHandlerRegistry<br/>type_code で Spring Bean へルーティング"]
    end

    subgraph CommonJob["omni-common-job（各業務サービスが導入）"]
        Client["XxlJobAdminClient<br/>volatile メモリ Cookie + 自動再ログイン"]
        Scanner["SystemJobRegistry<br/>@XxlJob + @SystemJobMeta を走査"]
        AutoReg["XxlJobAutoConfiguration<br/>起動時に未登録ジョブを自動登録（既存 Cron 維持）"]
    end

    subgraph Services["業務エグゼキュータ群（独立 AppName）"]
        S1["omni-finance / omni-inventory<br/>与信照合・倉庫検品リトライ"]
        S2["omni-flight / omni-pricing<br/>14日ダイヤ展開・運賃ガイドと割当集計"]
        S3["14 サービス mqRelayHandler<br/>Outbox 非同期メッセージリレー"]
    end

    MyCtrl --> UserSvc --> Client --> AdminAPI
    SysCtrl --> Client
    Scanner --> AutoReg --> Client
    Sched -->|"HTTP トリガー userJobExecuteHandler + JSON UserJobMessage"| Exec --> Router
    Sched -->|"AppName + handlerName で精密トリガー"| S1
    Sched -->|"AppName + handlerName で精密トリガー"| S2
    Sched -->|"AppName 分離でトリガー"| S3
```

---

## 3. L6 データアーキテクチャ：`omni_base` 業務テーブル × `xxl_job` スケジュール DB の 2 DB ER モデル

個人タスクは **`omni_base`（業務所有権の権威ソース）** と **`xxl_job`（スケジュール実行エンジン）** の 2 つの物理データベースにまたがり、`xxl_job_id` によって厳密に紐付けられます。ジョブ名称による曖昧一致は一切禁止されています。

```mermaid
erDiagram
    sys_user_job_type ||--o{ sys_user_job : "種別とフォームスキーマを定義"
    sys_user_job ||--o{ sys_user_job_log : "実行履歴を記録"
    sys_user_job ||--|| xxl_job_info : "xxl_job_id で厳密紐付け"
    xxl_job_group ||--o{ xxl_job_info : "エグゼキュータへルーティング"
    xxl_job_info ||--o{ xxl_job_log : "トリガーとコールバックを記録"

    sys_user_job_type {
        bigint id PK
        varchar type_code UK "グローバル一意・@Component Bean 名と完全一致必須"
        varchar type_name
        json param_template "JSON Schema フォーム定義"
        tinyint status "グローバル共有カタログ（tenant_id なし）"
    }
    sys_user_job {
        bigint id PK
        bigint tenant_id "テナント分離必須"
        varchar create_by "verifyOwnership の所有権判定軸"
        varchar job_type FK "type_code に対応"
        varchar cron_expr
        json job_params
        int xxl_job_id "リモートスケジュールジョブ ID"
        tinyint status "1=有効, 0=一時停止"
    }
    sys_user_job_log {
        bigint id PK
        bigint tenant_id
        bigint job_id FK
        tinyint status "1=成功, 0=失敗"
        text execute_result
        datetime execute_time
    }
    xxl_job_info {
        int id PK
        int job_group FK
        varchar executor_handler "userJobExecuteHandler またはシステム handler"
        text executor_param "UserJobMessage JSON (jobId/tenantId/jobType を格納)"
        varchar schedule_conf "Cron 式"
        tinyint trigger_status "1=稼働, 0=停止"
    }
```

### 3 つのローカルテーブルのテナント境界

| テーブル名 | `tenant_id` の有無 | 権限・クエリガード |
|---|---|---|
| `sys_user_job_type` | **なし**（プラットフォーム共有カタログ） | メンテナンス API のみ `job:user-job-type:*` が必要；全テナントのユーザーが有効な種別一覧を参照可能 |
| `sys_user_job` | **あり**（強制所有権） | 一覧・集計は現在の `tenantId + createBy` に固定；単体操作はすべて `verifyOwnership()` で検証 |
| `sys_user_job_log` | **あり**（`UserJobMessage` に従い記録） | ワークスペース入口で親ジョブ `sys_user_job` の所有権を検証した後に `job_id` で明細ログを取得 |

---

## 4. L7 技術アーキテクチャ：2 DB 整合性、Cookie セキュリティとサイレントルーティング防止の鉄則

### 4.1 個人タスク CRUD の 2 DB 整合性ステートマシン

`omni_base` と `xxl_job` は独立した 2 つのデータベースであり HTTP 経由で通信するため、ローカル ACID トランザクションは使えません。そのため `UserJobServiceImpl` は厳格な**「リモート先行 + 精密補償 + 不明時保持」**原則に従います。

```mermaid
flowchart LR
    subgraph Create["個人タスク新規作成"]
        C1["1. sys_user_job へ挿入<br/>ローカル jobId を採番"] --> C2["2. Admin API へ登録呼び出し<br/>executorParam に tenantId+jobId を格納"]
        C2 -->|"成功"| C3["3. xxl_job_id を書き戻し"]
        C2 -->|"登録・書き戻し失敗"| C4["4. グループ+handler+param でリモートを精密逆引き清掃"]
        C4 -->|"リモート残存なしを確認"| C5["ローカル行を削除し孤児タスクを根絶"]
        C4 -->|"リモート状態が不明"| C6["ローカル紐付けを保持してエラー返却<br/>照合待ちとし盲目削除・再作成を禁止"]
    end

    subgraph Mutate["紐付け済みタスクの編集・開始停止・削除"]
        M1["1. 先に XXL-JOB Admin API を実行"] -->|"リモート失敗"| M2["ローカル旧値と紐付けを保持し即座にエラー返却"]
        M1 -->|"リモート成功（削除時はページングで残存なしを確認）"| M3["2. ローカル sys_user_job の変更を確定"]
    end
```

### 4.2 5 つのコアエンジニアリング鉄則

1. **二重アノテーションの必須宣言**：新規システムタスクは必ず `@XxlJob("handlerName")` と `@SystemJobMeta(...)` の両方を付与します。いずれか一方でも欠けると `SystemJobRegistry` がジョブを検出できず、管理画面表示および自動登録の対象外になります。
2. **個人タスクハンドラー Bean 名の完全一致**：`UserJobHandler` を実装する Spring `@Component("xxx")` の Bean 名は、`sys_user_job_type.type_code` と 1 文字も違わず一致させなければなりません。不一致があると `UserJobHandlerRegistry` が実行時にハンドラーを見つけられずサイレントに失敗ログへ落ちます。
3. **単一入口・多段ルーティングと明示テナント**：`UserJobMessage` は固定で `{ jobId, tenantId, jobType, jobName, jobParams }` を運搬します。ハンドラーは業務ロジック実行時に必ず `message.getTenantId()` を明示消費し、HTTP スレッドコンテキストを参照してはなりません。また Cron 自動発火とユーザーの「即時実行」クリックが重複し得るため、業務の副作用は冪等に設計します。
4. **`volatile` インメモリセッション Cookie**：`XxlJobAdminClient` が XXL-JOB Admin ログインで取得したセッション Cookie は JVM メモリ（`volatile`）上にのみ保持し、ディスク保存や設定・ログへの出力を禁止します。`code != 200` または `not login` 応答時は自動で再ログインして 1 回リトライします。
5. **日時フォーマットの統一**：すべてのスケジュール発火時刻、実行ログ、検索条件は `yyyy-MM-dd HH:mm:ss` で統一し、フロントエンドの `el-date-picker` には必ず `value-format="YYYY-MM-DD HH:mm:ss"` を指定します。

---

## 関連記事

- [ゼロから学ぶ分散スケジュールジョブ](./distributed-jobs-principles.jp.md)
- [システムタスクと個人タスクの二軌アーキテクチャ](./distributed-jobs-project.jp.md)
- [スケジューラセンターの実画面操作](./distributed-jobs-admin.jp.md)
- [障害復旧とタスク種別の拡張](./distributed-jobs-recovery.jp.md)
- [スケジュールタスク基盤のエンジニアリング事実](../scheduling.jp.md)
