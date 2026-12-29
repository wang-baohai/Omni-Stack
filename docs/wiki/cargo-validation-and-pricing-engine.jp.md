# 2. 12 段階直列検証エンジンと即時段階算定

航空貨物ブッキング起票で最も陥りやすい落とし穴は「検証ロジックが Controller に散在し、1 つ直すと 3 つ抜ける」状態です。爆発物特貨を通過させてしまう、RFS トラック確認書のチェックを忘れる、他代理店帰属の 112 AWB を受理してしまう、容積重量との比較漏れで運賃を過小請求する——こうした事故を根絶するため、Omni-Stack は omni-booking コア内に決定論的な BookingValidationEngine 12 段階直列検証エンジン を封じ込め、omni-flight・omni-pricing・omni-crm と連動して 1 回の起票リクエスト内で防御遮断・即時段階算定・自動確定ルーティングを一括完遂します。

## 一、12 段階直列検証パイプライン全体像

```mermaid
flowchart TD
    S1["1. 基本項目と個数・重量・容積の妥当性検証"] --> S2["2. AWB 区分分岐<br/>番号あり(B): IATA Mod-7 + 112 番号帯帰属と重複排除<br/>無番号(A): 番号帯占有チェックをスキップ"]
    S2 --> S3["3. 禁輸ルール遮断<br/>例：全路線での特貨コード REX 爆発物禁止"]
    S3 --> S4["4. 空港開放・共有カットオフ時間検証<br/>flt_airport / flt_airport_share_config 参照"]
    S4 --> S5["5. マルチレグ継越最短乗継時間 (MCT)<br/>flt_transit_connect_rule 参照"]
    S5 --> S6["6. 代理店 CRM 与信格付け・ブラックリスト<br/>omni-crm customer-rating へ同期照会"]
    S6 --> S7["7. 商品—特貨—品目の互換性検証<br/>omni-pricing へ同期照会"]
    S7 --> S8["8. チャーター枠保護遮断<br/>例：CK221 PVG→FRA は CEAIR_CHARTER_CO 専用"]
    S8 --> S9["9. 承認ポリシー・便販売ポリシー開閉検証<br/>bkg_flight_sp_sale / bkg_approve_rule 参照"]
    S9 --> S10["10. RFS トラック自動補完と添付必須検証<br/>PVG→HGH/NKG 添付欠落時は即ロールバック"]
    S10 --> S11["11. 契約クォータ検証<br/>CONTRACT ポリシーの月次/日次残余を確認"]
    S11 --> S12["12. 即時段階算定 + 自動確定判定<br/>bkg_auto_confirm_rule 該当かつ残余あり→SS, それ以外→NN"]
```

### 主要ガードレール設計の分解

1. IATA Mod-7 アルゴリズムと active_awb_key 一意重複防止（第 2 段階）：
   - 番号付きブッキング（awb_type = B）はフロント・バック双方で IATA Mod-7 検証（先頭 7 桁を 7 で割った余りが 8 桁目と一致）を実施後、omni-pricing を呼び出して当該代理店の有効な国内/国際番号帯（例：AGT001 国際区間 112-1000000~1099999）に収まるかを検証します；
   - DB 層では bkg_reservation.active_awb_key（例：112-10254462）のアクティブ一意制約により、同一 AWB 番号の同時並行起票を構造的に遮断します。

![起票時の Mod-7 検証遮断実画面：不正チェックディジット番号をフロントとサーバー双方で遮断](../images/ja-JP/booking-validation-blocked.png)

2. 継越 MCT と RFS トラック添付の強整合（第 5・10 段階）：
   - 複数レグ継越ブッキングでは flt_transit_connect_rule に従い前便到着から後続便出発までの間隔を厳格検証します（例：PVG ハブ D→I `>= 180 min`、I→D `>= 180 min`、D→D `>= 120 min`、I→I `>= 150 min`）；
   - 区間が PVG → HGH（3h）または PVG → NKG（4h）かつ require_attachment = 1 に該当すると、エンジンが RFS トラックレグを自動補完し attachmentUploadIds 非空を検証。欠落時は業務例外をスローし起票トランザクション全体をロールバックします。

3. CRM 横断与信ガードレール（第 6 段階）：
   - omni-crm の /api/internal/crm/customer-rating/query を同期呼び出しし、ブラックリスト登録や格付け不足の代理店を即座に遮断するため、ブッキング DB に顧客与信テーブルを重複保持する必要がありません。

## 二、即時段階運賃マッチングと契約クォータ引当

### 2.1 段階運賃マッチング優先順

omni-pricing の /api/internal/pricing/calculate-rate は、「課金重量（max(総重量, 容積重量)）→ 有効期間ウィンドウ → 代理店専用契約運賃を一般段階運賃より優先 → 最低運賃（Min Charge）下限適用」の 4 段階で厳密に算定します。

- 実測例 1（番号付き RES-873AA5FA-1）：PVG → LAX、STD_112、150.000 kg が TF-PVG-LAX-Q45（45 ~ 299.999 kg 帯、36.0000 CNY/kg）に一致し、総運賃 5400.0000 CNY を即時算出；
- 実測例 2（無番号親オーダー RES-2451E988-2）：PVG → LAX、STD_112、500.000 kg が TF-PVG-LAX-Q300（300 ~ 999.999 kg 帯、28.5000 CNY/kg）に一致し、総運賃 14250.0000 CNY を即時算出；
- 契約ブロック運賃：代理店 AGT001 が CONTRACT ポリシーで `>= 100 kg` を選択すると TF-PVG-LAX-BSA（22.5000 CNY/kg、最低運賃 500.0000 CNY）が適用され、AGM-PVG-LAX-2026 の月次 50000 kg / 日次 5000 kg クォータを連動検証します。

