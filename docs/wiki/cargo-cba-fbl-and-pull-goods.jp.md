# 4. CBA プレロードスナップショット・FBL/4 電文・オフロード収益繰越

出発前の最終 2 関門は「航空機が安全かつ定時に離陸できるか」と「航空会社の収支計算が正確か」を直接左右します。第 1 関門が CBA 搭載計画（プレロード発行と IATA FBL/4 電文）、第 2 関門が 上屋オフロード補填と翌日収益繰越 です。本章ではこれら 2 つの締めエンジンのデータモデルと計算ロジックを解説します。

## 一、CBA プレロードの不変バージョン・スナップショットモデル

出発締切間際は、臨時追加・変更・オフロードによって貨物明細が何度も変動します。発行のたびに同じレコードを上書きすると、上屋と航控の間で「1 時間前の版を見ていた」という齟齬が絶えません。omni-booking は 5 つのテーブル を使い、CBA プレロードを厳格に単調増加する不変スナップショット体系として設計しています。

| テーブル名 | 責務 | 主な不変条件 |
|---|---|---|
| bkg_cba_publish | 単一発行のメインスナップショット（publish_count が v1/v2/... で増加） | その時点の total_pcs、total_weight、total_vol、load_rate_pct、volume_rate_pct、overload_warning を凍結 |
| bkg_cba_publish_leg | 当該発行が対象とするレグスナップショット | 機材タイプ actype、予定出発時刻、経由構成を固定 |
| bkg_cba_publish_content | AWB 別の搭載貨物明細スナップショット | 通常ブッキング（BOOKING）と補填貨物（PULL_GOODS）を区別し、AWB 番号・品名・確定個数/重量/容積を保持 |
| bkg_cba_flight_remark | 便レベルのプレロード備考（FBL の OSI 行に対応） | 運航日ごとに継続更新し、発行版ごとにスナップショットへ凍結 |
| bkg_cba_msg_log | 標準 IATA FBL/4 電文の送信・再送ログ | 電文全文、送信タイムスタンプ、再送履歴を完全保管 |

### 搭載率算定と過積載警告

プレビュー（GET /api/booking/cba/preview）と発行（POST /api/booking/cba/publish）はいずれも omni-flight から対象機材の最大搭載量（例：B77F 102000.000 kg / 612.000 m³）をリアルタイム取得して算出します。
- loadRatePct = plannedWeight / maxPayloadWeight × 100%（実測 1350.000 / 102000.000 = 1.32%）；
- volumeRatePct = plannedVolume / maxPayloadVolume × 100%（実測 8.000 / 612.000 = 1.31%）；
- いずれかが 100% を超過すると即座に overloadWarning = true を立て、ULD 搭載バランス警告を提示します。

![CBA 搭載計画プレロードと履歴バージョンの実画面](../images/ja-JP/booking-cba-publish.png)

## 二、標準 IATA FBL/4 電文の組み立てと再送メカニズム

CBA 発行時、電文ビルダーは IATA Cargo-IMP FBL/4（Freight Booked List Version 4）規格に従って全文を同期生成し、bkg_cba_msg_log へ永続化します。

```text
FBL/4
1/CK221/27DEC/PVG/B77F
LAX
112-10253843PVGLAX/T10K150.0MC0.90/WP10 E2E ELECTR
112-10254462PVGLAX/T12K150.0MC0.90/WP10 E2E ELECTR
112-NOAWB000PVGLAX/T50K500.0MC3.00/WP10 PARENT BLO
112-10254484PVGLAX/T40K550.0MC3.20/CHILD 1 WITHIN
OSI/WP10 E2E CBA
LAST
```

- 無番号大口枠は標準プレースホルダー接頭辞 112-NOAWB000 として自動エンコードされます；
- 過去の任意バージョンに対して POST /api/booking/cba/{pubId}/resend-fbl による冪等再送および全文プレビューが可能で、下流離発着搭載システムの通信断復旧後も確実に補完受信できます。

![IATA FBL/4 電文プレビューダイアログの実画面](../images/ja-JP/booking-cba-fbl4.png)

## 三、上屋オフロード在庫プールと翌日 pullGoodsFee 収益繰越

天候減載・ULD 過重量・搬入遅延などでオフロードが発生した場合、「オフロード入庫 → 補填便手配 → 翌日ボード収益繰越」の 3 段階クローズドループを実行します。

```mermaid
flowchart LR
    ORIG["元便の確定済み貨物<br/>CK221 / 2026-12-27<br/>112-10254462 (150kg / 5400 CNY)"] --> STOCK["1. 上屋オフロード在庫プール<br/>bkg_cargo_stock_uld + bkg_cargo_stock_awb<br/>ボード PULL-D153572F (PMC / IN_STOCK)"]
    STOCK --> ITEM["2. 補填明細を登録<br/>bkg_pull_goods_item<br/>補填先便 CK221 / 2026-12-28"]
    ITEM --> NEXT["3. 翌日承認ボードへリアルタイム集計<br/>pullGoodsFee = +5400.0000 CNY<br/>marginContribution に自動加算"]
```

- 2 層在庫モデル：bkg_cargo_stock_uld でボード/ULD 単位の在庫状態を、bkg_cargo_stock_awb で ULD 内の AWB 単位在庫を管理し、「ボード一括補填（wholeBoardMode = true）」と「解体して AWB 単位の部分補填」の両モードに対応します；
- 二重計上なき正確な収益繰越：bkg_pull_goods_item は元 AWB で算定済みの fee（5400.0000 CNY）を保持します。翌日の CK221 / 2026-12-28 承認ワークベンチを開くと、集約クエリが当日の全補填明細運賃を pullGoodsFee へ合算して marginContribution に反映します。一方、空 ULD 調撥（booking:uld-transfer）は独立した無番号チャネルとして搭載量には計上しつつ商業運賃を水増ししません。

![翌日承認ボードのオフロード収益繰越実画面：pullGoodsFee と限界利益に 5400.0000 が同時反映](../images/ja-JP/booking-pull-goods-revenue.png)

## 関連ドキュメント

- 前章：[3. 5 パネル承認・120% 弾性配分・4 戦略変更エンジン](cargo-approval-allocation-and-change.jp.md)
- 次章：[5. 代理店ポータル・OpenAPI・6 つのテナント級機能フラグ](cargo-portal-openapi-and-flags.jp.md)
- 画面実践：[航空貨物チュートリアル（三）：変更審査・CBA プレロード・オフロード補填](usage-cargo-change-cba-pull.jp.md)
