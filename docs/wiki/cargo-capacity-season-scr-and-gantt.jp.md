# 9. 運力 SSOT、シーズン SCR-SSIM、5 モードガント編成と 4 層リアルタイム空き状況ビュー

> [5. 3 サービス分割・テーブル境界とスケジュール・スペース同期](cargo-architecture-three-services.jp.md)に続き、本章では `omni-flight`（`flt_*` 業務テーブル 41 表）と `omni-booking`（`bkg_*` 業務テーブル 51 表 + MySQL 8 リアルタイム空き状況ビュー 5 種）における運力編成、国際発着枠調整および緻密なスペース制御の実装を解説します。

## 一、omni-flight 運力基盤（SSOT 2 テーブルモデルと 8 状態優先統合）

経由便（例：`PVG → ANC → LAX`）を単一テーブルで管理すると、$C_n^2$ 本の販売可能区間（`PVG→ANC`、`ANC→LAX`、`PVG→LAX`）を独立管理できず、SSIM・MVT・手動修正・ガント公開が競合した際に状態が巻き戻る問題が生じます。

`flight/0003` では **SSOT（単一事実源）2 テーブルモデル**を採用しました。

- **`flt_dynamic_flight`**（主便エンティティ）：航空会社、便名、運航日、機種・機番、物理経由空港チェーンおよび主状態を保持します。
- **`flt_dynamic_leg`**（論理販売区間）：物理経由地から $C_n^2$ 本の論理区間を展開し、北京時刻（BJ）・協定世界時（UTC）・現地時刻（LC、夏時間 DST 含む）を `FlightTimeZoneService` で統一算出します。
- **8 状態優先統合と手動ロック**：`FlightIngestService` は `ACTUAL > CANCEL > DELAYED > ... > SCHEDULED` の優先順位で多ソース更新を統合し、`manual_lock = 1` の手動ロック項目を低優先電文から保護します。変更時は `sys_mq_message` Outbox 経由で `changeCodes` 付きの `flight.dynamic.changed.v1` を配信します。
- **データ駆動スケジュール生成**：`FlightScheduleService` は固定テンプレートを廃止し、`flt_schedule` から曜日・有効期間に基づき動的区間と初期ペイロードを冪等生成します。さらにコードシェア（`flt_code_share`）と O&D 単一路線図（`flt_single_route`、`flightSingleRouteRefreshHandler` が日次更新）も統合管理します。

## 二、機種貨物ドア制約、複線 SCR-SSIM と 80% 実行率ルール

### 2.1 機種貨物ドア物理制約とサービス間連携検証

`flight/0004` で `flt_actype`、`flt_actype_cabin`、`flt_actype_cabin_door`、`flt_airport_work_config` を追加しました。

- 各貨物室は最低 1 件以上のドア定義（幅・高 cm、床荷重上限 kg/m²）を必須とします。
- 内部 API `GET /api/internal/flight/actypes/{actypeCode}/constraints` により、`omni-booking` の超大型貨物管理（`ExceedGoodsService`）が対象機種の最大ドア寸法を自動照合し、上限超過時は `doorCheckPassed = false` と警告メッセージを返却します。

### 2.2 IATA シーズンと複線 SCR-SSIM 発着枠調整

- **シーズン自動生成**：`flightSeasonGenerateHandler` が IATA 夏期（S）・冬期（W）シーズン暦を毎年自動生成します。
- **複線 SCR-SSIM 管理**：`SsimScrParser` / `SsimScrGenerator` は 7 桁運航曜日・日跨ぎ `overDay`・`C+R` 変更ペアに対応します。`flt_season_airport_scr` は作業行（`is_version = 'N'`）と確定版スナップショット（`is_version = 'Y'`）を複線分離し、`SAL vs SHL` 差分赤枠表示と `SAL → SRD → HDB(>=80%) → SHL / KPL` の 4 段階フローを管理します。
- **3 モード 80% 実行率監視**：`FlightExecutionRateService` が国内（`DOMESTIC`）・国際（`INTERNATIONAL`）・航空権（`TRAFFIC_RIGHT`）の 3 口径で曜日別実行率を算出し、80% 未満の路線に警告を出しつつ `flightSeasonHbdAutoGenerateHandler` が HDB リストを自動生成します。

## 三、閉ループ路線・運力プールと 5 モード週次/月次ガント編成

```mermaid
flowchart LR
    LOOP["閉ループ路線<br/>flt_loop_route (2〜6区間)"] --> POOL["シーズン運力プール<br/>flt_season_pool_plan"]
    POOL --> DAILY["日別プール展開<br/>flt_season_pool"]
    AC["機材・整備時間枠<br/>flt_capacity_aircraft / maintenance"] --> ENGINE["5 モードガント編成エンジン<br/>CapacityPlanningEngine"]
    DAILY --> ENGINE
    ENGINE --> DRAFT["下書き保護検証<br/>仮想機直保存禁止 + 3h折返し + 駅連続性"]
    DRAFT --> PUB["動態公開と 3 ファイル ZIP 出力<br/>AUTO_INCREMENT>=200000000 + Outbox"]
```

`flight/0005` および `flight/0006` により、ネットワーク運力編成の一気通貫パイプラインを実現しました。

