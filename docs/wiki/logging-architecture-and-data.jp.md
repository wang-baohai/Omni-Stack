# 7. 統合ログの 4 層アーキテクチャ、3 系統ガバナンスマトリクスとデータモデル

これまでの 6 編では、実行ログ・操作ログ・セキュリティ監査ログの違い、コンテナログ収集パイプライン、差分マスキング、および実運用でのトラブルシューティングを順に解説しました。本稿は**統合ログ特集（WIKI-11）**の全体アーキテクチャリファレンスとして、**L4 業務アーキテクチャ → L5 アプリケーションアーキテクチャ → L6 データアーキテクチャ → L7 技術アーキテクチャ** の順に 3 系統ログの責務マトリクス、ホット・コールドアーカイブ、および機微情報漏洩ゼロのガードを整理します。

---

## 1. L2 エンドツーエンド業務フロー：1 回の業務書き込みが 3 系統のログを生み出す仕組み

初学者の多くが「すでにコンテナ標準出力ログがあるのに、なぜ `@OperLog` と `sys_audit_log` を別途作るのか？」と疑問を持ちます。ここでは認証と業務変更を含む一連のインタラクションを通じて、3 系統ログそれぞれの役割と永続化経路を示します。

```mermaid
sequenceDiagram
    autonumber
    actor User as テナント操作者
    participant GW as omni-gateway (8102)
    participant Auth as omni-auth (8100)
    participant Biz as 業務サービス (例: omni-crm :8104)
    participant Alloy as Alloy → Loki
    participant Base as omni-base (8101)

    User->>GW: 1. パスワード / SSO ログイン
    GW->>Auth: 認証リクエストを転送
    Auth->>Auth: sys_audit_log へ記録（セキュリティ監査事実）<br/>@OperLog の使用は厳禁
    Auth-->>Alloy: stdout へ ECS JSON 実行ログを出力（traceId 付与）
    User->>GW: 2. 顧客ランクを更新（Bearer JWT 付与）
    GW->>Biz: X-Tenant-Id + traceparent を透過転送
    Biz->>Biz: 業務メソッド実行 + @OperLog アスペクトが変更前後のスナップショットを取得
    Biz->>Biz: OperLogSanitizer が機微項目をマスキング → ローカル Outbox へ書き込み
    Biz-->>Alloy: stdout へ ECS JSON 実行ログを出力（traceId 付与）
    Biz-->>Base: RocketMQ が operlog-out-0 → operlog-topic を非同期配信
    Base->>Base: OperLogConsumer が eventId で冪等に sys_oper_log へ永続化
```

---

## 2. L4 業務アーキテクチャ：3 系統ログガバナンスマトリクスとサービスカバレッジ

| ログ系統 | 業務上の位置づけと利用者 | 保存媒体と保持ポリシー | 現在のサービスカバレッジと強制制約 |
|---|---|---|---|
| **系統 1：実行ログ（Runtime Log）** | 開発・運用者の障害調査向け：例外スタック、処理時間、依存呼び出し文脈 | コンテナ stdout → Alloy が `OMNI_COMPOSE_PROJECT` で絞り込み → Loki（ローカル既定 7 日） | 全 18 マイクロサービス＋マイグレータが統一して **ECS 8.11 構造化 JSON** を出力 |
| **系統 2：操作ログ（Operation Log）** | 業務管理者・内部統制監査向け：誰がいつどの伝票のどの項目を変更したか | `@OperLog` アスペクト → Outbox → RocketMQ → `omni_base.sys_oper_log`（ホット・コールドアーカイブ併用） | 13 サービスの POM が `omni-common-operlog` を導入（うち 9 サービスが `@OperLog` を宣言済み：`base / crm / srm / procurement / asset / master / inventory / finance / sales`、さらに `workflow / flight / pricing / booking` がライブラリ能力を保持）；`manufacturing / project / hr` は現時点で未導入 |
| **系統 3：セキュリティ監査ログ（Security Audit）** | セキュリティコンプライアンス・リスク管理向け：ログイン成功・失敗、ログアウト、強制ログアウト、トークン失効、ソーシャル連携 | `omni_auth.sys_audit_log`（ログイン履歴はその読み取り専用プロジェクション） | **`omni-auth` 専用であり、`omni-common-operlog` の導入および `@OperLog` の使用を厳禁**（認証イベントと業務操作ログのセマンティクス混同を防止） |

