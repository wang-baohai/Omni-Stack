# 8. 承認ワークフロー 4 層アーキテクチャ、サービス間疎結合とコアデータモデル

これまでの 7 編では、承認の直感的な理解から Flowable の内部動作、二版モデル公開、候補者解決、複数人合議までを解説しました。本稿は**承認ワークフロー特集（WIKI-07）**の総括編として、承認プラットフォームを **L4 業務アーキテクチャ → L5 アプリケーションアーキテクチャ → L6 データアーキテクチャ → L7 技術アーキテクチャ** の 4 層設計図に展開し、`omni-workflow` が「エンジン非侵入」のまま 7 大業務ドメイン・12 個の組み込み統制承認モデルを高信頼に支える仕組みを解説します。

---

## 1. L4 業務アーキテクチャ：7 大業務ドメインと 12 個の統制承認モデル全体像

Omni-Stack では、**Flowable 8.0.0 エンジンを実行するのは `omni-workflow`（8103）のみ**です。各業務ドメインは Flowable 依存を導入せず、独自の断片的な承認状態テーブルも持たず、統一プロトコル経由で承認センターと連携します。

### 1.1 業務ドメイン横断の承認ケイパビリティマトリクス

| 業務ドメイン | 起票サービス | 組み込みモデル Key（`model_key`） | 主な承認特性とコンプライアンスガード |
|---|---|---|---|
| **サプライヤー登録審査** | `omni-srm` | `supplier-onboarding` | `category == businessType` を強制；承認通過後に SRM 有効化およびポータル Saga を起動 |
| **購買依頼・発注** | `omni-procurement` | `procurement-approval` | 購買依頼・購買発注の承認ルート；伝票承認状態を書き戻し下流 RFQ/PO を駆動 |
| **固定資産異動** | `omni-asset` | `asset-transfer`、`asset-disposal` | 承認前に `ast_asset` をアトミック占有ロック；却下・取消時は同一トランザクションで元状態へ復元し占有解除 |
| **マスタ取引先ガバナンス** | `omni-master` | `partner_onboarding_two_stage`、`partner_change_approval` | 2 段階承認（マスタ一次審査 → 財務二次確認）；申請者自己承認禁止（SoD）と法人権限のリアルタイム再検証を強制 |
| **財務支払・与信** | `omni-finance` | `erp-payment-approval`、`erp-stocktake-resolution`、`credit_temp_limit_approval` | 金額・法人・帳簿・通貨スナップショット `intentHash` を凍結；追加変数（400）および承認者追加削除・委任（409）を禁止；`omni-master` の法人権限を再検証 |
| **人事休暇申請** | `omni-hr` | `erp-hr-leave-approval` | 雇用組織の `ABSOLUTE_UNIT` に基づき直属上長 `ERP_LEAVE_MANAGER` を解決し、不在・自己回避時は `ERP_LEAVE_HR` へ自動フォールバック |
| **航空貨物運賃** | `omni-pricing` | `PRICING_AGREEMENT`、`PRICING_AGREEMENT_DELETE` | 契約運賃の公開および公開済み契約の削除承認；承認通過後に `prc_event_inbox` + `publishTime != null` の二重冪等で 3 テーブル読み取りモデルを公開し 2 層キャッシュ無効化をトリガー |

> [!TIP]
> **なぜ 10 個以上の専用モデルに「統制ガード分岐」を設けているのか？**
> 一般的な総務系ワークフロー（経費精算や押印申請など）では、承認者による動的な承認者追加、委任、フォーム変数の修正が許容されます。しかし財務支払、棚卸差異処分、取引先登録審査、一時与信枠、人事休暇といった高度な内部統制が求められる業務では、承認時に隠し変数を注入されたり、法人権限のない担当者へ転記・委任されたりすると統制が崩壊します。そのため `WorkflowApprovalServiceImpl` は統制専用フローに対して変数改ざんをブロック（400）、動的な承認者追加削除と委任を禁止（409）し、`complete()` 実行前に役職および法人権限をリアルタイム再検証（403）します。

---

## 2. L5 アプリケーションアーキテクチャ：Flowable 非侵入の「同期起票 + 非同期書き戻し」トポロジー

