# 1. ERP 全体アーキテクチャと 7 サービスの協業境界

単一業務システムを中心に開発してきた方にとって、エンタープライズ ERP のドキュメントに並ぶ O2C・P2P・M2I・R2R・MRP・WIP・Hub-and-Spoke・Transactional Outbox といった用語は最初こそ取っつきにくく感じられます。しかし ERP が解いているのは、あらゆる実体企業が日々直面する素朴な問い——**何を売り、何を買い、どう作り、どこに保管し、代金を回収できたか、そして今月本当に儲かったのか**——にほかなりません。

本稿ではまず平易な言葉で ERP の基礎常識と 4 つの業財メインストリームを整理したうえで、Omni-Stack における 7 つの ERP マイクロサービスの責務分担、3 本のサービス横断境界、よくある設計上の誤解を解説します。

> 本稿は「ERP 総合特集（WIKI-14）」の全体アーキテクチャ総覧編であり、前 3 編の基礎入門導線を引き継ぎつつ、11 大業務ドメインの深掘り解説（CRM / SRM / 購買 / 固定資産 / 販売 / 在庫 / 製造 / 総勘定元帳 / 債権債務・与信 / プロジェクト / 人事）へと接続します。各ドメインの実行契約は対応するエンジニアリング事実（[CRM](../crm.jp.md)・[SRM](../srm.jp.md)・[購買](../procurement.jp.md)・[固定資産](../asset.jp.md)・[マスターデータ](../master.jp.md)・[在庫](../inventory.jp.md)・[財務](../finance.jp.md)・[販売](../sales.jp.md)・[製造](../manufacturing.jp.md)・[プロジェクト](../project.jp.md)・[人事](../hr.jp.md)）を正とします。プリセット構成で除外されたモジュールには該当機能の説明は適用されません。

## 〇、まずは基礎知識から：ERP とは何か・四流統合・なぜ制約が多いのか

### 1. 企業に ERP が必要な理由：「手作業サイロ」から「四流統合」へ
小規模なうちは Excel とチャットだけで回せても、複数法人・複数倉庫・数百品目へ拡大した段階で営業・購買・倉庫・工場・経理が別々に台帳を付けると、「帳簿に在庫があるのに現物がない」「滞納顧客へ出荷し続ける」「月末に徹夜しても総勘定元帳と補助元帳が合わない」事態に陥ります。ERP の本質は、**モノの流れ（実物流）・伝票の流れ（証憑）・カネの流れ（資金流）・情報の流れ（共有真実）**の四流を一本に束ねることです。

### 2. 4 つの業財メインストリーム早見表

| 略称 | 正式名称 | 一言で言うと何をする流れか | 業務・会計上のゴール |
|---|---|---|---|
| O2C | Order to Cash（受注から回収） | 見積 → 与信確認・受注確定 → 出荷 → 請求・入金消込 | 顧客需要を検証可能な売掛金と回収現金へ変える |
| P2P | Procure to Pay（調達から支払） | 発注 → 入荷・検収合格 → 請求書三者照合 → 承認支払 | 未検収支払や仕入先の過大請求を防ぎ資金流出を統制 |
| M2I | Make to Inventory（製造から入庫） | 受注と在庫から MRP 純所要量を算出 → 払出・実績報告 → 独立品質検査 → 完成入庫 | 不足資材と仕掛品（WIP）・完成品の正確な原価を把握 |
| R2R | Record to Report（記帳から報告） | 業務伝票から貸借仕訳を自動生成 → 例外再実行 → 補助元帳照合 → 月次締めロック・決算書出力 | 月末の手仕訳をなくし改ざん不能な財務諸表を確定 |

### 3. なぜ ERP には「厳しい制約」が多いのか
統合取引先マスタ、受注時の同期与信凍結、マイナス在庫禁止、棚卸差異の 2 段階承認、7 種の統制補助元帳仕訳の直接取消禁止、期首切替の HTTP 423 ロック、プロジェクト工数の法定総勘定分離、3 段階 3 指紋の給与連携——これら一見厳格なルールはすべて、**部門間の利害対立による貸倒れ・移動平均原価の破綻・帳票乖離・プライバシー漏えいを防ぐ内部統制**です。アーキテクチャ面でも、手書き台帳・部門別ソフト・重厚なモノリス ERP を経て、現在は **独立 DB マイクロサービス＋マスタデータハブ（Hub-and-Spoke）＋同期 OpenFeign ガードレール＋非同期 Transactional Outbox 仕訳**へと進化し、クロス DB の XA ロック渋滞を避けつつ業財整合性を守っています。

