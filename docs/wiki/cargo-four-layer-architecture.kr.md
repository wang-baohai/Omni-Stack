# 4. 항공 화물 4계층 아키텍처 전체도, 87개 테이블 경계 및 91개 권한 거버넌스

앞선 3편의 기초 입문 가이드는 항공사의 '화물전용기와 여객기 벨리, 부피중량과 과금중량, 112 운송장 모듈로 7, 무번호 블록 120% 분할, CBA FBL/4 및 오프로드 수익 이월'을 모두 쉽게 풀어냈습니다. 이 문서는 **항공 화물 주제(WIKI-17)**의 총괄 아키텍처편으로, **L4 비즈니스 아키텍처 → L5 애플리케이션 아키텍처 → L6 데이터 아키텍처 → L7 기술 아키텍처**에 따라 `omni-flight`(8115) + `omni-pricing`(8116) + `omni-booking`(8117) + `omni-crm`(8104 등급 평가) + `omni-workflow`(8103 운임 결재)의 **87개 비즈니스 테이블, 21개 관리 화면 + 독립 대리점 포털, 91개 세분화 권한** 전체 청사진을 정리합니다.

---

## 1. L4 비즈니스 아키텍처: 5대 핵심 역량 도메인과 7단계 폐루프 지도

항공 화물은 **'희소한 여객기 벨리·화물기 시공간 수송력의 수익 극대화'**를 둘러싼 정밀 협업전입니다. Omni-Stack은 항공사 화물 역량 전체를 5대 자율 비즈니스 도메인으로 구분합니다.

| 비즈니스 역량 도메인 | 담당 서비스 | 프론트엔드 진입점(21개 관리 페이지 + 포털) | 핵심 비즈니스 가치 |
|---|---|---|---|
| **1. 수송력 및 스케줄 도메인** | `omni-flight`(8115) | 3페이지: 수송력 개요, 공항 및 환적 규칙, 운항 동태 및 페이로드 | 화물전용기/여객기 벨리/RFS 트럭 7종 기종 템플릿으로 매일 14일 동적 레그를 롤링 생성하고 여객기 승객·수하물 중량을 자동 공제 |
| **2. 운임 엔진 v2 및 쿼터 도메인** | `omni-pricing`(8116) | 8페이지: 운임 개요, 운임 정책, 5탭 계약 쿼터, 112 번호 대역, 6탭 기초 설정, 템플릿 및 계약 운임, 6탭 TACT/특수화물/부대비용, 운임 산정 워크벤치 및 추적 | 2단계 템플릿, 계약 결재 배포(3테이블 읽기 모델), 6단계 단락/9단계 필터/12종 산정 공식, 3홉 환율, 6탭 진단, 페이퍼 스위치, 실적 정산 및 공선 위약금, `.xlsx` 2단계 임포트 처리 |
| **3. 부킹 승인 및 변경 도메인** | `omni-booking`(8117) | 7페이지: 부킹 개요, 스페이스 프리셋, 부킹 관리, 5패널 승인 워크벤치, 120% 무번호 분할, 변경 심사, 승인 특성 규칙 | 12단계 직렬 강검증, 무번호 블록 `blnUld` 강제 차단, 120% 탄력 자동 확정 및 초과분 `NN` 강등, 4전략 혼합 변경 자동 분할 |
| **4. 사전 탑재 CBA 및 오프로드 보완 도메인** | `omni-booking`(8117) | 3페이지: 사전 탑재 관리(CBA), 터미널 오프로드 보완편, ULD 환적 및 적재 용량 | `SS` 화물을 집계해 증가 버전 CBA 스냅샷 배포, 표준 IATA `FBL/4` 전문 생성, 오프로드 보완편 배정 및 운임의 익일 `pullGoodsFee` 정밀 이월 |
| **5. 대리점 생태계 및 신용 리스크 도메인** | `omni-booking` + `omni-crm` | 독립 `/agent-portal` + OpenAPI `/api/booking/open/**` | 대리점 셀프 부킹/변경/알림 회신; `omni-crm` 대리점 신용등급 및 블랙리스트 동기 검증; `CARGO_AGENT`의 관리자 운임·운항 통제 API 월권 접근 엄격 차단 |