---

## 3. L5 アプリケーションアーキテクチャ：相互に干渉しない 3 本の収集・転送パイプライン

```mermaid
flowchart TB
    subgraph Pipe1["パイプライン A：実行ログ（業務コード非侵入）"]
        A1["各サービスの Logback ECS JSON stdout<br/>TraceIdFilter が MDC traceId を管理"] --> A2["Docker コンテナログ"]
        A2 --> A3["Grafana Alloy<br/>com.docker.compose.project=OMNI_COMPOSE_PROJECT でフィルタ"]
        A3 --> A4["Grafana Loki (保存および LogQL 検索)"]
    end

    subgraph Pipe2["パイプライン B：操作ログ（AOP + Outbox 非同期分離）"]
        B1["Controller @OperLog アスペクト<br/>変更前後スナップショット + Diff"] --> B2["OperLogSanitizer<br/>27 種の機微項目 + 携帯番号・メール・認証情報をマスキング"]
        B2 --> B3["OperLogProducer<br/>ReliableMessageRelay で Outbox 優先書き込み、未構成時は StreamBridge へ縮退"]
        B3 --> B4["RocketMQ operlog-topic"]
        B4 --> B5["omni-base OperLogConsumer<br/>eventId 一意制約で冪等に sys_oper_log へ書き込み"]
        B5 --> B6["operLogArchiveHandler (XXL-JOB)<br/>定期ホット・コールドアーカイブ"]
    end

    subgraph Pipe3["パイプライン C：認証セキュリティ監査（Auth 独立完結）"]
        C1["omni-auth ログイン / OAuth2 / 強制ログアウトイベント"] --> C2["omni_auth.sys_audit_log へ直接書き込み"]
        C2 --> C3["管理画面「ログインログ」読み取り専用プロジェクション照会"]
    end
```

### アーキテクチャ疎結合の要点

- **業務処理のゼロブロッキング**：`OperLogProducer.send()` は内部で送信例外を捕捉し警告ログ（`log.warn`）へ縮退させるため、操作ログの配信失敗によって主業務 API がロールバックされたり応答不能になったりすることはありません。
- **プロジェクト間のログ混入ゼロ**：Alloy は `com.docker.compose.project` ラベルで対象 Compose プロジェクトのコンテナのみを厳密に抽出するため、ホスト上の別 Docker プロジェクトのコンテナログを誤収集しません。
- **Trace の自動整列**：`TraceIdFilter` がすべてのリクエスト入口で W3C `traceId` を MDC に書き込み、`finally` で確実に解放します。トレーシング有効時には Tempo と同一の `traceId` を共有し、Grafana のログ画面から分散トレースへワンクリック遷移できます。

---

## 4. L6 データアーキテクチャ：ECS 実行ログ契約 × 操作・監査テーブル ER モデル

```mermaid
erDiagram
    sys_oper_log ||--o| sys_oper_log_archive : "XXL-JOB によりアーカイブ"
    sys_audit_log ||--o| login_log_projection : "読み取り専用ビュー"

    sys_oper_log {
        bigint id PK
        bigint tenant_id "テナント照会分離を強制"
        varchar event_id UK "OperLogConsumer の冪等一意キー"
        varchar module_name
        varchar business_type "CREATE/UPDATE/DELETE/EXPORT"
        varchar operator_name
        varchar request_uri
        text before_snapshot "マスキング済み変更前 JSON"
        text after_snapshot "マスキング済み変更後 JSON"
        text diff_summary "項目単位の変更差分"
        tinyint status "1=成功, 0=失敗"
        varchar trace_id "Loki / Tempo 相関キー"
        datetime oper_time "yyyy-MM-dd HH:mm:ss"
    }
    sys_oper_log_archive {
        bigint id PK
        bigint tenant_id
        varchar event_id UK
        datetime oper_time
        datetime archived_at
    }
    sys_audit_log {
        bigint id PK
        bigint tenant_id
        varchar event_type "LOGIN_SUCCESS/LOGIN_FAIL/LOGOUT/KICK"
        bigint user_id
        varchar username
        varchar client_ip
        varchar user_agent
        tinyint success
        datetime created_at
    }
```

