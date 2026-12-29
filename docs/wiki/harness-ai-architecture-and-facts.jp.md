# 3. Harness・AI アセットとエンジニアリング事実の 4 層アーキテクチャ全体像

前 2 編では「Harness エンジニアリングとは何か、なぜ AI 協業には口頭の約束ではなく自動ガードレールが必要なのか」を解説しました。本稿は**Harness・AI 特集とエンジニアリング事実（WIKI-02）**の中核アーキテクチャ編として、リポジトリ全体の **共有 AI 規範アセット（`ai/`）**、**スキャフォールド CLI 品質ゲートエンジン（`tools/omni-cli/`）**、および **37 編の権威あるエンジニアリング事実文書（`docs/*.md`、`docs/design/`、`docs/adr/`）** を、**L4 業務アーキテクチャ → L5 アプリケーションアーキテクチャ → L6 データ・台帳アーキテクチャ → L7 技術アーキテクチャ** の 4 層設計図へ集約します。

---

## 1. L4 業務アーキテクチャ：3 大ガバナンス柱と 37 編のエンジニアリング事実マップ

Omni-Stack における「エンジニアリング規範」は棚に眠る Word 文書ではなく、**AI 協業アセット、コード／ドキュメント自動ゲート、単一真実源（Single Source of Truth）** の 3 本柱で構成されるクローズドループのガバナンスシステムです。

| ガバナンス柱 | リポジトリ配置 | 解決する実務上の課題 |
|---|---|---|
| **柱 1：共有 AI エンジニアリングアセット** | `ai/`（`skills/`、`prompts/`、`knowledge/`、`adapters/`、`manifest.yaml`） | 開発者ごとに Codex / Qoder / Claude / Antigravity を使う際にルールが漂流し、プロンプトが個人端末に散逸し、派生プロジェクトへ知見を引き継げない問題を解決 |
| **柱 2：スキャフォールド・プリセット品質ゲート** | `tools/omni-cli/` + `scaffold/catalog/` + `docs/scripts/` | 「コード変更後に文書更新を忘れる」「SQL 変更後にチェックサム更新を忘れる」「中国語変更後に英日韓の同期を忘れる」「プリセット切り出し時にモジュール依存が抜ける」といった長期的エントロピー増大を防止 |
| **柱 3：権威あるエンジニアリング事実（37 編）** | 本特集配下の「プラットフォーム基盤技術事実（17 編）」と「業務ドメイン技術事実（20 編）」 | 「読者向けチュートリアル（Wiki）」と「実装・検収を拘束する厳格契約（技術事実 + ADR）」を明確に分離し、矛盾時は技術事実とソースコードを正とする |

### 本特集 4 グループの読み進めナビゲーション

1. **Harness エンジニアリングと AI 協業**（本グループ）：Harness の基礎理解、内部構造解剖、4 層アーキテクチャ（本稿）、業界実践、Omni-Stack 実践、技術事実保守、二次開発ガイド。
2. **スキャフォールドとカスタムプリセット**：スキャフォールド開発ハンドブック、カスタムプリセットチュートリアル、プリセットアップグレード・互換ガイド、プリセット保守規範。
3. **プラットフォーム基盤技術事実（17 編）**：システムアーキテクチャ、API 契約、コアフロー、フロント・バックエンド設計パターン、Workflow／Scheduling／MQ／Observability 事実、ソースコード索引、リポジトリガバナンス、および 6 編の主要 ADR（`ADR-0001`〜`ADR-0006`）。
4. **業務ドメイン技術事実（20 編）**：CRM／SRM／購買／固定資産／航空貨物ブッキング、マスタ・在庫・財務・販売・製造・プロジェクト・人事の 7 大 ERP サービス事実、ならびに取引先与信とワークスペース IA 仕様。

---

## 2. L5 アプリケーションアーキテクチャ：規範ソース → アダプター → 多層ゲート → リリース閉ループ

