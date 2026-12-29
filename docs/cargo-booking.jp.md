# 航空貨物ブッキング領域（omni-flight / omni-pricing / omni-booking）エンジニアリング事実

## 1. モジュール境界と実行属性

航空貨物ブッキング領域は3 サービス連携＋CRM 増分格付けのマイクロサービス構成を採用し、便キャパシティ・運賃/クォータ・ブッキング中核ライフサイクルを明確に分離しつつ、Omni-Stack のテナント分離・Transactional Outbox・XXL-JOB 分散スケジュール・RBAC セキュリティ基盤をそのまま継承しています。

| サービス識別子 | HTTP / 管理 / XXL-JOB ポート | Java パッケージ / API プレフィックス | データベース / テナント表プレフィックス | 主な責務 |
|---|---|---|---|---|
| omni-flight | 8115 / 19915 / 9915 | com.omni.flight / /api/flight | omni_flight / flt_（業務テーブル 41 件） | SSOT 2 テーブル動態モデル（$C_n^2$ 論理区間＋8 状態マージ）、空港・共有締切、RFS/継越 MCT、機材貨物ドア制約、IATA 航季と SCR-SSIM 二重管理、80% 枠実行率、閉ループ路線・日次運力プール、5 モード週/月ガント編排と 3 ファイル ZIP 公開 |
| omni-pricing | 8116 / 19916 / 9916 | com.omni.pricing / /api/pricing | omni_pricing / prc_（業務テーブル 52 件） | 運賃基礎マスタ（多態グループ/ULD 基準重量/地域精度/30 日 3 ホップ為替）、二階層テンプレートと契約承認公開（3 テーブル読取モデル）、TACT/特貨/雑費/単票調整/ガイド運賃、算価エンジン v2（6 段階ショートサーキット/9 段階フィルタ/6 タブ診断/券面額スイッチ/異常自己復旧）、5 タブ契約達成量パノラマと空スペース違約金、.xlsx 二段階プレビュー取込、112 番号帯と便変動コスト |
| omni-booking | 8117 / 19917 / 9917 | com.omni.booking / /api/booking | omni_booking / bkg_（業務テーブル 51 件＋リアルタイム可用性ビュー 5 件） | 4 層リアルタイム可用性ビュー（`GREATEST` 二重計上防止＋`NULLIF` ゼロ除算防止）、営業権限・ルール 15 テーブル、12 段階検証エンジン（15 項目精緻化）、5 パネル承認（4 次元容重比・万元限界利益・ULD 差分 CSV）、実 SQL 120% 無番号割当、4 戦略変更、全モード CBA・FBL/4（PDF/CSV）、クロスボード拉貨と `BULK` 末尾表示、超大型貨物ドア照合（PDF）、チャータートラック配車、代理店ポータル・OpenAPI |
| omni-crm（増分） | 8104 / 19904 / 9904 | com.omni.crm / /api/internal/crm/customer-rating | omni_crm / crm_customer_rating（+1 テーブル） | 航空貨物代理店の与信格付け・ブラックリスト照会（omni-booking から同期呼出） |

### 主要アーキテクチャ制約

- テナント分離境界：3 サービスとも各自の業務テーブル接頭辞（`flt_*`、`prc_*`、`bkg_*`）のみ TenantLine を適用し、sys_mq_message と sys_tenant_provision_receipt は除外して Outbox リレーおよびプロビジョニング冪等レシートを全テナント横断で参照可能としています。
- Gateway ルーティングと内部 API 遮断：omni-gateway（8102）は `/api/flight/**`・`/api/pricing/**`・`/api/booking/**` の外部 3 ルートと、対応する block-internal-flight・block-internal-pricing・block-internal-booking（no://op + 404）を定義します。すべての `/api/internal/**` はサービス間 X-Internal-Token が必須です。
- Flowable 非依存の自律ランタイム：omni-booking は独自の承認・状態遷移ランタイムを保持し、テナントフラグ（SPC_BOOKING_ENABLE_WORKFLOW_APPROVAL / SPC_BOOKING_CHANGE_TRIGGER_WORKFLOW）で外部ワークフロー連携を切り替え可能とし、omni-booking 自体には Flowable 依存を持ち込みません。
- セキュリティと監査：全外部更新エンドポイントに @PreAuthorize（計 114 権限：`auth/0054` 運賃拡張および `auth/0055` 運力・スペース拡張を含む）と @OperLog を付与し、XssConfigProvider SPI による 3 層 XSS 防御を組み込んでいます。

