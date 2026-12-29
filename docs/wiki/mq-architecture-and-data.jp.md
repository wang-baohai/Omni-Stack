# 7. 高信頼非同期メッセージの 4 層アーキテクチャ、14 サービスイベントカタログとステートマシンモデル

これまでの 6 編では、トランザクショナルアウトボックス（Transactional Outbox）、指数バックオフ、冪等消費、およびデッドレターの手動復旧を順に解説しました。本稿は**高信頼非同期メッセージ特集（WIKI-12）**の総括編として、**L4 業務アーキテクチャ → L5 アプリケーションアーキテクチャ → L6 データアーキテクチャ → L7 技術アーキテクチャ** の観点から、Omni-Stack の 14 個の業務データベースを横断するイベント連携全体像、ステートマシンのアトミック遷移、および本番トラブルシューティングの基準を整理します。

---

## 1. L2 エンドツーエンド業務フロー：業務コミットから下流の冪等反映まで

「購買入庫確認が資産カード起票と在庫入庫をトリガーする」ケースを例に、分散トランザクション（2PC／Seata）を使わずにクロス DB の結果整合性を実現する流れを示します。

```mermaid
sequenceDiagram
    autonumber
    participant Proc as omni-procurement (8106)
    participant DB as omni_procurement DB
    participant Relay as mqRelayHandler (XXL-JOB 10秒毎)
    participant Broker as RocketMQ Broker
    participant Ast as omni-asset (8107)

    Proc->>DB: BEGIN ローカルトランザクション
    Proc->>DB: 1. proc_goods_receipt を確認済みへ更新
    Proc->>DB: 2. ReliableMessageRelay.send(binding, payload, tenantId)<br/>sys_mq_message へ PENDING (status=0) を挿入
    Proc->>DB: COMMIT（業務状態と送信待ちメッセージを同一 DB でアトミック確定）
    Relay->>DB: 3. 期限到達の PENDING/FAILED またはリース切れ PROCESSING を走査（最大 100 件）
    Relay->>DB: 4. CAS でアトミックに奪取し PROCESSING へ更新 (status=5, 120s リース)
    Relay->>Broker: 5. RocketMqMessageSender が StreamBridge 経由で配信<br/>omniMessageId と omniProducerTraceId を付与
    Broker-->>Relay: Broker ACK
    Relay->>DB: 6. CAS で SENT へ更新 (status=1)
    Broker-->>Ast: 7. コンシューマーグループへプッシュ配信
    Ast->>Ast: 8. ローカル ast_event_inbox の一意キーで重複防止し冪等に資産起票・コミット
```

> [!NOTE]
> **コミット成功＝消費完了ではない**：Outbox が保証するのは **At-Least-Once（少なくとも 1 回）** の配信セマンティクスです。ステップ 5 で Broker が永続化した直後、ステップ 6 の `SENT` 更新前にノードが異常終了した場合、120 秒のリース満了後にリレーが同一の `msgId` を再配信します。したがって**すべての下流コンシューマーは、ローカルの `*_event_inbox` 一意インデックスまたは業務一意キーによる冪等実装が必須**です。

---

## 2. L4 業務アーキテクチャ：14 サービスの Outbox イベントトポロジーと Base 集約境界

現在の親 POM では、合計 **14 個の業務サービス**が `omni-common-mqlog` を直接導入し、Liquibase `database/changelog/common/0001-mq-schema.yaml` によって各自の独立データベースに `sys_mq_message` を作成しています。

| 業務ドメイン区分 | `omni-common-mqlog` 導入サービス | 代表的な高信頼イベントと下流コンシューマー |
|---|---|---|
| **基盤と認証** | `omni-auth`、`omni-base`、`omni-workflow` | `tenant.provision-requested.v1`（新規テナント開設）、`operlog-out-0`（操作ログ非同期永続化）、`workflow.process.completed.v1`（7 大業務ドメインへの承認結果書き戻し） |
| **顧客・サプライチェーン・資産** | `omni-crm`、`omni-srm`、`omni-procurement`、`omni-asset` | サプライヤー審査・ポータル Saga イベント、購買入庫確認イベント（資産カード起票・倉庫受入を駆動）、資産変更受領証 |
| **コア ERP 業財** | `omni-master`、`omni-inventory`、`omni-finance`、`omni-sales` | 取引先・SKU マスタ変更ブロードキャスト、在庫受払・棚卸イベント（財務自動仕訳を駆動）、販売出荷・与信イベント、財務消込受領証 |
| **航空貨物ブッキング** | `omni-flight`、`omni-pricing`、`omni-booking` | フライト動態・機材輸送力変更イベント（スペース再構築・割当枠再計算を駆動）、ブッキング状態変更・拉貨イベント |

