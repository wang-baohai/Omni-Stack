# 5. 3개 서비스 분리, 144개 테이블 경계 및 스케줄·스페이스 동기화

> 항공 화물이 처음이라면: '화물전용기와 여객기 벨리, 부피중량과 과금중량, 112 운송장 모듈로 7, 무번호 블록 120% 분할, CBA FBL/4, 오프로드 수익 이월' 같은 업계 기초가 아직 낯설다면 이 장 맨 앞의 3편 기초 입문 가이드를 먼저 읽고 본문의 마이크로서비스 아키텍처 해부로 넘어오는 것을 권장합니다: [1. 항공 화물 입문과 IATA 공용 언어](cargo-fundamentals-basics.kr.md) → [2. 부킹·승인이 복잡한 이유와 계산 직관](cargo-fundamentals-mechanics.kr.md) → [3. 항공 화물 디지털 진화와 미래 방향](cargo-fundamentals-evolution.kr.md).

물리적·비즈니스 관점에서 항공 화물은 성격이 전혀 다른 세 가지 워크로드를 동시에 아우릅니다. **상위 스케줄링**(화물전용기·여객기 벨리·RFS 템플릿을 기준으로 향후 14일 판매 가능 수송력을 일일 배치 갱신하는 읽기 위주 부하), **운임 및 증표 번호 대역**(구간 요율·계약 쿼터·112 번호 대역의 고빈도 강일관성 검증과 독립 배포가 필요한 부하), 그리고 **부킹·승인 및 탑재 마감**(고동시성 단기 트랜잭션, 엄격한 상태 머신 및 완전한 감사 추적이 요구되는 부하)입니다. 이 셋을 단일 모놀리스와 단일 DB에 억지로 몰아넣으면 새벽 14일 배치 스케줄 갱신이 주간 고빈도 부킹과 테이블 락 경합을 일으키고, 운임 정책 수정마다 부킹 핵심 서비스를 중단 배포해야 합니다.

따라서 Omni-Stack은 `omni-flight`(8115) + `omni-pricing`(8116) + `omni-booking`(8117) + `omni-crm`(8104 증분 신용) 3개 서비스 협업 아키텍처를 채택해 전체 **144개 비즈니스 테이블 + 5개 MySQL 8 실시간 가용성 뷰**(수송력 재구성 반영 `flt_*` 41개 + 운임 엔진 v2 고도화 반영 `prc_*` 52개 + 전모드 스페이스 통제 반영 `bkg_*` 51개 및 5개 실시간 뷰, 별도 `crm_customer_rating` 포함)를 도메인 자치 경계로 분리하고, '동기 OpenFeign + 비동기 Outbox/Inbox'로 느슨한 결합과 강한 일관성의 폐쇄 루프를 구현합니다.

## 1. 왜 세 개의 독립 마이크로서비스로 분리해야 하는가

| 마이크로서비스 | 포트(HTTP / 관리 / Job) | DB 및 테이블 접두사 | 변경 빈도 및 I/O 특성 | 핵심 책임 |
|---|---|---|---|---|
| omni-flight | 8115 / 19915 / 9915 | omni_flight / `flt_*`(41개, `0001`~`0006`) | 일일 배치 생성 + 항기 간트 편성 발행, 읽기 위주 | SSOT 2테이블 동태($C_n^2$ 논리 구간 + 8상태 병합), 공항/RFS/MCT, 기종 화물 도어, IATA 항기 및 SCR-SSIM, 80% 실행률, 폐루프 노선·일일 풀, 5모드 간트 편성 및 3파일 ZIP |
| omni-pricing | 8116 / 19916 / 9916 | omni_pricing / `prc_*`(52개, `0001`~`0007`) | 정책·템플릿·계약은 저빈도 결재 배포, 이중 계층 캐시 기반 실시간 산정 및 번호 대역 검증은 고빈도 | 다형성 그룹/기준중량/3홉 환율, 2단계 템플릿 및 계약 결재(3테이블 읽기 모델), TACT/특수화물/부대비용/단건 조정/가이드 운임, 산정 엔진 v2 및 6탭 진단, 5탭 실적 정산 및 위약금, 112 증표 번호 대역 |
| omni-booking | 8117 / 19917 / 9917 | omni_booking / `bkg_*`(51개 + 5개 실시간 뷰, `0001`~`0010`) | 고동시성 단기 트랜잭션, 엄격한 상태 머신 및 감사 추적 | 4계층 실시간 가용성 뷰, 15개 영업권한/규칙 테이블, 12단계 검증(15항목 정교화), 5패널 승인(4차원 용적비/만위안 한계이익), 실시간 SQL 120% 분할, 4전략 변경, 전모드 CBA/FBL/4, 오프로드, 초대형 화물, 전세 트럭 및 포털 |
| omni-crm(증분) | 8104 / 19904 / 9904 | omni_crm / crm_customer_rating(+1개) | 고객 신용 중앙 거버넌스, 읽기 전용 동기 조회 | 대리점 신용등급 및 블랙리스트 실시간 검증 |

