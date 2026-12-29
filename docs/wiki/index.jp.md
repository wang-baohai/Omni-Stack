# Omni-Stack プロジェクトドキュメント

Omni-Stack 公式 Wiki へようこそ。サイト全体は**導入体験からアーキテクチャ深掘りへ**自然に読み進められる **14 個のトップレベルメニュー**で構成されています。まずは唯一の「プロジェクト紹介」で概要・プリセット選定・Docker 起動を把握し、そのまま「機能別ビジュアルチュートリアル」で各機能の意義・用途・解決課題を実画面スクリーンショットで確認したうえで、基盤から業務領域へと並ぶ **12 大特集**を段階的に掘り下げられます。

[简体中文](index.md) · [English](index.en.md) · [한국어](index.kr.md) · [プロジェクト概要（README）](../../README.jp.md)

![クラウドコンソールワークスペース概要と業務アプリカタログ](../images/ja-JP/platform-workspace.png)

## 役割別の最短ルート

| 目的 | 推奨ルート |
|---|---|
| 初回体験とローカル起動 | [プロジェクト概要（README）](../../README.jp.md) -> [プリセット概要](presets-overview.jp.md) -> [Docker デプロイガイド](../docker-deployment.jp.md) |
| 業務コンサルタント・画面操作確認 | [基盤とワークスペース](usage-platform.jp.md) -> [CRM](usage-crm.jp.md) / [SRM ポータル](usage-srm.jp.md) / [購買](usage-procurement.jp.md) / [固定資産](usage-asset.jp.md) -> [航空貨物チュートリアル（5 編）](usage-cargo.jp.md) -> [ERP 操作チュートリアル（7 編）](usage-master.jp.md) |
| アーキテクト・基盤開発者 | [マスタデータ特集](mdm-why-hub-and-spoke.jp.md) -> [認証・認可とコンソール](authentication-principles.jp.md) -> [マルチテナント](tenancy-principles.jp.md) -> [承認ワークフロー](workflow-principles.jp.md) -> [高信頼非同期メッセージ](mq-principles.jp.md) -> [分散スケジュールジョブ](distributed-jobs-principles.jp.md) -> [統合ログ](logging-principles.jp.md) -> [可観測性](observability-principles.jp.md) -> [Common 共通能力](common-core.jp.md) |
| AI エンジニアリング・業種別深掘り | [Harness・AI と技術事実](harness-what-and-why.jp.md) -> [システムアーキテクチャ](../architecture.jp.md) -> [ERP 総合特集](erp-fundamentals-basics.jp.md) -> [航空貨物特集](cargo-fundamentals-basics.jp.md) |

> チュートリアル内の画面スクリーンショットや伝票番号は実際の Docker 実行環境から取得したサンプルです。実環境の数値や番号はお使いの環境に従います。

## 全 14 トップレベルメニュー構成

