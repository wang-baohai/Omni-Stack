# Omni-Stack

Spring Boot 4 + Vue 3 を基盤とするエンタープライズ向けマイクロサービス基盤兼フルスタック ERP プラットフォームです。マルチテナント分離、RBAC とデータ範囲制御、クラウドコンソール型ワークスペース、統合業務ドメイン、プリセット別の切り出し機能を備えます。ソースコード、技術的事実、4 言語の画像付き Wiki、AI 協働ルールを同一リポジトリで管理します。

[简体中文](README.md) · [English](README.en.md) · [한국어](README.kr.md)

## 主な機能と特長

- **公開ホームからの Wiki 閲覧とクラウドコンソール型ワークスペース**：ログイン不要で 4 言語 Wiki を閲覧可能。個人ワークスペースは 4 ビュー情報設計（アクション重視の概要、ドメイン別アプリ一覧とグローバルドロワー、遅延マウントの承認・個人タスク）、業務シグナルカード上限 4 枚の統制、運用ダッシュボードとの分離を実現します。
- **マルチテナントとセキュリティ基盤**：テナント分離、機能権限、行レベルのデータ範囲。CAPTCHA ログイン、OAuth2/PKCE、デバイス認可、GitHub/Gitee ソーシャルログイン、セルフ登録、セキュリティ監査、3 層 XSS 防御に対応します。
<!-- omni:modules:workflow -->
- **独立ワークフローエンジン**：Flowable 8.0.0 ベースの `omni-workflow` で BPMN モデリング、二重バージョン公開、動的候補解決、承認、複数人合議を扱います。
<!-- omni:modules:end -->
<!-- omni:modules:xxl-job -->
- **二系統の分散ジョブスケジューリング**：XXL-JOB 3.3.1 によりシステム保守ジョブと個人タスクを統一管理します。
<!-- omni:modules:end -->
<!-- omni:modules:crm -->
- **CRM 営業パイプライン**：リード、顧客、担当者、商談推進、受注、フォロー活動をカバーします。
<!-- omni:modules:end -->
<!-- omni:modules:srm,procurement,asset -->
- **SRM → 調達 → 資産連携**：仕入先登録と独立ポータル、評価・リスク監視、購買申請承認、RFQ 見積比較、発注・検収から固定資産台帳、貸出・移管・除却までを一貫管理します。
<!-- omni:modules:end -->
<!-- omni:modules:master,inventory,finance,sales,manufacturing,project,hr -->
- **フルスタック 7 大 ERP コアドメインと業財連携**：`omni-master`（Hub-and-Spoke マスタデータ基盤）を軸に **販売（Sales）、在庫（Inventory）、製造（Manufacturing）、財務会計（Finance）、プロジェクト（Project）、人事（HR）** を連携。DB 横断 XA ロックを使わず「同期ガードレール + Outbox 非同期冪等収束」で O2C・P2P・M2I・R2R の閉ループ（移動加重平均評価、伝票駆動の自動仕訳、3 点照合、月次締め）を実現します。
<!-- omni:modules:end -->
- **信頼性と可観測性**：Transactional Outbox、RocketMQ の冪等消費とデッドレター復旧。Prometheus、Grafana、Tempo、Loki、Alloy、Alertmanager による可観測性スタックを任意で導入できます。
- **モジュラー雛形と AI Harness**：`tools/omni-cli` が 6 種のプリセットから独立プロジェクトを切り出し、サービスや CRUD を生成します。`AGENTS.md`・`docs/`・`ai/` に簡潔な技術的事実、共有 AI スキル、コンテナ検証手順を集約します。

> **技術基盤**：Spring Boot 4.0.6 · JDK 25 · Spring Cloud 2025.1.1 · Spring Cloud Alibaba 2025.1.0.0 · Nacos 3.1.1 · MyBatis-Plus 3.5.16 · RocketMQ 5.3.2 · Flowable 8.0.0 · XXL-JOB 3.3.1 · Vue 3 · TypeScript · Vite 8 · Element Plus。

## クイックスタート（Docker）

ローカルのアプリケーション、ミドルウェア、ドキュメントサイトはすべて Docker 上で実行します（標準プロジェクト名 `omni-stack`、デフォルトポート固定）：

```bash
# 1. ローカル環境変数を準備（docs/docker-deployment.jp.md に従い秘密情報と Nacos パスワードを設定）
cp .env.example .env

# 2. 軽量なコア基盤を起動（認証、基盤、ゲートウェイ、フロントエンドのみ）
docker compose --profile core up -d

# またはリポジトリ全体を起動（ワークフロー、CRM、サプライチェーン、資産、7 大 ERP サービスを含む。Docker へ 16 GiB 以上のメモリ割り当てを推奨）
docker compose --profile full up -d
```