> 100 台受注の物語、マイナス在庫で原価が壊れる算数例、5 世代 ERP の進化史と実装境界までゼロからじっくり学びたい場合は、本グループ冒頭の 3 篇をあわせてお読みください：[1. ゼロから学ぶ ERP と四流統合](erp-fundamentals-basics.jp.md) · [2. ERP コア機構の設計理由と計算直感](erp-fundamentals-mechanics.jp.md) · [3. ERP の進化と今後の方向性](erp-fundamentals-evolution.jp.md)。

## 一、7 つの ERP サービスが持つ独立データと境界

| サービス | HTTP ポート / 独立 DB | テーブル接頭辞と権限境界 | MQ・同期連携パターン | 同セクションの関連ガイド |
|---|---|---|---|---|
| omni-master | 8108 / omni_master | `md_*`；MasterDataPermissionHandler 有効（法人紐付け・変更申請の 3 層分離） | 4 つの独立コンシューマグループで上流イベントを集約し、Outbox で master-domain-event を配信 | [マスターデータガバナンス（WIKI-15）](mdm-why-hub-and-spoke.jp.md) |
| omni-sales | 8111 / omni_sales | `sal_*`；行レベルインターセプタなし、法人権限＋4 重業務ガードレールで統制 | Outbox 送信ゼロ；3 種類の参照用プロジェクションのみ購読し、サービス横断の書込・検証はすべて同期 Feign | [2. 販売履行・4 重防衛線・与信連動](erp-sales-o2c-credit.jp.md) |
| omni-inventory | 8109 / omni_inventory | `inv_*`；行レベルインターセプタなし、不変受払明細＋行ロックでマイナス在庫禁止 | Outbox で inventory-stock-movement-event / inventory-supplier-return-event を送信；販売・製造入出庫は同期 Feign | [3. 在庫受払台帳と移動平均評価](erp-inventory-valuation.jp.md) |
| omni-manufacturing | 8112 / omni_manufacturing | `manufacturing_*`；@OperLog ゼロ | MQ ゼロ / Outbox ゼロ；払出・完成入庫・発注残供給・工程/廃棄仕訳はすべて同期 Feign | [4. 製造 MRP・製造指図と WIP 原価](erp-manufacturing-mrp-wip.jp.md) |
| omni-finance | 8110 / omni_finance | `fin_*`；FinanceDataPermissionHandler 有効（与信・支払条件・取引先為替の 6 テーブル分離） | 在庫・購買イベントを購読して自動仕訳、販売履行伝票を同期取得して売掛計上、税務設定を配信 | [5. 総勘定元帳の自動仕訳と月次締め](erp-auto-posting-closing.jp.md) · [6. 債権債務・与信・銀行税務](erp-finance-apar-treasury.jp.md) |
| omni-project | 8113 / omni_project | `prj_*`；ProjectDataPermissionHandler 有効（プロジェクトメンバー絞り込み）；@OperLog ゼロ | MQ ゼロ / Outbox ゼロ；工数は管理会計原価として記録し、損益照会は HMAC ProjectProfitDelegation で財務を呼出 | [7. プロジェクト WBS・工数と損益権限トリミング](erp-project-profitability.jp.md) |
| omni-hr | 8114 / omni_hr | `hr_*`；@HrAnyDataScope ＋ DEPT_LEADER 直属絞り込み有効；@OperLog ゼロ | workflow-domain-event（休暇コールバック）のみ購読；給与計上引継ぎは財務へ同期 3 段階プロトコル | [8. 人事プライバシー分離と 3 段階給与連携](erp-hr-privacy-payroll.jp.md) |

上記の 7 つの ERP サービスを含むフルスタック全 19 データベース（17 の業務データベースと Nacos・XXL-JOB の 2 つのインフラデータベース、うち 14 の業務サービスが各自独立した Outbox を保持）は、すべて MigrationTargetCatalog に登録され Liquibase によって一元的に増分マイグレーション管理されています：

