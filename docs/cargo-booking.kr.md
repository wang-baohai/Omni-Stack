# 항공 화물 부킹 도메인(omni-flight / omni-pricing / omni-booking) 엔지니어링 사실

## 1. 모듈 경계 및 실행 속성

항공 화물 부킹 도메인은 3개 마이크로서비스 협업 + CRM 증분 등급 조회 아키텍처를 채택하여 운항 캐파시티, 운임/쿼터, 부킹 핵심 라이프사이클을 분리하고 Omni-Stack의 테넌트 격리, Transactional Outbox, XXL-JOB 분산 스케줄링 및 RBAC 보안 기준선을 그대로 재사용합니다.

| 서비스 식별자 | HTTP / 관리 / XXL-JOB 포트 | Java 패키지 / API 접두사 | 데이터베이스 / 테넌트 테이블 접두사 | 핵심 책임 |
|---|---|---|---|---|
| omni-flight | 8115 / 19915 / 9915 | com.omni.flight / /api/flight | omni_flight / flt_ (업무 테이블 41개) | SSOT 2테이블 동태 모델($C_n^2$ 논리 구간 + 8상태 병합), 공항·공유 마감, RFS/환적 MCT, 기종 화물 도어 제약, IATA 항기 및 SCR-SSIM 이중 트랙, 80% 슬롯 실행률, 폐루프 노선 및 일일 캐파시티 풀, 5모드 주/월 간트 편성 및 3파일 ZIP 발행 |
| omni-pricing | 8116 / 19916 / 9916 | com.omni.pricing / /api/pricing | omni_pricing / prc_ (업무 테이블 52개) | 운임 기초 마스터 데이터(다형성 그룹/ULD 기준중량/지역 정밀도/30일 3홉 환율), 2단계 템플릿 및 계약 승인 게시(3테이블 읽기 모델), TACT/특수화물/부대비용/단건 조정/가이드 요율, 운임 산정 엔진 v2(6단계 단락/9단계 필터링/6탭 진단/액면가 스위치/이상 자가복구), 5탭 달성량 전체 현황 및 공스페이스 위약금, .xlsx 2단계 사전검증 가져오기, 112 번호 대역 및 항공편 변동 원가 |
| omni-booking | 8117 / 19917 / 9917 | com.omni.booking / /api/booking | omni_booking / bkg_ (업무 테이블 51개 + 실시간 가용성 뷰 5개) | 4계층 실시간 가용성 뷰(`GREATEST` 이중집계 방지 + `NULLIF` 0나눗셈 방지), 영업 권한·규칙 15개 테이블, 12단계 검증 엔진(15항목 정교화), 5패널 승인(4차원 용적비/만위안 한계이익/ULD 차이 CSV), 실시간 SQL 120% 무번호 배정, 4전략 변경, 전모드 CBA·FBL/4(PDF/CSV), 크로스보드 라화 및 `BULK` 최하단 그룹, 초대형 화물 도어 검증(PDF), 전세 트럭 배차, 대리점 포털 및 OpenAPI |
| omni-crm(증분) | 8104 / 19904 / 9904 | com.omni.crm / /api/internal/crm/customer-rating | omni_crm / crm_customer_rating (+1 테이블) | 항공 화물 대리점 신용등급 및 블랙리스트 조회(omni-booking 동기 호출) |

### 핵심 아키텍처 제약

