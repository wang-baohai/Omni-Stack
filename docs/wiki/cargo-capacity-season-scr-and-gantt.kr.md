# 9. 운력 SSOT, 시즌 SCR-SSIM, 5모드 간트 편성 및 4계층 실시간 가용성 뷰

> [5. 3서비스 분리, 테이블 경계 및 스케줄-스페이스 동기화](cargo-architecture-three-services.kr.md)에 이어, 본 장에서는 `omni-flight`(41개 `flt_*` 업무 테이블)와 `omni-booking`(51개 `bkg_*` 업무 테이블 + 5개 MySQL 8 실시간 가용성 뷰)의 운력 편성, 국제 슬롯 조정 및 정밀 스페이스 제어 구현을 상세히 설명합니다.

## 1. omni-flight 운력 기반(SSOT 2테이블 모델 및 8상태 우선 병합)

경유편(예: `PVG → ANC → LAX`)을 단일 테이블에 저장하면 $C_n^2$개 판매 가능 구간(`PVG→ANC`, `ANC→LAX`, `PVG→LAX`)을 독립 관리할 수 없고, SSIM·MVT·수동 수정·간트 배포가 동시 유입될 때 운영 상태가 역행할 위험이 있습니다.

`flight/0003`에서는 **SSOT(단일 진실 공급원) 2테이블 모델**을 도입했습니다.

- **`flt_dynamic_flight`**(주 항공편): 항공사, 편명, 운항일, 기종/등록번호, 물리 경유 공항 체인 및 주 상태를 관리합니다.
- **`flt_dynamic_leg`**(논리 판매 구간): 물리 경유지로부터 $C_n^2$개 논리 구간을 자동 전개하며, 베이징 시각(BJ)·협정세계시(UTC)·현지 시각(LC, 서머타임 DST 포함)을 `FlightTimeZoneService`로 통합 계산합니다.
- **8상태 우선 병합 및 수동 잠금**: `FlightIngestService`는 `ACTUAL > CANCEL > DELAYED > ... > SCHEDULED` 우선순위로 다중 소스 갱신을 병합하며, `manual_lock = 1` 항목은 하위 우선순위 전문의 덮어쓰기로부터 보호합니다. 변경 사항은 `sys_mq_message` Outbox를 통해 `changeCodes`와 함께 `flight.dynamic.changed.v1`로 발행됩니다.
- **데이터 기반 스케줄 생성**: `FlightScheduleService`는 하드코딩 템플릿을 대체하여 `flt_schedule`에서 요일·유효기간 기준으로 동적 구간과 초기 페이로드를 멱등 생성하며, 코드셰어(`flt_code_share`)와 O&D 단일 노선(`flt_single_route`, `flightSingleRouteRefreshHandler`가 매일 갱신)을 함께 관리합니다.

## 2. 기종 화물도어 물리 제약, 이원 SCR-SSIM 및 80% 실행률

### 2.1 기종 화물도어 물리 제약 및 서비스 간 연계 검증

`flight/0004`에서 `flt_actype`, `flt_actype_cabin`, `flt_actype_cabin_door`, `flt_airport_work_config`를 추가했습니다.

- 모든 화물칸은 최소 1개 이상의 도어 규격(폭/높이 cm, 바닥 하중 한도 kg/m²)을 필수로 보유합니다.
- 내부 계약 `GET /api/internal/flight/actypes/{actypeCode}/constraints`를 통해 `omni-booking`의 초대형 화물 관리(`ExceedGoodsService`)가 대상 기종의 최대 도어 치수를 실시간 조회하며, 한도 초과 시 `doorCheckPassed = false` 및 구체적 경고를 반환합니다.

### 2.2 IATA 시즌 및 이원 트랙 SCR-SSIM 조정

