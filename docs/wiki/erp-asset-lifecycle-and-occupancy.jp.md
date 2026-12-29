# 固定資産全ライフサイクル、アトミック占有ロックと 4 層アーキテクチャ

企業が巨額を投じて購入したサーバー、ノート PC、生産設備も、購買入庫伝票や Excel 台帳のままで放置すれば、「誰が持ち出したか追えない」「同一機器に対して移動申請と廃棄申請が同時に走る」「財務帳簿には残存価額があるのに現物が消えている」といった資産管理のブラックホールに陥ります。

本稿は**ERP 総合特集（WIKI-14）**における資産管理ドメインの深掘りアーキテクチャ編として、**L1–L7** に沿って `omni-asset`（8107）が**購買入庫からの自動資産カード起票（二重冪等）**、**管理ビューと個人利用の二重所有権分離**、および**移動・処分で共有するアトミック占有ロックによる同時実行競合防止**をどう実現しているかを解説します。

---

## 1. L1–L3 概念位置づけ、資産全ライフサイクルと中核設計思想

### 1.1 1 台の固定資産のライフサイクル全体像

```mermaid
stateDiagram-v2
    [*] --> IN_STOCK : 購買合格入庫からの自動起票 / 期首現物インポート / 手動起票
    IN_STOCK --> PENDING_ACCEPT : 管理者が利用者へ割当
    PENDING_ACCEPT --> IN_USE : 利用者が受領確認 (current_user_id)
    PENDING_ACCEPT --> IN_STOCK : 割当取消 / 差戻し
    IN_USE --> IN_STOCK : 利用者が返却申請し入庫検収
    IN_STOCK --> TRANSFERRING : 移動承認を起票 (アトミック占有 active_operation)
    IN_USE --> TRANSFERRING : 移動承認を起票 (アトミック占有 active_operation)
    TRANSFERRING --> IN_STOCK : 承認通過で移動完了 / 却下・取消時は previous_asset_status へ復元
    TRANSFERRING --> IN_USE : 承認通過(利用者指定あり) / 却下・取消時は previous_asset_status へ復元
    IN_STOCK --> DISPOSING : 廃棄・処分承認を起票 (アトミック占有 active_operation)
    IN_USE --> DISPOSING : 廃棄・処分承認を起票 (アトミック占有 active_operation)
    DISPOSING --> DISPOSED : 承認通過で処分完了 (終端状態)
    DISPOSING --> IN_STOCK : 却下・取消時は同一トランザクションで元状態へ復元し占有解除
    DISPOSING --> IN_USE : 却下・取消時は同一トランザクションで元状態へ復元し占有解除
    DISPOSED --> [*]
```

### 1.2 陥りやすい 3 つの設計難題と Omni-Stack の抜本解決策

1. **難題 1：同じ購買入庫イベントが MQ から 2 回配信されたらどうなるか？**
   - 解法：**二重冪等防衛線**——受信トレイ `ast_inbox_event` が `(consumer_name, event_id)` で同一イベントの再配送を遮断し、さらに資産主表 `ast_asset` に `(tenant_id, source_gr_line_id, source_unit_sequence)` の一意インデックスを設けることで、イベント ID が変わったり履歴補償が走ったりしても、現物 1 台につき最大 1 枚の資産カードしか生成されません。
2. **難題 2：資産を管理する総務担当者と、資産を借りている従業員の権限カラムが混ざったらどうなるか？**
   - 解法：**管理所有権と利用所有権の物理カラム分離**——`owner_user_id / owner_unit_id` は管理台帳の DataScope フィルタに専念させ、`current_user_id / current_unit_id` は「マイ資産」・受領確認・返却申請専用とすることで、両者の書き込み権限を決して混同しません。
3. **難題 3：部門長が移動承認を進めている最中に、総務担当者が同じ機器の廃棄申請を出したらどうなるか？**
   - 解法：**単一テーブル上のアトミック占有ロック（Active Operation Occupancy）**——`ast_asset` 主表に `active_operation_type`、`active_operation_id`、`previous_asset_status` を保持し、移動または処分を起票する前に占有権を奪取することで、1 台の資産につき同時に進行できる承認フローを常に最大 1 本へ制限します。

