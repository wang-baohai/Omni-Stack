# プロジェクトプリセットクイック選択

プリセットは、Omni-Stack ソースリポジトリから境界が明確な新しいプロジェクトディレクトリを生成するために使用します。コマンドが現在のリポジトリ内容を直接削除することはありません。モジュール・依存関係・ポート・リソース消費の事実ソースは scaffold/catalog/modules.yaml です。完全な結果は [プリセット依存マトリクス](preset-dependency-matrix.jp.md) を参照してください。

## 選択の目安

| 要件 | 選択 | 含まれる業務境界 |
|---|---|---|
| ログイン、RBAC、組織、辞書、ログおよび基本タスク | core | ワークフローおよび業務ドメインなし |
| BPMN、承認、ToDo、プロセスインスタンスが必要 | workflow | core + Workflow |
| 営業・顧客・商談管理システムを構築 | crm | core + CRM（サプライチェーンなし） |
| サプライヤー・購買・資産のクローズドループを構築 | supply-chain | Workflow + Master + SRM + Procurement + Asset |
| CRM + サプライチェーン + 資産のフルセット業務を構築 | full | CRM + サプライチェーン + 資産 + Master および完全なインフラ |
| フルスタック企業 ERP の業財統合クローズドループを構築 | erp-full | full + マスターデータ + 在庫 + 財務 + 販売 + 製造 + プロジェクト + 人事（21 モジュール / 23 サービス） |

迷った場合は、当面の要件を満たす最小のプリセットから始めてください。後からモジュールを追加する方が、フルプロジェクトから手動でモジュールを削除するよりも安全です。

下図は、選定時に境界を素早く比較できるよう、ソースリポジトリの scaffold/presets/ にある 6 種類の正式プリセットの明示的モジュール宣言を示しています。

![scaffold/presets における 6 種類の正式プリセットのモジュール宣言](images/ja-JP/evidence-omni-cli-presets.png)

## 使用手順

以下のコマンドはソースリポジトリのルートディレクトリから実行します。依存関係のインストール、CLI のビルドおよび実行はすべてローカル Docker ツールコンテナ内で行われ、学習用生成物はリポジトリ配下の独立した generated/my-workflow に書き出されます。

~~~bash
docker compose -p omni-stack-tools -f compose.tools.yaml build cli
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm ci
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run build
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset list
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset explain workflow
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset create workflow --output generated/my-workflow --dry-run
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset create workflow --output generated/my-workflow
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset validate workflow --output generated/my-workflow
~~~

生成前には、依存閉包、バックエンドモジュール、Compose サービス、ポート、データベース、権限ルート、およびメモリ見積もりが表示されます。出力ディレクトリは未作成または空である必要があります。生成完了後、scaffold.lock にソースバージョン、プリセットバージョン、モジュールバージョン、テンプレートバージョンが記録されます。

## 生成後の必須検証

まず生成されたプロジェクトで同梱の .env.example から .env を作成し、独自のランダムシークレットを設定してください（必須変数および project/ポート/ボリューム/イメージ名前空間の分離については『カスタムプリセットチュートリアル』第 4 節を参照。.env がない場合、docker compose config は required variable missing で失敗します）。その後、バックエンドビルド、npm ci、フロントエンド lint/build、docker compose config --quiet を実行します。リポジトリメンテナーはさらに以下も実行してください：

~~~bash
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run test:preset-structure
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run test:preset-smoke
~~~

test:preset-golden は全 6 種類のプリセットに対する完全なビルドマトリクスを実行するため、夜間ビルドやリリース前の検証に適しています。データベースのクリーン初期化、実起動、ブラウザスモークテストはランタイム受入検証であり、構造チェックで代替することはできません。

## 重要な境界

- core・workflow・crm は RocketMQ および XXL-JOB Admin を起動しません。関連機能は設定で無効化するか、カスタムプリセットで必要に応じて追加してください。
- supply-chain は依存閉包により Workflow・SRM・Procurement を自動的に含みます。中間依存をスキップすることはできません。
- カスタム組み合わせでは catalog に存在するモジュールを参照する必要があります。詳細は [カスタムプリセットチュートリアル](custom-preset-tutorial.jp.md) を参照してください。
- 現在のリポジトリのインプレース削減には対応しておらず、生成されたプロジェクト内の管理対象ファイルを手動削除しないでください。
