# 6. 債権債務決済・ゼロトレランス三者照合・与信プールと銀行税務消込

総勘定元帳エンジンが財務の「心臓」だとすれば、債権債務決済（finance:ap-ar）と資金・税務（finance:treasury-tax）は外部の顧客・仕入先・銀行・税務システムと繋がる「動脈」です。本章では、omni-finance における 購買ゼロトレランス三者照合・3 層継承決済ルールと取引先専用為替レート・与信資金プール（方式 A 前受金バッファと AR 入金取消の同一トランザクションロールバック）・6 テーブル行レベル法人データ権限分離、および銀行/税務消込クローズ を解説します。

## 一、購買買掛：ゼロトレランス三者照合と承認再照合

企業の購買資金流出で最も多い抜け穴は、仕入先請求書が実際の合格入荷数量より数点多く請求されたり、単価がひそかに引き上げられたりしているにもかかわらず、経理が照合せずにそのまま計上・支払してしまうケースです。omni-finance は購買買掛請求書に対し、PO（購買発注）／ GR（合格入荷伝票）／ Invoice（仕入先請求書）のゼロトレランス三者照合 を徹底します：

```mermaid
flowchart LR
    INV["仕入先請求書登録"] --> MATCH{"三者ゼロトレランス照合<br/>PO / GR / Invoice の数量・単価"}
    MATCH -- "完全一致" --> AP["入荷仮計上を消込<br/>正式買掛＋総勘定元帳伝票を生成"]
    MATCH -- "数量超過または単価差異" --> EX["差異異常キューへ隔離<br/>fin_invoice_exception (OPEN)"]
    EX -- "監査証跡と修正理由を入力し再照合" --> MATCH
    AP --> PAY["仕入先支払 Flowable 承認<br/>出納確認で支払実行 → 銀行候補明細"]
```

- 差異が検出された請求書は静かに買掛計上されることなく fin_invoice_exception 差異キューに留まります。財務担当者は確認根拠番号と修正理由を入力し、購買明細の数量と税抜単価を突合した上で元伝票に対する冪等な再照合（rematch）を実行します。照合に合格して初めて仮計上を消込し、「仕入先支払」の Flowable 承認出金へ進みます。

![買掛請求書の三者照合差異修正・再照合ダイアログ：確認根拠・理由の入力と購買明細数量/単価の突合を強制](../images/ja-JP/finance-invoice-match-rematch-dialog.png)

## 二、取引先支払条件の 3 層継承ルールと専用為替レート

グループ経営における複数法人・複数通貨の緻密な決済を支えるため、omni-finance は BP-MDM-2026 で 2 つの構造化パラメータ基盤を備えています：

1. 3 層継承決済ルール（fin_partner_settlement_rule）：テナント共通の支払条件テンプレート（fin_payment_term、例：NET30・EOM+15）を管理し、請求書発行時の売掛サイトおよび支払期日（due_date）算出では PARTNER_ENTITY（法人＋取引先専用）→ PARTNER_DEFAULT（取引先既定）→ ENTITY_DEFAULT（法人/テナント既定） の 3 層優先順で厳密にフォールバックします。
2. 取引先専用為替レート（fin_partner_fx_rate）：指定法人・取引先ごとの契約レートを管理し、汎用複数帳簿外貨レート（fin_exchange_rate）より優先適用します。また取引先の延滞売掛サマリも提供し、閾値超過時は販売側 confirmQuote() の受注ハードブロックを直接発動させます。

![財務取引先・支払条件・為替レート画面：支払条件テンプレート・3 層継承決済ルール・取引先専用為替レートを管理](../images/ja-JP/finance-partner-finance.png)

## 三、取引先与信資金プール・方式 A 前受金バッファ・AR 入金取消ロールバック