---

## 2. L4 業務アーキテクチャ：6 大能力ドメインとサービス間帳実連携

| 能力ドメイン | 中核責務 | 連携先マイクロサービス |
|---|---|---|
| **購買入庫自動起票** | 合格購買入庫イベントを購読し、`qualityStatus=PASS && assetManaged=true` かつ**厳密な正整数数量**の明細のみを個別カードへ展開して登録 | `omni-procurement`（Outbox イベント + 統制済み履歴補償） |
| **資産台帳と履歴** | 現物カード管理（採番 `AST-<id>`）、不変変更履歴 `ast_asset_history`、サプライヤー名称スナップショット | `omni-srm`（`APPROVED` サプライヤー候補照会） |
| **割当・受領・返却** | 管理者割当 → 従業員本人の「マイ資産」受領確認 → 退職・遊休時の返却 | `omni-auth`（ユーザー・組織帰属の検証） |
| **移動・処分承認** | 部門間移動（`asset-transfer`）、廃棄・除却処分（`asset-disposal`） | `omni-workflow`（Flowable 非侵入、冪等起動＋完了イベント消費） |
| **実地棚卸と財務連携** | `ast_stocktake` 資産棚卸、棚卸減耗の差異処分、および財務固定資産補助元帳の減価償却へ引き継ぐ期首現物インポート | `omni-master`（権威法人）+ `omni-finance`（補助元帳減価償却・仕訳計上） |

---

## 3. L5 アプリケーションアーキテクチャ：マイクロサービス協調トポロジー（エンジン非内蔵）

```mermaid
flowchart TB
    UI["omni-frontend<br/>views/asset/**（管理台帳 + マイ資産）"] --> GW["omni-gateway :8102"]
    GW -->|"/api/asset/**"| AST["omni-asset :8107<br/>管理口 19907 · エグゼキュータ 9907"]

    AST -->|"身元/DataScope"| Auth["omni-auth :8100"]
    AST -->|"APPROVED サプライヤー候補"| SRM["omni-srm :8105"]
    AST -->|"権威法人と取扱範囲"| Master["omni-master :8108"]
    AST -->|"asset-transfer / asset-disposal"| WF["omni-workflow :8103"]
    FIN["omni-finance :8110"] -->|"期首現物ソースの読み取り専用取得"| AST

    PROC["omni-procurement :8106"] -->|"合格入庫 Outbox イベント"| MQ["RocketMQ"]
    WF -->|"workflow.process.completed.v1"| MQ
    MQ -->|"ast_inbox_event 冪等消費"| AST
    AST --> DB[("omni_asset MySQL")]
```

---

## 4. L6 データアーキテクチャ：コア資産テーブル ER モデルと金額文字列契約

```mermaid
erDiagram
    ast_asset ||--o{ ast_asset_history : "不変履歴を追記"
    ast_asset ||--o{ ast_transfer : "active_op で占有ロック"
    ast_asset ||--o{ ast_disposal : "active_op で占有ロック"
    ast_stocktake ||--o{ ast_stocktake_item : "棚卸対象を計上"
    ast_asset ||--o{ ast_stocktake_item : "棚卸明細から参照"

    ast_asset {
        bigint id PK
        bigint tenant_id
        varchar asset_no UK "AST-id テナント内一意"
        bigint owner_user_id "管理ビュー DataScope"
        bigint owner_unit_id
        bigint current_user_id "マイ資産・受領・返却の固定カラム"
        bigint current_unit_id
        varchar status "IN_STOCK/PENDING_ACCEPT/IN_USE/TRANSFERRING/DISPOSING/DISPOSED"
        varchar previous_asset_status "取消・却下時に無損失復元"
        varchar active_operation_type "TRANSFER/DISPOSAL/NULL"
        bigint active_operation_id "アトミック占有伝票 ID"
        bigint source_gr_line_id UK "unit_sequence と合わせて二重冪等キー"
        int source_unit_sequence UK
        decimal purchase_amount "DECIMAL(18,2)"
        decimal residual_value "DECIMAL(18,2)"
        int version
    }
    ast_inbox_event {
        bigint id PK
        bigint tenant_id
        varchar consumer_name UK
        varchar event_id UK
        varchar process_status
    }
```