> [!IMPORTANT]
> **Base 統合管理画面の現在の集約境界**：`omni-base` の `MqMessageAggregationServiceImpl` が内部クライアント経由で集約照会・操作する既定対象は、現時点で **`omni-base` と `omni-crm`** であり、14 サービスすべてを自動網羅しているわけではありません。残り 12 サービスの Outbox 滞留やデッドレターを調査する際は、Grafana の `MQ and Outbox` ダッシュボード指標、対象サービスの内部 Outbox 管理エンドポイント、または対象 DB の `sys_mq_message` を直接確認してください。

---

## 3. L5 アプリケーションアーキテクチャ：SPI 疎結合、リレー戦略と複数サービスエグゼキュータ分離

`omni-common-core` と `omni-common-mqlog` の間は、厳格な **SPI フレームワーク非依存**設計を維持しています。

```mermaid
flowchart LR
    subgraph Core["omni-common-core（Spring 依存なし）"]
        SPI["ReliableMessageRelay インターフェース<br/>send(bindingName, payload, tenantId)"]
    end

    subgraph MqLog["omni-common-mqlog（自動構成）"]
        Tpl["ReliableMessageTemplate<br/>msgId 生成 + tenantId>0 検証 + Outbox 書き込み"]
        Reg["MqRelayJobRegistrar<br/>起動時に XXL-JOB へ mqRelayHandler を自動登録"]
        Svc["MqMessageRelayService<br/>CAS 取得 → ルーティング送信 → バックオフ/DLQ 遷移"]
        Sender["MessageSender 戦略インターフェース"]
        RMQ["RocketMqMessageSender<br/>Spring Cloud StreamBridge"]
        Met["MqLogMetrics<br/>omni_mq_outbox_* 低カーディナリティ指標"]
        Ctrl["MqMessageInternalController<br/>/internal/mq-message/** (tenantId 必須)"]
    end

    subgraph BaseUI["omni-base (8101) 管理集約"]
        Ext["MqMessageController<br/>X-Tenant-Id + resend / skip"]
    end

    SPI -.実装.-> Tpl
    Reg --> Svc
    Svc --> Sender --> RMQ
    Svc --> Met
    Ext -->|"X-Internal-Token + tenantId"| Ctrl
```

### なぜ 14 サービスすべてが同名の `mqRelayHandler` を宣言しても衝突しないのか？

XXL-JOB のスケジュールルーティングは `(Executor AppName, JobHandler)` の 2 要素組でアドレッシングします。各業務サービスは `application.yml` に固有の `xxl.job.executor.appname`（例：`omni-procurement-executor`、`omni-booking-executor`）を設定しているため、14 サービスが自動登録する `mqRelayHandler` は自然に各自のエグゼキュータグループへ分離され、自サービスのデータソース上の `sys_mq_message` のみを走査します。

---

## 4. L6 データアーキテクチャ：`sys_mq_message` と下流 Inbox の ER モデルおよびステートマシン

### 4.1 Outbox と Inbox の 2 テーブル契約（ER）

```mermaid
erDiagram
    sys_mq_message ||--o| domain_event_inbox : "msg_id により重複排除"

    sys_mq_message {
        bigint id PK
        varchar msg_id UK "UUID 冪等相関キー"
        bigint tenant_id "明示的な正の整数（暗黙推論禁止）"
        varchar broker_type "固定 rocketmq（戦略ルーティングキー）"
        varchar topic "Stream bindingName を保持"
        mediumtext payload "JSON ペイロード"
        tinyint status "0=PENDING,1=SENT,2=FAILED,3=DEAD_LETTER,4=SKIPPED,5=PROCESSING"
        int retry_count "DB 側でアトミックインクリメント"
        int max_retry "デフォルト 3"
        datetime next_retry_time "指数バックオフ到達時刻"
        datetime lease_expire_time "PROCESSING 120s リース期限"
        varchar producer_trace_id "エンキュー時の MDC traceId（NULL 可）"
        text last_error "切り詰め済みの直近失敗理由"
    }
    domain_event_inbox {
        bigint id PK
        bigint tenant_id
        varchar event_id UK "msg_id または業務 eventId に対応"
        varchar consumer_group
        varchar process_status "PROCESSED/RETRYING/FAILED"
        datetime processed_at
    }
```

### 4.2 6 状態 CAS ステートマシン遷移図

