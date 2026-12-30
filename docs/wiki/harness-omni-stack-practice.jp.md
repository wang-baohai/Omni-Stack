# Omni-Stack の実際の Harness

本稿は、リポジトリ内で指し示し実行できるものだけを扱います。能力の構想ではなく、業界概念を本プロジェクトの実装として書くものでもありません。判定は単純です。すべての記述がファイルまたは実際の検査にたどれる必要があります。

## 文脈：事実文書と入口

Omni-Stack は現在の振る舞いを会話ではなくリポジトリに書きます。

- ルート [AGENTS.md](../../AGENTS.md) は全体のアーキテクチャと実行境界を簡潔に保ち、`omni-backend/`、`omni-frontend/`、`database/`、`tools/omni-cli/` および主要サービス配下に階層型 `AGENTS.md` を配置して必要に応じて文脈を読み込みます。
- [アーキテクチャとエンジニアリング事実](../architecture.jp.md)、[API 契約](../api-contract.jp.md)、各モジュール文書が保守担当者の現在の基準であり、ガードレールと代理ツールの設計判断は `docs/adr/0007-ai-harness-guardrails-and-agent-tooling.md` に記録されています。
- [ソース入口索引](../reference/source-map.jp.md)がクラスやメソッドの位置を示し、ディレクトリの盲検索を減らします。
- [ドキュメントマニフェスト](../docs-manifest.yaml)が各文書のソース、翻訳、審査証拠、状態を記録します。

これらは「現在何か」に答え、「かつて何だったか」ではありません。過去の受け入れ記録は、現在の手順の検証を代替できません。

## ツール：実行できる行為

| 行為 | 入口 | 結果 |
|---|---|---|
| バックエンドビルドと静的ガードレール | omni-backend/mvnw（コンテナ内 JDK 25、Checkstyle 14.6 + ArchUnit 1.5 + SpotBugs 4.10 + JaCoCo 0.8.16） | コンパイル、テスト、アーキテクチャ／コード／セキュリティ静的検査 |
| フロントエンドと警告ゼロ検査 | omni-frontend の npm run build、npm run lint（--max-warnings 0）、npm run test:unit | 型、ビルド、警告ゼロ ESLint、単体テスト |
| サービスとマルチドメイン CRUD 生成 | tools/omni-cli（統一 --json 契約出力対応） | 新モジュール骨格、複数業務ドメイン CRUD、絞り込みプロジェクト |
| 差分検証と Git フック | omni verify --changed、omni hooks install、.githooks/ | 変更領域に応じた最小検証の実行と、コミット前の機密・規約ブロック |
| 契約出力と型生成 | omni contract export/gen-types/check/diff、contracts/openapi/ | 17 Servlet サービス 1,205 エンドポイントの OpenAPI 3.0 基準とフロントエンド型同期 |
| プリセット構造の検証 | CLI のプリセット生成と構造アサーション | モジュール、Compose、ゲートウェイ、シードの一致 |
| 文書と事実ドリフト検査 | tools/omni-cli の docs スクリプトと fact-drift-check.mjs | リンク、README、国際化、機密、スクリーンショットと文書・コード・監視のずれ |
| ローカル MCP と評価基準 | tools/omni-mcp（stdio JSON-RPC 2.0）と tools/omni-eval | 7 つの読み取り専用ツール提供と 8 件の決定論的 pass@1 回帰評価 |
| サイトビルド | docs の npm test、npm run build | 文書テストと VitePress ビルド |

自動化は多ければ良いわけではありません。文書サイトのビルド成功はページが生成できただけで、翻訳が審査済みという意味ではありません。終了コードとその検査範囲は分けて記録する必要があります。

下図は、リポジトリが compose.tools.yaml を通じて統一的にカプセル化しているドキュメントおよび CLI の品質ゲート入口です。

![compose.tools.yaml に宣言された自動品質ゲートパイプライン](../images/ja-JP/evidence-harness-quality-gates.png)

## 制約：リポジトリに書かれたハードルール

以下は AGENTS.md と事実文書に由来する現在の制約で、提案ではありません。

- コントローラは `R<T>` を返し、ページングは `R<PageResult<T>>` を返す。
- @Autowired のフィールド注入を使わず、サービスはインターフェースと実装に分ける。
- 書き込み操作は resource:action 権限コードを宣言し、権限シードとフロントエンド指令を同期する。
- Gateway 5.x は spring.cloud.gateway.server.webflux 接頭辞を使う。
- WebFlux サービスはリアクティブ Redis モジュールだけに依存する。
- データ権限インターセプタはページングより先に登録し、DataScopeContext は finally で消す。
- 四言語、テナント、権限、モジュール境界は各モジュール文書に従う。

制約は検査されて初めて意味を持ちます。リポジトリは `omni-common-archunit`（全 18 マイクロサービスに装着）、Checkstyle 14.6、SpotBugs 4.10、警告ゼロのフロントエンド ESLint 基準、OpenAPI 契約検査、マニフェスト検査を通じて制約をコンパイル・テスト時のハードゲートに接続しています。

