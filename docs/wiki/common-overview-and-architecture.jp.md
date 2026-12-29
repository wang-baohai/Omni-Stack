# 0. Common 共通能力の全体像：なぜ 10 個の共通ライブラリに分割するのかと 4 層アーキテクチャ

マイクロサービスのスキャフォールドを構築する際、多くの開発チームが最初に犯しがちな誤りは、MyBatis・Redis・WebFlux・Flowable・XXL-JOB・RocketMQ をすべて詰め込んだ巨大な `company-common` モジュールを作ってしまうことです。その結果、ゲートウェイがブロッキング型の Servlet や DB ドライバーを引きずり込み、各業務サービスが Flowable エンジンの数十枚のテーブルを背負い込み、わずかな修正でもリポジトリ全体の再ビルドが発生してしまいます。

本稿は**Common 共通能力特集（WIKI-08）**の総論として、**L1 基礎入門 → L2 リクエストとイベントのライフサイクル → L3 設計思想 → L4 業務アーキテクチャ → L5 アプリケーションアーキテクチャ → L6 データ・契約モデル → L7 技術アーキテクチャ** の順に、Omni-Stack が共通能力を **10 個の高凝集な共通ライブラリ**へ精密に分割した理由と、各マイクロサービスが必要なライブラリだけを導入するための境界線を解説します。

---

## 1. L1 基礎入門：なぜ「1 つの肥大 common」を作ってはいけないのか？

建築に例えるとわかりやすいでしょう。

- **`omni-common-core`** は**建築の標準図面とインターフェース規格**です（コンセントの寸法と電圧規格だけを定め、コンクリートや鉄筋を含まず、Spring フレームワークにすら依存しません）。
- 残る **9 個の統合ライブラリ**は**専門設備モジュール**（給排水、強電、弱電、消防、エレベーターのように独立カプセル化）であり、各業務ビル（マイクロサービス）が自らの用途に応じて抜き差しします。

これらを無理に 1 つの肥大モジュールへ統合すると、直ちに 3 つの深刻なエンジニアリング事故が発生します。

1. **Servlet 対 WebFlux のスレッドモデル衝突**：`omni-gateway` は Netty のノンブロッキングイベントループ上で動作するため、ブロッキング型の `omni-common-redis` や Spring MVC を誤って導入すると、高負荷時に Netty スレッドが一瞬で枯渇します。
2. **ワークフローエンジンによる業務 DB 汚染**：Flowable を汎用ライブラリへ入れると、14 の業務サービスすべてが起動時にエンジンテーブルへ接続しようとし、「`omni-workflow` のみがエンジンを保持する」という境界が崩壊します。
3. **循環依存とビルド雪崩**：純粋な DTO や例外クラスの小さな変更だけで、18 サービスすべての再コンパイル・再テストを強いられます。

---

## 2. L2 エンドツーエンドライフサイクル：リクエストと非同期イベントが Common 層を通過する流れ

```mermaid
sequenceDiagram
    autonumber
    participant GW as omni-gateway<br/>(common-redis-reactive)
    participant Sec as omni-common-service<br/>(事前認証 / 身元 / DataScope / XSS)
    participant Web as omni-common<br/>(TraceId / Jackson / 統一例外)
    participant AOP as omni-common-operlog<br/>(@OperLog マスキングアスペクト)
    participant DB as omni-common-mybatis<br/>(TenantLine → DataPermission → ページング)
    participant Outbox as omni-common-mqlog<br/>(ReliableMessageRelay)
    participant Job as omni-common-job<br/>(XXL-JOB エグゼキュータ)

    GW->>Sec: 1. JWT 検証 + リアクティブブラックリスト照会、X-Gateway-Assertion 注入
    Sec->>Web: 2. アサーション署名検証、ServiceIdentityContext & MDC traceId をバインド
    Web->>AOP: 3. Controller へ到達（Jackson 統一デシリアライズと XSS サニタイズ適用済み）
    AOP->>DB: 4. 業務実行：tenant_id と行レベル DataScope を自動付与
    DB->>Outbox: 5. 同一トランザクションで sys_mq_message (PENDING) へ書き込み
    AOP-->>Outbox: 6. マスキング済み操作ログイベントを記録
    Outbox-->>Web: 7. 標準 R(T) レスポンスを返却し finally で ThreadLocal を解放
    Job->>Outbox: 8. バックグラウンドの mqRelayHandler が 10 秒ごとに RocketMQ へ非同期配信
```

---

## 3. L3 設計思想：純粋契約カーネル + Spring Boot 4 自動構成

Omni-Stack の Common 層は 3 つの設計哲学を徹底しています。