---

## 2. データモデルと実測シード基準

以下の数値・マスタはすべて Liquibase シードおよび本機 Docker omni-stack で実稼働中の omni_flight・omni_pricing・omni_booking・omni_crm データベースから直接取得した実データです。

### 2.1 omni-flight（`flt_*` 業務テーブル 41 件）

Liquibase マイグレーション `flight/0001` ~ `flight/0006` を通じてフル機能の航空運力基盤へ拡張されています（全 41 件の `flt_*` 業務テーブルが `FlightTenantTablePolicy` のテナント分離対象、`sys_mq_message` と `sys_tenant_provision_receipt` は対象外）。

- **基礎空港・継越・SSOT 動態モデル（`0001`〜`0003`）**：`flt_airport`、`flt_airport_share_config`、`flt_rfs_route`、`flt_transit_connect_rule`、`flt_aircraft_payload_template`、`flt_dynamic_flight`（主便）、`flt_dynamic_leg`（$C_n^2$ 論理区間＋BJ/UTC/LC 時差・DST）、`flt_payload`、`flt_schedule`、`flt_code_share`、`flt_single_route` 等（8 状態優先マージと手動ロック対応）；
- **機材貨物ドア・IATA 航季・SCR-SSIM 二重管理（`0004`）**：`flt_actype`、`flt_actype_cabin`、`flt_actype_cabin_door`（超大型貨物ドア照合へ内部連携）、`flt_airport_work_config`、`flt_season`、`flt_season_airport_scr`（`is_version = N/Y` 二重分離＋`SAL/SRD/HDB/SHL/KPL`）、`flt_season_scr_diff`、`flt_season_hbd_plan`、`flt_execution_rate_stat`（国内・国際・航権 3 口径 80% 実行率）；
- **閉ループ路線・運力プール・5 モードガント編排（`0005`〜`0006`）**：`flt_loop_route`、`flt_loop_route_leg`、`flt_season_pool_plan`、`flt_season_pool`、`flt_season_pool_statis`、`flt_capacity_aircraft`、`flt_capacity_plan`、`flt_capacity_plan_flight`、`flt_capacity_plan_maintenance`、`flt_capacity_publish_flight_id`（`AUTO_INCREMENT >= 200000000`）、`flt_capacity_publish_flight`、`flt_capacity_income_version` 等（5 モードガントと 3 ファイル ZIP 出力）。

- シード空港 9 拠点（flt_airport）：
  - 国内ハブ・拠点：PVG（上海浦東国際空港、D/CM、出発締切 120h / 乗継 168h / 国際 336h）、SHA（上海虹橋）、PEK（北京首都）、CAN（広州白雲）、HGH（杭州蕭山）、NKG（南京禄口）。
  - 国際拠点：LAX（ロサンゼルス国際、I/IN）、FRA（フランクフルト、I/CM）、NRT（東京成田、I/CM）。
- RFS トラック連絡路線 2 本（flt_rfs_route）：PVG → HGH（輸送 3h、require_attachment = 1 委託書添付必須）、PVG → NKG（輸送 4h、require_attachment = 1）。
- PVG 乗継最小接続ルール 4 件（flt_transit_connect_rule）：D → I 180 min、I → D 180 min、D → D 120 min、I → I 150 min。
- 機材搭載テンプレート 7 件（flt_aircraft_payload_template）：

| 機材 | 区間 | 客貨区分 | 最大搭載重量（kg） | 最大搭載容積（m³） | 旅客・手荷物控除基準 |
|---|---|---|---|---|---|
| B77F | PVG → LAX | C（貨物専用機） | 102000.000 | 612.000 | 旅客控除なし |
| B77F | PVG → FRA | C（貨物専用機） | 100000.000 | 600.000 | 旅客控除なし |
| A359 | PVG → LAX | P（旅客機ベリー） | 18500.000 | 111.000 | 旅客 280 名、手荷物 4200.000 kg / 25.200 m³ |
| B789 | PVG → NRT | P（旅客機ベリー） | 15000.000 | 90.000 | 旅客 240 名 |
| A333 | PEK → PVG | P（旅客機ベリー） | 16000.000 | 96.000 | 旅客 260 名 |
| RFS | PVG → HGH | C（トラック便） | 15000.000 | 75.000 | 旅客控除なし |
| RFS | PVG → NKG | C（トラック便） | 15000.000 | 75.000 | 旅客控除なし |