```mermaid
flowchart LR
    GW["omni-gateway (8102)<br/>외부 3 라우트 + 내부 차단 3 라우트"] --> FLT["omni-flight (8115)<br/>flt_* 41개 테이블"]
    GW --> PRC["omni-pricing (8116)<br/>prc_* 52개 테이블"]
    GW --> BKG["omni-booking (8117)<br/>bkg_* 51개 테이블 + 5개 실시간 뷰"]
    FLT -- "Outbox: flight.dynamic.changed.v1" --> BKG
    BKG -- "Outbox: booking.quota.usage.v1" --> PRC
    PRC -- "동기 Feign + Outbox 콜백" --> WF["omni-workflow (8103)<br/>PRICING_AGREEMENT / DELETE"]
    BKG -- "동기 Feign (X-Internal-Token)" --> FLT
    BKG -- "동기 Feign (X-Internal-Token)" --> PRC
    BKG -- "동기 Feign: customer-rating" --> CRM["omni-crm (8104)<br/>crm_customer_rating"]
```

클라우드 콘솔 워크스페이스 '앱 카탈로그'에서는 세 서비스가 독립적인 cargo-ops(항공 화물) 비즈니스 도메인 아래 통합되어 현업 사용자가 마이크로서비스 경계를 의식하지 않고 원스톱으로 업무를 처리할 수 있습니다.

![워크스페이스 앱 카탈로그의 항공 화물 3개 서비스 통합 뷰](../images/ko-KR/cargo-workspace-catalog.png)

## 2. 테넌트 격리, Gateway 방어선 및 내부 채널 경계