業務サービスと `omni-workflow` 間の連携は、**「同期リクエストの冪等予約 + 非同期 Outbox ラッチ書き戻し」** の 2 チャネル構成に従います。

```mermaid
flowchart TB
    subgraph Biz["業務マイクロサービス群（Flowable 依存ゼロ）"]
        B1["omni-srm / omni-procurement / omni-asset"]
        B2["omni-master / omni-finance / omni-hr"]
        B3["omni-pricing (航空貨物運賃)"]
    end

    subgraph WF["承認エンジンセンター (omni-workflow :8103)"]
        API["InternalWorkflowController<br/>/api/internal/workflow/** (X-Internal-Token)"]
        Model["WorkflowModelServiceImpl<br/>BpmnXmlValidator + SELECT FOR UPDATE"]
        Start["WorkflowProcessStartRequestServiceImpl<br/>冪等予約 + intentHash ダイジェスト検証"]
        Engine["Flowable 8.0.0 Runtime / Task / History<br/>ScopedRoleAssignmentListener"]
        Approve["WorkflowApprovalServiceImpl<br/>汎用承認 / 統制専用 SoD ガード"]
        Latch["WorkflowCompletionEventServiceImpl<br/>completion_event_id アトミックラッチ"]
        Outbox["sys_mq_message (Transactional Outbox)"]
    end

    subgraph AuthMaster["アイデンティティ・法人権威ソース"]
        Auth["omni-auth (8100)<br/>ロール / 組織ツリー / 候補者照会"]
        Master["omni-master (8108)<br/>有効法人およびユーザー法人権限の再検証"]
    end

    MQ["RocketMQ<br/>workflow.process.completed.v1"]

    Biz -->|"1. 同期内部 API で承認起票<br/>(requestId + businessKey + snapshot)"| API
    API --> Start --> Engine
    Model --> Engine
    Engine -->|"2. タスク起動時に候補者を動的解決"| Auth
    Approve -->|"3. 統制フロー完了前にリアルタイム再検証"| Auth
    Approve -->|"3. 財務・取引先・与信の法人権限を再検証"| Master
    Approve --> Engine
    Engine -->|"4. インスタンス終了・中止でラッチ発動"| Latch --> Outbox
    Outbox -->|"5. mqRelayHandler が非同期配信"| MQ
    MQ -->|"6. 業務コンシューマーが Inbox で冪等に伝票更新"| Biz
```

### 同期チャネルと非同期チャネルの明確な責務分離

1. **同期内部 API（8 つの統制エンドポイント）**：モデルバージョン照会、一括バージョン解決、フロー図プレビュー、冪等な承認起動、承認資格事前チェック、およびプロセス終了をカバーします。`X-Internal-Token` + `X-Tenant-Id` で検証し、内部共有トークンをエンドユーザー JWT と混同することは決してありません。
2. **非同期完了書き戻し（`workflow.process.completed.v1`）**：インスタンスが終結または起票者により取り下げられると、ローカルトランザクション内で `wf_process_instance_ext.completion_event_id` のアトミック更新ラッチを介して `sys_mq_message`（`workflow-domain-out-0`）へ書き込み、`mqRelayHandler` が少なくとも 1 回（At-Least-Once）業務コンシューマーへ配信します。業務側は各自の `*_event_inbox` により冪等に反映します。

---

## 3. L6 データアーキテクチャ：二版業務拡張テーブル × Flowable エンジンテーブル ER モデル

`omni_workflow` データベースは、プロジェクト独自の `wf_*` 業務ガバナンス・プロジェクションテーブル、Flowable 8.0.0 ネイティブの `ACT_*` エンジンテーブル、そして共通高信頼メッセージテーブル `sys_mq_message` の **3 領域**に厳密に区画されています。

