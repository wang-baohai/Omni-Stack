# Omni-Stack

Omni-Stack は Spring Boot 4.0.6、JDK 25、Vue 3 で構築されたエンタープライズ向けマイクロサービス基盤兼フルスタック業務プラットフォームです。バックエンドサービス、フロントエンドコンソール、データベースマイグレーション、モジュール切り出しツール、4 言語 Wiki ドキュメントを単一リポジトリで一元管理しており、完全な業務スタックをそのまま起動して体験することも、プリセットに応じて独立納品可能なプロジェクトを切り出すこともできます。

[简体中文](README.md) · [English](README.en.md) · [한국어](README.kr.md) · [公式 Wiki ドキュメントトップへ](docs/wiki/index.jp.md)

## プラットフォーム概要と中核機能

ローカルのトップページはログイン不要で 4 言語ドキュメントポータルを閲覧できます。ログイン後はクラウドコンソール型ワークスペースへ入り、概要、アプリ一覧、マイ承認、個人タスクの 4 視点で日常業務を整理しつつ、業務操作画面とシステム運用ダッシュボードを明確に分離しています。

![ログイン不要で閲覧できる 4 言語ドキュメントポータル実画面](docs/images/ja-JP/platform-site-home.png)

![クラウドコンソール型個人ワークスペース実画面](docs/images/ja-JP/platform-workspace.png)

プラットフォーム基盤では、マルチテナントデータ分離、ロールベースのメニュー権限、行レベルのデータ範囲制御を標準搭載しています。CAPTCHA ログイン、OAuth2 および PKCE シングルサインオン、デバイスコード認可、外部ソーシャルログイン、セルフ登録、セキュリティ監査、3 層 XSS 防御に対応します。

<!-- omni:modules:workflow -->
承認ワークフローは独立配備される omni-workflow サービスが担い、Flowable 8.0.0 を基盤にビジュアル BPMN モデリング、二重バージョン公開、動的候補解決、複数人合議を提供します。
<!-- omni:modules:end -->

<!-- omni:modules:xxl-job -->
分散ジョブスケジューリングは XXL-JOB 3.3.1 を基盤にシステム保守ジョブと個人セルフジョブの二系統を備え、バックグラウンドのバッチ運用と業務担当者自身によるワークスペース上での定期タスク管理を両立します。
<!-- omni:modules:end -->

<!-- omni:modules:crm -->
顧客関係管理（CRM）はリード追跡、顧客・担当者管理、商談フェーズ推進、受注転換までをカバーし、下流の販売および航空貨物ブッキングに顧客格付けとマスタデータソースを供給します。
<!-- omni:modules:end -->

<!-- omni:modules:srm,procurement,asset -->
サプライチェーンと資産連携は、仕入先登録審査、独立仕入先ポータル、業績評価、購買申請承認、見積比較、購買検収から固定資産台帳登録、貸出移管、除却までの業務を一貫して接続します。
<!-- omni:modules:end -->

<!-- omni:modules:master,inventory,finance,sales,manufacturing,project,hr -->
フルスタック ERP 業務は omni-master マスタデータセンターをハブとして、販売履行、多倉庫・ロケーションおよび移動加重平均評価、BOM/MRP 製造実行、財務総勘定元帳の自動記帳と三点照合、プロジェクト工数・採算管理、人事および三段階給与連携を結びます。サービス間協調は同期ガードレールと Outbox による非同期冪等収束を採用し、データベース横断の分散ロックに伴う結合リスクを回避しています。
<!-- omni:modules:end -->

航空貨物ブッキング領域は、運航キャパシティ（omni-flight、ポート 8115）、商品・運賃（omni-pricing、ポート 8116）、スペース・ブッキング（omni-booking、ポート 8117）の 3 つのマイクロサービスで構成され、外部フォワーダー向けの独立代理店ポータルを備えます。14 日間の動的スケジュール生成とスペースプール初期化、12 段階のブッキング検証と段階運賃リアルタイム試算、5 パネルのスペース承認ボードと無番号割当・分票、4 戦略の混在変更、CBA 積載計画および IATA FBL/4 電文出力、さらにターミナルのオフロード補填と翌日収益繰越までを網羅します。具体的な操作手順は [航空貨物ブッキングチュートリアル](docs/wiki/usage-cargo.jp.md)、エンジン内部とテーブル設計は [航空貨物エンジニアリング事実](docs/cargo-booking.jp.md) を参照してください。

![航空貨物 5 パネルスペース承認ワークベンチ実画面](docs/images/ja-JP/booking-approve-board.png)

非同期通信と運用観測は Transactional Outbox、RocketMQ の冪等消費、デッドレター復旧でメッセージ欠損を防ぎ、必要に応じて Prometheus、Grafana、Tempo、Loki、Alloy、Alertmanager から成る完全な可観測性スタックを有効化できます。プリセット切り出しとコード生成は tools/omni-cli が担い、6 種類のプリセットから独立プロジェクトを出力します。

技術ベースライン：Spring Boot 4.0.6、JDK 25、Spring Cloud 2025.1.1、Spring Cloud Alibaba 2025.1.0.0、Nacos 3.1.1、MyBatis-Plus 3.5.16、RocketMQ 5.3.2、Flowable 8.0.0、XXL-JOB 3.3.1、Vue 3、TypeScript、Vite 8、Element Plus。

## クイックスタート（Docker）

ローカル開発、アプリケーション実行、ドキュメントサイトはいずれも Docker コンテナ内で実行します。プロジェクト名は omni-stack で固定し、デフォルトポートも固定運用とします。