| # | トップメニュー | 入口リンク | 主な対象範囲 |
|---:|---|---|---|
| 1 | プロジェクト紹介 | [README](../../README.jp.md) · [プリセット概要](presets-overview.jp.md) · [Docker 構築](../docker-deployment.jp.md) | 唯一の導入メニュー：プラットフォーム像、6 プリセット比較、ローカル Docker 起動 |
| 2 | 機能別ビジュアルチュートリアル | [基盤とワークスペース](usage-platform.jp.md) · [航空貨物](usage-cargo.jp.md) · [マスタと ERP](usage-master.jp.md) | プロジェクト紹介の直後に配置：基礎概念と実画面で「なぜ必要か・何をするか・何を解決するか」を解説 |
| 3 | 特集 1：マスタデータ特集 | [ハブ＆スポーク MDM](mdm-why-hub-and-spoke.jp.md) | 取引先・SKU・法人・参照データ統治、3 層権限境界、Outbox+Inbox 収束と劣化保護 |
| 4 | 特集 2：認証・認可とコンソール | [認証・認可入門](authentication-principles.jp.md) · [4 視点ワークスペース IA](workspace-ia-evolution.jp.md) | OAuth2/PKCE/SSO/ソーシャル/ポータル認証とクラウドコンソール IA・RBAC 統治 |
| 5 | 特集 3：マルチテナントとデータ分離 | [マルチテナント入門](tenancy-principles.jp.md) | 共有 DB テナント、`TenantLine` 制御、行レベルデータ範囲と非同期・ジョブ境界 |
| 6 | 特集 4：承認ワークフロー特集 | [ワークフロー入門](workflow-principles.jp.md) | Flowable 実行機構、二版公開、候補者解決、複数人合議と非同期結果反映 |
| 7 | 特集 5：高信頼非同期メッセージ特集 | [高信頼非同期メッセージ入門](mq-principles.jp.md) | Transactional Outbox、RocketMQ リレー、指数バックオフ、冪等消費と DLQ 復旧 |
| 8 | 特集 6：分散スケジュールジョブ特集 | [分散ジョブ入門](distributed-jobs-principles.jp.md) | XXL-JOB 構造、システム／個人二軌構成、障害復旧とタスク拡張 |
| 9 | 特集 7：統合ログ特集 | [3 種のログの区別](logging-principles.jp.md) | 実行ログ・操作ログ・セキュリティ監査の 3 系統統治、ECS 収集パイプラインとマスキング |
| 10 | 特集 8：可観測性特集 | [可観測性入門](observability-principles.jp.md) | メトリクス／トレース／ログの 3 本柱、W3C 連携、10 ボード、アラートと SLO |
| 11 | 特集 9：Common 共通能力特集 | [common-core 契約と SPI](common-core.jp.md) | 10 個の共通基盤ライブラリ階層、Servlet 対 WebFlux 境界と自動構成 SPI |
| 12 | 特集 10：Harness・AI と技術事実 | [Harness エンジニアリング](harness-what-and-why.jp.md) · [システムアーキテクチャ](../architecture.jp.md) · [API 契約](../api-contract.jp.md) | Harness・AI 協業、スキャフォールド拡張、全プラットフォームおよび業務ドメインの技術事実 |
| 13 | 特集 11：ERP 総合特集 | [ERP 基礎入門](erp-fundamentals-basics.jp.md) · [ERP 全景マップ](erp-architecture-panorama.jp.md) | 4 フロー基礎から販売・在庫・製造・財務・プロジェクト・人事の業財統合メカニズムまで |
| 14 | 特集 12：航空貨物特集 | [航空貨物基礎入門](cargo-fundamentals-basics.jp.md) · [3 サービスと運賃算出](cargo-architecture-three-services.jp.md) | 動的スケジュール、12 段階検証と運賃エンジン v2、5 パネル承認と 120% 分票、CBA FBL/4 と拉貨 |

## リポジトリディレクトリ構成

| ディレクトリ | 役割 | 参照タイミング |
|---|---|---|
| omni-backend/ | Spring Boot マイクロサービス群と 10 個の共通ライブラリ | バックエンド実装、認証、テナント、ワークフローと業務ドメイン確認時 |
| omni-frontend/ | Vue 3 単一アプリ（ポータル、ワークスペース、各業務画面） | 画面コンポーネント、ルート権限、IA とフロントエンドテスト確認時 |
| scaffold/ | モジュール依存関係と 6 プリセットの単一ソース | プリセット選定・切り出しと依存監査時 |
| database/ | Liquibase 増分マイグレーションとシード検証マニフェスト | DB スキーマ・公式シード・移行履歴確認時 |
| docker/ と compose*.yaml | アプリ・ビルドツール・ドキュメントのコンテナ構成 | ローカル起動、イメージ構築、運用切り分け時 |
| docs/ | 技術事実文書、設計基準、4 言語 Wiki と品質ゲート | 契約確認、チュートリアル閲覧、多言語同期確認時 |
| ai/ | 共通 AI アセット正本とツールアダプタ | スキル・プロンプト・知識ワークフロー保守時 |
| tools/ | `omni-cli` 切り出しツールとドキュメント品質検証スクリプト | 独立プリセット生成や品質ゲート実行時 |
| observability/ | メトリクス・トレース・ログ収集・アラート設定 | ローカル可観測性スタック調整時 |
| scripts/ | 公式 SQL シード、画面収集フィクスチャと運用スクリプト | デモデータ投入や検証フィクスチャ実行時 |

## リポジトリ運用基準

- 単一ソース：[GitHub](https://github.com/wang-baohai/Omni-Stack) を主リモートとし、[Gitee](https://gitee.com/wang-baohai/Omni-Stack) と同期しています。Wiki はすべて `docs/` から直接投影されます。
- 4 言語管理：中国語を正本とし、英・日・韓のレビュー状態は [docs-manifest.yaml](../docs-manifest.yaml) で一元管理しています。
- 正確な契約確認：システム境界や API 契約は [システムアーキテクチャ](../architecture.jp.md)・[コアフロー](../core-flows.jp.md)・[API 契約](../api-contract.jp.md) を参照してください。
