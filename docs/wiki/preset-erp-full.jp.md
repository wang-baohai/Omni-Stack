# erp-full プリセット：フルスタック 7 大 ERP 業務ドメインと完全プラットフォーム機能

> この記事を一言で：erp-full は Omni-Stack のフルスタック企業 ERP シナリオ向け完全構成です。full プリセット（コア基盤、ワークフロー、CRM、SRM、購買、資産、マスタデータ）の上に、在庫（Inventory）、財務会計（Finance）、販売管理（Sales）、生産製造（Manufacturing）、プロジェクト管理（Project）、人事管理（HR）を一括起動し、「マスタデータガバナンス → 販売・購買・生産・在庫チェーン → 総勘定元帳と期末締め」の全連鎖を貫通させます。

## 誰に向くか

- O2C（見積・受注から回収）、P2P（購買依頼から支払）、M2I（生産計画から完成入庫）、R2R（自動仕訳と期末締め）のエンドツーエンド業務閉ループを検証したい企業・チーム。
- 単一環境で領域横断マスタデータ（品目、取引先、倉庫、勘定科目、法人）の同期とマルチテナントデータ権限分離を検証したいアーキテクト・導入コンサルタント。
- 5 大業務ドメイン・16 アプリおよび 4 ビューのパーソナルワークスペースクラウドコンソールを丸ごと体験したい開発者。

::: warning どんなときに erp-full を選ぶべきでないか？
ホストの空きメモリが 16 GiB 未満の場合や、まずログイン・RBAC・ワークフローだけ試したい場合は [core プリセット](preset-core.jp.md) または [workflow プリセット](preset-workflow.jp.md) を優先してください。製造・財務・人事が不要でサプライチェーン（SRM／購買／資産）だけ必要なら、[supply-chain プリセット](preset-supply-chain.jp.md) または [full プリセット](preset-full.jp.md) の方が軽量です。
:::

## 15 個の明示モジュールから 21 個の閉包モジュールへ

scaffold/presets/erp-full.yaml は 15 個の明示モジュールを宣言しています：

```text
crm, asset, master, inventory, finance, sales, manufacturing, project, hr, gateway, mysql, redis, nacos, rocketmq, xxl-job
```

scaffold/catalog/modules.yaml の依存解決後、実際の閉包には 21 モジュールが含まれます：

```text
platform, auth, base, workflow, crm, srm, master, procurement, asset, nacos, xxl-job, gateway, mysql, redis, rocketmq, inventory, finance, sales, manufacturing, project, hr
```

依存トポロジの全体像：

```mermaid
flowchart LR
    CORE["基盤ベース<br/>auth · base · gateway"] --> MDM["master (8108)<br/>マスタデータハブ"]
    CORE --> WF["workflow (8103)<br/>承認エンジン"]
    CORE --> CRM["crm (8104)<br/>顧客と商談"]
    MDM --> SALES["sales (8111)"]
    CRM --> SALES
    MDM --> INV["inventory (8109)"]
    SALES --> INV
    MDM --> PROC["srm / procurement / asset<br/>(8105–8107)"]
    MDM --> MFG["manufacturing (8112)"]
    PROC --> MFG
    INV --> MFG
    MDM --> FIN["finance (8110)"]
    WF --> HR["hr (8114)"]
    CORE --> PROJ["project (8113)"]
    SALES --> FIN
    INV --> FIN
    PROC --> FIN
```

## 実サービスとポート一覧

21 個の閉包モジュールは 23 個の Compose サービス（バックエンドマイクロサービス 15、フロントエンド 1、一度限りのマイグレータ omni-db-migrator 1、インフラコンテナ 6）に対応します。バックエンドコンテナの内部待受ポートは 8080 で、ホスト側既定マップポートは以下のとおりです（ブラウザはフロントエンド `http://localhost:3000` から omni-gateway 経由で統一アクセス）：