```bash
# 1. ローカル環境変数を準備（docs/docker-deployment.jp.md に従い秘密鍵と Nacos パスワードを設定）
cp .env.example .env

# 2. コア基盤のみを起動（認証、ベース基盤、ゲートウェイ、フロントエンド）
docker compose --profile core up -d

# または全業務スタックを起動（ワークフロー、CRM、サプライチェーン資産、ERP、航空貨物を含む。Docker へ 16 GiB 以上のメモリ割り当てを推奨）
docker compose --profile full up -d
```

全量スタックの起動後、ローカル Docker 上で 25 個の基礎ミドルウェアおよびマイクロサービスコンテナが正常稼働している状態は次のとおりです。

![ローカル Docker 全量スタックのコンテナ稼働実測](docs/images/ja-JP/evidence-docker-compose-ps.png)

- コンソールおよび内蔵ドキュメント入口：`http://localhost:3000`（ログイン不要で 4 言語ドキュメントを閲覧でき、ログイン後はワークスペースへ遷移します）。
- 独立静的ドキュメントサイト：docker compose -f compose.docs.yaml up -d を実行後、`http://localhost:4173` にアクセスします。
- 環境変数、ヘルスチェック、プリセット比較の詳細は [Docker デプロイガイド](docs/docker-deployment.jp.md) と [プリセット概要と判断基準](docs/wiki/presets-overview.jp.md) を参照してください。

## プロジェクトディレクトリ構成

| ディレクトリ | 役割の説明 |
|---|---|
| omni-backend/ | 18 個の業務マイクロサービス、統合マイグレータ、10 個の共有ライブラリを束ねる Maven マルチモジュールバックエンド。 |
| omni-frontend/ | 公開ドキュメントポータル、クラウドコンソールワークスペース、仕入先ポータル、代理店ポータルを担う Vue 3 + TypeScript 単一アプリ。 |
| database/ と scripts/sql/seed/ | Liquibase の増分データベースマイグレーション、正式シードデータ、整合性検証アサーション。 |
| scaffold/ と tools/omni-cli/ | モジュール依存カタログ、6 種のプリセット定義、およびプロジェクト切り出し・コード生成 CLI ツール。 |
| docker/ と compose*.yaml | アプリケーション、ビルドツール、ドキュメントサイト用のコンテナイメージ定義とローカル構成ファイル。 |
| observability/ | 任意のメトリクス収集、分散トレーシング、ログ集約、アラートルール設定。 |
| docs/ | エンジニアリング事実文書、設計ベースライン、4 言語 VitePress Wiki、[ソースコード入口索引](docs/reference/source-map.jp.md)。 |
| AGENTS.md と ai/ | プロジェクト協働規約と共有 AI スキル・プロンプト・ツールアダプター。詳細は [AI ツールガイド](ai/README.jp.md) を参照。 |
| .github/workflows/ | バックエンド、フロントエンド、スキャフォールド、ドキュメントサイトをコンテナベースで検証する CI 品質ゲート定義。 |

### バックエンドマイクロサービスの構成

- プラットフォーム基盤：omni-gateway が統一ルーティングとセキュリティ境界を担い、omni-auth が認証認可と監査、omni-base が辞書・ジョブ・ログ・ワークスペース集約、omni-db-migrator が統合マイグレーションと初期化を担当し、10 個の共有ライブラリが支えます。
<!-- omni:modules:workflow -->
- ワークフローエンジン：omni-workflow がビジュアル BPMN モデリング、二重バージョン公開、動的候補解決、複数人合議を提供します。
<!-- omni:modules:end -->
<!-- omni:modules:crm -->
- 顧客・営業パイプライン：omni-crm がリード、顧客、担当者、商談、フォロー活動を管理します。
<!-- omni:modules:end -->
<!-- omni:modules:srm,procurement,asset -->
- サプライチェーンと資産：omni-srm が仕入先管理と仕入先ポータル、omni-procurement が購買全工程、omni-asset が固定資産台帳と除却を担います。
<!-- omni:modules:end -->
<!-- omni:modules:master,inventory,finance,sales,manufacturing,project,hr -->
- フルスタック ERP コアドメイン：omni-master マスタデータハブを中心に、omni-sales、omni-inventory、omni-manufacturing、omni-finance、omni-project、omni-hr の 6 つの業務サービスが連携します。
<!-- omni:modules:end -->
- 航空貨物ブッキング領域：omni-flight（ポート 8115、空港・路線・動的スケジュール）、omni-pricing（ポート 8116、商品ポリシー・段階運賃・票証番号帯）、omni-booking（ポート 8117、スペースプール・ブッキング検証・承認分票・変更・CBA 電文・オフロード補填・代理店ポータル）の 3 サービスが協働します。

### プリセット構成と完全ドキュメント

リポジトリには 6 種のプリセットを備えています。core は最小の基盤のみ、workflow は承認ワークフローを追加、crm は営業パイプラインを追加、supply-chain はマスタデータとサプライチェーン・資産を網羅、full は主要な協働ドメインを統合、erp-full は 7 大 ERP 業務ドメインすべてを有効化します。いずれも tools/omni-cli で独立プロジェクトへ切り出せます。

<!-- omni:preset-table:start -->
`core` · `crm` · `erp-full` · `full` · `supply-chain` · `workflow`

[Wiki 全体：紹介、画像付き操作、起動、開発](docs/wiki/index.jp.md)
<!-- omni:preset-table:end -->

[Apache License 2.0](LICENSE) · © Wang Baohai