1. **カーネルのフレームワーク非依存**：`omni-common-core` は本番依存に Spring を一切含まず、`R<T>`・`PageResult<T>`・`BaseEntity`・統一エラーコードおよび 4 大 SPI（`XssConfigProvider`、`ReliableMessageRelay`、`UserJobHandler`、内部呼び出し契約）のみを提供します。どのモジュールが依存しても推移的依存の汚染を引き起こしません。
2. **設定より規約（`AutoConfiguration.imports`）**：10 モジュールのうち **8 つの統合ライブラリ**が Spring Boot 4 標準の `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` による自動構成に対応し、`MybatisPlusInterceptor` や `MessageSender` などの主要 Bean には `@ConditionalOnMissingBean` を付与して業務サービス側の上書きを可能にしています。
3. **リアクティブとブロッキングの物理分離**：`omni-common-redis`（Servlet ブロッキング型）と `omni-common-redis-reactive`（WebFlux リアクティブ型）を別 Artifact として物理分離し、Maven 依存レベルで混用を根絶します。

---

## 4. L4 業務アーキテクチャ：10 個の Common 共通ライブラリ能力マトリクス

| モジュール | 能力区分 | 中核責務 | 主な利用サービスと禁止事項 |
|---|---|---|---|
| [`omni-common-core`](./common-core.jp.md) | 純粋契約カーネル | `R<T>`、`PageResult<T>`、`BaseEntity`、業務例外、XSS/MQ/Job/内部呼び出し SPI | 全 Servlet サービス；**本番依存で Spring ゼロ** |
| [`omni-common`](./common.jp.md) | Web・横断基盤 | Jackson 統一シリアライズ（日時 `yyyy-MM-dd HH:mm:ss` 含む）、グローバル例外処理、`TraceIdFilter`、3 層 XSS 防御、Feign リトライ、オプショナル可観測性 | Gateway を除くすべての Servlet マイクロサービス |
| [`omni-common-mybatis`](./common-mybatis.jp.md) | 永続化基盤 | MyBatis-Plus 3.5.16、MySQL ドライバー、既定ページングプラグイン（サービス側で上書き可） | DB を持つ全 17 の業務・基盤サービス |
| [`omni-common-redis`](./common-redis.jp.md) | ブロッキングキャッシュ | Servlet ブロッキング型 `RedisTemplate`、JSON シリアライズ、`RedisUtils` | **Servlet サービス限定；Gateway への導入厳禁** |
| [`omni-common-redis-reactive`](./common-redis-reactive.jp.md) | リアクティブキャッシュ | WebFlux リアクティブ型 Redis 依存と既定タイムアウト YAML（カスタム自動構成なし） | **`omni-gateway`（WebFlux）専用** |
| [`omni-common-service`](./common-service.jp.md) | ドメインサービスセキュリティキット | ゲートウェイ HMAC 事前認証、`ServiceIdentityContext`、内部 API 検証、`TenantLine`/`DataScope` 構成、Auth クライアント、XSS リモート参照 | **14 の業務ドメインサービスが直接導入**；`auth/base/workflow/gateway` は独立構成を維持 |
| [`omni-common-operlog`](./common-operlog.jp.md) | 操作監査 | `@OperLog` アスペクト、変更前後スナップショット Diff、`OperLogSanitizer` 27 項目マスキング、Outbox 優先プロデューサー | 13 の業務サービス；**`omni-auth` への導入厳禁**（セキュリティ監査は `sys_audit_log` を使用） |
| [`omni-common-job`](./common-job.jp.md) | 分散スケジュール | XXL-JOB 3.3.1 エグゼキュータ、`XxlJobAdminClient`、`@SystemJobMeta` 走査・自動登録 | システムタスクまたは Outbox リレーを登録するすべてのマイクロサービス |
| [`omni-common-mqlog`](./common-mqlog.jp.md) | 高信頼非同期メッセージ | `ReliableMessageTemplate`、CAS ステートマシンリレー、`RocketMqMessageSender`、管理照会エンドポイント、Outbox メトリクス | **Outbox を導入する 14 サービス** |
| [`omni-common-workflow`](./common-workflow.jp.md) | ワークフローエンジン基盤 | Flowable 8.0.0 自動構成と承認コア SPI | **`omni-workflow` 専有；他 17 サービスへの導入厳禁** |

---

## 5. L5 アプリケーションアーキテクチャ：Maven Reactor 依存階層と禁止境界図

```mermaid
flowchart TB
    subgraph L0["Layer 0：純粋契約カーネル（他の com.omni 依存なし）"]
        Core["omni-common-core"]
        Job["omni-common-job"]
        RReactive["omni-common-redis-reactive"]
    end

    subgraph L1["Layer 1：単一責務の能力統合ライブラリ"]
        Common["omni-common"]
        MyBatis["omni-common-mybatis"]
        Redis["omni-common-redis"]
        OperLog["omni-common-operlog"]
        MqLog["omni-common-mqlog<br/>(任意依存 common-job)"]
        WF["omni-common-workflow"]
    end

    subgraph L2["Layer 2：ドメインサービス統合キット"]
        Svc["omni-common-service<br/>(身元/テナント/DataScope/XSS/内部呼び出し)"]
    end

    subgraph Consumers["Layer 3：4 種類のマイクロサービス利用者"]
        GW["omni-gateway (WebFlux)<br/>common-redis-reactive のみ依存"]
        WFSvc["omni-workflow (8103)<br/>common-workflow を専有"]
        AuthSvc["omni-auth (8100)<br/>common-operlog 導入厳禁"]
        Domain["14 の業務ドメインサービス<br/>common-service + 必要に応じて mqlog/job/operlog"]
    end

    Core --> Common
    Core --> MyBatis
    Core --> Redis
    Core --> OperLog
    Core --> MqLog
    Core --> WF
    Job -.任意依存.-> MqLog

    Core --> Svc
    Common --> Svc
    MyBatis --> Svc
    Redis --> Svc

    RReactive --> GW
    WF --> WFSvc
    MyBatis --> AuthSvc
    Redis --> AuthSvc
    MqLog --> AuthSvc
    Svc --> Domain
    MqLog --> Domain
    Job --> Domain
    OperLog --> Domain
```

