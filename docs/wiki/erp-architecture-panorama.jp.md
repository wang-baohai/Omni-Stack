# ERP クロスモジュール業財パノラマ：7つのサービス、3つの協調経路、それぞれの根拠境界

> 本文はアーキテクチャ導読であり、現行リンクがエンドツーエンドで稼働済みまたは業務受入完了であることを証明するものではありません。現行の事実は [マスタデータ](usage-master.jp.md)、[在庫](usage-inventory.jp.md)、[販売](usage-sales.jp.md)、[製造](usage-manufacturing.jp.md)、[財務](usage-finance.jp.md)、[プロジェクト](usage-project.jp.md)、[人事](usage-hr.jp.md) および [コアフロー](../core-flows.jp.md) を参照してください。未検証の旧経路を事実として補完することはしません。

## 1. 7つのサービスがそれぞれ独自データを保有する

| サービス | データベース | 現行の実装境界 |
|---|---|---|
| `omni-master` | `omni_master` | 統一取引先、SKU、法人、ソースマッピング、取引先ガバナンスおよびイベント；[事実](../master.jp.md) |
| `omni-inventory` | `omni_inventory` | 入出庫・残高、引当／出庫、返品、移動、棚卸などの内部 API および在庫変動イベント；[事実](../inventory.jp.md) |
| `omni-finance` | `omni_finance` | 仕訳伝票、債権債務、決済、月次締め、自動起票結果および財務イベント；[事実](../finance.jp.md) |
| `omni-sales` | `omni_sales` | 見積、受注、引当／出荷／返品の履行および結果消費；[事実](../sales.jp.md) |
| `omni-manufacturing` | `omni_manufacturing` | 生産製造伝票と実行；catalog には現在、そのエグゼキュータ `appName`、業務 `handler`、または MQ producer/consumer は未登録；[事実](../manufacturing.jp.md) |
| `omni-project` | `omni_project` | プロジェクトとタスク、財務委任および権限境界；[事実](../project.jp.md) |
| `omni-hr` | `omni_hr` | 人事と給与の基盤、Workflow イベントを消費；catalog には現在、その業務 MQ producer は未登録；[事実](../hr.jp.md) |

上記リンクは対応するモジュールの事実ドキュメント（中国語事実源と同期）を指しており、クリップ済みプロジェクト生成時には CLI が選択モジュールに応じて該当行を削除するかプレーンテキストへ降格します。クリップ後の業務事実は、当該プロジェクトに実際に残されたモジュールのみを基準とします。

7つのデータベースは [MigrationTargetCatalog](../../omni-backend/omni-db-migrator/src/main/java/com/omni/dbmigrator/migration/MigrationTargetCatalog.java) によって管理されます。各サービスは自身のデータベース内でのみローカルトランザクションを持ち、クロス DB 呼び出しが単一トランザクションを共有したり、単一の一意冪等キーが全ステップの厳密1回実行を保証したりする根拠はありません。

## 2. まず検証可能な3つの境界を見る

```mermaid
flowchart LR
    CRM["CRM 顧客イベント"] --> INBOX["MasterSourceSyncConsumer<br/>md_sync_inbox"]
    INBOX --> MDM["omni-master<br/>importSources"]
    MDM --> OUT["取引先イベント Outbox"]
    INV["在庫引当／払出／返品"] -->|内部呼び出し| INVDB["omni_inventory<br/>ローカル在庫トランザクション"]
    INVDB --> EVT["inventory.stock-movement.confirmed.v1<br/>inventory.supplier-return.confirmed.v1"]
    EVT --> FIN["FinanceStockMovementConsumer<br/>FinanceSupplierReturnConsumer"]
    FIN --> RESULT["finance.posting.result.v1"]
```

1. **マスタデータの収束**：`MasterSourceSyncServiceImpl.syncSourceEvent` はローカルトランザクション内でサービスアイデンティティを設定し、まず `md_sync_inbox`（`(tenant_id,event_id)` 一意）へ書き込んだ後、`importSources` により登録または手動審査へ振り分けます。重複キーはスキップされ、例外時はロールバック後に `finally` でアイデンティティを解放します。受信失敗と業務上の却下は同じ結果ではありません。
2. **在庫から財務へ**：Inventory の在庫変動／仕入先返品イベントは Finance のコンシューマーが処理し、Finance が起票結果を発行します。CRM が直接 Finance を呼んで売掛金を生成するわけではありません。イベント名、エンベロープ、冪等 Inbox、失敗リトライは該当ドメインのソースコードとテストで確認する必要があります。
3. **マスタデータから下流へ**：`MasterDomainEventPublisher` は業務ローカルトランザクション内で Outbox に書き込み、`mqRelayHandler` が非同期送信します。少なくとも1回配信は下流処理の完了を意味しません。販売・財務などはそれぞれ独立して消費・リトライを行い、マッピング欠損時の挙動はドメイン入口ごとに異なります。

## 3. 誤記しやすい4つのポイント

| 誤解 | 正しい記述方針 |
|---|---|
| すべての JSON 数値が文字列である | 財務および資産の一部金額フィールドでのみ10進数文字列が明示的に要求されており、すべての数量、通常 ID、または全 API に一般化してはならない。リクエスト DTO、DB 型、シリアライズ規則を1つずつ確認する。 |
| すべてのクロスドメイン書き込みが一律 Outbox である | 同期の内部呼び出しもあれば、Outbox、ドメインイベント、結果イベントもある。キュー登録・配信・消費・記帳はそれぞれ別の状態を持つ。Outbox はローカルトランザクションでキュー登録の原子性を保証するものであり、コミット即到達を保証しない。 |
| 在庫も伝票も自由に修正できる | 移動明細／起票済み伝票の不変性と赤伝逆仕訳、棚卸差異、取消／復元にはそれぞれ固有の状態マシンがある。今回の財務データ権限修正は6テーブルに限定されており、全テーブル保護済みと拡大解釈してはならない。 |
| `sourceActionId` は万能の共通キーである | 具体的な冪等キー、Inbox 一意制約、テナントおよび集約帰属は各ドメイン実装によって定まる。単一名称ですべての呼び出しを語ってはならず、あらゆる異常や並行実行下で100回リプレイして完全一致するとも主張できない。 |

## 4. テーマ別に読み進める

- [自動仕訳と月次締め](erp-auto-posting-closing.jp.md)：まず業務イベント・起票結果・伝票・例外リプレイを区別してください。財務の機能範囲は [財務の事実](../finance.jp.md) を基準とし、当該モジュールを含まないクリップ済みプロジェクトにはこれら機能は含まれません。
- [在庫評価](erp-inventory-valuation.jp.md)：在庫数量・金額の記帳境界と検証済み挙動を区別し、設計ビジョンから厳密原価アルゴリズムが全シナリオを網羅していると演繹しないでください。
- [製造・プロジェクト・人事](erp-mfg-project-hr-integration.jp.md)：汎用的な財務集計能力と現行ドメインで実装済みの連携入口を区別してください。producer を持たないモジュールをイベント発行中として描いてはいけません。
- 操作入口は [マスタデータ](usage-master.jp.md)、[販売](usage-sales.jp.md)、[在庫](usage-inventory.jp.md)、[製造](usage-manufacturing.jp.md)、[財務](usage-finance.jp.md) を参照してください。チュートリアル画像やメニューの存在は全経路受入と同義ではありません。