- 테넌트 격리 경계: 3개 서비스 모두 자체 업무 테이블 접두사(`flt_*`, `prc_*`, `bkg_*`)에만 TenantLine을 적용하며 sys_mq_message와 sys_tenant_provision_receipt는 제외하여 Outbox 릴레이 및 테넌트 초기화 멱등 영수증이 전역적으로 조회되도록 유지합니다.
- Gateway 라우팅 및 내부 API 격리: omni-gateway(8102)는 외부 3개 라우트(`/api/flight/**`, `/api/pricing/**`, `/api/booking/**`)와 대응되는 내부 차단 라우트 block-internal-flight, block-internal-pricing, block-internal-booking(no://op + 404)을 선언합니다. 모든 `/api/internal/**`는 서비스 간 X-Internal-Token이 필수입니다.
- Flowable 비의존 자율 런타임: omni-booking은 자체 상태 머신과 승인 런타임을 보유하며 테넌트 플래그(SPC_BOOKING_ENABLE_WORKFLOW_APPROVAL / SPC_BOOKING_CHANGE_TRIGGER_WORKFLOW)로 외부 워크플로 연동을 선택적으로 활성화하고, omni-booking에 Flowable 의존성을 직접 추가하지 않습니다.
- 보안 및 감사: 모든 외부 쓰기 엔드포인트는 @PreAuthorize(총 114개 세분화 권한: `auth/0054` 운임 고도화 및 `auth/0055` 캐파시티·스페이스 고도화 포함)와 @OperLog를 선언하며 XssConfigProvider SPI를 통해 3계층 XSS 방어를 적용합니다.

---

## 2. 데이터 모델 및 실제 시드 기준선

아래 모든 데이터는 Liquibase 시드 및 로컬 Docker omni-stack에서 실제 실행 중인 omni_flight, omni_pricing, omni_booking, omni_crm 데이터베이스에서 직접 추출한 값입니다.

### 2.1 omni-flight(`flt_*` 업무 테이블 41개)

Liquibase 마이그레이션 `flight/0001` ~ `flight/0006`을 통해 엔터프라이즈 항공 수송력 플랫폼으로 확장되었습니다(전체 41개 `flt_*` 업무 테이블은 `FlightTenantTablePolicy` 테넌트 인터셉션 대상이며 `sys_mq_message`와 `sys_tenant_provision_receipt`는 제외됩니다).

- **기초 공항·환적·SSOT 동태 모델(`0001`~`0003`)**: `flt_airport`, `flt_airport_share_config`, `flt_rfs_route`, `flt_transit_connect_rule`, `flt_aircraft_payload_template`, `flt_dynamic_flight`(주 항공편), `flt_dynamic_leg`($C_n^2$ 논리 구간 + BJ/UTC/LC 시간대·DST), `flt_payload`, `flt_schedule`, `flt_code_share`, `flt_single_route` 등(8상태 우선순위 병합 및 수동 잠금 지원);
- **기종 화물 도어·IATA 항기·SCR-SSIM 이중 트랙(`0004`)**: `flt_actype`, `flt_actype_cabin`, `flt_actype_cabin_door`(초대형 화물 도어 검증에 내부 제공), `flt_airport_work_config`, `flt_season`, `flt_season_airport_scr`(`is_version = N/Y` 이중 격리 + `SAL/SRD/HDB/SHL/KPL`), `flt_season_scr_diff`, `flt_season_hbd_plan`, `flt_execution_rate_stat`(국내/국제/운수권 3기준 80% 실행률);
- **폐루프 노선·캐파시티 풀·5모드 간트 편성(`0005`~`0006`)**: `flt_loop_route`, `flt_loop_route_leg`, `flt_season_pool_plan`, `flt_season_pool`, `flt_season_pool_statis`, `flt_capacity_aircraft`, `flt_capacity_plan`, `flt_capacity_plan_flight`, `flt_capacity_plan_maintenance`, `flt_capacity_publish_flight_id`(`AUTO_INCREMENT >= 200000000`), `flt_capacity_publish_flight`, `flt_capacity_income_version` 등(5모드 간트 편성 및 3파일 ZIP 스케줄 패키지 내보내기).

- 시드 공항 9개(flt_airport):
  - 국내 허브/지점: PVG(상하이 푸둥 국제공항, D/CM, 출발 마감 120h / 환적 168h / 국제 336h), SHA(상하이 훙차오), PEK(베이징 서우두), CAN(광저우 바이윈), HGH(항저우 샤오산), NKG(난징 루커우).
  - 국제 지점: LAX(로스앤젤레스 국제, I/IN), FRA(프랑크푸르트, I/CM), NRT(도쿄 나리타, I/CM).
- RFS 트럭 연계 노선 2개(flt_rfs_route): PVG → HGH(운송 3h, require_attachment = 1 위탁서 첨부 필수), PVG → NKG(운송 4h, require_attachment = 1).
- PVG 환적 최소 연결 규칙 4개(flt_transit_connect_rule): D → I 180 min, I → D 180 min, D → D 120 min, I → I 150 min.
- 기종 탑재 템플릿 7개(flt_aircraft_payload_template):

| 기종 | 구간 | 여객/화물 구분 | 최대 탑재 중량(kg) | 최대 탑재 용적(m³) | 여객/수하물 차감 기준 |
|---|---|---|---|---|---|
| B77F | PVG → LAX | C(화물기) | 102000.000 | 612.000 | 여객 차감 없음 |
| B77F | PVG → FRA | C(화물기) | 100000.000 | 600.000 | 여객 차감 없음 |
| A359 | PVG → LAX | P(여객기 벨리) | 18500.000 | 111.000 | 여객 280명, 수하물 4200.000 kg / 25.200 m³ |
| B789 | PVG → NRT | P(여객기 벨리) | 15000.000 | 90.000 | 여객 240명 |
| A333 | PEK → PVG | P(여객기 벨리) | 16000.000 | 96.000 | 여객 260명 |
| RFS | PVG → HGH | C(트럭 편) | 15000.000 | 75.000 | 여객 차감 없음 |
| RFS | PVG → NKG | C(트럭 편) | 15000.000 | 75.000 | 여객 차감 없음 |

- 14일 시뮬레이션 운항 동태(flt_dynamic_leg): XXL-JOB flightScheduleGenerateHandler(기본 `0 30 0 * * ?`)가 일일 9개 편(CK221 PVG→LAX, CK223 PVG→FRA, MU583 PVG→LAX, MU523 PVG→NRT, MU5101 PEK→PVG, MU5102 SHA→PEK, FM9301 CAN→PVG, CK9001 PVG→HGH RFS, CK9002 PVG→NKG RFS)에서 126개 레그를 자동 생성합니다.

### 2.2 omni-pricing(`prc_*` 업무 테이블 52개)

Liquibase 마이그레이션 `pricing/0001` ~ `pricing/0007`을 통해 완성된 엔터프라이즈 항공 화물 운임 도메인으로 확장되었습니다(전체 52개 `prc_*` 업무 테이블은 `PricingTenantTablePolicy` 테넌트 인터셉션 대상이며 `sys_mq_message`와 `sys_tenant_provision_receipt`는 제외됩니다).

- **기초 상품, 정책, 구간 요율 및 증표(7개)**: `prc_product`, `prc_sales_policy`, `prc_rate_tariff`, `prc_agreement_quota`, `prc_awb_stock_range`, `prc_flight_cost`, `prc_event_inbox`
- **다형성 그룹 및 글로벌 기초 설정(12개, `0003`)**: `prc_group`, `prc_group_member`, `prc_weight_level`, `prc_weight_level_item`, `prc_density_level`, `prc_density_level_item`, `prc_uld_base_weight`, `prc_uld_base_weight_log`, `prc_line_min_weight`, `prc_agent_min_charge`, `prc_area_precision`, `prc_fx_rate`, `prc_serial_config`(30일 3홉 환율 및 CAS 일련번호 포함)
- **2단계 템플릿, 계약 전체 수명주기 및 3테이블 게시 읽기 모델(11개, `0004`)**: `prc_rate_template_l1`, `prc_rate_template_l2`, `prc_agreement`, `prc_agreement_item`, `prc_agreement_price`, `prc_agreement_date_range`, `prc_agreement_base_price`, `prc_agreement_delete`, `prc_rate_published_group`, `prc_rate_published`, `prc_rate_published_price`
- **TACT, 특수화물, 부대비용, 단건 조정, 가이드 요율 및 4종 규칙(13개, `0005`)**: `prc_tact_rate`, `prc_special_cargo_rate`, `prc_extra_charge_rate`, `prc_awb_adjust_rate`, `prc_awb_additional_fee`, `prc_adjust_threshold`, `prc_guide_rate`, `prc_guide_gen_config`, `prc_rule_match_priority`, `prc_rule_bottom_match`, `prc_rule_tact_extra`, `prc_rule_linkage`, `prc_tact_period_lock`
- **운임 산정 엔진 v2 추적, 이상 대기열 및 누적 풀(3개, `0006`)**: `prc_freight_calc_log`, `prc_rate_abnormal`, `prc_addup_pool`
- **달성량 고도화, 3조정 풀 및 공스페이스 위약금(6개, `0007`)**: `prc_quota_period_item`, `prc_quota_awb_detail`, `prc_quota_adjust`, `prc_quota_relief`, `prc_penalty_rule`, `prc_penalty_record`

- 항공 화물 상품 3종(prc_product):
  - GEN(표준 일반화물): 허용 특수화물 GEN,HEA,BIG
  - EXPRESS(동방 특송): 허용 특수화물 GEN,XPS,VAL
  - FRESH(동방 콜드체인): 허용 특수화물 PER,COL,ICE,AVI,GEN, 품목 제한 0008,0010
- 판매 정책 5종(prc_sales_policy): STD_112(112 표준, require_limit_flag = 0), CONTRACT(112 계약 블록, require_limit_flag = 1), PM(112 우편), SPA_STD(SPA 연계), ULD_XFER(112 ULD 환적).
- 유효 구간 요율표 8건(prc_rate_tariff, 통화 CNY, 유효기간 2026-01-01 ~ 2030-12-31):

| 요율 코드 | 정책 | 구간 | 적용 대리점 | 청구중량 구간(kg) | 단가(CNY/kg) | 최소 운임(CNY) |
|---|---|---|---|---|---|---|
| TF-PVG-LAX-N | STD_112 | PVG → LAX | 공통 | 0 ~ 44.999 | 45.0000 | 380.0000 |
| TF-PVG-LAX-Q45 | STD_112 | PVG → LAX | 공통 | 45 ~ 299.999 | 36.0000 | — |
| TF-PVG-LAX-Q300 | STD_112 | PVG → LAX | 공통 | 300 ~ 999.999 | 28.5000 | — |
| TF-PVG-LAX-Q1000 | STD_112 | PVG → LAX | 공통 | `>= 1000` | 24.0000 | — |
| TF-PVG-LAX-BSA | CONTRACT | PVG → LAX | AGT001 | `>= 100` | 22.5000 | 500.0000 |
| TF-PVG-LAX-PM | PM | PVG → LAX | 공통 | 전 중량 | 26.0000 | 300.0000 |
| TF-PEK-PVG-DOM | STD_112 | PEK → PVG(D) | 공통 | 전 중량 | 6.5000 | 80.0000 |
| TF-PVG-HGH-RFS | STD_112 | PVG → HGH(D) | 공통 | 전 중량 | 2.0000 | 50.0000 |

- 계약 쿼터(prc_agreement_quota): AGM-PVG-LAX-2026(대리점 AGT001, 정책 CONTRACT, 구간 PVG → LAX, WHOLEMON 월간 약정, check_type = 03, 월간 약정 중량 50000.000 kg, 일일 계획 중량 5000.000 kg).
- 112 AWB 번호 대역 3개(prc_awb_stock_range):
  - 112-1000000 ~ 1099999: AGT001(IATA 0831234, 국제 I)
  - 112-2000000 ~ 2099999: AGT001(국내 D)
  - 112-3000000 ~ 3099999: AGT002(IATA 0835678, 국제 I)

### 2.3 omni-booking(`bkg_*` 업무 테이블 51개 + MySQL 8 실시간 가용성 뷰 5개)

Liquibase 마이그레이션 `booking/0001` ~ `booking/0010`을 통해 전모드 스페이스 통제 실행 코어로 확장되었습니다(전체 51개 `bkg_*` 업무 테이블과 5개 실시간 뷰 모두 테넌트 격리 적용, `sys_mq_message`와 `sys_tenant_provision_receipt`는 제외). 서브도메인별 구성:
- 규칙 및 기능 플래그(7개): bkg_config_flag, bkg_embargo_rule, bkg_charter_cabin, bkg_approve_rule, bkg_auto_confirm_rule, bkg_preset_sp_switch, bkg_preset_sp_switch_detail
- 영업 권한·특화 그룹·업무 인가 규칙(15개, `0008`): `bkg_marketing_dept`, `bkg_marketing_office`, `bkg_data_permission`, `bkg_user_setting`, `bkg_air_route_control`, `bkg_charter_company`, `bkg_spl_group`, `bkg_embargo_airport`, `bkg_license_agreement`, `bkg_participant_vip` 등
- 운항 스페이스 제어 및 4계층 실시간 가용성 뷰(3개 테이블 + 5개 뷰, `0007` & `0010`): bkg_flight_quota, bkg_flight_sp_sale, bkg_flight_init_log + `v_child_ss_booked`, `v_flight_booked`, `v_sp_booked`, `v_sp_quota`, `v_routing_availability`(최상위 모행 이중 NULL 가드 + `GREATEST(모CFM, SUM(자SS))` 이중집계 방지 + `NULLIF` 0나눗셈 차단)
- 부킹 원장 및 변경(6개): bkg_reservation, bkg_segment, bkg_attachment, bkg_history, bkg_change_request, bkg_change_detail
- CBA 프리로딩·작업 원장·2단계 비고 로그(7개, `0009` 포함): bkg_cba_publish, bkg_cba_publish_leg, bkg_cba_publish_content, bkg_cba_flight_remark, bkg_cba_msg_log, `bkg_cba_flight_operation`, `bkg_cba_flight_remark_log`
- ULD/AWB 재고·오프로드·초대형 화물·전세 트럭(10개, `0009` 포함): bkg_cargo_stock_uld, bkg_cargo_stock_awb, bkg_pull_goods_uld, bkg_pull_goods_item, `bkg_exceed_goods`, `bkg_exceed_goods_item`, `bkg_truck_order`, `bkg_truck_order_vehicle`, `bkg_truck_order_awb` 등
- 대리점 포털 및 인박스(3개): bkg_agent_portal_user, bkg_portal_notification, bkg_event_inbox

- 테넌트 기능 플래그 6개(bkg_config_flag, 기본값 모두 0/false): SPC_BOOKING_FLIGHT_DEP_SS, SPC_BOOKING_SALES_POLICY_EXTERNAL_VALIDATION, SPC_AGENT_TICKET_SKIP_VALIDATION, SPC_AGENT_TICKET_USE_INTERNAL, SPC_BOOKING_CHANGE_TRIGGER_WORKFLOW, SPC_BOOKING_ENABLE_WORKFLOW_APPROVAL.

아래 그림은 scripts/sql/seed/booking.sql에 선언된 6개 bkg_config_flag 테넌트 기능 플래그의 정식 시드 정의를 보여줍니다.

![booking.sql 내 6개 bkg_config_flag 기능 플래그 시드 증거](images/ko-KR/evidence-cargo-booking-flags-sql.png)

- 시드 규칙 및 실측 초기화 규모:
  - 금수 규칙: 전 노선 폭발물 금수 예시(특수화물 코드 REX)
  - 전세기 보호: CK221 PVG → FRA(CEAIR_CHARTER_CO)
  - 자동 확정 규칙: PEK → PVG MU5101 STD_112 GEN(우선순위 1)
  - 실측 초기화 건수: bkg_flight_quota 95건, bkg_flight_sp_sale 400건.

---

## 3. 7단계 엔드투엔드 업무 흐름 및 실측 데이터 추적

```mermaid
flowchart LR
    S1["1. 운항 생성 및 스페이스 초기화\nflightScheduleGenerateHandler\n126 레그 -> 95 스페이스 풀"] --> S2["2. 12단계 검증 부킹 등록\nRES-873AA5FA-1 / 112-10254462\n150kg x 36 = 5400 CNY"]
    S2 --> S3["3. 5패널 승인 및 양방향 변경배정\nRES-2451E988-2 무번호 블록\nblnUld=2(PMC) 입력 후 SS"]
    S3 --> S4["4. 120% 무번호 스페이스 배정\nSUB-4CFA4851-C 550kg -> SS\nSUB-A3EC2492-D 200kg -> NN"]
    S4 --> S5["5. 4전략 변경 및 자동 분할\nCHG-8CB882C6-5 수량 -> AGREED\nCHG-7C1D393D-0 비고 -> APPLYING"]
    S5 --> S6["6. CBA 게시 및 FBL/4 전문\nCK221 / 2026-12-27 v1\n112건 / 1350kg / 적재율 1.32%"]
    S6 --> S7["7. 오프로드 보완 및 익일 수익 반영\nPULL-D153572F -> 2026-12-28\n5400 CNY 익일 pullGoodsFee 합산"]
```

### 단계 1: 운항 스케줄 생성 및 스페이스 풀 자동 초기화

1. omni-flight의 XXL-JOB flightScheduleGenerateHandler가 7개 기종 탑재 템플릿으로 향후 14일 운항 동태(126개 레그)를 생성하고 Transactional Outbox로 flight.dynamic.changed.v1을 발행합니다.
2. omni-booking은 bkg_event_inbox로 중복을 제거하며 이벤트를 소비하고, bkg_preset_sp_switch 템플릿을 적용해 bkg_flight_quota(95건)와 bkg_flight_sp_sale(400건)을 자동 초기화합니다.

### 단계 2: 부킹 등록 및 12단계 직렬 검증 엔진

POST /api/booking/reservations는 BookingValidationEngine을 순차 실행합니다:
1. 기본 필드 및 수량/중량/용적 정합성 검증;
2. AWB 유형 검증(유번호 awb_type = B는 IATA mod-7 체크 및 omni-pricing으로 112 번호 대역 소유/미사용 확인);
3. 금수 규칙 차단(특수화물 코드 REX 포함 시 즉시 거부);
4. 공항 개방 및 공유 마감 시간 검증(flt_airport, flt_airport_share_config);
5. 다구간 환적 최소 연결 시간 검증(flt_transit_connect_rule, 예: PVG D→I `>= 180 min`);
6. omni-crm /api/internal/crm/customer-rating/query 동기 호출로 대리점 신용등급/블랙리스트 검증;
7. 상품·특수화물·품목 적합성 검증(omni-pricing);
8. 전세기 보호 검증(CK221 PVG→FRA는 CEAIR_CHARTER_CO 전용);
9. 판매 정책 개폐 및 승인 규칙 검증(bkg_flight_sp_sale, bkg_approve_rule);
10. RFS 트럭 구간 자동 보완 및 첨부 파일 강제(PVG→HGH/PVG→NKG에서 require_attachment = 1 미첨부 시 롤백);
11. 계약 쿼터 잔량 검증(CONTRACT는 AGM-PVG-LAX-2026 월간/일간 한도 대조);
12. 실시간 요금 산정(/api/internal/pricing/calculate-rate) 및 자동 확정 판정(PEK→PVG MU5101 STD_112 GEN 일치 및 잔여 스페이스 충족 시 즉시 SS, 그 외 NN).

- 실측 기록: RES-873AA5FA-1(112-10254462, awb_type = B, PVG → LAX, CK221, 150.000 kg, STD_112)은 TF-PVG-LAX-Q45(36.0000 CNY/kg)에 매칭되어 운임 5400.0000 CNY를 산출했습니다.

### 단계 3: 5패널 승인 워크벤치 및 양방향 편명 변경

- 5패널 통합 보드(GET /api/booking/approve/board): 지정 편명·일자의 (1) 캐파시티/페이로드 요약, (2) 대기/확정 부킹 목록, (3) 익일 이월 오프로드 수익 pullGoodsFee 포함 수익 합계, (4) 정책 판매 스위치, (5) 편명 비고 및 CBA 게시 상태를 일괄 반환합니다.
- 무번호 모부킹 blnUld 필수 차단: 무번호 모부킹(awb_type = A)을 SS 승인할 때 blnUld가 비어 있으면 백엔드가 엄격히 차단합니다.
  - 실측 기록: 모부킹 RES-2451E988-2(awb_type = A, PVG → LAX, 50건 / 500.000 kg, TF-PVG-LAX-Q300 28.5000 CNY/kg, 14250.0000 CNY)은 빈 blnUld에서 차단된 뒤 2(PMC) 입력으로 SS 승인되었습니다.
- 양방향 편명 변경(POST /api/booking/approve/transfer-flight): 대상 편 스페이스 차감과 원 편 스페이스 복원을 원자적으로 처리하고 bkg_history에 변경 전후 이력을 기록합니다.

아래 그림은 스페이스 통제 담당자가 5패널 부킹 승인 워크벤치에서 항공편 탑재 용량, 승인 대기 목록, 수익 요약, 판매 정책 스위치를 동시에 검토하는 실제 화면을 보여줍니다.

![항공 화물 5패널 부킹 승인 워크벤치 화면](images/ko-KR/booking-approve-board.png)

### 단계 4: 무번호 120% 스페이스 배정

SS 승인된 무번호 모부킹(awb_type = A)에서 POST /api/booking/allocate로 112 AWB 자부킹을 분할 발급합니다:
- 120% 자동 확정 규칙: 누적 배정 중량이 모부킹 승인 중량의 120% 이하이면 자부킹이 자동 SS, 초과분은 NN으로 전환되어 컨트롤러 재승인을 받습니다.
- 실측 기록(RES-2451E988-2 500.000 kg → 120% 상한 600.000 kg):
  1. SUB-4CFA4851-C(112-10254484, `40건 / 550.000 kg <= 600.000 kg`) → 자동 SS, 28.5000 CNY/kg, 15675.0000 CNY;
  2. SUB-A3EC2492-D(112-10254495, 20건 / 200.000 kg, 누적 `750.000 > 600.000 kg`) → NN, 36.0000 CNY/kg, 7200.0000 CNY.

### 단계 5: 4전략 변경 엔진 및 독립 트랜잭션 실패 감사

POST /api/booking/changes는 FLIGHT_EDIT, CANCEL_ALL, SPLIT_EDIT, REBOOK 4가지 전략을 지원합니다.
- 혼합 FLIGHT_EDIT 자동 분할: 수량/밀도 수정과 심사 대상 항목(비고 등)을 함께 신청하면 수량/밀도는 즉시 AGREED, 심사 항목은 APPLYING으로 자동 분할됩니다.
  - 실측 기록: 수량 10 → 12와 비고 변경 동시 제출 시 CHG-8CB882C6-5(AGREED)와 CHG-7C1D393D-0(APPLYING)으로 분할 처리되었습니다.
- REQUIRES_NEW 실패 이력 보존: 변경 승인·실행 중 비즈니스 예외가 발생하면 Propagation.REQUIRES_NEW 독립 트랜잭션으로 bkg_history에 실패 사유를 기록해 주 트랜잭션 롤백 후에도 감사 추적이 가능합니다.

### 단계 6: CBA 프리로딩 게시 및 FBL/4 전문 생성

- 지정 편명·일자의 확정 SS 화물을 집계하여 POST /api/booking/cba/publish로 버전 스냅샷(bkg_cba_publish 등)을 생성하고 적재율 및 IATA FBL/4 전문(bkg_cba_msg_log)을 저장합니다.
- 실측 기록: CK221 / 2026-12-27 v1 게시는 112건 / 1350.000 kg, 적재율 1.32%를 산출하고 FBL/4 전문을 기록했습니다.

### 단계 7: 터미널 오프로드 보완 및 익일 수익 반영

- 확정 화물이 터미널에서 오프로드되어 후속 편으로 보완될 때(POST /api/booking/pull-goods), bkg_pull_goods_item에 기록되고 해당 운임이 보완 편명 일자의 승인 보드 pullGoodsFee로 자동 이월됩니다.
- 실측 기록: PULL-D153572F로 112-10254462(12건 / 150.000 kg)를 CK221 / 2026-12-28에 보완 배정했고, 5400.0000 CNY가 익일 pullGoodsFee에 정확히 합산되었습니다.

### 외부 채널

- 대리점 포털(/agent-portal + `/api/booking/portal/**`): bkg_agent_portal_user(예: AGT001 / SH0001)로 연결된 대리점의 셀프 부킹, 조회, 변경 신청 및 bkg_portal_notification 알림을 제공합니다.
- OpenAPI(`/api/booking/open/**`): 외부 시스템용 표준 부킹 생성/조회 채널로 동일한 BookingValidationEngine을 공유합니다.

---

## 4. 서비스 간 통신, Outbox 이벤트 및 스케줄 작업

| 방향 | 방식 | 토픽 / 엔드포인트 | 멱등성 및 신뢰성 |
|---|---|---|---|
| omni-flight → omni-booking | 비동기 Outbox(RocketMQ) | `flight.dynamic.changed.v1` / `flight.capacity.published.v1` | 발신 sys_mq_message(정확한 `changeCodes` 포함), 수신 bkg_event_inbox 고유 ID 중복 제거 |
| omni-booking → omni-pricing | 비동기 Outbox(RocketMQ) | booking.quota.usage.v1(컨슈머 bookingQuotaUsageFunction) | 수신 prc_event_inbox 중복 제거 후 계약 사용량 갱신 |
| omni-booking → omni-flight | 동기 OpenFeign | `/api/internal/flight/**`(공항, RFS, 환적, 동태, 페이로드, 기종 도어 한도) | X-Internal-Token 인증 |
| omni-booking → omni-pricing | 동기 OpenFeign | `/api/internal/pricing/**` | 검증 및 재산정 시 강한 일관성 보장 |
| omni-booking → omni-crm | 동기 OpenFeign | /api/internal/crm/customer-rating/query | 실시간 신용등급 및 블랙리스트 조회 |
| omni-flight XXL-JOB | 정기 작업 | `flightScheduleGenerateHandler`(`0 30 0 * * ?`), `flightSingleRouteRefreshHandler`, `flightSeasonGenerateHandler`, `flightSeasonHbdAutoGenerateHandler` + `mqRelayHandler` | @XxlJob + @SystemJobMeta 이중 애너테이션 자동 등록 |
| omni-workflow → omni-pricing | 비동기 Outbox(RocketMQ) | workflow-domain-event(컨슈머 pricingWorkflowCompletionFunction) | `prc_event_inbox` + `publishTime != null` 이중 멱등성, 승인 완료 후 3테이블 읽기 모델 원자적 게시 또는 게시된 계약 삭제 반영 |
| omni-pricing → omni-workflow | 동기 OpenFeign | /api/internal/workflow/model-version/current & /process-instance/start | Flowable 비의존, `PRICING_AGREEMENT` 및 `PRICING_AGREEMENT_DELETE` 승인 워크플로 구동 |
| omni-pricing XXL-JOB | 정기 작업 | `guideGenerateJobHandler`, `quotaFlightAdjustJobHandler`, `quotaCheckCalcJobHandler` + `mqRelayHandler` | 모두 `@XxlJob` + `@SystemJobMeta` 이중 애너테이션 자동 등록 선언 |
| omni-booking XXL-JOB | 정기 작업 | mqRelayHandler | `omni_booking.sys_mq_message` 미전송 메시지 자동 릴레이 |

---

## 5. 권한 모델 및 프런트엔드 진입점

- 총 권한 수: 114개(기존 66개 + `auth/0054` 운임 고도화 4메뉴 21권한 + `auth/0055` 캐파시티·스페이스 고도화 9메뉴 14작업 권한: `flight:actype:*`, `flight:season:*`, `flight:pool:*`, `flight:plan:*`, `flight:execution:*`, `booking:availability:*`, `booking:exceed:*`, `booking:truck:*`, `booking:marketing:*`). `SUPER_ADMIN`과 `CARGO_CONTROLLER`에 전체 부여되며 `CARGO_AGENT`에는 미부여됩니다.
- 내장 역할: CARGO_CONTROLLER(운항·캐파시티 편성·운임·스페이스·승인·변경·CBA·오프로드·초대형 화물·전세 트럭 전체 관리) 및 CARGO_AGENT(대리점 포털 및 셀프 부킹만 허용, 백엔드 관리 API 접근 시 모두 403 반환).
- 워크스페이스 도메인: cargo-ops(항공 화물, ['booking', 'flight', 'pricing']), 백엔드 관리 화면 30개 + 독립 /agent-portal:
  - 운항 캐파시티(8화면): 개요, 공항 및 연계 규칙, 운항 동태 및 페이로드, 기종 및 화물 도어(`/flight/actype`), 항기 및 SCR-SSIM(`/flight/season-scr`), 폐루프 노선 및 풀(`/flight/pool-plan`), 간트 캐파시티 편성(`/flight/capacity-plan`), 80% 슬롯 실행률(`/flight/execution-rate`)
  - 운임 및 쿼터(8화면): 운임 쿼터 개요, 요율 및 정책 관리, 계약 쿼터 관리(5탭 전체 현황), AWB 번호 대역 관리, 운임 기초 설정(6탭), 템플릿 및 계약 운임, TACT 특수화물 및 부대비용(6탭), 운임 산정 워크벤치 및 추적(6탭 진단 및 액면가 스위치 포함)
  - 부킹 핵심(14화면): 개요, 스페이스 프리셋 및 초기화, 부킹 목록, 승인 워크벤치(5패널 4차원 용적비 및 만위안 한계이익), 무번호 배정, 변경 심사, 승인 및 기능 규칙, CBA 프리로딩(PDF/CSV 출력 포함), 터미널 오프로드 보완(`BULK` 최하단 ULD 그룹), ULD 환적 및 재고, 실시간 노선 가용 스페이스(`/booking/availability`), 초대형 화물(`/booking/exceed-goods`), 전세 트럭 배차(`/booking/truck`), 영업 노선 인가(`/booking/marketing-auth`)

---

## 6. 관련 문서

- 일상 화면 조작 및 장별 실습 가이드: [항공 화물 부킹 총괄 및 7단계 내비게이션](wiki/usage-cargo.kr.md), [운항 캐파시티 및 운임 쿼터 준비](wiki/usage-cargo-capacity-pricing.kr.md), [부킹 생성, 5패널 승인 및 120% 배정](wiki/usage-cargo-booking-approve.kr.md), [변경 심사, CBA 프리로딩 및 오프로드 보완](wiki/usage-cargo-change-cba-pull.kr.md), [대리점 포털 및 승인·기능 규칙](wiki/usage-cargo-portal-rules.kr.md)
- 아키텍처 원리 및 핵심 엔진 해부: [3개 서비스 분리 및 스페이스 동기화](wiki/cargo-architecture-three-services.kr.md), [12단계 검증 엔진 및 실시간 구간 요율 산정](wiki/cargo-validation-and-pricing-engine.kr.md), [5패널 승인, 120% 배정 및 변경 엔진](wiki/cargo-approval-allocation-and-change.kr.md), [CBA 프리로딩, FBL/4 및 오프로드 수익 이월](wiki/cargo-cba-fbl-and-pull-goods.kr.md), [대리점 포털, OpenAPI 및 기능 플래그](wiki/cargo-portal-openapi-and-flags.kr.md), [수송력 SSOT, 항기 SCR-SSIM, 5모드 간트 편성 및 4계층 실시간 가용성 뷰](wiki/cargo-capacity-season-scr-and-gantt.kr.md)
- 플랫폼 전체 아키텍처, DB 카탈로그 및 Outbox 목록: [시스템 아키텍처](architecture.kr.md)
- Gateway 32개 라우트 및 내부 차단 규약: [API 계약](api-contract.kr.md)
- Transactional Outbox 전송 및 데드레터 재시도: [MQ 신뢰성 가이드](mq-reliability.kr.md)
- 상류 고객 등급 서비스: [CRM 도메인 가이드](crm.kr.md)