- 14 日間シミュレーション運航動態（flt_dynamic_leg）：XXL-JOB flightScheduleGenerateHandler（標準 `0 30 0 * * ?`）が日次 9 便（CK221 PVG→LAX、CK223 PVG→FRA、MU583 PVG→LAX、MU523 PVG→NRT、MU5101 PEK→PVG、MU5102 SHA→PEK、FM9301 CAN→PVG、CK9001 PVG→HGH RFS、CK9002 PVG→NKG RFS）から 126 レグを自動展開します。

### 2.2 omni-pricing（`prc_*` 業務テーブル 52 件）

Liquibase マイグレーション `pricing/0001` ~ `pricing/0007` を通じてエンタープライズ級の航空貨物運賃ドメインへ拡張されています（全 52 件の `prc_*` 業務テーブルが `PricingTenantTablePolicy` のテナント分離対象、`sys_mq_message` と `sys_tenant_provision_receipt` は対象外）。

- **基礎プロダクト・ポリシー・段階運賃・票証（7 テーブル）**：`prc_product`、`prc_sales_policy`、`prc_rate_tariff`、`prc_agreement_quota`、`prc_awb_stock_range`、`prc_flight_cost`、`prc_event_inbox`
- **多態グループとグローバル基礎設定（12 テーブル、`0003`）**：`prc_group`、`prc_group_member`、`prc_weight_level`、`prc_weight_level_item`、`prc_density_level`、`prc_density_level_item`、`prc_uld_base_weight`、`prc_uld_base_weight_log`、`prc_line_min_weight`、`prc_agent_min_charge`、`prc_area_precision`、`prc_fx_rate`、`prc_serial_config`（30 日 3 ホップ為替および CAS 採番を含む）
- **二階層テンプレート・契約全ライフサイクル・3 テーブル公開読取モデル（11 テーブル、`0004`）**：`prc_rate_template_l1`、`prc_rate_template_l2`、`prc_agreement`、`prc_agreement_item`、`prc_agreement_price`、`prc_agreement_date_range`、`prc_agreement_base_price`、`prc_agreement_delete`、`prc_rate_published_group`、`prc_rate_published`、`prc_rate_published_price`
- **TACT・特貨・雑費・単票調整・ガイド運賃・4 種ルール（13 テーブル、`0005`）**：`prc_tact_rate`、`prc_special_cargo_rate`、`prc_extra_charge_rate`、`prc_awb_adjust_rate`、`prc_awb_additional_fee`、`prc_adjust_threshold`、`prc_guide_rate`、`prc_guide_gen_config`、`prc_rule_match_priority`、`prc_rule_bottom_match`、`prc_rule_tact_extra`、`prc_rule_linkage`、`prc_tact_period_lock`
- **算価エンジン v2 トレース・異常キュー・累計プール（3 テーブル、`0006`）**：`prc_freight_calc_log`、`prc_rate_abnormal`、`prc_addup_pool`
- **契約達成量拡張・3 調整プール・空スペース違約金（6 テーブル、`0007`）**：`prc_quota_period_item`、`prc_quota_awb_detail`、`prc_quota_adjust`、`prc_quota_relief`、`prc_penalty_rule`、`prc_penalty_record`

- 航空貨物プロダクト 3 種（prc_product）：
  - GEN（標準一般貨物）：許可特貨 GEN,HEA,BIG
  - EXPRESS（東航エクスプレス）：許可特貨 GEN,XPS,VAL
  - FRESH（東航コールドチェーン）：許可特貨 PER,COL,ICE,AVI,GEN、対象品目 0008,0010
- 販売ポリシー 5 種（prc_sales_policy）：STD_112（112 標準、require_limit_flag = 0）、CONTRACT（112 契約ブロック、require_limit_flag = 1）、PM（112 郵便）、SPA_STD（SPA 連絡）、ULD_XFER（112 ULD 継越）。
- 有効段階運賃 8 件（prc_rate_tariff、通貨 CNY、有効期間 2026-01-01 ~ 2030-12-31）：

