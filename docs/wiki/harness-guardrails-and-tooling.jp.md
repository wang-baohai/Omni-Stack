# エンジニアリングガードレールと Agent ツールチェーン実践

本稿は、Omni-Stack を初めて導入する開発者および AI コーディングエージェント運用者向けに、「**クローン後 5 分ですべてのガードレールとツールチェーンを接続する手順**」と「**ガードレールに遮断された際の標準対処法**」をまとめた実践ガイドです。全体境界は [Omni-Stack の実際の Harness](harness-omni-stack-practice.jp.md)、設計判断は `docs/adr/0007-ai-harness-guardrails-and-agent-tooling.md` を参照してください。

## エンドツーエンド閉ループ全体像

初回クローンからコミット、単一版コンテナ納品まで、Omni-Stack は 6 つの機械的ステージで AI 開発ループを接続します。

```mermaid
flowchart LR
    S1["1. ローカル接続<br/>omni hooks + bootstrap"] --> S2["2. 文脈とツール<br/>階層 AGENTS + MCP 7 ツール"]
    S2 --> S3["3. 実装と生成<br/>6 垂直スキル + マルチドメイン CRUD"]
    S3 --> S4["4. 左シフト検証<br/>verify --changed + pre-commit"]
    S4 --> S5["5. ハードゲートと評価<br/>ArchUnit/SpotBugs + OpenAPI + Eval"]
    S5 -->|"いずれかが失敗"| S3
    S5 -->|"全ゲート通過"| S6["6. 単一版納品<br/>Docker その場置換 + 四言語 Wiki"]
```

## 5 分で完了する初回セットアップ手順

ビルド、テスト、文書ゲートはすべてローカル Docker ツールコンテナ（`compose.tools.yaml`）内で実行し、ホスト上で Spring Boot・Vite・VitePress を直接起動しません。

### 手順 1：版管理された Git フックを導入する

リポジトリ標準の `.githooks/pre-commit` と `.githooks/commit-msg` を有効化し、コミット前に機密情報・JWT・シード摘要のずれを自動遮断します。

```bash
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- hooks install
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- hooks check
```

### 手順 2：利用中の AI 開発ツールへ一括派生する

`ai/` を唯一の規範ソースとして、`bootstrap.mjs` で Codex・Qoder・Claude Code・Cursor・GitHub Copilot 向けの入口を派生します。SHA-256 保護により手動変更がある場合は上書きを拒否します。

```bash
# 派生予定のエントリを確認（codex / qoder / claude / cursor / copilot / all に対応）
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node /workspace/ai/adapters/bootstrap.mjs --tool=all --check

# 派生ファイルを適用
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node /workspace/ai/adapters/bootstrap.mjs --tool=all --apply
```

- ルート [AGENTS.md](../../AGENTS.md) は共通ルールとコマンドに絞り込み、`omni-backend/`、`omni-frontend/`、`database/`、`tools/omni-cli/` および主要サービス配下の局所 `AGENTS.md` を必要時に読み込みます。
- 6 つの高頻度垂直スキル（権限追加、Liquibase 移行、MQ Outbox、DataScope、CRUD 生成、Docker 障害解析）は `ai/skills/` に配置され、[ai/README.md](../../ai/README.jp.md) に索引があります。

### 手順 3：プロジェクト MCP Server（読み取り専用 7 ツール）を接続する

公開テンプレート `ai/mcp/omni-mcp.template.json` を参考に、MCP 対応クライアントへ `tools/omni-mcp/server.mjs`（外部依存ゼロの stdio JSON-RPC 2.0、パス越境遮断・機密マスク内蔵）を登録します。

| MCP ツール名 | 用途 | 参照する事実源 |
|---|---|---|
| `omni_catalog_query` | モジュール構成、依存、ポート、MQ、プリセットを照会 | `scaffold/catalog/modules.yaml` |
| `omni_verify_changed` | `git diff` から最小の差分検証計画を算出（dry-run） | `tools/omni-cli` `verify` |
| `omni_fact_drift_check` | モジュール数、Prometheus 対象、事実文書のドリフトを検査 | `fact-drift-check.mjs` |
| `omni_contract_diff` | OpenAPI 3.0 契約と生成フロントエンド型の差分を検査 | `contracts/openapi/` |
| `omni_seed_manifest` | DB シードの LF SHA-256 と移行ベースラインを取得 | `database/seed/manifest.yaml` |
| `omni_docker_inspect` | `omni-stack` コンテナの健全性と単一版イメージ ID を読み取り照会 | ローカル Docker Engine |
| `omni_observability_query` | Prometheus 18 サービスのスクレイプ対象と管理ポートを照会 | `observability/prometheus/prometheus.yml` |

### 手順 4：日常変更後の検証ループを実行する

コードや文書を変更したら、「最小差分 → 契約 → 回帰評価」の順で検証します。

