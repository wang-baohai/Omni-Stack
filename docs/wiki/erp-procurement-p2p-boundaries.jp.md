# 購買フルチェーン（P2P）アーキテクチャ、集約権限とサービス間境界

購買実行（Procure-to-Pay：P2P）は企業の支出が最も集中する業務プロセスです。購買依頼が金額に応じた承認ルートを通らなかったり、見積比較と発注先決定が記録されなかったり、あるいは入荷検収と品質検査を同一担当者が兼務したりすれば、予算逸脱・談合・帳簿と現物の不一致が直ちに発生します。

本稿は**ERP 総合特集（WIKI-14）**における購買実行ドメインの深掘りアーキテクチャ編として、**L1–L7** に沿って `omni-procurement`（8106）が **SRM サプライヤー基盤**と **Workflow 承認エンジン**を受け止め、下流の**在庫（`omni-inventory`）・固定資産（`omni-asset`）・財務（`omni-finance`）**へクリーンに伝票を引き渡す仕組みを解説します。

---

## 1. L1–L3 概念位置づけ、エンドツーエンド P2P フローと責務境界

### 1.1 購買フルチェーンの 7 つの中核ステップ

```mermaid
flowchart LR
    M["1. 品目・カテゴリカタログ<br/>proc_material / category"] --> REQ["2. 購買依頼<br/>proc_requisition (requester_*)"]
    REQ -->|"カテゴリ+金額でルーティング"| WF["3. 承認ワークフロー<br/>omni-workflow (8103)"]
    WF -->|"APPROVED 書き戻し"| RFQ["4. 見積依頼と比較検討<br/>proc_rfq + SRM ポータル見積"]
    RFQ -->|"発注先決定 / または直接発注"| PO["5. 購買発注<br/>proc_purchase_order (owner_*)"]
    PO --> GR["6. 入荷検収と独立品質検査<br/>proc_goods_receipt (SoD 職務分離)"]
    GR -->|"Outbox イベント"| INV["7A. 在庫入庫<br/>omni-inventory"]
    GR -->|"PASS + assetManaged"| AST["7B. 固定資産カード起票<br/>omni-asset"]
    GR -->|"3 ウェイマッチング元伝票"| FIN["7C. 買掛仮計上と決済<br/>omni-finance"]
```

### 1.2 明確なサービス間設計トレードオフ

| プロセス段階 | 唯一の権威サービス | なぜ `omni-procurement` に詰め込まないのか？ |
|---|---|---|
| サプライヤー資格とポータル見積 | `omni-srm`（8105） | サプライヤー審査・評価・リスクスコアは独立したガバナンス閉ループであり、購買側は `APPROVED` サプライヤー照会と見積スナップショット同期に徹する |
| 承認モデルと実行インスタンス | `omni-workflow`（8103） | 購買 DB への Flowable 埋め込みは厳禁。購買側は `proc_approval_route` でモデルバージョンを解決し、内部 API で冪等起動して完了イベントを消費する |
| 実物在庫と移動平均原価 | `omni-inventory`（8109） | 入荷確認後にイベント駆動で倉庫入庫と原価再計算を行い、購買側は在庫残高を直接保持しない |
| 固定資産の実物カード | `omni-asset`（8107） | `qualityStatus=PASS && assetManaged=true` かつ厳密な正整数数量の入庫明細のみ資産起票をトリガーし、資産台帳を独立維持する |
| 3 ウェイマッチング・請求・支払 | `omni-finance`（8110） | PO・入庫伝票・請求書の 3 点照合および会計仕訳は総勘定元帳・債権債務ドメインが一元統制する |

---

## 2. L4 業務アーキテクチャ：集約能力マトリクスと独立品質検査の SoD 防衛線