![段階運賃・販売ポリシー・航空商品管理の実画面](../images/ja-JP/pricing-tariff.png)

### 2.2 算価エンジン v2：6 段階ショートサーキット、9 段階フィルタ、12 種の計費公式と 6 タブ可観測診断

実務における航空会社の複雑な商業運賃を受け止めるため、omni-pricing は **RateCalculationEngine v2** へ進化しており、`/api/internal/pricing/rates/calc` において完全な後方互換性を維持しています（旧版の主要 10 フィールドを保持したまま、適用ソース・基本運賃・雑費明細・TACT 手数料・為替換算額・トレース ID を増分返却）。

```mermaid
flowchart TD
    S1["1. 請求後/請求前単票調整ショートサーキット<br/>ZH → ZQ（該当時は通常契約をスキップ）"] --> S2["2. 継越レグ分割と累計プール<br/>FlightSegmentSplitter + AddUpUtil"]
    S2 --> S3["3. 9 段階精密フィルタパイプライン<br/>グループ包含/除外 N[...] → 有効期間 → 路線 → 代理店 → 品目/特貨 ZDTH 上位優先 → OptimalFlag 優先遮断"]
    S3 --> S4["4. 12 種の計費公式評価<br/>WEIGHTLEVEL / MDBL / DBSY / ZBLJ / TACT 上位区分最適判定"]
    S4 --> S5["5. 雑費 + 手数料 + 国内券面額スイッチ + 3 ホップ為替<br/>ALL-IN は AW のみ課金 · TACT 3 条件手数料 · 30 日直接/逆/CNY ブリッジ"]
    S5 --> S6["6. ゼロ誤差区間按分 + 6 タブトレース永続化<br/>IncomePreallocationKeeper + prc_freight_calc_log / prc_rate_abnormal"]
```

- **高可用 2 層キャッシュ（PricingTwoLevelCache）**：契約読取モデルに Caffeine L1 + Redis L2（ジッター付き TTL）を採用し、`CompletableFuture` による single-flight キャッシュスタンピード対策、空値センチネル、**Redis 5 回連続障害時の 30 秒サーキットブレーク**を備えます。Redis 障害時もローカル計算へ自動フォールバックしてブッキング経路を止めず、マスタ・グループ更新は DB トランザクションの `afterCommit` 後に Redis Pub/Sub（`prc:cache:evict`）で全ノードへ同期無効化します。
- **国内券面額動的スイッチ（FaceChargeSwitchService）**：Redis + Pub/Sub（`prc:switch:face_charge:sync`）とノードローカルの `AtomicBoolean` で協調管理され、管理画面からの切替が即時反映されます。控除前に元金額の小数精度 `scale` を固定し、基本運賃更新後に換算額も同時再計算することで為替金額の誤差を排除します。
- **ゼロ誤差按分と異常自己復旧ループ**：複数区間継越運賃は `IncomePreallocationKeeper` が比率按分し端数差を最終区間へ正確に収束させるため、各区間合計と総運賃が寸分違わず一致します。為替レート不足（`NO_FX_RATE`）や該当運賃なし等で計算失敗した場合は自動的に `prc_rate_abnormal` へ記録され、運賃担当者がマスタを補完した後にワンクリック再計算で復旧し `RESOLVED` へ遷移できます。

![算価エンジン v2 監視と国内券面額スイッチ実画面：AGREEMENT / TACT_N / ADJUST_ZQ の実計算トレースログを集約表示](../images/ja-JP/pricing-calc-monitor.png)

![6 タブ AWB 診断ビューアドロワー実画面：AWB 条件・運賃為替・雑費明細・ゼロ誤差按分・契約ドリルダウン・フィルタ追跡ログの 6 視点で算価全過程を再現](../images/ja-JP/pricing-calc-diag-drawer.png)

### 2.3 永続化と確定ルーティング（SS vs NN）

全 12 段階検証を通過後、エンジンは bkg_auto_confirm_rule（初期ルール例：PEK → PVG MU5101 + STD_112 + GEN）および対象便 bkg_flight_quota の残余量を確認します。
- 自動確定該当かつ残余十分：レグを即時 SS に確定し、便残余スペースを原子的に控除；
- 自動確定非該当（または航控判断が必要）：レグを NN 承認待ちプールへ投入し、5 パネル承認ワークベンチでの一括処理へ回すとともに、bkg_history へ証跡を記録し代理店ポータルへ CREATE 通知を配信します。

![ブッキング申請と管理台帳の実画面：起票後の即時運賃とレグ SS/NN ステータスを表示](../images/ja-JP/booking-reservation-list.png)

## 関連ドキュメント

- 前章：[1. 3 サービス分割・42 テーブル境界・スケジュールとスペース同期](cargo-architecture-three-services.jp.md)
- 次章：[3. 5 パネル承認・120% 弾性配分・4 戦略変更エンジン](cargo-approval-allocation-and-change.jp.md)
- 画面実践：[航空貨物チュートリアル（二）：ブッキング起票・5 パネル承認・120% 配分](usage-cargo-booking-approve.jp.md)