| 運賃コード | ポリシー | 区間 | 対象代理店 | 課金重量帯（kg） | 単価（CNY/kg） | 最低料金（CNY） |
|---|---|---|---|---|---|---|
| TF-PVG-LAX-N | STD_112 | PVG → LAX | 共通 | 0 ~ 44.999 | 45.0000 | 380.0000 |
| TF-PVG-LAX-Q45 | STD_112 | PVG → LAX | 共通 | 45 ~ 299.999 | 36.0000 | — |
| TF-PVG-LAX-Q300 | STD_112 | PVG → LAX | 共通 | 300 ~ 999.999 | 28.5000 | — |
| TF-PVG-LAX-Q1000 | STD_112 | PVG → LAX | 共通 | `>= 1000` | 24.0000 | — |
| TF-PVG-LAX-BSA | CONTRACT | PVG → LAX | AGT001 | `>= 100` | 22.5000 | 500.0000 |
| TF-PVG-LAX-PM | PM | PVG → LAX | 共通 | 全重量帯 | 26.0000 | 300.0000 |
| TF-PEK-PVG-DOM | STD_112 | PEK → PVG（D） | 共通 | 全重量帯 | 6.5000 | 80.0000 |
| TF-PVG-HGH-RFS | STD_112 | PVG → HGH（D） | 共通 | 全重量帯 | 2.0000 | 50.0000 |

- 契約クォータ（prc_agreement_quota）：AGM-PVG-LAX-2026（代理店 AGT001、ポリシー CONTRACT、区間 PVG → LAX、WHOLEMON 月次枠、check_type = 03、月間契約重量 50000.000 kg、日次計画重量 5000.000 kg）。
- 112 AWB 番号帯 3 件（prc_awb_stock_range）：
  - 112-1000000 ~ 1099999：AGT001（IATA 0831234、国際 I）
  - 112-2000000 ~ 2099999：AGT001（国内 D）
  - 112-3000000 ~ 3099999：AGT002（IATA 0835678、国際 I）

### 2.3 omni-booking（`bkg_*` 業務テーブル 51 件＋MySQL 8 リアルタイム可用性ビュー 5 件）

Liquibase マイグレーション `booking/0001` ~ `booking/0010` により全モード対応のスペース管理実行コアへ拡張されています（全 51 テーブルおよび 5 ビューはテナント分離対象、`sys_mq_message` と `sys_tenant_provision_receipt` は対象外）。サブドメイン別構成：
- ルール・機能フラグ（7 テーブル）：bkg_config_flag、bkg_embargo_rule、bkg_charter_cabin、bkg_approve_rule、bkg_auto_confirm_rule、bkg_preset_sp_switch、bkg_preset_sp_switch_detail
- 営業権限・特貨グループ・業務認可ルール（15 テーブル、`0008`）：`bkg_marketing_dept`、`bkg_marketing_office`、`bkg_data_permission`、`bkg_user_setting`、`bkg_air_route_control`、`bkg_charter_company`、`bkg_spl_group`、`bkg_embargo_airport`、`bkg_license_agreement`、`bkg_participant_vip` 等
- 便スペース制御と 4 層リアルタイム可用性ビュー（3 テーブル＋5 ビュー、`0007` & `0010`）：bkg_flight_quota、bkg_flight_sp_sale、bkg_flight_init_log ＋ `v_child_ss_booked`、`v_flight_booked`、`v_sp_booked`、`v_sp_quota`、`v_routing_availability`（最上位親行二重 NULL ガード＋`GREATEST(親CFM, SUM(子SS))` 二重計上防止＋`NULLIF` ゼロ除算防止）
- ブッキング本体・変更管理（6 テーブル）：bkg_reservation、bkg_segment、bkg_attachment、bkg_history、bkg_change_request、bkg_change_detail
- CBA プレロード・操作台帳・2 粒度備考ログ（7 テーブル、`0009` 含む）：bkg_cba_publish、bkg_cba_publish_leg、bkg_cba_publish_content、bkg_cba_flight_remark、bkg_cba_msg_log、`bkg_cba_flight_operation`、`bkg_cba_flight_remark_log`
- ULD/AWB 在庫・オフロード・超大型貨物・チャータートラック（10 テーブル、`0009` 含む）：bkg_cargo_stock_uld、bkg_cargo_stock_awb、bkg_pull_goods_uld、bkg_pull_goods_item、`bkg_exceed_goods`、`bkg_exceed_goods_item`、`bkg_truck_order`、`bkg_truck_order_vehicle`、`bkg_truck_order_awb` 等
- 代理店ポータル・受信箱（3 テーブル）：bkg_agent_portal_user、bkg_portal_notification、bkg_event_inbox

