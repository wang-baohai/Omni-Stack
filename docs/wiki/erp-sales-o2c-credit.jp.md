# 2. 販売履行（O2C）・受注 4 重防衛線と取引先与信連動

フルスタック ERP において、販売サービス（omni-sales、ポート 8111）は顧客商談（CRM）・マスターデータ基盤（Master）・倉庫在庫（Inventory）・財務与信/売掛（Finance）の 4 領域が交差するハブに位置します。防衛線の設計が甘いと、「ブラックリスト顧客への販売」「与信限度超過での出荷」「マイナス在庫出荷」「売掛の帰属取引先が特定できない」という 4 大事故が即座に発生します。本章では、omni-sales の Outbox 送信ゼロの同期協調境界・見積作成時 409 マッピング復旧・受注確定の 4 重防衛線・与信凍結/ロールバック補償/返品解除メカニズム を解説します。

## 一、なぜ omni-sales は「Outbox 送信ゼロ＋全面同期ガードレール」を選ぶのか

在庫サービスと異なり、omni-sales は MQ へ業務 Outbox イベントを一切送信しません（税務設定スナップショット erp_tax_configuration_projection など 3 種類の上流参照用プロジェクションを購読するのみです）。販売ライフサイクルの各重要アクションでは、その場で確定的な許可または拒否の裁定を得る必要がある ためです：

```mermaid
sequenceDiagram
    participant UI as 販売担当 / マネージャー
    participant SAL as omni-sales (8111)
    participant MDM as omni-master (8108)
    participant FIN as omni-finance (8110)
    participant INV as omni-inventory (8109)

    UI->>SAL: 1. createQuote() 税込見積を新規作成
    SAL->>MDM: CRM 顧客の ACTIVE 取引先マッピングを同期照会
    alt マッピング欠落
        MDM-->>SAL: マッピングなし
        SAL-->>UI: 409 MASTER_MAPPING_MISSING:CRM:CUSTOMER:{id}
    else マッピング有効
        SAL-->>UI: 税率スナップショット付き見積下書きを生成
    end

    UI->>SAL: 2. confirmQuote() 受注確定（4 重防衛線）
    SAL->>MDM: 防衛線 1-2：法人権限＋取引先未ブロック/有効/法人紐付済
    SAL->>FIN: 防衛線 3-4：延滞売掛ハードブロック＋SO_FREEZE 与信同期凍結
    SAL->>SAL: ローカル DB に sal_order (credit_frozen=1) を保存<br/>TransactionSynchronization ロールバック補償解除を登録

    UI->>SAL: 3. reserve / deliver / returnGoods
    SAL->>INV: 在庫引当・出荷引渡・返品入庫を同期呼出
    INV-->>FIN: Outbox 非同期で売上原価の在庫仕訳を通知
    SAL->>FIN: returnGoods のみ SO_RETURN_UNFREEZE で与信を解除
    FIN->>SAL: 財務側から履行伝票を同期取得して売掛請求書を発行
```

## 二、見積作成（createQuote）：税率スナップショットと 409 マッピング事前遮断

### 1. 税込見積と任意の projectId
見積伝票の作成時、ローカルの参照用プロジェクション erp_tax_configuration_projection から対象法人・通貨の承認公開済み売上税率設定を取得し、見積明細へスナップショット（taxSnapshot）として固定します。これにより将来の税率改定が過去の見積伝票へ遡及変更されるのを防ぎます。また、明細行レベルで任意のプロジェクト projectId を紐付けられ、プロジェクト損益ダッシュボードでのモジュール横断売上集計に活用できます。

![税込販売見積の新規作成ダイアログ：商談 ID・法人・通貨・SKU・プロジェクト・税務設定を入力](../images/ja-JP/sales-quote-create-dialog.png)

### 2. なぜ受注変換時ではなく createQuote 段階で 409 遮断するのか？
CRM で新規登録された顧客の非同期マスター同期が未完了、または既存顧客に ACTIVE な取引先マッピングが欠落している場合、SalesOrderServiceImpl.createQuote() は即座に業務コード 409 と構造化診断プレフィックス `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<customerId>` を返して遮断します。これにより、長い見積承認フローを通した後に受注変換の最終段階で取引先マスター不足に気付く手戻りを防ぎます。/admin/master/source-mapping でマッピングを補完して再送信すれば正常に復旧できます。