### データ・転送の 4 つの厳格契約

1. **金額フィールドは必ず JSON 十進数文字列で転送**：`purchaseAmount`、`residualValue`、および購買イベント由来の単価は、すべての API リクエスト／レスポンスと MQ ペイロードで **JSON Decimal String**（例：`"12999.00"`）を使用し、**JSON 数値（number）としての転送を厳禁**とすることで JavaScript の倍精度浮動小数点誤差を根絶します。
2. **入庫起票の厳格な受入条件**：`qualityStatus == "PASS"` かつ `assetManaged == true` かつ `assetQuantity` が**厳密な正の整数**（例：`1.5` や `0` は拒否）である場合にのみ、`1..N` の `source_unit_sequence` を振って `N` 枚の独立した現物カードへ展開します。
3. **通貨別の独立集計**：資産サマリーの取得価額は通貨単位ごとに集計し、財務確認のない暗黙の為替換算は行いません。
4. **テナントインターセプト許可範囲**：`TenantLine` は `ast_*` テーブルのみを対象とし、`sys_mq_message` は除外します。移動・処分・棚卸の子レコードは `ast_asset` 経由で可視性を継承します。

---

## 5. L7 技術アーキテクチャ：アトミック占有の状態復元とエンジン非侵入ガード

### 5.1 アトミック占有ロック（Occupancy）と同一トランザクション復元機構

移動または処分を起票する際、サービス層はローカルトランザクション内で次の条件付き更新を実行します。

```sql
UPDATE ast_asset
SET previous_asset_status = status,
    status = 'TRANSFERRING', -- または 'DISPOSING'
    active_operation_type = 'TRANSFER',
    active_operation_id = #{opId},
    version = version + 1
WHERE id = #{assetId}
  AND tenant_id = #{tenantId}
  AND active_operation_type IS NULL
  AND status IN ('IN_STOCK', 'IN_USE')
  AND version = #{version}
```

- 更新影響行数が `0` の場合、同時承認競合または不正状態と即座に判定して業務競合例外を送出します。
- `omni-workflow` から `REJECTED` または起票者 `CANCELLED` が通知された際、コンシューマーは**同一ローカルトランザクション内**で「申請伝票の終端化」「`ast_asset.status` を `previous_asset_status` へ正確に復元」「`active_operation_type / active_operation_id / previous_asset_status` のクリアおよび不変の `ast_asset_history` 記録」を同時に完了させ、「承認却下されたのに資産が移動中のまま永久凍結する」デッドロックを防ぎます。

### 5.2 Flowable ゼロと二軌ビュー分離

- `omni-asset` に `omni-common-workflow` を導入することは厳禁です。
- 管理ビューと従業員の「マイ資産」は完全に分離された 2 系統のクエリ経路を持ちます。管理ビューは `@ServiceDataScope` で `owner_user_id / owner_unit_id` を絞り込む一方、「マイ資産」・受領確認・返却申請は強制的に `current_user_id = currentUser` へ固定し、部門管理者が従業員に成り代わって機器の受領確認ボタンを押してしまう越権操作を防止します。

---

## 関連記事

- [固定資産管理操作チュートリアル](./usage-asset.jp.md)
- [購買フルチェーン（P2P）アーキテクチャと承認境界](./erp-procurement-p2p-boundaries.jp.md)
- [承認ワークフロー 4 層アーキテクチャとデータモデル](./workflow-architecture-and-data.jp.md)
- [固定資産エンジニアリング事実文書](../asset.jp.md)
