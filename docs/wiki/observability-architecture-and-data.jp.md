# 7. 可観測性の 4 層アーキテクチャ、ポート分離と 3 本柱データモデル

これまでの 7 編では、「なぜダッシュボードを 1 つ入れるだけでは足りないのか」から始まり、メトリクス、分散トレーシング、ログ相関、Alertmanager アラート、そして実践トラブルシューティングまでを解説しました。本稿は**可観測性特集（WIKI-10）**の総括編として、**L4 業務アーキテクチャ → L5 アプリケーションアーキテクチャ → L6 データアーキテクチャ → L7 技術アーキテクチャ** の順に Omni-Stack の可観測性設計図、管理ポートの物理分離、7 大組み込み Grafana ダッシュボード、および低カーディナリティ指標契約を整理します。

---

## 1. L2 エンドツーエンド障害切り分けフロー：アラート発報からコード行特定まで

可観測性の本質的価値はグラフを画面いっぱいに並べることではなく、本番環境での揺らぎ発生時に切り分け経路を **3 分以内で完結**させることにあります。

```mermaid
sequenceDiagram
    autonumber
    participant Prom as Prometheus (alerts.yml を評価)
    participant AM as Alertmanager UI (4 言語 :9093)
    actor OnCall as オンコール担当者
    participant Graf as Grafana (7 大ダッシュボード)
    participant Tempo as Grafana Tempo (Trace)
    participant Loki as Grafana Loki (ECS Log)

    Prom->>AM: 1. アラート発報（Outbox デッドレター / 5xx 急増 / P95 超過など）
    AM-->>OnCall: 2. ルーティング・グルーピング通知（中・英・日・韓ネイティブ UI で確認可）
    OnCall->>Graf: 3. Platform Overview を開く → Service RED / MQ & Outbox へドリルダウン
    Graf-->>OnCall: 4. 異常サービス、ルートテンプレート、障害時間帯を特定
    OnCall->>Tempo: 5. エラー状態または高レイテンシで Trace を絞り込み、遅延 Span・失敗下流を特定
    Tempo-->>OnCall: 6. traceId をコピー（非同期メッセージは msgId + producerTraceId を併用）
    OnCall->>Loki: 7. service.name + traceId で ECS JSON 例外スタックと業務文脈を精密特定
```

---

## 2. L4 業務アーキテクチャ：SLO 契約と 7 大組み込み Grafana ダッシュボードマップ

### 2.1 7 つの読み取り専用自動ダッシュボードの業務責務

`observability/grafana/dashboards/` は起動時の Provisioning により 7 枚の読み取り専用ダッシュボードを自動読み込みし、インフラ基盤から ERP／MQ／ワークフローの中核業務フローまでを網羅します。

| ダッシュボード名 | 対象ロール | 主な観測軸と業務パネル |
|---|---|---|
| **Platform Overview** | オンコール統括／アーキテクト | 全プラットフォームサービスの稼働状態（UP/DOWN）、全体 QPS、5xx エラー率、主要レイテンシ概況 |
| **Service RED** | 業務開発者／SRE | **20 パネル**（汎用 Rate/Errors/Duration 3 パネル + **ERP 専用観測 17 パネル**：購買検品・返品、在庫ゼロ化端数差異、期首導入および一括切替、棚卸未処理・処分、製造検品・工程原価、給与バッチ・支払、銀行残高照合、外部税務照合・転記、プロジェクト採算集計） |
| **JVM and Pools** | 性能チューニング担当 | ヒープメモリ・GC 停止時間、スレッドとデッドロック、HikariCP DB コネクションプールのアクティブ数・待機数 |
| **Feign Clients** | マイクロサービス開発者 | サービス間内部同期呼び出しの成功率、レイテンシ分布、サーキットブレーカー縮退状況 |
| **MQ and Outbox** | 基盤・業務運用者 | **5 パネル**：Outbox の送信待ち・失敗・デッドレター滞留、最古未送信メッセージ経過時間、`omni_inbox_operations_total` および倉庫検品後続復旧状況 |
| **Workflow** | ワークフロー・業務管理者 | プロセス起動・承認スループット、承認待ち滞留（`omni_workflow_approval_backlog`）、単体承認およびエンドツーエンド所要時間 |
| **Database Migrations** | リリース担当／DBA | ワンショットマイグレータ `omni-db-migrator` が Pushgateway 経由で報告する移行結果、所要時間、スキーマバージョン |

### 2.2 本番 SLO キャリブレーションフレームワーク