### 実行ログ ECS 8.11 標準フィールド契約

| ECS フィールド | 意味と発生源 | セキュリティ制約 |
|---|---|---|
| `@timestamp` | ISO-8601 精密タイムスタンプ | UTC または統一タイムゾーンで揃えて複数コンテナ間の時系列を一致させる |
| `service.name` | Spring アプリケーション名（例：`omni-finance`） | 低カーディナリティの固定値とし、Loki の主要ストリームラベルに利用 |
| `log.level` | `INFO / WARN / ERROR` | 本番既定は `INFO` とし、ディスク圧迫を招く `DEBUG` の常時有効化を禁止 |
| `trace.id` / `span.id` | Micrometer / OTel MDC 注入値 | 互換用 `X-Trace-Id` が存在しても Tempo が必ずサンプリングしているとは限らない |
| `message` / `error.stack_trace` | 構造化ログ本文と例外スタックトレース | **パスワード、JWT、Cookie、Authorization、リクエストボディ全文、生秘密鍵の出力厳禁** |

---

## 5. L7 技術アーキテクチャ：ホワイトリスト型マスキング防衛線、冪等消費とスループット保護

### 5.1 `OperLogSanitizer` の書き込み前マスキング機構

`OperLogSanitizer` は Outbox／MQ へシリアライズされる**前段階**で項目単位および正規表現による洗浄を完了させます。これにより平文の機微情報が Outbox テーブルにも RocketMQ Broker にも `sys_oper_log` にも一切残りません。

- **27 個の組み込み遮蔽フィールド**（大文字・小文字を区別せず一致）：認証クレデンシャル（`password / passwd / pwd / credential / authorization / token / accesstoken / refreshtoken / secret / clientsecret`）および個人・営業機密（`idcard / identityno / address / content / remark(s) / note(s) / description / customername / contactname / leadname / companyname / fullname / opportunityname / subject / reason`）。
- **正規表現による二段目フォールバック**：携帯電話番号、メールアドレス、および一般的な Bearer／Secret 断片を自動マスクします。
- **拡張開発の禁止線**：PII や財務機密を含む新規業務フィールドを追加する際は、必ずマスキングルールを同時拡張し、単体テストのネガティブケースを補完します。

### 5.2 4 つの実装鉄則

1. **`System.out.println` と `e.printStackTrace()` の禁止**：すべてのバックエンドコードは `@Slf4j` のパラメータ化プレースホルダーを強制使用し、全ログが ECS JSON 形式かつ `traceId` 付きで Alloy に正しく解析される状態を保ちます。
2. **`omni-auth` での `@OperLog` 禁止**：認証イベントは必ず `sys_audit_log` へ記録し、`omni-base` や RocketMQ が停止していてもログイン監査がローカル権威 DB へ 100% 永続化されることを保証します。
3. **`DuplicateKeyException` のみを握りつぶす**：`OperLogConsumer` が `operlog-topic` を消費する際は `event_id` 一意インデックスで重複を防ぎます。一意キー衝突は少なくとも 1 回配信の再送であるため静かに ACK し、DB 接続障害などそれ以外の例外は必ずそのまま再スローして Broker 側リトライへ委ねます。
4. **ホット・コールド分離によるホットテーブル保護**：`omni-base` はシステムタスク `operLogArchiveHandler` で保持期限を超えた操作ログをアーカイブテーブルへ移行し、数千万件規模のログが日常のテナント照会やバックアップを圧迫するのを防ぎます。

---

## 関連記事

- [実行ログ・操作ログ・監査ログの区別](./logging-principles.jp.md)
- [コンテナログとトレース収集パイプライン](./logging-pipeline.jp.md)
- [操作ログの差分抽出とマスキング](./logging-audit.jp.md)
- [ログ検索と原因追跡の実践](./logging-practice.jp.md)
- [可観測性の 4 層アーキテクチャと 3 本柱モデル](./observability-architecture-and-data.jp.md)