- テナント機能フラグ 6 件（bkg_config_flag、初期値すべて 0/false）：SPC_BOOKING_FLIGHT_DEP_SS、SPC_BOOKING_SALES_POLICY_EXTERNAL_VALIDATION、SPC_AGENT_TICKET_SKIP_VALIDATION、SPC_AGENT_TICKET_USE_INTERNAL、SPC_BOOKING_CHANGE_TRIGGER_WORKFLOW、SPC_BOOKING_ENABLE_WORKFLOW_APPROVAL。

下図は、scripts/sql/seed/booking.sql における 6 件の bkg_config_flag テナント機能フラグの正式シード宣言です。

![booking.sql における 6 件の bkg_config_flag 機能フラグシード証拠](images/ja-JP/evidence-cargo-booking-flags-sql.png)

- シード業務ルールと実測初期化規模：
  - 禁輸ルール：全航线禁运爆炸品示例（特貨コード REX）
  - チャーター保護：CK221 PVG → FRA（CEAIR_CHARTER_CO）
  - 自動確定ルール：PEK → PVG MU5101 STD_112 GEN（優先度 1）
  - 実測初期化件数：bkg_flight_quota 95 件、bkg_flight_sp_sale 400 件。

---

## 3. 7 段階エンドツーエンド業務フローと実測トレース

```mermaid
flowchart LR
    S1["1. 運航展開とスペース初期化\nflightScheduleGenerateHandler\n126 レグ -> 95 スペース枠"] --> S2["2. 12 段階検証ブッキング登録\nRES-873AA5FA-1 / 112-10254462\n150kg x 36 = 5400 CNY"]
    S2 --> S3["3. 5 パネル承認と双方向振替\nRES-2451E988-2 無番号枠\nblnUld=2(PMC) 入力後 SS"]
    S3 --> S4["4. 120% 無番号スペース割当\nSUB-4CFA4851-C 550kg -> SS\nSUB-A3EC2492-D 200kg -> NN"]
    S4 --> S5["5. 4 戦略変更と自動分割\nCHG-8CB882C6-5 個数 -> AGREED\nCHG-7C1D393D-0 備考 -> APPLYING"]
    S5 --> S6["6. CBA 配信と FBL/4 電文\nCK221 / 2026-12-27 v1\n112 個 / 1350kg / 積載率 1.32%"]
    S6 --> S7["7. オフロード補填と翌日収益集計\nPULL-D153572F -> 2026-12-28\n5400 CNY を翌日 pullGoodsFee へ計上"]
```

### 段階 1：運航スケジュール生成とスペース自動初期化

1. omni-flight の XXL-JOB flightScheduleGenerateHandler が 7 種の機材搭載テンプレートから 14 日分の運航レグ（実測 126 件）を展開し、Transactional Outbox で flight.dynamic.changed.v1 を配信します。
2. omni-booking が bkg_event_inbox で重複排除しつつ受信し、bkg_preset_sp_switch に基づいて bkg_flight_quota（95 件）と bkg_flight_sp_sale（400 件）を自動生成します。

### 段階 2：ブッキング登録と 12 段階直列検証エンジン