```mermaid
flowchart TB
    subgraph Sources["権威規範ソース（人と統制 AI で共同保守）"]
        A1["AGENTS.md<br/>ルート実行制約とコマンド"]
        A2["ai/ 共有アセット規範ソース<br/>skills / prompts / knowledge / manifest.yaml"]
        A3["docs/ 技術事実 + Wiki 4 言語本文<br/>docs-manifest.yaml + 審校エビデンス"]
        A4["database/ + scripts/sql/seed/<br/>Liquibase 移行 + seed/manifest.yaml"]
    end

    subgraph Adapters["ツールアダプター（上書き防止付き派生生成）"]
        AD["ai/adapters/bootstrap.mjs<br/>--tool=codex / qoder --apply / --check"]
        Derived[".agents/skills/ および .qoder/skills/<br/>ネイティブ検出入口（直接手編集禁止）"]
    end

    subgraph Gates["コンテナ化自動品質ゲート (compose.tools.yaml)"]
        G1["docs npm test (29 件の契約テスト)<br/>サイドバー順序 / usage 禁止線 / ソース参照 / 技術事実"]
        G2["cli docs:preset:check<br/>4 プリセット 4 言語サイドバーとリンク切れゼロ検証"]
        G3["cli docs:quality + test:quality-gates<br/>SHA-256 ハッシュ / 5 次元審校証拠 / 簡体字漏れゼロ / 保留 0 件"]
        G4["VitePress 4 言語ビルド + Playwright browser-check<br/>404 ゼロ / Mermaid 切れゼロ / 横スクロール溢れゼロ"]
    end

    subgraph Runtime["単一バージョン Docker 配信面"]
        Docker["omni-stack ローカル Docker 単一バージョン稼働<br/>omni-frontend:latest + 18 マイクロサービス"]
    end

    A2 --> AD --> Derived
    A1 --> G1
    A3 --> G1 --> G2 --> G3 --> G4 --> Docker
    A4 --> G3
```

### AI アダプターのセキュリティとドリフト防止機構

- **唯一の規範ソース**：`ai/` のみが編集可能な正本であり、`bootstrap.mjs --apply` を実行することで初めて `.agents/skills/` や `.qoder/skills/` へ派生配置されます。
- **上書き防止ガード**：開発者が派生ディレクトリ側を手編集していた場合、アダプターがダイジェスト不一致を検知して上書きを拒否し、正本側へ反映するよう促します。
- **マスキング済みコミットの鉄則**：共有アセットには公開テンプレートと知識のみを含め、トークン、Cookie、OAuth 秘密鍵、プライベート URL、実行ログ、個人の会話メモリなどを `ai/` へコミットすることは厳禁です。

---

## 3. L6 データ・台帳アーキテクチャ：3 冊の暗号ハッシュ台帳（ER）

Harness が「人の記憶に頼らず機械検証できる」理由は、リポジトリ内に **SHA-256 フィンガープリント付きの 3 冊の宣言的台帳**を保持しているためです。

```mermaid
erDiagram
    DOCS_MANIFEST ||--o{ REVIEW_EVIDENCE_JSON : "SHA-256 を検証"
    DOCS_MANIFEST ||--|| I18N_REVIEW_QUEUE : "未解決 0 件を生成"
    SEED_MANIFEST ||--o{ SQL_SEED_FILE : "ハッシュとアサーション検証"
    AI_MANIFEST ||--o{ SKILL_ADAPTER_ENTRY : "ブートストラップと整合検査"
    ADR_AUTHORIZATION ||--o{ REVIEW_EVIDENCE_JSON : "AI 審校を認可"

    DOCS_MANIFEST {
        string id PK
        string wiki_section "WIKI-01..WIKI-17"
        string article_kind "usage または省略"
        string source_sha256 "LF 正規化 SHA-256"
        string reviewed_source_sha256 "source_sha256 と一致必須"
        string translation_sha256 "en/ja/ko 各言語の要約"
        string review_evidence_sha256 "5 次元 JSON と結合"
    }
    REVIEW_EVIDENCE_JSON {
        string document_id FK
        string review_type "HUMAN_REVIEW または AI_REVIEW"
        string authorization_sha256 "ADR-0005 SHA-256"
        object checks "必須 5 次元の検証結論"
    }
    SEED_MANIFEST {
        string file_path PK
        string sha256 "scripts/sql/seed/*.sql と一致必須"
        array assertions "移行後レコード存在アサーション"
    }
    AI_MANIFEST {
        string asset_id PK
        string version
        string license "例: MIT"
        array tools "codex / qoder"
    }
```