![顧客マスターデータマッピング欠落時の見積作成 409 遮断画面：サーバ側で書込を拒否し追跡可能な診断コードを返却](../images/ja-JP/sales-quote-409-mapping-guide.png)

## 三、受注確定（confirmQuote）の 4 重防衛線とトランザクション補償

「受注確定」をクリックすると、omni-sales は厳密な順序で 4 重の防衛線を実行し、いずれか 1 つでも失敗すれば即座に Fail-Closed で遮断します：

1. 法人アクセス権限ガード：操作担当者が対象法人に対する操作権限を持つことを厳格に検証します（パイロット迂回なし）。
2. 取引先適格性および法人紐付けガード：omni-master を同期呼出し、取引先が直交ブラックリストに入っていないこと、承認が有効であること、業務ステータスがアクティブであること、および対象法人との有効な紐付け（md_partner_legal_entity）が存在することを確認します。
3. 延滞売掛ハードブロック：omni-finance を同期呼出し、対象法人下で当該取引先に受注遮断ポリシーを発動する延滞売掛残高がないか確認します。
4. 与信資金プールの同期凍結とロールバック補償：
   - 外部取引先（isInternal != 1、自社法人から自動同期された `INT-*` 内部取引先は外部与信対象外）に対し、確定的な冪等キー SO_FREEZE:Q{quoteId}:{confirmRequestId} で omni-finance を同期呼出して与信枠を凍結し、sal_order に credit_frozen = 1 を記録します。
   - 分散整合性の安全網：Spring の TransactionSynchronization.afterCompletion(STATUS_ROLLED_BACK) コールバックを登録し、omni-sales のローカル DB コミットが失敗してロールバックした場合は即座に補償解除を実行して占有済みの与信枠を解放し、「ゴースト凍結」を防止します。

## 四、履行出荷・顧客返品・期首未決済受注インポート

受注確定後は履行フェーズへ進み、すべての出荷および返品アクションに冪等キー actionId が付与され、詳細ドロワー上で履行履歴と在庫仕訳レシート（StockPostingResults）を確認できます：

![販売受注詳細ドロワー画面：受注明細・出荷/返品アクションおよび関連在庫移動の仕訳レシートを表示](../images/ja-JP/sales-order-detail-drawer.png)

- 在庫引当（reserve）は与信を一切解除しない：引当は omni-inventory の利用可能在庫内で reservedQty の占有を割り当てるだけであり、顧客の債権エクスポージャーを変えません。
- 出荷引渡（deliver）：利用可能在庫を同期減算し、在庫側から非同期 Outbox で財務へ売上原価の計上を通知します。売掛請求書の発行は財務「売掛債権」側から能動的に履行伝票を取得して完了します。
- 顧客返品（returnGoods）：計上済みの元 deliverActionId の参照を必須とし、まず同期で返品入庫を完了した上で、credit_frozen == 1 の受注に対して SO_RETURN_UNFREEZE:{orderId}:{actionId} で該当与信枠を正確に解放します。

![顧客返品ダイアログ画面：在庫返品と与信解除の重複防止のため元出荷アクション ID の指定を強制](../images/ja-JP/sales-order-return-dialog.png)

- 期首未決済販売受注インポート：POST /api/sales/order/opening（sales:order:opening 権限必須）により本稼働前の未決済受注を一括取込でき、財務の 4 次元期首切替突合へ組み込まれます。

## 関連ドキュメント

- 前の章：[1. ERP 全体アーキテクチャと 7 サービスの協業境界](erp-architecture-panorama.jp.md)
- 次の章：[3. 在庫受払台帳・3 物理バケットと移動加重平均評価](erp-inventory-valuation.jp.md)
- 日常操作：[販売管理ガイド](usage-sales.jp.md) · 実装仕様：[販売サービス仕様](../sales.jp.md)