1. 비즈니스 테이블 접두사별 정밀 TenantLine 적용: 세 서비스는 각각 `flt_*`, `prc_*`, `bkg_*`에만 tenant_id 조건을 주입합니다. sys_mq_message와 sys_tenant_provision_receipt는 명시적으로 테넌트 인터셉션에서 제외해 Outbox 릴레이 mqRelayHandler의 전체 테넌트 스캔과 테넌트 초기화 영수증 전역 조회를 보장합니다.
2. Gateway 외부 개방 및 내부 제로 노출: omni-gateway는 `/api/flight/**`, `/api/pricing/**`, `/api/booking/**` 3개 외부 라우트를 명시하면서 block-internal-flight, block-internal-pricing, block-internal-booking(no://op + HTTP 404)으로 외부의 `/api/internal/**` 접근을 원천 차단합니다. 모든 내부 Feign 호출은 X-Internal-Token을 포함해 서비스 내부에서 검증합니다.
3. 보안 및 감사 기준선: 모든 외부 쓰기 엔드포인트에 @PreAuthorize(총 **114개 세분화 권한**: 초기 66개 + `auth/0054` 운임 고도화 4메뉴 21권한 + `auth/0055` 캐파시티·스페이스 고도화 9메뉴 14권한, 관리 화면 30개 커버, `SUPER_ADMIN`과 `CARGO_CONTROLLER`에 전체 부여, `CARGO_AGENT`에는 미부여)와 @OperLog를 선언하며, XssConfigProvider SPI를 구현해 플랫폼 3계층 XSS 방어에 통합됩니다.

## 3. 14일 스케줄에서 95편 스페이스 풀까지의 비동기 초기화 체인

항공 화물 캐파시티 준비는 XXL-JOB과 Transactional Outbox를 연결해 분산 XA 트랜잭션을 완전히 제거했습니다.

```mermaid
sequenceDiagram
    participant JOB as XXL-JOB<br/>flightScheduleGenerateHandler
    participant FLT as omni-flight (omni_flight)
    participant RELAY as Outbox 릴레이<br/>mqRelayHandler
    participant BKG as omni-booking (omni_booking)

    JOB->>FLT: 매일 00:30 실행(또는 화면에서 수동 실행)
    FLT->>FLT: 7종 기종 템플릿으로 향후 14일 레그 멱등 생성 (126 레그)
    FLT->>FLT: 동일 로컬 TX에서 sys_mq_message 기록<br/>(flight.dynamic.changed.v1)
    RELAY-->>BKG: RocketMQ 비동기 전송(최소 1회 전달)
    BKG->>BKG: bkg_event_inbox 고유 키로 중복 제거
    BKG->>BKG: bkg_preset_sp_switch 결합 후<br/>bkg_flight_quota (95편) + bkg_flight_sp_sale (400 스위치) 초기화
    BKG->>BKG: bkg_flight_init_log에 초기화 감사 이력 기록
```

- 상류 동적 스케줄 화면: flightScheduleGenerateHandler가 기종 최대 페이로드(화물기 B77F 102000 kg / 612 m³, 여객기 벨리 A359는 승객 280명·수하물 4200 kg 자동 공제)를 바탕으로 향후 14일 레그를 롤링 생성하며 화면에서 원클릭 멱등 보충 및 임시 기종 변경도 지원합니다.

![운항 동태 및 시뮬레이션 스케줄 실제 화면: 14일 126개 레그 및 원클릭 생성 진입점](../images/ko-KR/flight-schedule.png)

- 하류 스페이스 풀 및 정책 스위치 화면: omni-booking은 bkg_event_inbox로 멱등 중복 제거 후 스페이스 풀과 판매 정책 스위치를 자동 생성합니다. 긴급 기종 변경이나 프리셋 정책 조정 시 '스페이스 프리셋 및 재구축'에서 편별 또는 공항별로 수동 재구축할 수 있습니다.

![스페이스 프리셋 및 재구축 실제 화면: 자동 초기화 완료된 일별 항공편 스페이스 쿼터 및 개방 정책 표시](../images/ko-KR/booking-space-preset.png)

## 4. 동기 Feign과 비동기 Outbox 선택 원칙

| 연동 시나리오 | 통신 패턴 | 핵심 사유 |
|---|---|---|
| 스케줄 변동 → 스페이스 풀 초기화/갱신 | 비동기 Outbox(flight.dynamic.changed.v1) | 배치 고처리량 작업이므로 부킹 측 일시적 흔들림이 운항 발행에 영향을 주지 않아야 함 |
| 부킹 확정 → 계약 쿼터 사용량 반영 | 비동기 Outbox(booking.quota.usage.v1) | prc_event_inbox로 멱등 소비하여 고동시성 부킹 중 계약 집계 행 락 병목 방지 |
| 부킹 생성 시 증표/요율/컷오프/CRM 신용 검증 | 동기 OpenFeign | 초과 부킹 방지, 금수, 블랙리스트 및 정확한 요율 산정에 직결되어 즉각적인 강한 일관성 필요 |

## 이어서 읽기

- 다음 장: [6. 12단계 직렬 검증 엔진 및 실시간 구간 요율 산정](cargo-validation-and-pricing-engine.kr.md)
- 수송력 및 스페이스 심화: [9. 수송력 SSOT, 항기 SCR-SSIM, 5모드 간트 편성 및 4계층 실시간 가용성 뷰](cargo-capacity-season-scr-and-gantt.kr.md)
- 일상 실습: [항공 화물 튜토리얼 (1): 운항 캐파시티 및 운임 쿼터 준비](usage-cargo-capacity-pricing.kr.md)
- 권위 규약: [항공 화물 부킹 도메인 엔지니어링 사실](../cargo-booking.kr.md)