| サービス | 元モジュール | ホスト既定ポート | 主な責務 |
| --- | --- | --- | --- |
| omni-db-migrator | platform | —（一回限り終了） | 16 データベース対象に対する Liquibase スキーマ移行とシード初期化 |
| omni-frontend | platform | 3000 | Vue 3 クラウドコンソールワークスペースと全モジュール UI |
| omni-auth / omni-base / omni-gateway | auth / base / gateway | 8100 / 8101 / 8102 | 認証認可、RBAC、辞書、統一ゲートウェイ |
| omni-workflow | workflow | 8103 | Flowable BPMN 承認ランタイム |
| omni-crm / omni-srm | crm / srm | 8104 / 8105 | 顧客販売パイプラインとサプライヤポータル |
| omni-procurement / omni-asset | procurement / asset | 8106 / 8107 | 購買全工程と固定資産台帳 |
| omni-master | master | 8108 | マスタデータガバナンス（法人、品目、取引先、倉庫、勘定科目、通貨・税率） |
| omni-inventory | inventory | 8109 | マルチ倉庫・ロケーション在庫、入出庫伝票、移動平均評価と棚卸 |
| omni-finance | finance | 8110 | 伝票・総勘定元帳、売掛買掛、銀行照合、自動転記と期末締め |
| omni-sales | sales | 8111 | 販売見積、受注、出荷出庫と売掛連携 |
| omni-manufacturing | manufacturing | 8112 | BOM、作業区、MRP 計算と現場製造指図 |
| omni-project | project | 8113 | プロジェクト立上げ、WBS 分解、工数入力と予算管理 |
| omni-hr | hr | 8114 | 社員台帳、組織・役職、勤怠シフトと給与計算 |
| インフラスタック | mysql / redis / nacos / rocketmq / xxl-job | 3306 / 6379 / 8848 / 19876 / 18080 | DB、キャッシュ、サービス発見/設定、信頼メッセージ（namesrv+broker）、分散スケジューラ |

各業務サービスは独立したデータベースで分離配備され、MigrationTargetCatalog がすべてのデータベース対象と Transactional Outbox 連携トポロジを一元管理します。

![MigrationTargetCatalog におけるデータベース対象と Outbox サービストポロジ](../images/ja-JP/evidence-erp-outbox-topology.png)

## 利点とリソース予算

- リソースヒント：scaffold/catalog/modules.yaml の resourceHints 算術合計によると、erp-full の最低メモリ目安は 10880 MB、推奨メモリは 17152 MB です（[プリセット依存マトリクス](../preset-dependency-matrix.jp.md)参照）。実運用検証では Docker Desktop に最低 16–20 GiB のメモリ割り当てを推奨します。
- 主な利点：フルスタック 7 大 ERP サービスが同一のテナント隔離、データ権限、Transactional Outbox 信頼メッセージ、マスタデータ同期ハブを共有し、起動直後からエンドツーエンドの業財統合フローを検証できます。

## Docker での起動と検証

すべてのサービスとツールはコンテナ内で起動し、ホスト上で直接バックエンドやフロントエンドの開発サーバを起動しないでください。

```bash
# 1. フルスタック 7 大 ERP サービスを起動（.env に docs/docker-deployment.md に沿った秘密パスワードと鍵を設定済みであること）
docker compose --profile erp-full up -d

# 2. またはリポジトリ CLI 経由で erp-full プリセットのソースサブセットを起動
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- dev up --preset erp-full --project-name omni-stack

# 3. 全サービスのヘルス状態を確認
docker compose ps
```

全コンテナの準備が完了すると、下図のとおり docker compose ps でフルスタックのアプリおよび基盤コンテナがすべて正常状態と表示されます。

![フルスタック Docker Compose サービスのヘルスチェック出力](../images/ja-JP/evidence-docker-compose-ps.png)

::: tip 次のステップ
- スクリーンショットを見ながら 7 大 ERP モジュールを一通り試したい場合は、[マスタデータガバナンス利用チュートリアル](usage-master.jp.md) → [販売管理](usage-sales.jp.md) → [在庫管理](usage-inventory.jp.md) → [生産製造](usage-manufacturing.jp.md) → [財務会計](usage-finance.jp.md) → [プロジェクト管理](usage-project.jp.md) → [人事管理](usage-hr.jp.md) へ進んでください。
- 背後の業財統合アーキテクチャを深く理解したい場合は、[フルスタック ERP 業財統合アーキテクチャ全体像](erp-architecture-panorama.jp.md) を参照してください。
:::