| 集約モジュール | コア業務能力 | 主なコンプライアンス・統制特性 |
|---|---|---|
| **設定と承認ルート（Config & Route）** | テナント既定通貨、カテゴリ＋金額帯ごとの承認モデル照合 | テナント共有設定。カテゴリ・金額に応じて異なる承認フローへ自動振り分け |
| **品目カタログ（Material）** | 多階層品目カテゴリツリー、SKU／品目属性、`assetManaged` 資産対象フラグ | テナント共有とし、`omni-master` のマスタ参照と整合 |
| **購買依頼（Requisition）** | 要求部門からの起票、明細行、ワークフロー起動およびリトライ監視 | **依頼者（`requester_*`）** を基準に行レベルデータ権限を適用 |
| **見積依頼・比較（RFQ）** | 複数の `APPROVED` サプライヤーへの招待、SRM ポータル見積集約、比較・発注先決定 | 見積スナップショットと明細を固定し、明細分割または一括アワードによる PO 生成に対応 |
| **購買発注・契約（PO & Contract）** | 通常アワード発注、直接発注、基本契約、期首未着購買インポート、クローズおよび返品・交換補充発注 | 単価・税率スナップショットを凍結し、後続の財務 3 ウェイマッチング照合を支援 |
| **入荷検収・独立品質検査（Goods Receipt）** | 発注に対する入荷記録、独立品質検査判定（`PASS / REJECTED`）、返品連動 | **職務分離（SoD）**：入荷確認者と独立品質検査判定者が同一アカウントであることを厳禁（違反時は拒否し `omni_procurement_receipt_quality_denials_total` を計上） |

---

## 3. L5 アプリケーションアーキテクチャ：同期検証 × 非同期疎結合トポロジー

```mermaid
flowchart TB
    UI["omni-frontend<br/>views/procurement/**"] --> GW["omni-gateway :8102"]
    GW -->|"/api/procurement/**"| PROC["omni-procurement :8106<br/>管理口 19906 · エグゼキュータ 9906"]

    PROC -->|"OpenFeign 身元/DataScope"| Auth["omni-auth :8100"]
    PROC -->|"OpenFeign サプライヤー/見積"| SRM["omni-srm :8105"]
    PROC -->|"OpenFeign 法人/品目参照"| Master["omni-master :8108"]
    PROC -->|"OpenFeign 冪等承認起動"| WF["omni-workflow :8103"]

    PROC --> DB[("omni_procurement MySQL")]
    PROC --> Outbox["sys_mq_message<br/>(mqRelayHandler で配信)"] --> MQ["RocketMQ"]

    WF -->|"workflow.process.completed.v1"| MQ
    MQ -->|"proc_event_inbox 冪等消費"| PROC
    MQ -->|"合格資産入庫イベント"| AST["omni-asset :8107"]
    MQ -->|"入荷検収入庫イベント"| INV["omni-inventory :8109"]
    FIN["omni-finance :8110"] -->|"3 ウェイマッチング / 税務スナップショット照合"| PROC
```

---

## 4. L6 データアーキテクチャ：主要伝票チェーン ER モデルと集約別権限カラムマッピング

```mermaid
erDiagram
    proc_material_category ||--o{ proc_material : "品目を分類"
    proc_approval_route ||--o{ proc_requisition : "承認モデルを決定"
    proc_requisition ||--o{ proc_requisition_line : "依頼明細を保有"
    proc_requisition ||--o{ proc_rfq : "見積依頼を起票"
    proc_rfq ||--o{ proc_rfq_line : "見積明細を保有"
    proc_rfq ||--o{ proc_rfq_supplier : "サプライヤーを招待"
    proc_rfq ||--o| proc_purchase_order : "PO を発注決定"
    proc_purchase_order ||--o{ proc_purchase_order_line : "発注明細を保有"
    proc_purchase_order ||--o{ proc_goods_receipt : "入荷を受付"
    proc_goods_receipt ||--o{ proc_goods_receipt_line : "入庫明細を保有"

    proc_requisition {
        bigint id PK
        bigint tenant_id
        varchar req_no UK
        bigint requester_user_id "SELF 範囲カラム"
        bigint requester_unit_id "DEPT 範囲カラム"
        varchar status
        int version
    }
    proc_purchase_order {
        bigint id PK
        bigint tenant_id
        varchar po_no UK
        bigint supplier_id
        bigint owner_user_id "SELF 範囲カラム"
        bigint owner_unit_id "DEPT 範囲カラム"
        decimal total_amount
        varchar status
        int version
    }
    proc_goods_receipt_line {
        bigint id PK
        bigint tenant_id
        bigint gr_id FK
        bigint po_line_id FK
        varchar quality_status "PENDING/PASS/REJECTED"
        tinyint asset_managed "1=資産カード起票対象"
        decimal received_qty
    }
```