### 1. 資金プール構造と Append-Only 履歴台帳
- 専属法人プールとグループ共有プール（`*`）：個別取引先または関連取引先グループ単位で資金プール（fin_credit_pool）を構築し、固定与信枠・保証金/担保枠・臨時与信枠（credit_temp_limit_approval / credit_limit 専用承認フロー経由）および前受金残高を一元管理します。
- 不変与信台帳（fin_credit_ledger）：凍結（SO_FREEZE）・返品解除（SO_RETURN_UNFREEZE）・請求占有・入金解放・取消ロールバック（RECEIPT_ROLLBACK）はすべて一意の冪等キー source_action_id で Append-Only 記録され、過去スナップショットを上書きしません。
- 2 本の定期ガバナンスジョブ：XXL-JOB タスク creditReconciliationJobHandler（テナント横断の日次与信残高突合・差異記録）および creditTempLimitExpiryJobHandler（臨時枠の期限切れ自動回収）を備えています。

![取引先与信資金プールの臨時枠申請ダイアログ：調整種別・増額金額・有効期限・申請理由を設定して承認起票](../images/ja-JP/finance-credit-temp-limit-dialog.png)

### 2. 方式 A 前受金バッファ仕様と入金取消の同一トランザクションロールバック
- 方式 A の会計仕様：prepaid_balance（前受金残高）は与信利用可能枠のバッファとしてのみ機能し、fin_ar_balance.outstanding_amount（売掛未決済残高）を直接相殺しません。請求書占有時は前受金を優先凍結/充当して prepaid_occupied を記録し、入金消込で按分復元、赤伝で按分逆仕訳を行います。
- AR 入金取消ロールバック（POST /api/finance/ar/receipt/{id}/cancel）：誤登録した入金を無効化する際は、売掛債権「入金伝票」タブから取消確認を実行します。バックエンドは 同一ローカルトランザクション 内で 3 つの処理を原子的実行します——売掛消込残高の巻き戻し、CreditControlService.rollbackOnReceiptCancel による RECEIPT_ROLLBACK 与信明細の追記（前受金不足時は 409 で遮断）、および対応する総勘定元帳伝票の反対仕訳です。

![売掛入金伝票の取消・三者ロールバック確認ダイアログ：AR 消込・与信占有・GL 伝票を同一トランザクションで巻き戻し](../images/ja-JP/finance-ar-receipt-cancel-dialog.png)

### 3. 6 テーブルの行レベル・法人データ権限分離
omni-finance は omni.service.data-scope.enabled: true を有効にし、FinanceDataPermissionHandler ＋ FinanceLegalEntityScopeAspect で 6 つの重要ガバナンステーブル に精緻な分離を適用します：
- 4 つの与信テーブル（fin_credit_pool・fin_credit_ledger・fin_credit_limit_request・fin_credit_reconciliation_log）：権限付与済み法人＋共有プール `*` でフィルタリング（枠申請は申請者/組織スコープを重畳、突合ログは資金プール帰属から継承）。
- 2 つのパラメータテーブル（fin_partner_settlement_rule・fin_partner_fx_rate）：権限付与済み法人でフィルタリング（取引先為替は `*` を開放せず、決済ルールは制限ユーザーに対し PARTNER_DEFAULT を参照専用で開放）。内部請求・仕訳換算は FinanceSystemScope で明示的にシステムスコープへ切替え、finally で必ずスナップショットを復元します。

## 四、資金・税務：銀行明細消込と税務証憑クローズ

- 銀行明細（BankController）：銀行口座と取引先/法人の紐付けを検証し、CSV 銀行明細バッチを取り込んでシステム入出金候補と 1 件ずつ突合します。未消込項目は月次締めの直接ブロッカーとして警告されます。
- 税務設定・証憑（TaxConfigurationController / TaxReceiptController）：公開済み税務設定を購買・販売の参照プロジェクションへ同期し、外部税務証憑の照合・バッチ突合・仕入税額控除/還付仕訳を一貫処理します。

![銀行明細消込画面：銀行明細行とシステムの現金入出金候補を 1 件ずつ照合](../images/ja-JP/finance-bank-statement.png)

## 関連ドキュメント

- 前の章：[5. 財務総勘定元帳：自動仕訳・不変伝票・期首切替と月次締めロック](erp-auto-posting-closing.jp.md)
- 次の章：[7. プロジェクト原価管理：WBS・管理会計工数と HMAC 4 層損益トリミング](erp-project-profitability.jp.md)
- 日常操作：[財務・月次締めガイド](usage-finance.jp.md) · 実装仕様：[財務サービス仕様](../finance.jp.md)