```mermaid
stateDiagram-v2
    [*] --> PENDING : ローカルトランザクション内で登録 (status=0)
    PENDING --> PROCESSING : CAS 取得成功 (status=5, 120s リース)
    PROCESSING --> SENT : Broker ACK + CAS 成功 (status=1)
    PROCESSING --> FAILED : 送信例外かつ retryCount < maxRetry (status=2)<br/>バックオフ 2^retryCount * 10s
    PROCESSING --> DEAD_LETTER : maxRetry 回目の失敗 (status=3)<br/>next_retry_time をクリア
    PROCESSING --> PROCESSING : 120s リース超過により他インスタンスが CAS 回収
    FAILED --> PROCESSING : next_retry_time 到達後に直接 CAS 取得
    FAILED --> PENDING : 管理者が手動 resend (retry_count=0 にリセット)
    DEAD_LETTER --> PENDING : 管理者が手動 resend (base:mqmessage:resend)
    DEAD_LETTER --> SKIPPED : 管理者がスキップ確定 (base:mqmessage:skip, status=4)
    SENT --> [*]
    SKIPPED --> [*]
```

### バックオフ待機時間の実測計算（既定 `max_retry = 3`）

| 失敗回数 | `retry_count` 遷移 | `next_retry_time` バックオフ算出 | 到達ステータス |
|---|---|---|---|
| 1 回目失敗 | `0 → 1` | `2^1 × 10s = 20 秒` | `FAILED (2)` |
| 2 回目失敗 | `1 → 2` | `2^2 × 10s = 40 秒` | `FAILED (2)` |
| 3 回目失敗 | `2 → 3`（`max_retry` 到達） | `next_retry_time` をクリア（80 秒待機なし） | `DEAD_LETTER (3)` |

---

## 5. L7 技術アーキテクチャ：強分離ガード、トレース相関とトラブルシューティング表

### 5.1 4 つのアーキテクチャ禁止事項

1. **明示的 `tenantId` の鉄則**：`ReliableMessageRelay.send(bindingName, payload, tenantId)` には呼び出し元から正の整数 `tenantId` を明示渡ししなければならず、ThreadLocal からの暗黙取得は厳禁です。同時に全ドメインサービスの `TenantLine` から `sys_mq_message` を除外し、バックグラウンドリレーが全企業の送信待ちレコードを走査できるようにします。
2. **手書き DDL の禁止**：`sys_mq_message` の唯一の正当な DDL 所有者は Liquibase `database/changelog/common/0001-mq-schema.yaml` です。互換性のため残存する `schema.sql` を新規構築経路として使ってはなりません。
3. **CAS による同時二重送信および終端状態上書きの防止**：同一サービスを複数インスタンスで稼働させる場合、同じ `PENDING/FAILED` バッチを DB 条件更新 `WHERE id = ? AND status IN (0, 2)` によりアトミックに `PROCESSING (5)` へ奪取します。奪取に失敗したインスタンスは決して `MessageSender` を呼び出しません。
4. **親子 Span を偽装しない非同期トレース相関**：エンキュー時に `producer_trace_id` を記録し、リレー送信時には独立した `relayTraceId` を新規生成して、メッセージヘッダー `omniMessageId` + `omniProducerTraceId` でコンシューマーへ引き継ぎます。ログと Loki では `msgId` によって生産 → リレー → 消費の 3 本の Trace を連結し、Prometheus 指標ラベルには決して `tenantId`・`businessKey`・`payload` を混入させません。

### 5.2 よくある障害のクイックリファレンス

| 障害事象 | 根本原因の切り分け観点 | 標準対応 |
|---|---|---|
| メッセージが長時間 `PENDING (0)` のまま | 1. サービスの `deliveryEnabled` が無効；2. `mqRelayHandler` が XXL-JOB に未登録；3. ドメインの `TenantLine` が `sys_mq_message` を誤ってインターセプト | 実行時の `deliveryEnabled`、XXL-JOB エグゼキュータのハートビート、および `TenantTablePolicy` の除外対象を確認 |
| メッセージが `DEAD_LETTER (3)` へ遷移 | Broker 到達不能、`broker_type` に対応する戦略未一致、またはシリアライズ例外 | `last_error` から原因を修復したうえで、`/resend` で `PENDING` に戻すか `/skip` で破棄確定 |
| コンシューマーで `DuplicateKeyException` 発生 | Broker の少なくとも 1 回配信による同一 `msgId` の再配送 | 正常な冪等ブロック。`OperLogConsumer` および各ドメイン Inbox は一意キー衝突例外のみを握りつぶし、その他例外は必ず再スローしてリトライを促す |

---

## 関連記事

- [非同期メッセージと信頼性の基礎](./mq-principles.jp.md)
- [トランザクショナル Outbox 永続化](./mq-outbox.jp.md)
- [指数バックオフと冪等消費](./mq-relay.jp.md)
- [デッドレター管理と手動復旧](./mq-practice.jp.md)
- [MQ 信頼性のエンジニアリング事実](../mq-reliability.jp.md)