![フルスタック 19 DB 統合マイグレーションカタログと Outbox 業務 DB 境界の実測](../images/ja-JP/evidence-erp-outbox-topology.png)

クラウドコンソールのワークスペース「アプリカタログ」では、全 ERP アプリが業務ドメイン別に集約表示されるため、業務担当者が下位のサービス境界を意識する必要はありません：

![ワークスペースアプリカタログ全景：ERP 7 大マイクロサービスを財務・税務、サプライチェーン・販購買、製造・プロジェクト、人事・組織、プラットフォーム・ガバナンスの領域別に表示](../images/ja-JP/platform-workspace-apps.png)

## 二、3 本の中核サービス横断連携ルート

```mermaid
flowchart LR
    CRM["CRM / SRM / 購買"] -- "Outbox 集約" --> MDM["omni-master (8108)<br/>法人 / SKU / 統合取引先"]
    MDM -- "master-domain-event" --> DOWN["下流の参照用プロジェクション"]
    SAL["omni-sales (8111)<br/>見積・受注"] -- "同期 Feign 4 重防衛線" --> MDM
    SAL -- "同期 Feign 凍結/解除" --> FIN["omni-finance (8110)<br/>GL / 債権債務 / 与信 / 月次締め"]
    SAL -- "同期 Feign 引当/出荷/返品" --> INV["omni-inventory (8109)<br/>3 物理バケット＋移動平均"]
    MFG["omni-manufacturing (8112)<br/>MRP / 製造指図 / WIP"] -- "同期 Feign 払出/完成" --> INV
    MFG -- "同期 Feign 実績/廃棄" --> FIN
    INV -- "Outbox: stock-movement" --> FIN
    FIN -- "同期取得で売掛請求" --> SAL
    PRJ["omni-project (8113)"] -. "HMAC ProjectProfitDelegation" .-> FIN
    HR["omni-hr (8114)"] -- "3 段階 3 指紋引継ぎ" --> FIN
```

1. マスターデータ集約・配信ルート：上流の CRM・SRM・購買はローカル Outbox に書き込み、md_sync_inbox の (tenant_id, event_id) 一意キーで重複排除した上で importSources による名寄せ、または PENDING の手動審査キューへ送ります。その後 MasterDomainEventPublisher が v2 エンベロープイベントを下流へ配信します。
2. 同期・強整合性の業務ガードレールルート：販売見積作成時の 409 マッピング検証、受注確定時の 4 重防衛線と与信凍結、在庫引当・出荷・販売返品、製造指図の払出・完成入庫、および人事の給与計上引継ぎは、すべて同期 OpenFeign で即時裁定し、非同期ラグによる過剰販売・与信超過・マイナス在庫を防ぎます。
3. 非同期の確実な自動仕訳・異常再実行ルート：在庫移動と仕入先返品は sys_mq_message の Transactional Outbox 経由で omni-finance に配信され、不変の総勘定元帳伝票を自動生成します。勘定科目不足・為替レート未登録・会計期間ロック時は fin_posting_exception キューに退避し、設定補完後に元の冪等キーで再実行します。

![財務管理概要画面：上流の各業務ドメイン伝票が総勘定元帳伝票・仕訳異常・債権債務決済の入口へと集約される様子](../images/ja-JP/finance-overview.png)

## 三、アーキテクトが最も陥りやすい 4 つの誤解

| よくある誤解 | 実際の実装仕様 |
|---|---|
| すべてのドメイン横断書込は MQ Outbox を通る | 誤り。omni-sales・omni-manufacturing・omni-project は業務 Outbox を一切送信しません。即時在庫減算・与信凍結・過剰販売防止を要する処理はすべて同期 OpenFeign ＋明示的補償で実装されています |
| 販売出荷すると Outbox で自動的に財務へ売掛請求が送られる | 販売出荷では omni-inventory が Outbox を発行して財務に 在庫原価伝票 を起票します。販売の 売掛請求書および赤伝売掛 は、omni-finance 側から販売履行伝票を同期取得して生成します |
| JSON の数値フィールドは例外なくすべて文字列である | 財務・資産・在庫などの金額・単価・高精度数量フィールドのみが契約上 10 進文字列を採用しており、通常の件数や整数フィールド全般に一律適用されるわけではありません |
| sourceActionId は全サービス横断の万能な冪等キーである | 各ドメインが独自にローカルの一意インデックスと Inbox 制約を管理しており、再実行時の挙動や並行分離境界は個別サービスの実装に照らして確認する必要があります |