### 91개 세분화 권한 및 역할 경계

항공 화물 풀스택은 총 **91개 RBAC 권한**을 거버넌스합니다(초기 66개 + 운임 고도화 `auth/0054`에서 4개 메뉴와 21개 작업 권한 추가, `pricing:master:*`, `pricing:agreement:*`, `pricing:tact:*`, `pricing:extra:*`, `pricing:adjust:*`, `pricing:guide:*`, `pricing:rule:*`, `pricing:calc:*`, `pricing:quota:relief/penalty`, `pricing:import:execute` 포괄).
- **`SUPER_ADMIN` / `CARGO_CONTROLLER`(운항 통제 및 운임 관리자)**: 91개 권한 전체 부여
- **`CARGO_AGENT`(외부 화물 대리점)**: `/agent-portal` 셀프 부킹, 내 부킹 조회, 변경 신청만 허용하며, 관리자 운임이나 스페이스 승인 엔드포인트 접근 시 예외 없이 `403` 반환

---

## 2. L5 애플리케이션 아키텍처: 3+2 마이크로서비스 협업, 동기 검증 × 비동기 Outbox 토폴로지

```mermaid
flowchart TB
    subgraph Entry["프론트엔드 및 외부 연동"]
        AdminUI["워크스페이스 cargo-ops (21개 관리 페이지)"]
        PortalUI["독립 대리점 포털 /agent-portal"]
        OpenAPI["외부 포워더 ERP /api/booking/open/**"]
    end

    GW["omni-gateway :8102<br/>외부 라우트 3개 + 내부 차단 3개 (no://op 404)"]

    subgraph Cargo["항공 화물 3대 핵심 서비스"]
        FLT["omni-flight :8115<br/>flt_* 7개 테이블<br/>flightScheduleGenerateHandler"]
        PRC["omni-pricing :8116<br/>prc_* 52개 테이블<br/>운임 배치 3개 + 이중 계층 캐시"]
        BKG["omni-booking :8117<br/>bkg_* 28개 테이블<br/>12단계 검증 + 5패널 + CBA + 오프로드"]
    end

    subgraph Platform["플랫폼 협업 서비스"]
        CRM["omni-crm :8104<br/>crm_customer_rating 신용등급"]
        WF["omni-workflow :8103<br/>PRICING_AGREEMENT / DELETE 결재"]
        MQ["RocketMQ + XXL-JOB"]
    end

    AdminUI --> GW
    PortalUI --> GW
    OpenAPI --> GW
    GW --> FLT
    GW --> PRC
    GW --> BKG

    BKG -->|"동기 Feign: 공항/RFS/MCT/동태"| FLT
    BKG -->|"동기 Feign: 상품/번호대역/산정 v2"| PRC
    BKG -->|"동기 Feign: 블랙리스트/신용등급"| CRM
    PRC -->|"동기 Feign: 계약 결재 멱등 기동"| WF

    FLT -->|"Outbox: flight.dynamic.changed.v1"| MQ --> BKG
    BKG -->|"Outbox: booking.quota.usage.v1"| MQ --> PRC
    WF -->|"Outbox: workflow-domain-event"| MQ --> PRC
```

### 4개 XXL-JOB 비즈니스 예약 작업 + 3개 서비스 Outbox 릴레이
- **`omni-flight`**: `flightScheduleGenerateHandler`(기본 매일 `00:30` 향후 14일 126개 레그 롤링 생성) + `mqRelayHandler`
- **`omni-pricing`**: `guideGenerateJobHandler`(가이드 운임 일괄 생성), `quotaFlightAdjustJobHandler`(항공편 변동 시 계약 쿼터 자동 재산정), `quotaCheckCalcJobHandler`(주기별 실적 정산 및 공선 위약금 산출) + `mqRelayHandler`
- **`omni-booking`**: `mqRelayHandler`(계약 쿼터 사용량 및 비즈니스 이벤트 전달)