```bash
# 1. git diff に応じた最小検査セットを自動実行（--dry-run で事前確認可能）
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- verify --changed

# 2. 17 Servlet サービス（1,205 エンドポイント）の OpenAPI 3.0 契約と型整合を検証
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- contract check --json

# 3. 8 タスク決定論的 AI Harness Eval（負例トラップ含む）を実行
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node /workspace/tools/omni-eval/run-eval.mjs --mode=golden
```

`omni-common-service` 系の任意業務ドメイン（`procurement`、`crm`、`inventory` など）で標準 CRUD を生成する場合は、`omni generate crud --spec <spec.yaml> --check` で事前確認した後に `--apply` を実行します。

## ガードレール遮断・早見表

以下のルールはすべてコンパイル・テスト・コミット時に機械的に強制されます。テスト削除やアサーション緩和、プラグイン無効化による回避は禁止です。

| ゲート | 代表的な失敗サイン | ルール定義元 | 標準的な修正方法 |
|---|---|---|---|
| ArchUnit 1.5.1 | `@Autowired` フィールド注入、コントローラが `R<T>` を返さない、書き込み API に `@PreAuthorize` 欠落、`serialVersionUID` 欠落 | `omni-common-archunit`（全 18 サービス `ArchitectureGuardTest`） | `@RequiredArgsConstructor` + `private final` コンストラクタ注入に変更し、`R<T>` ラップ、`resource:action` 権限注釈、`serialVersionUID = 1L` を付与 |
| ArchUnit Redis／ドメイン分離 | WebFlux ゲートウェイへのブロッキング Redis 混入、workflow 以外での Flowable 依存、`omni-auth` での `@OperLog` 利用 | `OmniArchitectureRules.java` | ゲートウェイは `omni-common-redis-reactive` のみ使用、承認連携は MQ または内部 API を経由し、認証監査はログイン監査系に統一 |
| Checkstyle 14.6.0 | ワイルドカード import（`import ...*`）、`System.out`／`printStackTrace`、`[module]` 接頭辞なしの裸 `TODO` | `omni-backend/config/checkstyle/checkstyle.xml` | 明示 import に展開（コントローラ注釈パッケージのみ例外）、`@Slf4j` を使用、`// TODO: [module] 説明` 形式へ統一 |
| SpotBugs 4.10.5 | `NP_NULL_ON_SOME_PATH`、`DMI_RANDOM_USED_ONLY_ONCE`、`DM_BOXED_PRIMITIVE_FOR_PARSING`、動的 SQL 実行 | `omni-backend/config/spotbugs/spotbugs-exclude.xml` | 明示的 null チェックと例外送出、`SecureRandom` の `private static final` 化、`Long.parseLong` 利用、パラメータ化 SQL または厳格なホワイトリスト検証 |
| フロントエンド ESLint 警告ゼロ | `--max-warnings 0` での警告、セミコロン、型エラー | `omni-frontend/eslint.config.mjs`、`lint-baseline.mjs` | 全エラーと警告を直接修正し、生成 `.d.ts` もセミコロン無し（`semi: never`）を維持 |
| 事実ドリフトゲート | `fact-drift-check` がモジュール数・管理ポート・Prometheus 対象・親 POM 版のずれを報告 | `tools/omni-cli/scripts/fact-drift-check.mjs` | [アーキテクチャとエンジニアリング事実](../architecture.jp.md)、[可観測性と監視](../observability.jp.md)、`prometheus.yml`、親 `pom.xml` の単一版権威を同期更新 |
| OpenAPI 契約検査 | `omni contract check` がスナップショット失効またはフロント API パスのずれを検出 | `contracts/openapi/manifest.yaml` | `omni contract export` と `omni contract gen-types` で再生成し、フロント側呼び出しを修正。本番は `omni.openapi.enabled=false` を維持 |
| Git フック／機密スキャン | `pre-commit` が終了コード 1、`secret-scan` が JWT・秘密鍵・認証情報パターンを検出 | `.githooks/pre-commit`、`secret-scan.mjs` | 実機密を削除して `.env` 注入へ切り替え、テストには無害なダミー値を使用。`--no-verify` 回避は禁止 |
| 文書・四言語ゲート | `docs-quality` または `docs-review-queue` がソース SHA-256 変更や未審査翻訳を検出 | `docs/docs-manifest.yaml`、`ADR-0005` | `en-US`・`ja-JP`・`ko-KR` 訳文を更新し、5 観点レビュー JSON と manifest を更新後に `docs-review-queue.mjs --generate` を実行 |

## 次のステップ

- 全体境界を確認する：[Omni-Stack の実際の Harness](harness-omni-stack-practice.jp.md)
- 事実の鮮度管理と失効仕組みを知る：[事実の維持と失効](harness-fact-maintenance.jp.md)
- 二次開発の通し手順を試す：[二次開発の小さなタスク](harness-secondary-development.jp.md)