POST /api/booking/reservations は BookingValidationEngine を直列実行します：
1. 基本項目・個数/重量/容積の妥当性検証；
2. AWB 種別検証（有番号 awb_type = B は IATA mod-7 検査＋omni-pricing で 112 番号帯所有・未使用確認）；
3. 禁輸ルール遮断（REX 含有時は即拒否）；
4. 空港開放状態・共有締切時間検証（flt_airport / flt_airport_share_config）；
5. 乗継最小接続時間検証（flt_transit_connect_rule、例：PVG D→I は `>= 180 min`）；
6. omni-crm /api/internal/crm/customer-rating/query による代理店与信格付け・ブラックリスト検証；
7. プロダクト・特貨・品目適合性検証（omni-pricing）；
8. チャーター保護検証（CK221 PVG→FRA は CEAIR_CHARTER_CO 専用）；
9. 販売ポリシー開閉・承認ルール検証（bkg_flight_sp_sale、bkg_approve_rule）；
10. RFS トラック区間自動補完と添付ファイル強制（PVG→HGH/PVG→NKG で require_attachment = 1 未添付時はロールバック）；
11. 契約クォータ残量検証（CONTRACT は AGM-PVG-LAX-2026 を照合）；
12. リアルタイム運賃算定（/api/internal/pricing/calculate-rate）と自動確定判定（PEK→PVG MU5101 STD_112 GEN 等に一致かつ残枠充足で即 SS、それ以外は NN）。

- 実測トレース：RES-873AA5FA-1（112-10254462、awb_type = B、PVG → LAX、CK221、150.000 kg、STD_112）は TF-PVG-LAX-Q45（36.0000 CNY/kg）に一致し、運賃 5400.0000 CNY を算出しました。

### 段階 3：5 パネル承認ワークベンチと双方向便振替

- 5 パネル統合ボード（GET /api/booking/approve/board）：指定便・日付の（1）キャパシティ・搭載サマリ、（2）申請中/確定済みブッキング一覧、（3）翌日繰越オフロード収益 pullGoodsFee を含む収益集計、（4）販売ポリシー開閉、（5）便備考・CBA 配信状態を一括返却します。
- 無番号親枠 blnUld 必須ブロック：無番号ブッキング（awb_type = A）を SS 承認する際、blnUld 未指定はバックエンドが厳格に拒否します。
  - 実測トレース：親ブッキング RES-2451E988-2（awb_type = A、PVG → LAX、50 個 / 500.000 kg、TF-PVG-LAX-Q300 28.5000 CNY/kg、14250.0000 CNY）は空 blnUld で遮断された後、2(PMC) 指定により SS 承認されました。
- 双方向便振替（POST /api/booking/approve/transfer-flight）：振替先スペース減算・元便スペース戻しを原子的に実行し、bkg_history に前後比較を記録します。

下図は、スペース管理担当者が 5 パネルブッキング承認ワークベンチで搭載キャパシティ・承認待ち一覧・収益サマリー・販売ポリシーを同時に確認する実画面です。

![航空貨物 5 パネルブッキング承認ワークベンチ画面](images/ja-JP/booking-approve-board.png)

### 段階 4：無番号 120% スペース割当

SS 承認済みの無番号親枠から POST /api/booking/allocate で 112 AWB 子ブッキングを払い出します：
- 120% 自動確定ルール：累計割当重量が親枠の 120% 以内であれば子ブッキングは自動 SS、超過分は NN としてスペース担当者の再承認へ回します。
- 実測トレース（RES-2451E988-2 親枠 500.000 kg → 120% 上限 600.000 kg）：
  1. SUB-4CFA4851-C（112-10254484、`40 個 / 550.000 kg <= 600.000 kg`）→ 自動 SS、28.5000 CNY/kg、15675.0000 CNY；
  2. SUB-A3EC2492-D（112-10254495、20 個 / 200.000 kg、累計 `750.000 > 600.000 kg`）→ NN、36.0000 CNY/kg、7200.0000 CNY。

### 段階 5：4 戦略変更エンジンと独立トランザクション失敗監査

POST /api/booking/changes は FLIGHT_EDIT・CANCEL_ALL・SPLIT_EDIT・REBOOK の 4 戦略を提供します。
- 混在 FLIGHT_EDIT 自動分割：個数/密度修正と審査対象項目（備考等）を同時申請すると、個数/密度は即時 AGREED、審査項目は APPLYING へ自動分割されます。
  - 実測トレース：個数 10 → 12 と備考変更の同時申請で CHG-8CB882C6-5（AGREED）と CHG-7C1D393D-0（APPLYING）へ分割されました。