たとえばバックエンド親 POM は全子モジュール（現在 30 子モジュール、共通ガードレール `omni-common-archunit` を含む）の依存階層とコンパイル順を固定しています。下図は従来の 29 モジュール時点の階層スナップショットです。

![親 POM における 29 バックエンドモジュールと共通依存階層構造](../images/ja-JP/evidence-backend-pom-modules.png)

## 検証：単点ではなく層

現在のリポジトリには少なくとも次の層があります。

1. 単体・アーキテクチャ・静的解析：バックエンドの ArchUnit/Checkstyle/SpotBugs/JaCoCo ゲート、フロントエンドの単体・ナビゲーションテスト、プリセット残留とマトリクスのアサーション。
2. ビルドと契約：Maven reactor、フロントエンドの vue-tsc + Vite、OpenAPI 3.0 契約スナップショットと生成フロントエンド型のドリフト検査、文書サイトビルド。
3. 文書と事実の真実性：docs/scripts/source-excerpts.test.mjs が原理ページのローカル抜粋を実ファイルと比較し、fact-drift-check.mjs が Prometheus スクレイプ対象・文書記載のサービス数・ポート表・モジュールカタログを自動照合します。上流抜粋は版出典マーカーを検査しますが、上流原文との内容照合を証明するものではありません。
4. 内容品質とセキュリティ：リンク、README の責務、国際化、機密スキャン（`.githooks/pre-commit` と PR 必須の `security-and-hygiene` ジョブを含む）、スクリーンショット範囲を docs-quality.mjs と CLI ゲートでスコープ別に検査。
5. エージェント回帰評価と納品：tools/omni-eval が 8 件の決定論的 golden/workspace タスクと負例トラップを検証し、ローカル Docker のサービス健全性・単一版イメージ置換・実ログイン・画面操作を別途取証。

各層は自分の範囲だけを証明します。単体テストの通過は実ログインの可用性を、サイトビルドの通過は翻訳レビューを、生成構造の正しさは生成物の独立起動を証明しません。

## フィードバックと断点：失効を見えるようにする

四つの仕組みが変化を見える状態にします。

- 事実ドリフト検出：fact-drift-check.mjs が品質ゲート実行ごとにモジュールカタログ、Prometheus 設定、文書記述を照合し、ずれがあれば失敗させます。
- ソース摘要の更新：refresh-source-digests.mjs が中国語事実源の SHA-256 のずれを検出し、影響する翻訳を present-unverified に戻し、古いレビュー摘要を削除します。古い署名が有効なふりを続けることはありません。
- ドキュメントマニフェスト：docs/docs-manifest.yaml が翻訳状態、審査証拠、公開方針を記録し、docs-review-queue.mjs がレビュー待ちを作ります。
- ソースと契約の検査：記事中の Java/TypeScript 抜粋は source-excerpts.test.mjs、REST 接口と生成型は omni contract check で検証し、「文書や型が残り、コードが動いた」を防ぎます。

これらの仕組みは読める対象だけを覆います。実画面のスクリーンショット、外部認可フロー、実行時挙動は別の証拠が必要です。証拠がない場合は文書状態で代用せず、未完了リストに記録します。

## AI 資産：規範ソースと派生入口

[ai/README.md](../../ai/README.jp.md)は、ai/ が規範ソースであり、ルート AGENTS.md とディレクトリ別 AGENTS.md およびエンジニアリング事実が制約を定めると説明します。ai/skills（6 つの垂直開発スキルを含む）、ai/prompts、ai/knowledge、ai/mcp、ai/adapters がそれぞれスキル、プロンプト雛形、出典のあるプロジェクト経験、ローカル MCP 雛形、ツール発見入口を担います。bootstrap アダプタは Codex、Qoder、Claude Code、Cursor、GitHub Copilot への派生に対応し、SHA-256 でユーザー変更を保護して差分があれば上書きを拒否します。

したがって AI 資産も Harness の一部です。出典、版、ライセンス、失効条件を持ち、散在するプロンプトではありません。リポジトリは個人アカウント、トークン、記憶を含まず、自動ネット研究基盤も提供しません。

## まだ実装していないこと

- 常駐する自律代理ランタイムはなく、モデルが自動でコミット、公開、本番操作する経路もない。
- 外部資料を自動取得する研究基盤はない。外部ソースは人が開き、日付を記録し、支持範囲を判断する必要がある。
- 「ビルド成功」を「機能検証完了」と同一視する仕組みはない。両者は別に記録する。
- すべてのページのスクリーンショットや実外部認可の証拠はない。不足は未完了リストに残す。

境界を書くことが、Harness を保守可能にします。次は[エンジニアリングガードレールと Agent ツールチェーン実践](harness-guardrails-and-tooling.jp.md)で 5 分セットアップと遮断対処法を確認するか、[事実の維持と失効](harness-fact-maintenance.jp.md)および[二次開発の小さなタスク](harness-secondary-development.jp.md)へ進んでください。