### 3 冊の台帳による自動ブロック効果

| 台帳ファイル | 監視範囲 | 機械的に遮断する代表的な人的ミス |
|---|---|---|
| `docs/docs-manifest.yaml` + `docs/reference/reviews/*.json` | 全 4 言語 Wiki、エンジニアリング事実、スクリーンショット目録メタデータおよび UI 文言 | 中国語更新後の 3 言語同期漏れ、訳文への簡体字残留、5 次元審校を飛ばした状態書き換え、リンク切れや未公開ドラフト参照 |
| `database/seed/manifest.yaml` | `scripts/sql/seed/*.sql` の全権限・ロール・業務ベースラインシード | 権限 SQL を変更したのに SHA-256 更新を忘れる、または移行後データ存在アサーションの記述漏れ |
| `ai/manifest.yaml` | 全 Skill・Prompt・Knowledge・ツールアダプター | 規範ソース更新後の派生入口未同期、またはライセンス未宣言の外部アセット混入 |

---

## 4. L7 技術アーキテクチャ：認可済み AI 審校機構とコンテナ化検証規律

### 4.1 `HUMAN_REVIEW` と統制された `AI_REVIEW` の区別（ADR-0005）

4 言語 Wiki の高頻度な進化速度と追跡可能な品質を両立するため、リポジトリは [ADR-0005](../adr/0005-authorized-antigravity-translation-review.md) によって次の区別を明文化しています。

- 人間によるレビューは `HUMAN_REVIEW` として記録します。
- リポジトリ所有者が正式に認可した AI 審校は `AI_REVIEW` として記録できますが、**認可 ADR の SHA-256、原文および 3 言語訳文の LF 正規化 SHA-256、ならびに 5 次元の構造化検証結論**（網羅性と意味、技術リテラル、セキュリティと失敗セマンティクス、言語と用語、画像とリンク）のすべてを厳密に紐付ける必要があり、根拠なしの「一括グリーン化」は一切許容されません。

### 4.2 コンテナ化と単一バージョン実行の厳格な規律

1. **ツールと実行の完全コンテナ化**：バックエンドの `./mvnw clean install`、フロントエンドの `npm run build/lint`、ドキュメントの `npm test / build`、CLI 品質ゲート、Playwright ブラウザ巡回はすべて `compose.tools.yaml` または Playwright 公式コンテナ内で実行し、「ローカルの Node/JDK バージョン差」によるドリフトを根絶します。
2. **ホスト上アプリプロセスゼロ＋Docker 単一バージョン制御**：ホスト OS 上で Spring Boot や Vite を直接起動することは厳禁です。業務や Wiki を変更したらローカルの `omni-stack` Docker 上で対象イメージを再ビルドしてコンテナを差し替え、`docker image prune -f` を実行することで、イメージ ID と稼働コンテナが 100% 一致しダングリングイメージが `0` である状態を維持します。
3. **エビデンス駆動検収（Evidence-First）**：あらゆる「完了」宣言には、当該ターンで再現可能なコマンド終了コード、テスト合格数、単一バージョンイメージハッシュ、またはブラウザ巡回 JSON 証跡を添付しなければならず、過去のスクリーンショットや古いログを今回の合格根拠として流用してはなりません。

---

## 関連記事

- [Harness エンジニアリングとは何か・なぜ必要か](./harness-what-and-why.jp.md)
- [Harness の内部構造解剖](./harness-anatomy.jp.md)
- [Omni-Stack における Harness 実践](./harness-omni-stack-practice.jp.md)
- [エンジニアリング事実保守ガイド](./harness-fact-maintenance.jp.md)
- [Harness に基づく二次開発](./harness-secondary-development.jp.md)
- [リポジトリガバナンスガイド](../repository-governance.md)