- REQUIRES_NEW 失敗留痕：変更承認・実行時の業務例外は Propagation.REQUIRES_NEW の独立トランザクションで bkg_history へ永続化し、主トランザクションがロールバックされても監査証跡を保持します。

### 段階 6：CBA プレロード配信と FBL/4 電文生成

- 指定便日の確定済み SS 貨物を集約し、POST /api/booking/cba/publish でバージョン付きスナップショット（bkg_cba_publish 等）と積載率・IATA FBL/4 電文（bkg_cba_msg_log）を保存します。
- 実測トレース：CK221 / 2026-12-27 の v1 配信は 112 個 / 1350.000 kg、積載率 1.32% を算出し、FBL/4 電文を記録しました。

### 段階 7：ターミナル・オフロード補填と翌日収益繰越

- 貨物ターミナルで積み残しが発生した確定貨物を POST /api/booking/pull-goods で翌便へ補填すると、bkg_pull_goods_item に記録されるとともに当該運賃が補填先便日の承認ボード pullGoodsFee に自動加算されます。
- 実測トレース：PULL-D153572F により 112-10254462（12 個 / 150.000 kg）を CK221 / 2026-12-28 へ補填し、5400.0000 CNY が翌日の pullGoodsFee に正確に反映されました。

### 外部チャネル

- 代理店ポータル（/agent-portal + `/api/booking/portal/**`）：bkg_agent_portal_user（例：AGT001 / SH0001）で紐付いた代理店向けセルフブッキング・変更申請・bkg_portal_notification 通知。
- OpenAPI（`/api/booking/open/**`）：外部システム向け標準ブッキング作成・照会 API（BookingValidationEngine を共用）。

---

## 4. サービス間通信・Outbox イベント・定期ジョブ

| 方向 | 方式 | トピック / エンドポイント | 冪等性・信頼性 |
|---|---|---|---|
| omni-flight → omni-booking | 非同期 Outbox（RocketMQ） | `flight.dynamic.changed.v1` / `flight.capacity.published.v1` | 送信側 sys_mq_message（厳密な `changeCodes` 付与）、受信側 bkg_event_inbox 一意 ID 重複排除 |
| omni-booking → omni-pricing | 非同期 Outbox（RocketMQ） | booking.quota.usage.v1（消費者 bookingQuotaUsageFunction） | 受信側 prc_event_inbox 重複排除で契約使用量を更新 |
| omni-booking → omni-flight | 同期 OpenFeign | `/api/internal/flight/**`（空港・RFS・継越・動態・搭載・機材ドア上限） | X-Internal-Token 認証 |
| omni-booking → omni-pricing | 同期 OpenFeign | `/api/internal/pricing/**` | 検証・再算定時の強整合性 |
| omni-booking → omni-crm | 同期 OpenFeign | /api/internal/crm/customer-rating/query | 与信格付け・ブラックリストの即時照会 |
| omni-flight XXL-JOB | 定期ジョブ | `flightScheduleGenerateHandler`（`0 30 0 * * ?`）、`flightSingleRouteRefreshHandler`、`flightSeasonGenerateHandler`、`flightSeasonHbdAutoGenerateHandler` + `mqRelayHandler` | @XxlJob + @SystemJobMeta 自動登録 |
| omni-workflow → omni-pricing | 非同期 Outbox（RocketMQ） | workflow-domain-event（消費者 pricingWorkflowCompletionFunction） | `prc_event_inbox` + `publishTime != null` 二重冪等、承認完了後に 3 テーブル読取モデルを原子公開または公開済み契約削除を適用 |
| omni-pricing → omni-workflow | 同期 OpenFeign | /api/internal/workflow/model-version/current & /process-instance/start | Flowable 非依存で `PRICING_AGREEMENT` と `PRICING_AGREEMENT_DELETE` 承認フローを起動 |
| omni-pricing XXL-JOB | 定期ジョブ | `guideGenerateJobHandler`、`quotaFlightAdjustJobHandler`、`quotaCheckCalcJobHandler` + `mqRelayHandler` | すべて `@XxlJob` + `@SystemJobMeta` 二重アノテーションで自動登録 |
| omni-booking XXL-JOB | 定期ジョブ | mqRelayHandler | `omni_booking.sys_mq_message` の未送信メッセージを自動リレー |

---

## 5. 権限とフロントエンド導線