```mermaid
erDiagram
    wf_process_model ||--o{ wf_process_model_version : "バージョンを管理"
    wf_process_model_version ||--o{ wf_process_start_request : "起動バージョンを固定"
    wf_process_start_request ||--|| wf_process_instance_ext : "インスタンスを起動"
    wf_process_instance_ext ||--o{ wf_todo_task : "承認待ちを投影"
    wf_process_instance_ext ||--o{ wf_cc_record : "CC 通知を記録"
    wf_process_instance_ext ||--o| sys_mq_message : "completion_event_id"

    wf_process_model {
        bigint id PK
        bigint tenant_id UK
        varchar model_key UK "BPMN process id と一致"
        varchar category
        bigint draft_version_id
        bigint published_version_id
        tinyint status
    }
    wf_process_model_version {
        bigint id PK
        bigint model_id FK
        int version "0=DRAFT, >=1=PUBLISHED/ARCHIVED"
        varchar status "DRAFT/PUBLISHED/ARCHIVED/FAILED"
        mediumtext designer_json
        mediumtext bpmn_xml
        varchar xml_sha256
        varchar flowable_deployment_id
        varchar flowable_proc_def_id
    }
    wf_process_start_request {
        bigint id PK
        bigint tenant_id UK
        varchar request_id UK
        varchar business_type UK
        varchar business_key UK
        bigint model_version_id FK
        varchar intent_hash "凍結スナップショットの SHA-256"
        varchar status "PENDING/STARTED/FAILED"
        varchar process_instance_id
    }
    wf_process_instance_ext {
        bigint id PK
        bigint tenant_id
        varchar process_instance_id UK
        varchar business_type
        varchar business_key
        bigint start_user_id
        tinyint status "1=RUNNING,2=COMPLETED,0=CANCELLED"
        varchar completion_event_id "冪等ラッチ"
    }
    wf_todo_task {
        bigint id PK
        bigint tenant_id
        varchar task_id UK
        varchar process_instance_id FK
        bigint assignee_id
    }
    wf_cc_record {
        bigint id PK
        bigint tenant_id
        varchar process_instance_id FK
        bigint recipient_user_id
    }
    sys_mq_message {
        bigint id PK
        bigint tenant_id
        varchar binding_name "workflow-domain-out-0"
        varchar status "PENDING/SENT/FAILED/DEAD_LETTER"
    }
```

### 3 つのテーブル区画の設計境界

| テーブル群 | 管理方式とテナント制御 | 中核責務と制約 |
|---|---|---|
| **`wf_*`（8 業務テーブル）** | Liquibase `database/changelog/workflow/`；`MybatisPlusConfig` のテナントインターセプターで保護 | Flowable 標準機能に欠けている「下書き／公開の二版ポインタ」、サービス間起動冪等テーブル、担当者別の軽量承認待ちプロジェクションおよび CC 台帳を補完 |
| **`ACT_RE_* / ACT_RU_* / ACT_HI_*`** | Flowable 8.0.0 専用マイグレーション（`database-schema-update: false`）；**`wf_` テナントプラグインへの編入厳禁** | BPMN デプロイ定義、実行時トークン／タスク／マルチインスタンス実行ツリーおよび `history-level: audit` の承認監査履歴を格納 |
| **`sys_mq_message`** | 共通マイグレーション `database/changelog/common/0001-mq-schema.yaml`；**テナントプラグインへの編入厳禁** | インスタンス終結状態と同一トランザクションで `workflow.process.completed.v1` を永続化し、「承認結果確定」と「業務システム通知」のアトミック整合性を保証 |

---

## 4. L7 技術アーキテクチャ：悲観公開ロック、冪等リプレイと合議 `MI_END` の罠

### 4.1 モデル公開の悲観ロックとセキュア XML 検証

`WorkflowModelServiceImpl.publishModel()` は、**「行ロック取得 → XML 検証 → デプロイ → アトミックなポインタ切替」** の 4 段階を厳格に遵守します。

1. **生 JDBC による悲観ロック**：`SELECT ... FROM wf_process_model WHERE id = ? FOR UPDATE` を実行し、複数の管理者が同一モデルを同時公開してバージョン番号が競合するのを防ぎます。
2. **堅牢化された XML 検証（`BpmnXmlValidator`）**：`DOCTYPE`・外部エンティティ（XXE 攻撃対策）・外部 DTD を無効化したうえで、`<process id>` が `wf_process_model.model_key` と一致すること、正当な開始・終了ノードが存在すること、すべての `UserTask` に `omni:assignment` 拡張要素があること、排他ゲートウェイにデフォルトシーケンスフローが設定されていることを強制検証します。
3. **バージョン切替**：Flowable へのデプロイ後、旧 `PUBLISHED` バージョンを `ARCHIVED` に更新し、新バージョンを `PUBLISHED` へ昇格させて親テーブルの `published_version_id` を切り替えます。`BpmnXmlValidator` を経由せず未検証の BPMN を Flowable へ直接登録することは一切禁止されています。