`observability/prometheus/alerts.yml` に記載されている `5%`・`1s`・`2s`・`85%` はローカル検証用のサンプル閾値にすぎません。本番リリース前には主要なユーザージャーニーごとに独立した SLO カードを策定し、**有効リクエスト SLI**（ヘルスチェックやクライアント起因キャンセルを除外）と **30 日間エラーバジェット**（時間稼働率と混同せずリクエスト数ベースで算出）を定義し、**ファストバーン（1h / 14.4x）+ スローバーン（6h / 6x）** のデュアルウィンドウバーンレートアラートを紐付けます。

---

## 3. L5 アプリケーションアーキテクチャ：業務ポート vs 管理ポート分離と収集トポロジー

```mermaid
flowchart TB
    subgraph Apps["18 マイクロサービス + 1 マイグレータ（コンテナ内業務ポート統一 8080）"]
        A1["常駐サービスの管理ポート<br/>MANAGEMENT_SERVER_PORT: 19900–19917<br/>/actuator/prometheus (内部ネットワーク限定)"]
        A2["Micrometer / OTel Tracer<br/>OTLP HTTP (既定オフ・明示的にサンプリング有効化)"]
        A3["Logback ECS JSON → stdout"]
        A4["omni-db-migrator (ワンショット実行)<br/>終了前に移行メトリクスを Push"]
    end

    subgraph Collectors["収集・集約層（observability profile で必要時のみ起動）"]
        Prom["Prometheus<br/>199xx 管理ポート + Node/cAdvisor をスクレイプ"]
        PGW["Pushgateway<br/>ワンショットマイグレータのメトリクスを受信"]
        OTel["OpenTelemetry Collector<br/>4318 で Trace を受信・バッチ処理"]
        Alloy["Grafana Alloy<br/>OMNI_COMPOSE_PROJECT でコンテナログをフィルタ"]
    end

    subgraph StorageUI["保存・可視化・4 言語アラート"]
        Tempo["Grafana Tempo<br/>ローカル保持 24h"]
        Loki["Grafana Loki<br/>ローカル保持 7d"]
        Grafana["Grafana<br/>7 大読み取り専用ダッシュボード + Explore"]
        AM["Alertmanager + ネイティブ 4 言語 UI (:9093)<br/>/zh-CN /en-US /ja-JP /ko-KR"]
    end

    A1 -->|"内部ネットワーク定期スクレイプ"| Prom
    A4 -->|"Push"| PGW --> Prom
    A2 --> OTel --> Tempo --> Grafana
    A3 --> Alloy --> Loki --> Grafana
    Prom --> Grafana
    Prom -->|"alerts.yml を評価"| AM
```

### アーキテクチャ分離の強制制約

1. **業務ポートと管理ポートの物理分離**：すべてのマイクロサービスのコンテナ内業務ポートは `8080`（ホスト側マッピング `8100–8117`）であり、Actuator 管理ポートは独立した **`19900–19917`** に固定しています。**Gateway を経由せず、ホストのパブリックネットワークにも公開しない**構成とし、Docker 内部ネットワーク上の Prometheus からのみスクレイプを許可します。
2. **既定での追加オーバーヘッドゼロ（Opt-in）**：可観測性バックエンドは Compose の `observability` profile で制御し、アプリ側も既定では `OTLP_EXPORT_ENABLED=false` かつ `TRACING_SAMPLING_PROBABILITY=0.0` とすることで、可観測性スタック未起動時にブロッキングや接続エラーログが一切出ないようにしています。
3. **ネイティブ 4 言語 Alertmanager UI（ADR-0006）**：公式 v0.30.1 の Elm ソースから 4 言語の静的 UI をビルドして同一の `alertmanager:9093` バックエンドへプロキシしています。言語切替時も Hash ルートと絞り込み条件を保持し、API と状態列挙はアップストリームと完全互換です。

---

## 4. L6 データアーキテクチャ：3 本柱相関モデルと低カーディナリティ指標の防衛線

### 4.1 Metrics × Traces × Logs 相関モデル（ER）

```mermaid
erDiagram
    TRACE_SPAN ||--o{ LOG_ENTRY : "trace_id で相関"
    TRACE_SPAN ||--o| OUTBOX_MESSAGE : "producer_trace_id を記録"
    OUTBOX_MESSAGE ||--o{ RELAY_CONSUMER_SPAN : "msg_id で相関"
    METRIC_SERIES ||--o{ ALERT_EVENT : "PromQL により評価"

    METRIC_SERIES {
        string metric_name "omni_* / http_server_requests_seconds"
        string service_name "低カーディナリティ固定列挙"
        string uri_template "ルートテンプレート（生 ID 付き URL 禁止）"
        string result_enum "閉じた列挙: success/failed/retry"
    }
    TRACE_SPAN {
        string trace_id PK "W3C traceparent 32-hex"
        string span_id PK
        string parent_span_id
        string service_name
        int duration_ms
    }
    LOG_ENTRY {
        datetime timestamp
        string service_name
        string trace_id FK
        string msg_id "非同期メッセージ相関キー"
        string message "マスキング済み ECS JSON"
    }
    OUTBOX_MESSAGE {
        string msg_id PK
        string producer_trace_id FK
        string destination "bindingName"
    }
```