- **시즌 자동 생성**: `flightSeasonGenerateHandler`가 매년 IATA 하계(`S`)·동계(`W`) 시즌 일정을 자동 생성합니다.
- **이원 트랙 SCR-SSIM 처리**: `SsimScrParser` / `SsimScrGenerator`는 7자리 운항 요일, 익일 오프셋 `overDay`, `C+R` 변경 쌍을 지원합니다. `flt_season_airport_scr`는 편집 작업표(`is_version = 'N'`)와 확정 버전 스냅샷(`is_version = 'Y'`)을 분리하고, `SAL vs SHL` 적색 차이 비교 및 `SAL → SRD → HDB(>=80%) → SHL / KPL` 4단계 흐름을 관리합니다.
- **3모드 80% 슬롯 실행률**: `FlightExecutionRateService`가 국내(`DOMESTIC`), 국제(`INTERNATIONAL`), 운수권(`TRAFFIC_RIGHT`) 3개 기준으로 요일별 실행률을 산출해 80% 미만 시 경고를 발생시키며, `flightSeasonHbdAutoGenerateHandler`가 HDB 제출 목록을 자동 생성합니다.

## 3. 폐루프 노선, 시즌 운력풀 및 5모드 주간/월간 간트 편성

```mermaid
flowchart LR
    LOOP["폐루프 노선<br/>flt_loop_route (2~6구간 폐루프)"] --> POOL["시즌 운력풀<br/>flt_season_pool_plan"]
    POOL --> DAILY["일별 운력풀 전개<br/>flt_season_pool"]
    AC["기단 및 정비창<br/>flt_capacity_aircraft / maintenance"] --> ENGINE["5모드 간트 편성 엔진<br/>CapacityPlanningEngine"]
    DAILY --> ENGINE
    ENGINE --> DRAFT["초안 검증<br/>가상항공기 직저장 차단 + 3h 턴어라운드 + 공항 연속성"]
    DRAFT --> PUB["동태 배포 및 3파일 ZIP 내보내기<br/>AUTO_INCREMENT>=200000000 + Outbox"]
```

`flight/0005` 및 `flight/0006`으로 네트워크 운력 편성 파이프라인을 완성했습니다.

1. **폐루프 노선 및 일별 풀 전개**: `FlightPoolPlanService`는 2~6구간 시종점 폐루프를 강제 검증하고, 날짜/요일 분할 및 일별 풀 전개를 지원합니다.
2. **5모드 자동 편성 엔진**: `CapacityPlanningEngine`은 `AircraftSlotConstraintChecker`(최소 3시간 턴어라운드, 공항 연속성, 정비 블랙아웃, 공항 야간 통제)를 강제하며 5가지 모드를 제공합니다.
   - `BASIC_GREEDY`(기본 탐욕 배정)
   - `YEAR_TARGET`(연간 수익 목표 기반)
   - `ROUTE_PRIORITY`(노선 우선순위 기반)
   - `WEEKLY_PREDICT`(5분 슬라이딩 윈도우 및 가상 항공기 자동 보완을 지원하는 주간 예측. `savePlanDraft`는 실제 기번으로 교체되지 않은 가상 항공기 편성의 정식 저장을 차단)
   - `MONTHLY_ROLLING`(월간 롤링 편성)
3. **배포 및 3파일 ZIP 내보내기**: `publishPlan`은 `200000000`부터 시작하는 영구 배포 ID를 부여하고, 직전 버전 대비 `TIME/RECOVER/CANCEL` 차이를 계산해 `flight.capacity.published.v1` Outbox 이벤트를 발행하며, BJ 시간표·UTC 시간표·항공기 연결 명세의 **3파일 ZIP**을 생성합니다.

## 4. omni-booking 4계층 실시간 가용성 뷰 및 정밀 스페이스 제어

### 4.1 MySQL 8 4계층 실시간 가용성 뷰(이중 집계 방지 + 0 나눗셈 방지)

`booking/0007` 및 `booking/0010`에서 5개의 계층형 MySQL 8 뷰를 구축했습니다(모든 뷰가 `tenant_id`를 명시하며 `RoutingAvailabilityViewMapper`가 테넌트 필터로 조회).