---

## 3. L6 데이터 아키텍처: 87개 비즈니스 테이블 계층별 애그리거트 및 핵심 ER 모델

항공 화물 3개 DB에는 총 **87개 비즈니스 테이블**(`omni_flight` 7개 + `omni_pricing` 52개 + `omni_booking` 28개)이 존재하며, 모두 테이블 접두사별로 각자의 `TenantLine` 테넌트 인터셉션에 포함되고 `sys_mq_message`와 `sys_tenant_provision_receipt`는 명시적으로 제외됩니다.

| 독립 DB 및 규모 | 마이그레이션 진화 및 하위 도메인 그룹 |
|---|---|
| **`omni_flight`(7개 테이블)** | 공항 및 공유 컷오프(2), RFS 노선 및 환적 MCT(2), 기종 템플릿 및 14일 동적 페이로드(3) |
| **`omni_pricing`(52개 테이블, `0001`~`0007`)** | 기초 상품/정책/구간/번호대역/원가(7), 다형성 그룹/ULD 기준중량/지역 정밀도/30일 3홉 환율(12), 2단계 템플릿/계약 전체 생명주기/3테이블 배포 읽기 모델(11), TACT/특수화물/부대비용/단건 조정/가이드 운임/4대 규칙(13), 산정 v2 추적/예외 큐/누적 풀(3), 5탭 실적 정산/조정 감면/위약금(6) |
| **`omni_booking`(28개 테이블)** | 규칙 및 6개 특성 스위치(7), 항공편 스페이스 풀 및 초기화 로그(3), 부킹 헤더/레그/첨부/이력/변경(6), CBA 사전 탑재 배포 및 `FBL/4` 전문(5), ULD/AWB 적재 용량 및 오프로드 보완편(4), 대리점 포털 및 인박스(3) |

### 핵심 애그리거트 및 서비스 간 연관(ER)

```mermaid
erDiagram
    flt_dynamic_leg ||--o{ bkg_flight_quota : "initializes_via_outbox"
    bkg_flight_quota ||--o{ bkg_flight_sp_sale : "controls_policy_sale"
    prc_agreement ||--o{ prc_rate_published : "publishes_read_model_on_approval"
    prc_rate_published ||--o{ prc_freight_calc_log : "evaluated_by_engine_v2"
    bkg_reservation ||--o{ bkg_segment : "has_legs"
    bkg_reservation ||--o{ bkg_reservation : "120pct_master_to_sub"
    bkg_reservation ||--o{ bkg_change_request : "mutated_by_4_strategies"
    bkg_reservation ||--o{ bkg_cba_publish_content : "snapshotted_in_cba"
    bkg_cba_publish ||--o{ bkg_cba_msg_log : "emits_iata_fbl4"
    bkg_reservation ||--o{ bkg_pull_goods_item : "rolls_pullGoodsFee_next_day"

    bkg_reservation {
        bigint id PK
        bigint tenant_id
        varchar booking_no UK
        char awb_type "A=unnumbered block, B=numbered AWB"
        varchar active_awb_key UK "active 112 AWB concurrency guard"
        varchar bln_uld "mandatory ULD structure for unnumbered SS"
        decimal chargeable_weight
        decimal total_freight
        varchar status "NN/SS/CANCELLED"
    }
    prc_rate_published {
        bigint id PK
        bigint tenant_id
        bigint agreement_id FK
        varchar origin_code
        varchar dest_code
        datetime publish_time "idempotent publish latch"
    }
    prc_freight_calc_log {
        bigint id PK
        bigint tenant_id
        varchar trace_no UK "6-tab diagnostic trace ID"
        varchar hit_source "AGREEMENT/TACT_N/ADJUST_ZQ"
        decimal final_freight
    }
```

---

## 4. L7 기술 아키텍처: 고동시성 운임 산정 캐시, 트랜잭션 경계 및 6대 테넌트 스위치