## 四、L4–L7 4 層アーキテクチャ総覧：11 サービス能力マップ、DB 横断データ系譜と技術防衛線

### 4.1 L4 業務アーキテクチャ：4 つの販購買前衛から 7 大コア業財まで（11 サービス全景）

Omni-Stack の完全なエンタープライズ ERP 版図は、**4 つの顧客・サプライチェーン・固定資産前衛サービス**（`omni-crm`、`omni-srm`、`omni-procurement`、`omni-asset`）と **7 つのコア業財サービス**（`omni-master`、`omni-sales`、`omni-inventory`、`omni-manufacturing`、`omni-finance`、`omni-project`、`omni-hr`）から成る計 11 個の独立 DB マイクロサービスで構成されます。

| 業財チェーン | 連携マイクロサービス | 業務成果と権威境界 |
|---|---|---|
| **L2C / O2C（リード→販売→回収）** | `crm → master → sales → inventory → finance` | リード転換・受注成約 → マスタ取引先名寄せ → 販売 4 重防衛線・与信凍結 → 在庫出荷 → 財務同期請求・入金消込 |
| **S2P / P2P（調達先選定→購買→資産・在庫→支払）** | `srm → procurement → inventory / asset → finance` | サプライヤーポータル審査 → 購買依頼承認・見積比較発注 → 独立品質検査入荷 → 資産自動起票または在庫入庫 → 財務 3 ウェイゼロトレランス照合・承認支払 |
| **M2I（計画→製造→入庫→原価）** | `sales / inventory → manufacturing → inventory → finance` | 受注と安全在庫から MRP 純所要量を算出 → 払出・実績報告・独立品質検査 → 完成品入庫と WIP 振替 → 工程・廃棄原価仕訳 |
| **R2R と組織経営（総勘定元帳／プロジェクト／人事）** | `master + project + hr → finance` | 4 次元期首切替と月次締めロック；プロジェクト WBS 管理会計工数＋HMAC 4 層損益トリミング；人事プライバシー絞り込み＋3 段階 3 指紋給与引継ぎ |

### 4.2 L6 データアーキテクチャ：DB 横断伝票 → 3 物理バケット → 不変総勘定元帳の系譜（ER）

```mermaid
erDiagram
    MD_PARTNER_AND_SKU ||--o{ SALES_AND_PROC_DOCS : "ID で参照"
    SALES_AND_PROC_DOCS ||--o{ INV_LEDGER_AND_BUCKETS : "実物在庫を更新"
    INV_LEDGER_AND_BUCKETS ||--o{ FIN_POSTING_INBOX : "Outbox 在庫移動イベント"
    FIN_POSTING_INBOX ||--|| FIN_GL_VOUCHER : "不変総勘定元帳へ仕訳"
    FIN_POSTING_INBOX ||--o| FIN_POSTING_EXCEPTION : "ルール欠損時は例外退避"
    FIN_GL_VOUCHER ||--o{ FIN_SUBLEDGER_AR_AP : "補助元帳と突合"

    MD_PARTNER_AND_SKU {
        bigint tenant_id
        bigint legal_entity_id
        varchar unified_code UK
    }
    INV_LEDGER_AND_BUCKETS {
        bigint tenant_id
        decimal on_hand_qty "手持バケット"
        decimal reserved_qty "引当バケット"
        decimal in_transit_qty "輸送中バケット"
        decimal moving_avg_cost "移動加重平均単価"
    }
    FIN_GL_VOUCHER {
        bigint id PK
        bigint tenant_id
        varchar period_key "yyyy-MM 月次締めロック期間"
        varchar source_action_id UK "冪等ソースキー"
        tinyint immutable "記帳後は物理更新厳禁・赤伝取消のみ許可"
    }
```

### 4.3 L7 技術アーキテクチャ：業財一体化の 5 つの厳格ガードレール