> [!WARNING]
> **Maven ビルド順序と依存の鉄則**：バックエンドをビルドする際は、リポジトリルートまたは `omni-backend/` で `./mvnw clean install` を実行し、Maven Reactor により正しい依存トポロジーに従ってまず `omni-common-core` をインストールし、次に残り 9 つの共通ライブラリをインストールしてから業務マイクロサービスをコンパイルします。`omni-gateway` への Servlet／ブロッキング Redis 導入、および業務サービスへの `omni-common-workflow` 導入はいずれも厳禁です。

---

## 6. L6 データ・契約アーキテクチャ：プラットフォーム統一エンベロープと基底エンティティモデル

Common 層経由で接続されるすべてのマイクロサービスは 4 つの共通データ契約を共有し、フロントエンドやサービス間呼び出しがモジュールごとに個別アダプターを書く手間をなくしています。

| 契約種別 | コアクラス／構造 | 強制制約 |
|---|---|---|
| **統一 HTTP レスポンスエンベロープ** | `R<T> { code, message, data, timestamp }` | 全 Controller は `R<T>` を返却；ページングは `R<PageResult<T>>` に固定；フロントエンド型は `src/types/api.ts` のみに定義 |
| **標準監査基底クラス** | `BaseEntity { id, createTime, updateTime, createBy, updateBy, deleted, version }` | 全 `Serializable` クラスで `serialVersionUID` を宣言；日時は `yyyy-MM-dd HH:mm:ss` で統一 |
| **高信頼メッセージ Outbox** | `sys_mq_message`（Liquibase `common/0001-mq-schema.yaml`） | 明示的 `tenant_id`、6 状態 CAS、`producer_trace_id` を全 14 DB で統一スキーマ化 |
| **操作ログペイロード** | `OperLogMessage { eventId, tenantId, module, before, after, diff }` | 永続化前に `OperLogSanitizer` でマスキングし、`eventId` で `omni-base` の冪等消費を保証 |

---

## 7. L7 技術アーキテクチャ：5 大コア SPI 拡張ポイントと導入チェック

新規業務マイクロサービスを Omni-Stack へ追加する際は、インターセプターやフィルターをコピー＆ペーストする必要はなく、次の標準 SPI を実装するだけで基盤能力を自動継承できます。

| 拡張目的 | 実装インターフェース／アノテーション | 自動構成の効果 |
|---|---|---|
| **3 層 XSS 防御** | `XssConfigProvider` SPI を実装（または `omni-common-service` 導入により Auth 参照を共用） | `omni-common` がリクエストフィルター + Jackson デシリアライズ洗浄を自動登録 |
| **マルチテナント自動フィルタ** | `TenantTablePolicy` Bean を宣言し `omni.service.tenant.enabled=true` を有効化 | `ServicePersistenceAutoConfiguration` が `TenantLineInnerInterceptor` を自動適用（`sys_mq_message` は除外） |
| **行レベルデータ権限** | ドメインの `MultiDataPermissionHandler` を宣言し `omni.service.data-scope.enabled=true` を有効化 | ページング件数漏洩を防ぐため `PaginationInnerInterceptor` より前に強制配置 |
| **新規 MQ Broker 対応** | `MessageSender` 戦略インターフェースを実装（`broker_type` でルーティング） | `MqMessageRelayService` のリレーおよびバックオフロジックを一切改変せずに拡張可能 |
| **新規スケジュールジョブ導入** | システムタスクは `@XxlJob` + `@SystemJobMeta` の二重付与；個人タスクは `UserJobHandler` 実装かつ Bean 名を `type_code` に一致 | 起動時に自動走査・登録され、プラットフォームの統一スケジュール管理台へ統合 |

---

## 次に読む記事

各モジュールのソースコードと構成詳細へ進む：
- [omni-common-core](./common-core.jp.md) · [omni-common](./common.jp.md) · [omni-common-service](./common-service.jp.md)
- [omni-common-mybatis](./common-mybatis.jp.md) · [omni-common-redis](./common-redis.jp.md) · [omni-common-redis-reactive](./common-redis-reactive.jp.md)
- [omni-common-operlog](./common-operlog.jp.md) · [omni-common-job](./common-job.jp.md) · [omni-common-mqlog](./common-mqlog.jp.md) · [omni-common-workflow](./common-workflow.jp.md)
