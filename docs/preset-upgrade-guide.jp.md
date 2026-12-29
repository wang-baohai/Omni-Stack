# プリセットプロジェクト アップグレードガイド

プリセットプロジェクトは scaffold.lock で生成時の source バージョン、catalog バージョン、preset バージョン、module バージョン、および service/CRUD/preset テンプレートバージョンを記録します。アップグレードは「新しいディレクトリを生成し手書きの変更を移行する」を既定戦略とし、インプレースの破壊的裁断はサポートしません。

## アップグレード前の評価

1. 既存のプロジェクト、データベース、環境設定を commit または backup する。
2. 現在の scaffold.lock を保存し、管理対象ファイルに手動ドリフトがないか確認する。
3. ソースリポジトリの release note、catalog の compatibility/deprecation、preset バージョンの変化を読む。
4. `omni preset diff <old> <new>` で公式 preset を比較；カスタム preset は解決後の依存クロージャを比較。
5. データベースの expand/migrate/contract 窓とサービス間契約の変化を特定する。

## 推奨アップグレード手順

1. 新バージョン CLI で元の preset またはカスタム YAML に validate、explain、--dry-run を実行。
2. 空の新規ディレクトリに生成。
3. 新旧 scaffold.lock と生成ファイルを比較；古い Maven、Compose、Gateway、seed、catalog 登録を直接コピーしない。
4. 手書きのドメインコード、テスト、非機微の環境設定を移行；生成領域の変更は宣言やテンプレートでやり直す。
5. データベースの backup、fresh、正式スナップショットの clone-upgrade 演習を実行。
6. backend、frontend、Compose、残留、ログイン/メニュー/health、コアフロー、E2E ゲートを順に通過。
7. デプロイを切り替え、1 リリース周期の互換ロールバック窓を保持。

preset diff と再生成を実行する前に、ソースリポジトリの scaffold/presets/ にある最新の正式プリセット定義と照らし合わせてモジュール変更を確認してください。

![ソースリポジトリ scaffold/presets の正式プリセット定義ベースライン](images/ja-JP/evidence-omni-cli-presets.png)

## バージョン判断

- preset.version：モジュール構成とデフォルト境界のバージョン。
- catalog version：モジュール事実構造のバージョン。
- modules[].version：個別モジュール実装のバージョン。
- `templates.*`：生成ファイル形態のバージョン。
- sourceVersion：生成に使用した Omni-Stack ソースバージョン。scaffold.lock の最上位にあり、catalogVersion と同じ階層です。source.version ではありません。

いずれかのテンプレートの major 変化や preset の major 変化は、移行ガイドに従い人手でレビューしなければならず、手書きファイルを自動上書きしてはいけない。

## ロールバック

アプリケーションのロールバックは前バージョンのイメージ/プロジェクトと互換なデータベース構造を使用する。データベースは未演習の down SQL を実行しない；構造問題が発生した場合は前方修正 changeSet の追加を優先する。旧アプリケーションへ戻す前に、拡張後の構造を読めることを確認しなければならない。

新生成プロジェクトが未デプロイなら、その新ディレクトリを破棄するだけでよい。元のプロジェクトは生成コマンドで変更されない。デプロイ済みの場合は、ログ、移行レポート、scaffold.lock、失敗証拠を保持し、根因分析を完了してから再生成する。

## アップグレード完了基準

- 新しい lock ファイルが実際のモジュール、ルート、権限、データベース、Compose と一致。
- fresh と clone-upgrade の双方が通過し、繰り返し移行と seed 実行が冪等。
- 除去されたモジュールに Maven、frontend、権限、DB、MQ、ドキュメントの残留がない。
- ユーザーコアフローとロール/テナント分離にリグレッションがない。
- README、依存マトリクス、保守ドキュメントが新 catalog から再生成または同期済み。