- 権限総数：114 件（既存 66 件 + `auth/0054` 運賃拡張 4 メニュー 21 権限 + `auth/0055` 運力・スペース拡張 9 メニュー 14 操作権限：`flight:actype:*`、`flight:season:*`、`flight:pool:*`、`flight:plan:*`、`flight:execution:*`、`booking:availability:*`、`booking:exceed:*`、`booking:truck:*`、`booking:marketing:*`）。`SUPER_ADMIN` と `CARGO_CONTROLLER` に全量付与され、`CARGO_AGENT` には無付与です。
- 組み込みロール：CARGO_CONTROLLER（便・運力編排・運賃・スペース・承認・変更・CBA・オフロード・超大型貨物・チャータートラック全管理）および CARGO_AGENT（代理店ポータル・セルフブッキングのみ許可、管理側 API へのアクセスはすべて 403 を返却）。
- ワークスペース領域：cargo-ops（航空貨物、['booking', 'flight', 'pricing']）、管理画面 30 ページ＋独立 /agent-portal：
  - 便キャパシティ（8 画面）：概要、空港・連絡ルール、運航動態・搭載、機材・貨物ドア（`/flight/actype`）、航季・SCR-SSIM（`/flight/season-scr`）、閉ループ路線・運力プール（`/flight/pool-plan`）、ガント運力編排（`/flight/capacity-plan`）、80% 枠実行率（`/flight/execution-rate`）
  - 運賃・クォータ（8 画面）：概要、運賃・ポリシー、契約クォータ（5 タブパノラマ）、AWB 番号帯、運賃マスタ設定（6 タブ）、テンプレート・契約運賃、TACT・特貨・雑費（6 タブ）、運賃計算・トレース（6 タブ診断・券面額スイッチ付き）
  - ブッキング中核（14 画面）：概要、スペースプリセット・初期化、ブッキング一覧、承認ワークベンチ（5 パネル 4 次元容重比・万元限界利益）、無番号割当、変更審査、承認・機能ルール、CBA プレロード（PDF/CSV 出力対応）、オフロード補填（`BULK` 末尾 ULD グループ）、ULD 継越・在庫、リアルタイム航路残枠（`/booking/availability`）、超大型貨物（`/booking/exceed-goods`）、チャータートラック配車（`/booking/truck`）、営業路線認可（`/booking/marketing-auth`）

---

## 6. 関連ドキュメント

- 日常の画面操作と章別実践ガイド：[航空貨物ブッキング総覧と 7 段階マップ](wiki/usage-cargo.jp.md)、[便キャパシティと運賃クォータの準備](wiki/usage-cargo-capacity-pricing.jp.md)、[ブッキング起票・5 パネル承認・120% 配分](wiki/usage-cargo-booking-approve.jp.md)、[変更審査・CBA プレロード・オフロード補填](wiki/usage-cargo-change-cba-pull.jp.md)、[代理店ポータルと承認・機能ルール](wiki/usage-cargo-portal-rules.jp.md)
- アーキテクチャ原理とコアエンジン解説：[3 サービス分割とスペース同期](wiki/cargo-architecture-three-services.jp.md)、[12 段階検証エンジンと即時段階算定](wiki/cargo-validation-and-pricing-engine.jp.md)、[5 パネル承認・120% 配分・変更エンジン](wiki/cargo-approval-allocation-and-change.jp.md)、[CBA プレロード・FBL/4・オフロード収益繰越](wiki/cargo-cba-fbl-and-pull-goods.jp.md)、[代理店ポータル・OpenAPI・機能フラグ](wiki/cargo-portal-openapi-and-flags.jp.md)、[運力 SSOT・航季 SCR-SSIM・5 モードガント編排と 4 層リアルタイム残枠ビュー](wiki/cargo-capacity-season-scr-and-gantt.jp.md)
- プラットフォーム全体構成・DB カタログ・Outbox 一覧：[システムアーキテクチャ](architecture.jp.md)
- Gateway 32 ルートと内部遮断契約：[API 契約](api-contract.jp.md)
- Transactional Outbox とデッドレター再送：[MQ 信頼性ガイド](mq-reliability.jp.md)
- 上流与信格付けサービス：[CRM ドメインガイド](crm.jp.md)