### 4.2 内部起動の二重一意キーと `intentHash` ドリフト防止

業務サービスからの承認起票はネットワークタイムアウトでリトライされる可能性があるため、`wf_process_start_request` は 2 組の一意インデックスで同時実行冪等性を保護します。

- `uk_tenant_request_id (tenant_id, request_id)`：同一リクエストのリトライは履歴レコードにそのままヒットします。すでに `STARTED` なら既存の `processInstanceId` をそのまま返却して `replayed = true` とし、処理中であれば業務コード `409` を返します。
- `uk_tenant_business (tenant_id, business_type, business_key)`：同一の業務伝票に対して別の `requestId` で 2 本の承認フローが同時起動されるのを防ぎます。
- **スナップショットのドリフト防止（`intentHash`）**：支払、休暇、棚卸処分、取引先、一時与信といった統制フローでは、凍結された金額・法人・通貨・組織などの主要スナップショットに対して SHA-256 を算出します。リプレイ時にスナップショット内容が改変されていた場合、起動を即座に拒否します。

### 4.3 複数人合議（MI）カウンタと `MI_END` 履歴判定ガード

複数人並列合議（Multi-Instance）は Flowable 実装で最も落とし穴が多い領域です。Omni-Stack では次の 3 つのルールを基盤レベルで定着させています。

| 技術的課題 | よくある誤った実装 | Omni-Stack のエンジニアリング解法 |
|---|---|---|
| **直列に並ぶ 2 つの合議ノード間で票数が汚染される** | `approvedCount` / `rejectedCount` をプロセスインスタンス全体のグローバル変数に格納する | 現在の MI ルート実行（最大 32 階層まで遡及探索）にローカル初期化し、ローカルフラグ `_counters_init` で重複初期化を防ぐことで、次の合議ノードをゼロから集計 |
| **一票否決や早期達成によりスキップされたタスクの誤判定** | `HistoricActivityInstance` の親ノード探索に依存したり、スキップされたタスクを `"deleted"` や通常の承認票として扱う | Flowable が `completionCondition` により残余の並列タスクを自動終了する際に書き込む `deleteReason` は **`MI_END`**（`"deleted"` ではない）。承認結果の判定は必ず `HistoricTaskInstance.getDeleteReason()` を直接参照し、実承認とエンジンスキップを明確に区別 |
| **動的な承認者追加／削除後に全員承認の閾値が破綻する** | 初期値のまま `requiredApprovals = initialSize` を固定する | 追加・削除操作のたびに「承認済み人数 + 未処理タスク人数」から `requiredApprovals` をリアルタイム再計算し、統制専用フローでは承認者追加削除と委任そのものを全面禁止（409） |

### 4.4 `omni:assignment` 単一候補者解決パイプライン

デザイナーはすべてのヒューマンタスクに `ExecutionListener(event="start")` で `${scopedRoleAssignmentListener}` を自動埋め込み、`omni:assignment` JSON 内の `anchorType`（10 種のアンカー）、`scopeMode`（`SAME_UNIT` / `UNIT_AND_BELOW` / `CHILDREN_ONLY`）、および `fallbackStrategy`（`ERROR` / `ASSIGN_ADMIN` / 最大 20 階層遡及の `ESCALATE_PARENT`）を統一的に解決して、最終ユーザー ID 集合をマルチインスタンスの `candidateUserIds` に書き込みます。すべてのフォールバック戦略において正当な承認者が見つからない場合は一律**フェイルクローズ（Fail-Closed）**とし、暗黙の自動承認は決して行いません。

---

## 関連記事

- [ゼロから学ぶ承認ワークフロー](./workflow-principles.jp.md)
- [二版モデリングと公開](./workflow-models.jp.md)
- [起票者・重複防止・候補者解決](./workflow-assignment.jp.md)
- [承認アクションと複数人合議](./workflow-tasks.jp.md)
- [ワークフローのエンジニアリング事実と運用境界](../workflow.jp.md)