### 集約固有の行レベル DataScope マッピング（中核設計）

全テーブルが一律に `owner_*` を使う CRM とは異なり、購買ドメインでは伝票種別によって「業務帰属の意味」が異なるため、`ProcurementDataPermissionHandler` は**集約別カラムマッピング**を採用しています。

| テーブル／集約 | 行レベルデータ権限カラムマッピング | 説明 |
|---|---|---|
| `proc_requisition`（購買依頼） | **`requester_user_id` / `requester_unit_id`** | 要求部門の一般従業員は「自身が起票した購買依頼」を参照 |
| `proc_rfq`、`proc_purchase_order`、`proc_goods_receipt` | **`owner_user_id` / `owner_unit_id`** | 購買バイヤーは「自身が担当する見積依頼・購買発注・入荷検収」を参照 |
| 各伝票明細（`*_line` / `proc_rfq_supplier`） | **集約ルート経由で継承** | 明細テーブルに冗長な owner カラムを持たず、ヘッダーと明細の可視性を 100% 一致させる |
| 品目・カテゴリ・承認ルート・テナント設定 | **`TenantLine` のみ（テナント共有）** | 全社で統一された品目カタログと承認ルールを共有 |
| `sys_mq_message` | **`TenantLine` および `DataPermission` から除外** | テナント横断の Outbox 非同期リレー配信を保証 |

---

## 5. L7 技術アーキテクチャ：Flowable 非依存ガード、イベント補償と可観測性メトリクス

1. **Flowable 依存ゼロの鉄則**：`omni-procurement/pom.xml` に `omni-common-workflow` や Flowable 依存を追加することは厳禁です。ワークフロー起動失敗時は統制リトライ機構がメトリクス `omni_procurement_workflow_start_retries_total` を記録します。
2. **二重経路による資産カード起票漏れ防止**：入荷品質検査に合格すると、主経路として Outbox 経由で高信頼イベントを発行し `omni-asset` へ起票を通知します。さらに極端な履歴欠損シナリオに備え、`omni-asset` 側が冪等に突合補完できる内部候補 API も保持しており、`omni-asset` の二重一意キーによって重複起票を防ぎます。
3. **組み込み ERP 専用可観測性メトリクス**：購買サービスは次の低カーディナリティ Prometheus 指標をネイティブ公開し、Grafana の `Service RED` ダッシュボードへ直結しています。
   - `omni_procurement_receipt_quality_lines_total{status}`（品質検査の `pending / released / rejected` 明細件数）
   - `omni_procurement_receipt_quality_denials_total{result}`（独立品質検査 SoD 遮断 `same_actor / actor_unverified`）
   - `omni_procurement_purchase_returns_total{result}`（返品および交換補充発注の遷移件数）
4. **金額精度契約**：下流の資産・財務へ引き渡す入荷単価および金額は一貫して**十進数文字列**で転送し、JSON 浮動小数点の丸め誤差を根絶します。

---

## 関連記事

- [購買フルチェーン操作チュートリアル](./usage-procurement.jp.md)
- [固定資産全ライフサイクルとアトミック占有ロックアーキテクチャ](./erp-asset-lifecycle-and-occupancy.jp.md)
- [SRM サプライヤー全ライフサイクルとポータル Saga](./erp-srm-lifecycle-and-portal-saga.jp.md)
- [購買実行エンジニアリング事実文書](../procurement.jp.md)
