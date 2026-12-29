# 3. 在庫受払台帳・3 物理バケットと移動加重平均評価

在庫システムを初めて設計するとき、多くの開発者はまず stock(sku_id, qty) テーブルを作り、入庫で加算・出庫で減算・棚卸差異があれば手動 UPDATE で実棚数に書き換える発想に至ります。一見シンプルですが、稼働初月の月次締めで経理から大量の伝票を突き付けられ、「倉庫から 30 万円分の商品が消えているのに、システムに記録が一切残っていないのはなぜか？」と問われて破綻します。

Omni-Stack の在庫サービス（omni-inventory、ポート 8109）は、不変の在庫受払明細台帳（inv_stock_movement）＋ 3 排他物理バケットと販売引当の分離 ＋ 移動加重平均原価 ＋ 残高ゼロ化端数吸収保護 ＋ 2 段階棚卸承認 という 5 大メカニズムにより、帳簿と実棚の不整合・評価単価の破綻・不正な直接修正を根絶します。

## 一、なぜ残高テーブルは真実ではないのか：3 物理バケットと引当占有の全体像

omni-inventory では、在庫残高テーブル（inv_stock_balance）はリアルタイムプロジェクションであり、不変の在庫移動明細テーブル（inv_stock_movement）こそが監査上の真実 です。入荷・検品合格・不合格・販売引当・出荷引渡・製造払出・完成入庫・棚卸調整のすべての操作は、一意の冪等キー sourceActionId を伴う受払明細を生成しなければなりません：

```mermaid
stateDiagram-v2
    [*] --> 検品待バケット_pendingQty: 購買入荷を検品待へ計上
    検品待バケット_pendingQty --> 利用可能バケット_availableQty: 検品合格（avgCost 再計算）
    検品待バケット_pendingQty --> 不合格バケット_rejectedQty: 検品不合格を拒否バケットへ振替
    利用可能バケット_availableQty --> 販売引当占有_reservedQty: 販売受注引当（自由在庫 = available - reserved）
    販売引当占有_reservedQty --> 正式出荷: availableQty & reservedQty 減算<br/>時点の avgCost で原価計上
    利用可能バケット_availableQty --> 製造払出: 同期 Feign 減算（マイナス在庫厳禁）
    利用可能バケット_availableQty --> 棚卸調整明細: 棚卸過不足の不変明細生成 → 財務 2 段階承認へ
```

### 混同しやすい 2 つの境界

1. 3 物理バケット＋販売引当占有（合算しない）：inv_stock_balance の 3 つの排他的な物理バケットは pendingQty（検品待）・availableQty（利用可能）・rejectedQty（不合格）です。reservedQty は第 4 の物理バケットではなく、availableQty 内部における販売受注の引当占有 です（自由利用可能数 = availableQty - reservedQty。現時点で製造指図の引当は含みません）。
2. 倉庫とロケーションの現行ガバナンス境界：物理倉庫（inv_warehouse）と配下ロケーション（inv_location）には独立した参照データ管理画面が提供されていますが、ロケーションは現時点では参照マスターとしての管理に留まり、帳簿在庫残高および入出庫評価の集計軸にはまだ組み込まれていません。

![倉庫・ロケーション管理および新規倉庫作成ダイアログ画面](../images/ja-JP/inventory-warehouse-create-dialog.png)

## 二、なぜマイナス在庫と残高直接更新を厳禁とするのか？

::: warning マイナス在庫が招く致命的な破綻：移動加重平均原価が一瞬で壊れる
仮に在庫が -5 個・金額 -500 円までマイナス計上されることを許し、その後単価 120 円の商品を 5 個（合計 600 円）新規入庫したとします。数量は 0 個に戻りますが、在庫評価額は +100 円となります——倉庫に商品は 1 個もないのに、帳簿上だけ 100 円の架空棚卸資産が残ってしまうのです！ これが、エンタープライズ ERP において「マイナス在庫禁止」を行ロックと業務ルールの二重レッドラインとして強制する根本理由です。
:::

### 移動加重平均・ゼロ化端数吸収・履歴再計算

- 入庫時の再計算式：合格入庫のたびに 新単価 = (元在庫金額 + 今回入庫金額) / (元利用可能数 + 今回入庫数) で avgCost を即時更新します。数量・単価・金額カラムは DB で DECIMAL を使用し、JSON 契約では 10 進文字列で伝送します。
- ゼロ化出庫時の端数吸収保護（`<= 0.01`）：分割出庫の端数丸めにより、最終出庫で数量が 0 になる際に微小な端数が残る場合があります。システムは `<= 0.01` の微小端数を自動吸収し（メトリクス omni_inventory_issue_rounding_total{result="absorbed"} を計上）、上限を超える端数や評価異常を検知した場合は出庫を即座に拒否して inv_issue_valuation_exception 異常テーブルへ記録します。また、統制された履歴評価再計算もサポートしています。

![リアルタイム在庫残高および移動加重平均単価画面](../images/ja-JP/inventory-balance-avg-cost.png)

## 三、順序逆転検品の自動リトライ・期首残高設定・2 段階棚卸クローズ

### 1. 購買の順序逆転検品リトライ（warehouseReceiptRetryHandler）
分散非同期環境では、購買の「検品合格」イベントが「入荷入庫」イベントより先に在庫サービスへ到達することがあります。システムは破棄やデッドレター化せず waiting_receipt 状態で安全に保留し、omni-inventory の XXL-JOB システムタスク warehouseReceiptRetryHandler（ポート 9909）が定期スキャンして入荷着地後に自動で入庫処理を継続します。一連の処理は omni_inbox_operations_total{destination="inventory-warehouse-receipt"} メトリクスで観測可能です。

### 2. 財務主導の期首在庫登録
本稼働前の期首在庫はテーブルへの手動書込ではなく、財務の統合期首切替フローから /api/internal/inventory/openings を呼び出して inv_opening_batch に登録し、財務総勘定元帳の期首残高と厳密に整合させます。

### 3. 棚卸差異の 2 段階承認クローズ
実地棚卸で過不足を検出した際は、「在庫棚卸」画面で実棚数と理由を入力します：
1. 第 1 段階（在庫確定）：不変の棚卸移動明細（inv_stock_movement）を即時生成し、Outbox トピック inventory-stock-movement-event 経由で omni-finance へ送信して仮勘定の保留仕訳を起票（fin_stocktake_pending に登録）。
2. 第 2 段階（財務承認・再分類）：財務が「棚卸差異会計」で専用承認フロー erp-stocktake-resolution を起票し、ERP_STOCKTAKE_APPROVER の承認後に再分類仕訳を生成して仮勘定残高を精算します。これにより倉庫担当者による棚卸欠損の独断処理を防ぎます。

![在庫棚卸入力ダイアログ画面：実棚数・参照伝票番号・差異理由を入力して不変明細を生成](../images/ja-JP/inventory-stocktake-dialog.png)

![在庫棚卸結果追跡画面：帳簿数・実棚数・差異数・調整金額および関連不変移動明細 ID を表示](../images/ja-JP/inventory-stocktake-result.png)

## 関連ドキュメント

- 前の章：[2. 販売履行（O2C）・受注 4 重防衛線と取引先与信連動](erp-sales-o2c-credit.jp.md)
- 次の章：[4. 製造実行：MRP 純所要量・製造指図ライフサイクルと WIP 原価](erp-manufacturing-mrp-wip.jp.md)
- 日常操作：[倉庫・在庫管理ガイド](usage-inventory.jp.md) · 実装仕様：[在庫サービス仕様](../inventory.jp.md)
