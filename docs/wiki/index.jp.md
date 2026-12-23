# Omni-Stack プロジェクトドキュメント

Omni-Stack 公式 Wiki へようこそ。ドキュメントは **5 つのチャンネル** で構成されています：**クイックスタート**（位置づけ・プリセット・Docker 構築）→ **使用チュートリアル**（全 12 篇の実画面ガイド）→ **アーキテクチャ**（ERP 業財連携・MDM・ワークスペース IA・基盤原理）→ **二次開発**（Harness 手法とスキャフォールド拡張）→ **技術リファレンス**（境界・契約・ドメイン仕様）。

[简体中文](index.md) · [English](index.en.md) · [한국어](index.kr.md) · [プロジェクト概要と特長](../../README.jp.md)

## 役割別クイックパス

| 目的 | おすすめの読み順 |
|---|---|
| **初回体験・ローカル起動** | [プロジェクト概要](../../README.jp.md) → [プリセット概要](presets-overview.jp.md) → [プリセット選定ガイド](../preset-quick-selection.jp.md) → [Docker デプロイガイド](../docker-deployment.jp.md) |
| **業務コンサル・製品体験** | [基盤とワークスペース](usage-platform.jp.md) → [CRM](usage-crm.jp.md) / [SRM ポータル](usage-srm.jp.md) / [調達](usage-procurement.jp.md) / [資産](usage-asset.jp.md) → [マスタ](usage-master.jp.md) → [販売](usage-sales.jp.md) → [在庫](usage-inventory.jp.md) → [製造](usage-manufacturing.jp.md) → [財務月次締め](usage-finance.jp.md) → [プロジェクト管理](usage-project.jp.md) / [人事](usage-hr.jp.md) |
| **アーキテクト・技術評価** | [ERP 業財パノラマ](erp-architecture-panorama.jp.md) → [マスタデータ統制 MDM](mdm-why-hub-and-spoke.jp.md) → [ワークスペース IA](workspace-ia-evolution.jp.md) → [認証認可](authentication-principles.jp.md) / [マルチテナント](tenancy-principles.jp.md) / [ワークフロー](workflow-principles.jp.md) |
| **開発者・AI 協働の二次開発** | [Harness とは](harness-what-and-why.jp.md) → [二次開発の実践フロー](harness-secondary-development.jp.md) → [スキャフォールド拡張](../guides/scaffold-development.jp.md) → [システムアーキテクチャ](../architecture.jp.md) & [API 契約](../api-contract.jp.md) |

> チュートリアル内のスクリーンショットや伝票番号は実際のコンテナ検証から採取した例です。実行結果は手元の環境で返される ID を基準にしてください。

## 5 チャンネル・章立てマップ

| チャンネル | 主な入口 | 収録内容 |
|---|---|---|
| **1. クイックスタート** | [概要](../../README.jp.md) · [プリセットと Docker](presets-overview.jp.md) | 技術基盤、6 種プリセット（`core`〜`erp-full`）比較、[依存マトリクス](../preset-dependency-matrix.jp.md)、[Docker デプロイ](../docker-deployment.jp.md) |
| **2. 使用チュートリアル** | [機能別ビジュアルチュートリアル](usage-platform.jp.md) | 4 グループ（基盤 / CRM・調達資産 / ERP コア業財 / 案件・人事）に分けた全 12 篇の実画面チュートリアル |
| **3. アーキテクチャ（業務）** | [ERP 業財連携](erp-architecture-panorama.jp.md) · [MDM](mdm-why-hub-and-spoke.jp.md) · [ワークスペース IA](workspace-ia-evolution.jp.md) | 非 XA 業財閉ループ、移動加重平均原価、自動仕訳・月次締め、Hub-and-Spoke マスタ同期、4 ビュー IA と 4 カード統制 |
| **3. アーキテクチャ（基盤）** | [認証認可](authentication-principles.jp.md) · [マルチテナント](tenancy-principles.jp.md) · [ワークフロー](workflow-principles.jp.md) · [MQ](mq-principles.jp.md) · [分散ジョブ](distributed-jobs-principles.jp.md) · [ログ](logging-principles.jp.md) · [可観測性](observability-principles.jp.md) · [Common 基盤](common-core.jp.md) | 原理からフレームワーク実装・障害調査まで、セキュリティ、分離、Flowable、Outbox、XXL-JOB、ログ、可観測性、10 共通ライブラリを解説 |
| **4. 二次開発** | [Harness と二次開発](harness-what-and-why.jp.md) | Harness の設計思想と実践、小タスクによる二次開発演習、[サービス・CRUD 生成](../guides/scaffold-development.jp.md)、AI 協働ルール |
| **5. 技術リファレンス** | [基盤事実](../architecture.jp.md) · [業務ドメイン事実](../crm.jp.md) | 参照用の正規仕様：システム境界、API 契約、前後端規約、可観測性基準、CRM/SRM/調達/資産および 7 大 ERP サービス事実 |

## リポジトリ構成と役割

| ディレクトリ | 担当内容 | いつ参照するか |
|---|---|---|
| `omni-backend/` | Spring Boot マイクロサービスと 10 個の `omni-common-*` 共通ライブラリ | バックエンド実装、認証、テナント、ワークフロー、フルスタック ERP 業務の確認 |
| `omni-frontend/` | Vue 3 単一アプリ（公開 Wiki、ワークスペース、管理画面、仕入先ポータル） | 画面、ルーティング、権限、ワークスペース IA、フロントテストの確認 |
| `scaffold/` | モジュールカタログと 6 種プリセットの単一事実源 | プリセット選定・切り出し、モジュール依存閉包の確認 |
| `database/` | Liquibase マイグレーションとシード検証マニフェスト | スキーマ、正式シード、移行状態の確認 |
| `docker/` · `compose*.yaml` | アプリ・ツール・ドキュメントのイメージ定義とローカル構成 | ローカル起動、コンテナビルド、デプロイ調査 |
| `docs/` | 技術事実、設計基準、4 言語 Wiki、ドキュメント品質スクリプト | 契約確認、チュートリアル閲覧、多言語公開状況の確認 |
| `ai/` | 共有 AI 資産の正本とツール用アダプター | Skill / Prompt / Knowledge ワークフローの利用と保守 |
| `tools/` | `omni-cli`、プリセット生成、ドキュメント・品質チェック | 独立プリセット生成や品質ゲートの実行 |
| `observability/` | メトリクス、トレース、ログ、アラート設定 | ローカル可観測性スタックの構築・調整 |
| `scripts/` | 正式 SQL シード、統制フィクスチャ、運用スクリプト | データ初期化や統制テストの実行 |

## リポジトリ関係と技術参照

- **リモート構成と単一ソース**：ソースコードは [GitHub](https://github.com/wang-baohai/Omni-Stack) を `origin`、[Gitee](https://gitee.com/wang-baohai/Omni-Stack) を `gitee` 同期先とします。Wiki 本文は本リポジトリの `docs/` から直接生成し、二重管理しません。
- **4 言語レビュー基準**：中国語を本文基準とし、他言語の審査状況は [ドキュメントマニフェスト](../docs-manifest.yaml) に従います。サイトビルドの成功は翻訳レビュー完了を意味しません。
- **厳密な仕様確認**：システム境界、リクエスト処理、API 形式を正確に照合する場合は [システムアーキテクチャ](../architecture.jp.md)・[コアフロー](../core-flows.jp.md)・[API 契約](../api-contract.jp.md) を参照してください。