### 4.1 운임 산정 엔진 v2 고가용성 3대 축(`omni-pricing`)
1. **이중 계층 캐시 + 싱글플라이트 + 서킷 브레이커(`PricingTwoLevelCache`)**: 3테이블 배포 읽기 모델은 Caffeine L1 + Redis L2(랜덤 지터 TTL로 캐시 스탬피드 방지)를 거치며 동시 캐시 미스는 `CompletableFuture` 싱글플라이트로 병합합니다. **Redis 연속 5회 장애 시 30초간 자동 차단**해 로컬 계산으로 폴백함으로써 Redis 흔들림이 항공사 부킹 핵심 경로를 마비시키지 않도록 보호합니다. 변경은 DB 트랜잭션 `afterCommit` 이후 Redis Pub/Sub(`prc:cache:evict`)로 전 노드 즉시 무효화합니다.
2. **국내 페이퍼 운임 스위치 실시간 동기화(`FaceChargeSwitchService`)**: Redis Pub/Sub(`prc:switch:face_charge:sync`) + 로컬 `AtomicBoolean` 이중 쓰기로 동기화하며, 공제 전 금액 정밀도 `scale`을 고정하고 환율 환산액을 연계 재계산합니다.
3. **무드리프트 환적 배분 및 예외 자가 치유**: 다구간 환적 운임은 `IncomePreallocationKeeper`가 비율 배분하고 모든 반올림 잔차를 마지막 구간에 정확히 귀속시킵니다. 환율 누락(`NO_FX_RATE`)이나 요율 미존재로 실패 시 `prc_rate_abnormal`에 기록되며, 설정 보완 후 원클릭 재산정으로 `RESOLVED` 복구됩니다.

### 4.2 부킹 핵심 강일관성 및 감사 경계(`omni-booking`)
1. **활성 운송장 번호 고유 중복 방지**: `bkg_reservation.active_awb_key`가 DB 계층에서 동일 112 운송장 번호의 동시 중복 생성을 차단하며, 사전 단계에서 IATA 모듈로 7 알고리즘과 `omni-pricing` 번호 대역 소유권 실시간 검증을 중첩 적용합니다.
2. **`Propagation.REQUIRES_NEW` 독립 트랜잭션 실패 이력 보존**: 변경 심사 또는 실행 중 비즈니스 예외로 주 트랜잭션이 롤백되더라도 독립 신규 트랜잭션으로 실패 사유와 컨텍스트를 `bkg_history`에 영속화해 사후 100% 감사 추적을 보장합니다.
3. **6개 테넌트 수준 특성 스위치(`bkg_config_flag`, 기본값 모두 `0`)**: 항공사 테넌트별로 출발 완료 항공편 추가 확정 허용(`SPC_BOOKING_FLIGHT_DEP_SS`), 판매 정책 외부 검증, 대리점 증표 스킵/내부 번호 대역 대체, 부킹·변경의 외부 `omni-workflow` 결재 연동 여부를 동적으로 전환할 수 있어 Flowable 무침투 커널을 유지한 채 유연하게 진화합니다.

---

## 함께 읽기

- [5. 3개 서비스 분리, 87개 테이블 경계 및 스케줄·스페이스 동기화](./cargo-architecture-three-services.kr.md)
- [6. 12단계 직렬 검증 엔진 및 실시간 구간 요율 산정](./cargo-validation-and-pricing-engine.kr.md)
- [7. 5패널 승인, 120% 무번호 분할 및 4전략 변경](./cargo-approval-allocation-and-change.kr.md)
- [8. CBA 사전 탑재 배포, FBL/4 전문 및 오프로드 익일 수익](./cargo-cba-fbl-and-pull-goods.kr.md)
- [9. 대리점 포털, OpenAPI 및 6대 테넌트 특성 스위치](./cargo-portal-openapi-and-flags.kr.md)
- [항공 화물 부킹 도메인 엔지니어링 팩트](../cargo-booking.kr.md)