- **メイン入口**：`http://localhost:3000`（トップからログイン不要で 4 言語 Wiki を閲覧でき、ログイン後に個人ワークスペースへ進めます）。
- **独立ドキュメントサイト**：`docker compose -f compose.docs.yaml up -d` を実行し、`http://localhost:4173` にアクセスします。
- 詳細なデプロイ設定、ヘルスチェック、プリセット選定は [Docker デプロイガイド](docs/docker-deployment.jp.md) と [プリセット概要](docs/wiki/presets-overview.jp.md) を参照してください。

## プロジェクト構成

| パス | 役割と参照先 |
|---|---|
| `omni-backend/` | Maven マルチモジュール構成のバックエンド。`omni-backend/pom.xml` が全マイクロサービスと 10 個の `omni-common-*` 共通ライブラリを統合します。 |
| `omni-frontend/` | 公開 Wiki ポータル、クラウドコンソール型ワークスペース、仕入先ポータル、業務管理画面を担う Vue 3 + TypeScript アプリ。 |
| `database/` · `scripts/sql/seed/` | Liquibase マイグレーションは `database/changelog/`、正式シードと検証ルールは `database/seed/manifest.yaml` に登録します。 |
| `scaffold/` · `tools/omni-cli/` | `scaffold/catalog/modules.yaml` がモジュール依存を、`scaffold/presets/` が 6 種のプリセットを定義し、CLI が独立プロジェクト・サービス・CRUD を生成します。 |
| `docker/` · `compose*.yaml` | Dockerfile は `docker/` に配置。`compose.yaml` は `infra` / `apps` / `observability` を統合し、`compose.docs.yaml` は Wiki サイト、`compose.tools.yaml` はビルド・検証ツールを提供します。 |
| `observability/` | オプションのメトリクス、トレース、ログ収集、ダッシュボード、アラート設定。 |
| `docs/` | 技術リファレンス、設計仕様、4 言語 VitePress Wiki、[ソースコード索引](docs/reference/source-map.jp.md)。 |
| `AGENTS.md` · `ai/` | プロジェクト実行ルールと共有 AI 資産の正本（Skill・Prompt・Knowledge・アダプター。詳細は [AI ツールガイド](ai/README.jp.md)）。 |
| `.github/workflows/` | GitHub Actions 品質ゲート `quality.yml`（バックエンド、フロントエンド、CLI 契約、ドキュメント品質、サイトビルドをコンテナで実行）。ワークフローファイルの存在は、GitHub 上で実行・成功したことを意味しません。 |

### バックエンドサービスとモジュール

- **プラットフォーム基盤**：`omni-gateway`（統一入口・ルーティング）、`omni-auth`（認証認可・セキュリティ監査）、`omni-base`（辞書・ジョブ・ログ・ワークスペース集約）、`omni-db-migrator`（統合マイグレーション・シード初期化）、および 10 個の `omni-common-*` 共通ライブラリ。
<!-- omni:modules:workflow -->
- **ワークフローエンジン**：`omni-workflow`（BPMN モデリング、公開、候補解決、承認、合議）。
<!-- omni:modules:end -->
<!-- omni:modules:crm -->
- **顧客・営業パイプライン**：`omni-crm`（リード、顧客、担当者、商談、フォロー活動）。
<!-- omni:modules:end -->
<!-- omni:modules:srm,procurement,asset -->
- **サプライチェーンと資産**：`omni-srm`（仕入先と独立ポータル）、`omni-procurement`（調達全般）、`omni-asset`（固定資産台帳と除却）。
<!-- omni:modules:end -->
<!-- omni:modules:master,inventory,finance,sales,manufacturing,project,hr -->
- **フルスタック ERP コアドメイン**：`omni-master`（マスタデータハブ）、`omni-sales`（見積・受注・出荷）、`omni-inventory`（多倉庫ロケーションと移動加重平均評価）、`omni-manufacturing`（BOM/MRP と製造指図原価）、`omni-finance`（総勘定元帳仕訳、3 点照合、資金・税務、月次締め）、`omni-project`（案件・工数・採算管理）、`omni-hr`（人事台帳、勤怠、給与連携）。
<!-- omni:modules:end -->

### プリセット構成と Wiki 全体

> `core`（最小コア基盤）· `workflow`（コア + 承認）· `crm`（コア + 営業パイプライン）· `supply-chain`（コア + 承認 + マスタ/SRM/調達/資産）· `full`（コア + ワークフロー + CRM + サプライチェーン・資産・マスタ）· `erp-full`（7 大 ERP 業務ドメインを網羅するフルスタック構成、`tools/omni-cli` で独立プロジェクト生成に対応）。

<!-- omni:preset-table:start -->
`core` · `crm` · `erp-full` · `full` · `supply-chain` · `workflow`

[Wiki 全体：紹介、画像付き操作、起動、開発](docs/wiki/index.jp.md)
<!-- omni:preset-table:end -->

[Apache License 2.0](LICENSE) · © Wang Baohai