1. **閉ループ路線と日別展開**：`FlightPoolPlanService` が 2〜6 区間の始終点閉ループを厳格検証し、日付・曜日分割と日別プール展開を行います。
2. **5 モード自動編成エンジン**：`CapacityPlanningEngine` は `AircraftSlotConstraintChecker`（最小折返し 3 時間、空港連続性、整備ブラックアウト、空港運用時間制限）を適用しつつ 5 モードを提供します。
   - `BASIC_GREEDY`（基本貪欲割当）
   - `YEAR_TARGET`（年間収益目標駆動）
   - `ROUTE_PRIORITY`（路線優先度駆動）
   - `WEEKLY_PREDICT`（5 分スライディングウィンドウと仮想機材自動補完を備えた週次予測。`savePlanDraft` で仮想機材のまま正式保存することを厳格に禁止）
   - `MONTHLY_ROLLING`（月次ローリング編成）
3. **公開と 3 ファイル ZIP 出力**：`publishPlan` は `200000000` 開始の永続公開 ID を採番し、前版比の `TIME/RECOVER/CANCEL` 差分を算出して `flight.capacity.published.v1` を Outbox 配信し、BJ 時刻表・UTC 時刻表・機材接続明細の **3 ファイル ZIP** を出力します。

## 四、omni-booking 4 層リアルタイム空き状況ビューと緻密スペース制御

### 4.1 MySQL 8 四層リアルタイム空き状況ビュー（二重計上防止＋ゼロ除算防止）

`booking/0007` と `booking/0010` により 5 種の MySQL 8 ビューを定義しました（全ビューが `tenant_id` を明示し、`RoutingAvailabilityViewMapper` が租戸条件付きで照会します）。

| ビュー名 | 集計粒度と中核ロジック |
|---|---|
| `v_child_ss_booked` | `(tenant_id, parent_segment_id)` 単位で確定子票 `SS` の `SUM(cfm_weight)`・`SUM(cfm_volume)` を集計 |
| `v_flight_booked` | 最上位有効区間（`parent_res_id IS NULL AND parent_segment_id IS NULL`）のみを対象に `v_child_ss_booked` を左結合し、`GREATEST(親CFM, SUM(子SS))` で 120% 分割時の二重計上・過小計上を防止 |
| `v_sp_booked` | 便＋`sales_policy_code` 粒度で同一の `GREATEST(親CFM, SUM(子SS))` 集計を実施 |
| `v_sp_quota` | `bkg_flight_quota` と `bkg_flight_sp_sale` を結合し、`GREATEST(booking_effective, sale_start_time)` で実質販売開始時刻を算出 |
| `v_routing_availability` | 最大搭載・予約済・残枠および `ROUND(req_weight / NULLIF(flight_total_weight, 0), 4)` 積載率を返却（`NULLIF` でゼロ搭載時の除算エラーを防止） |

### 4.2 15 マスタ/営業権限表、15 項目の検証精緻化と下流実行閉ループ

- **営業領域の路線権限とマスタ（15 表）**：`bkg_marketing_dept`、`bkg_marketing_office`、`bkg_data_permission`、`bkg_user_setting`、`bkg_air_route_control`、`bkg_charter_company`、`bkg_spl_group`、`bkg_embargo_airport`、`bkg_license_agreement`、`bkg_participant_vip` を整備し、特貨グループ展開、2 層禁輸、BUP 契約認可、代理店 VIP 認可を実現しました。
- **15 項目の検証精緻化と独立レート/格付**：`CapacitySumHandler` を `(dep, arr)` グループ別 `SUM <= 親票` に改定し、`FlightDepartureGuard` は出発判定 fail-closed と暦日編集窓を適用。`BookingMarketRatingService` は出発空港別リクエスト内キャッシュと更新未命中時の旧格付明示クリアを行います。
- **5 パネル承認と実 SQL 120% 分割**：`GET /api/booking/approve/five-panel` が 4 次元容重比と 4 指標（万元換算の収入・変動費・補運費・限界利益）および ULD 差分 CSV を提供し、`BookingAllocateTxService` は実 SQL 集計で 120% 上限を判定します。
- **4 戦略変更ガード**：`FlightEditChangeStrategy` は確定量 `cfm*` を決して上書きせず（`req*` のみ更新し `autoConfirm = M` に遷移）、同一トランザクション内で主票備考・特貨コードも原子的に更新します。
- **全モード CBA・クロスボード拉貨・超大型貨物・チャータートラック**：CBA は無単号予約のうち `PER/XPS/MLS` のみ積付プールへ許容しつつ FBL/4 電文では無単号を自動除外し、操作台帳（`PUB/PRT/SAV/SOR`）・2 粒度備考ログ・PDF/CSV 出力を完備。拉貨補運は非 `BULK` 板横断の補運便整合性検証と `BULK` 末尾配置の ULD グループ表示を備え、超大型貨物（`omni-flight` ドア上限連携＋PDF）と多車種チャータートラック配車を統合しました。

## 関連ドキュメント

- 前章：[8. 代理店ポータル・OpenAPI と機能フラグ](cargo-portal-openapi-and-flags.jp.md)
- 全体像：[5. 3 サービス分割・テーブル境界とスケジュール・スペース同期](cargo-architecture-three-services.jp.md)
- エンジニアリング契約：[航空貨物ブッキング領域エンジニアリング事実](../cargo-booking.jp.md)