| 뷰 이름 | 집계 범위 및 핵심 공식 |
|---|---|
| `v_child_ss_booked` | `(tenant_id, parent_segment_id)` 기준으로 확정 자표 `SS`의 `SUM(cfm_weight)`, `SUM(cfm_volume)` 집계 |
| `v_flight_booked` | 최상위 유효 구간(`parent_res_id IS NULL AND parent_segment_id IS NULL`)만 선별해 `v_child_ss_booked`를 좌측 조인하고 `GREATEST(모CFM, SUM(자SS))` 적용으로 120% 분할 시 이중·누락 집계 방지 |
| `v_sp_booked` | 항공편 + `sales_policy_code` 단위로 동일한 `GREATEST(모CFM, SUM(자SS))` 중복 제거 집계 수행 |
| `v_sp_quota` | `bkg_flight_quota`와 `bkg_flight_sp_sale`을 조인해 `GREATEST(booking_effective, sale_start_time)`으로 실질 판매 개시 시각 계산 |
| `v_routing_availability` | 최대 적재, 예약량, 잔여량 및 `ROUND(req_weight / NULLIF(flight_total_weight, 0), 4)` 적재율 산출(`NULLIF`로 0 적재 나눗셈 오류 차단) |

### 4.2 15개 규칙/영업 권한 테이블, 15항목 검증 정교화 및 하류 실행 폐루프

- **영업 영역 노선 권한 및 마스터(15개 테이블)**: `bkg_marketing_dept`, `bkg_marketing_office`, `bkg_data_permission`, `bkg_user_setting`, `bkg_air_route_control`, `bkg_charter_company`, `bkg_spl_group`, `bkg_embargo_airport`, `bkg_license_agreement`, `bkg_participant_vip`로 노선 관할권, 특화 그룹 전개, 2계층 금수, BUP 계약 인가 및 대리점 VIP 인가를 구현했습니다.
- **15항목 검증 정교화 및 독립 요율/등급**: `CapacitySumHandler`는 `(dep, arr)` 그룹별 `SUM <= 모표` 검증으로 고도화되었고, `FlightDepartureGuard`는 출발 판정 fail-closed 및 달력 일수 수정 창을 적용합니다. `BookingMarketRatingService`는 출발 공항별 요청 내 캐시와 수정 미적중 시 기존 등급 명시 초기화를 수행합니다.
- **5패널 승인 및 실시간 SQL 120% 분할**: `GET /api/booking/approve/five-panel`은 4차원 용적비와 4지표(만위안 기준 매출/변동비/보운비/한계이익) 및 ULD 차이 CSV 내보내기를 제공하며, `BookingAllocateTxService`는 실시간 SQL 합계로 120% 한도를 판정합니다.
- **4전략 변경 가드**: `FlightEditChangeStrategy`는 확정 수량 `cfm*`을 절대 덮어쓰지 않고(`req*`만 갱신 후 `autoConfirm = M`), 동일 트랜잭션 내에서 주표 비고·특화 코드도 원자적으로 갱신해 실패 시 완전 롤백을 보장합니다.
- **전모드 CBA·크로스보드 라화·초대형 화물·전세 트럭**: CBA는 무송장 예약 중 `PER/XPS/MLS`만 탑재 풀에 허용하되 FBL/4 전문에서는 무송장 항목을 자동 제외하며, 작업 이력(`PUB/PRT/SAV/SOR`)·2단계 비고 감사 로그·PDF/CSV 출력을 제공합니다. 라화 보운은 비-`BULK` 보드 간 동일 AWB 보운편 일관성 검증 및 `BULK` 최하단 ULD 그룹 조회를 지원하며, 초대형 화물(`omni-flight` 도어 한도 연동 + PDF) 및 다차종 전세 트럭 배차를 통합했습니다.

## 참고 문서

- 이전 장: [8. 대리점 포털, OpenAPI 및 기능 플래그](cargo-portal-openapi-and-flags.kr.md)
- 3서비스 개요: [5. 3서비스 분리, 테이블 경계 및 스케줄-스페이스 동기화](cargo-architecture-three-services.kr.md)
- 엔지니어링 계약: [항공화물 부킹 영역 엔지니어링 사실](../cargo-booking.kr.md)
