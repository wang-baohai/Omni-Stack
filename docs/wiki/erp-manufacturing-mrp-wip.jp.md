# 4. 製造実行：MRP 純所要量・製造指図ライフサイクルと WIP 原価

製造実行サービス（omni-manufacturing、ポート 8112）は、「販売需要・購買発注残・現場在庫消費・財務仕掛品（WIP）原価」を繋ぐ中核エンジンです。払出超過・完成入庫の二重計算・工数実績の労務費計上漏れを防ぐため、omni-manufacturing は全 17 業務テーブルに `manufacturing_*` 接頭辞を採用し、MQ ゼロ / Outbox ゼロ / @OperLog ゼロ 構成で、すべてのサービス横断連携を確定的な同期 OpenFeign プロトコルで実行します。

## 一、作業区レートから MRP 資材所要量計画へ

```mermaid
flowchart LR
    RATE["1. 作業区レート<br/>manufacturing_work_center_rate<br/>時間単価＋承認証跡"] --> MRP["2. MRP 純所要量計算<br/>販売需要 - 利用可能在庫 - 購買発注残"]
    MRP -- "発注残品目に SKU マッピング欠落" --> FALL["(materialCode, unit) へフォールバック<br/>非永続の黄色警告を返却"]
    MRP --> WO["3. 製造指図フルライフサイクル<br/>リリース → 払出 → 分単位実績 → 独立検品 → 完成"]
    WO -- "同期 Feign 払出/完成" --> INV["omni-inventory<br/>在庫受払と原価伝票"]
    WO -- "同期 Feign 実績/廃棄" --> FIN["omni-finance<br/>OPERATION/SCRAP voucherId を書戻"]
```

### 1. 基礎技術マスターとフロント/バックエンド境界
- バックエンドでは複数バージョンの部品表（BOM）・工程表・作業区労務/間接費レート（manufacturing_work_center_rate、ratePerHour と rateApprovalRef を記録。レート変更は新規実績報告のみに適用され、完了済み製造指図の原価を遡及再計算することは決してありません）を完全に管理します。
- UI 境界の補足：現在のフロントエンドでは製造概要・作業区レート・生産計画（MRP）・製造指図・指図原価とトレーサビリティの 5 管理画面を提供しており、BOM 登録および製造指図の部材返納は統制されたバックエンド API として提供しています。

### 2. MRP 純所要量計算と未マッピング供給のフォールバック警告
MRP 実行時、ManufacturingPlanServiceImpl は対象需要ウィンドウ内の販売受注需要・現在利用可能在庫・購買発注残供給（omni-procurement の InternalOpenSupplyController を呼出）を集計し、内製指図提案（MAKE）と購買補充提案（BUY）を出力します：
- 工場全体の計画を止めないフォールバック思想：購買発注残の品目に omni-master の SKU マッピングがまだ存在しない場合でも、その発注残供給をスキップ（欠品と誤判定して重複発注を誘発）せず、(materialCode, unit) によるフォールバック照合へ退化させ、log.warn を出力すると同時にレスポンスへ unmappedSupplyWarnings 一覧を返却してフロント上部に黄色警告を表示します（非永続のためマッピング補完後に再実行すれば解消します）。

![MRP 計画提案の展開と実行パラメータダイアログ：法人・倉庫・需要ウィンドウ単位で内製および補充提案を算出](../images/ja-JP/manufacturing-mrp-unmapped-warning.png)

## 二、製造指図の実行・分単位実績報告・独立検品による職務分掌

製造指図は リリース（RELEASE）→ 部材払出（ISSUE）→ 工程実績報告（CONFIRM_OPERATION）→ 検品判定（QC）→ 完成入庫（COMPLETE） の順に厳密に進行します：

1. 部材払出：omni-inventory を同期呼出して原材料在庫を減算し、払出時点の移動加重平均単価で製造指図の材料費を集計するとともに、後続の品質追跡向けに原料ロット番号を記録します。

![製造指図の部材払出ダイアログ：倉庫・業務日・構成 SKU・払出数量・原料ロットを指定](../images/ja-JP/manufacturing-wo-issue-dialog.png)

2. 工程実績報告（工数単位は分）：製造現場は 分 単位で実績工数（confirmedMinutes）を入力し、バックエンドが有効な作業区時間単価から労務費・製造間接費を自動換算して omni-finance へ同期仕訳します。

![製造指図の工程実績報告ダイアログ：分単位の実績工数を入力して労務費・製造間接費を計上](../images/ja-JP/manufacturing-wo-report-minutes-dialog.png)

3. 独立製造検品（SoD 職務分掌）：環境変数 OMNI_INDEPENDENT_MANUFACTURING_QUALITY_TENANT_ID でパイロットテナント向けの独立検品ガードを有効化できます。有効時は検品判定者と指図操作者の分離を強制し、同一人物の自己承認（same_actor）または身元未検証（actor_unverified）を即座に拒否してメトリクス omni_manufacturing_quality_decisions_total に計上します。
4. 完成品入庫とロット系譜トレーサビリティ：検品合格後、omni-inventory を同期呼出して完成品入庫を行い、「完成品ロット ← 消費した原料 SKU およびロット」の完全な系譜を記録し、リコールや品質振り返りに備えます。

![製造指図ロット系譜追跡ダイアログ：完成品ロット FG-TRACE2 が消費した原料 SKU と構成ロットを逆引き](../images/ja-JP/manufacturing-wo-trace-dialog.png)

## 三、WIP 二重経路集計と voucherId の厳密な適用範囲

製造指図原価と財務総勘定元帳を突合する際は、4 種類の原価イベントにおける仕訳主体と voucherId 書戻し仕様を明確に区別してください：

| 原価イベント種別 | 業務アクション | 総勘定元帳の仕訳主体 | 指図原価テーブル voucherId |
|---|---|---|---|
| MATERIAL | 指図部材払出 | omni-inventory が在庫移動 Outbox 経由で仕訳 | 常に null（在庫伝票を参照） |
| OPERATION | 分単位工程実績報告 | omni-manufacturing が omni-finance へ同期仕訳 | 総勘定元帳伝票番号を即時書戻し |
| SCRAP | 製造廃棄計上 | omni-manufacturing が omni-finance へ同期仕訳 | 総勘定元帳伝票番号を即時書戻し |
| COMPLETION | 完成品入庫 | omni-inventory が在庫移動 Outbox 経由で仕訳 | 常に null（在庫伝票を参照） |

- OPERATION または SCRAP の財務同期仕訳が失敗した場合、システムはステータス遷移を遮断し復旧証跡を残します。「指図は完了したが労務費・廃棄費が未計上」という浮いた帳簿を一切許しません。
- フロントの「指図原価とトレーサビリティ」画面では、voucherId は総勘定元帳検索・突合用のプレーンテキストとして表示され、直接リンク遷移は行いません。

![製造指図原価・WIP トレーサビリティ画面：材料/労務集計明細・配賦済原価・期末仕掛残高および伝票番号を表示](../images/ja-JP/manufacturing-cost.png)

## 関連ドキュメント

- 前の章：[3. 在庫受払台帳・3 物理バケットと移動加重平均評価](erp-inventory-valuation.jp.md)
- 次の章：[5. 財務総勘定元帳：自動仕訳・不変伝票・期首切替と月次締めロック](erp-auto-posting-closing.jp.md)
- 日常操作：[製造実行ガイド](usage-manufacturing.jp.md) · 実装仕様：[製造サービス仕様](../manufacturing.jp.md)