### 4.2 指標ラベルのホワイトリストと高カーディナリティ禁止リスト

Prometheus 時系列データベースにおける最大の安定性リスクは**高カーディナリティラベル爆発（Cardinality Explosion）**です。Omni-Stack はカスタムメトリクスに対して厳格な採用基準を設けています。

| 分類 | 使用可能な低カーディナリティラベル（ホワイトリスト） | **ラベル混入厳禁の高カーディナリティ項目（レッドライン）** |
|---|---|---|
| **共通軸** | `service.name`、`environment`、`instance` | `tenantId`、`userId`、`username` |
| **HTTP 軸** | `method`、ルートテンプレート（例：`/api/finance/vouchers/{id}`）、`status` | 生 URL（具体的な伝票番号・ID を含む）、リクエストボディ、クライアント IP |
| **業務・MQ 軸** | `destination`、コード上の閉じた列挙である `operation / result / status / direction / currency`、統制された `schema version` | `businessKey`、伝票番号、外部請求書番号、メッセージ `payload`、動的 SQL、テーブル名、接続文字列 |

> [!TIP]
> **集計トレンドと個別伝票の双方をどう追うのか？**
> 黄金の役割分担は、**「Metrics で集計カウントとアラートを管理し（低カーディナリティ）、Logs & Traces で個別伝票と詳細を追跡する（`service.name + traceId / msgId / 伝票番号` で Loki へドリルダウン）」** ことです。たとえば財務の税務証憑照合パネルでは `omni_finance_tax_reconciliation_total{result="aligned|review_required"}` のみを集計し、異常検知後に `inputSha256` と `traceId` を手がかりに Loki で個別明細を確認します。

---

## 5. L7 技術アーキテクチャ：W3C 伝播、非同期リンク橋渡しと本番強化チェックリスト

### 5.1 同期 W3C 伝播と非同期 MQ の 3 区間トレーシング

- **同期経路**：Gateway および Feign 呼び出しを横断して標準 **W3C `traceparent`** ヘッダーでコンテキストを伝播します。`X-Trace-Id` は後方互換のレスポンスヘッダーとしてのみ保持し、フロントエンドのエラーダイアログで問い合わせ番号として提示します。
- **非同期経路**：MQ 配信は待機・リトライ・デッドレター復旧をまたぐため、数時間にも及ぶ同期親子 Span を無理に偽装すべきではありません。エンキュー時に `producer_trace_id` を保存し、リレー時に独立した `relayTraceId` を発行して `omniMessageId` + `omniProducerTraceId` ヘッダーでコンシューマーへ引き渡し、`msgId` によって 3 区間の独立 Trace をシームレスに橋渡しします。

### 5.2 ローカル検証 vs 本番強化チェックリスト

| 強化項目 | ローカル標準構成（開発検証専用） | 本番デプロイ時の必須改修 |
|---|---|---|
| **コンテナログ収集権限** | Alloy が Docker socket を読み取り専用マウント | 制限付きログエージェント／DaemonSet および最小権限の独立収集ノードへ置換 |
| **認証情報とアクセス制御** | Grafana 既定ローカルアカウント、内部ネットワーク TLS なし | `.env`／Secret で強固な認証情報を注入し SSO／TLS を有効化；管理ポートと可観測性コンポーネントのパブリック公開を厳禁 |
| **Pushgateway セキュリティ** | 内部ネットワークで無認証 Push | TLS + Basic 認証／IP 許可リストを有効化し、マイグレータからの Push のみ許可 |
| **データ保持とサンプリング** | Prometheus 7d、Loki 7d、Tempo 24h | 容量設計に基づきリモートオブジェクトストレージ、テールサンプリング（Tail Sampling）、サービス別サンプリング率を設定 |

---

## 関連記事

- [可観測性入門](./observability-principles.jp.md)
- [メトリクス体系と業務ダッシュボード](./observability-metrics.jp.md)
- [分散トレーシングと非同期相関](./observability-tracing.jp.md)
- [アラートと 4 言語 Alertmanager](./observability-alerts.jp.md)
- [可観測性の運用・保守エンジニアリング事実](../observability.jp.md)