1. **DB 横断 XA 分散トランザクションの禁止**：高並行の過剰販売防止・与信超過防止・マイナス在庫防止には同期 OpenFeign ＋行ロック＋楽観ロックを採用し、会計仕訳・資産起票・マスタ同期には Transactional Outbox ＋下流 Inbox 一意キーによる冪等収束を用います。
2. **記帳済み伝票の不変性＋赤伝取消**：7 種の統制補助元帳仕訳は総勘定元帳側での手動直接取消・削除を厳禁とし、必ず発生元業務モジュールから逆仕訳（赤伝）伝票を起票することで総勘定元帳と補助元帳の恒久一致を保証します。
3. **4 次元期首切替ロック（Cutover Lock）**：在庫期首・債権債務期首・固定資産期首・未結伝票インポートのすべてで試算表バランス検証を通過した後に `/cutover/{key}/activate` で基準点をロックし、ロック後の期首改変を禁止します。
4. **金額フィールドの十進数文字列契約**：財務・固定資産・購買入荷由来の単価および金額のサービス間 JSON 転送は十進数文字列を必須とし、JSON 浮動小数点数を禁止します。
5. **異常キューの再実行可能性**：財務自動仕訳で勘定科目不足・為替未登録・会計期間未開放が発生しても伝票を欠損させず、`fin_posting_exception` へ退避したうえで元の冪等キーによりワンクリック再実行できます。

## 五、同特集の 11 編の業財深掘りアーキテクチャガイド

### 顧客関係・サプライチェーン・固定資産
1. [CRM 営業パイプライン、6 層セキュリティ防衛線と 4 層アーキテクチャ](erp-crm-pipeline-and-security.jp.md)（対応チュートリアル：[CRM 営業パイプラインチュートリアル](usage-crm.jp.md)）
2. [SRM サプライヤー全ライフサイクル、ポータル Saga と 4 層アーキテクチャ](erp-srm-lifecycle-and-portal-saga.jp.md)（対応チュートリアル：[SRM・サプライヤーポータルチュートリアル](usage-srm.jp.md)）
3. [購買フルチェーン（P2P）アーキテクチャ、集約権限とサービス間境界](erp-procurement-p2p-boundaries.jp.md)（対応チュートリアル：[購買フルチェーンチュートリアル](usage-procurement.jp.md)）
4. [固定資産全ライフサイクル、アトミック占有ロックと 4 層アーキテクチャ](erp-asset-lifecycle-and-occupancy.jp.md)（対応チュートリアル：[固定資産管理チュートリアル](usage-asset.jp.md)）

### 7 大コア業財メカニズム
5. [2. 販売履行（O2C）・受注 4 重防衛線と取引先与信連動](erp-sales-o2c-credit.jp.md)（対応チュートリアル：[販売管理チュートリアル](usage-sales.jp.md)）
6. [3. 在庫受払台帳・3 物理バケットと移動加重平均評価](erp-inventory-valuation.jp.md)（対応チュートリアル：[倉庫・在庫管理チュートリアル](usage-inventory.jp.md)）
7. [4. 製造実行：MRP 純所要量・製造指図ライフサイクルと WIP 原価](erp-manufacturing-mrp-wip.jp.md)（対応チュートリアル：[製造実行チュートリアル](usage-manufacturing.jp.md)）
8. [5. 財務総勘定元帳：自動仕訳・不変伝票・期首切替と月次締めロック](erp-auto-posting-closing.jp.md)（対応チュートリアル：[財務と月次締めチュートリアル](usage-finance.jp.md)）
9. [6. 債権債務決済・ゼロトレランス三者照合・与信プールと銀行税務消込](erp-finance-apar-treasury.jp.md)（対応チュートリアル：[財務と月次締めチュートリアル](usage-finance.jp.md)）
10. [7. プロジェクト原価管理：WBS・管理会計工数と HMAC 4 層損益トリミング](erp-project-profitability.jp.md)（対応チュートリアル：[プロジェクト管理チュートリアル](usage-project.jp.md)）
11. [8. 人事管理：アカウント分離・プライバシー絞り込みと 3 段階 3 指紋給与連携](erp-hr-privacy-payroll.jp.md)（対応チュートリアル：[人事管理チュートリアル](usage-hr.jp.md)）
