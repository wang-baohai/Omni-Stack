# CRM 영업 파이프라인, 6계층 보안 방어선 및 4계층 아키텍처

대기업 디지털 아키텍처에서 CRM(고객 관계 관리)은 '리드에서 수금까지(L2C / O2C)' 전체 가치 사슬의 최전선에 위치합니다. 영업 리드, 고객 프로필, 영업 기회 금액에 대해 사전 영업 단계부터 소유권 경계, 권한 격리, 단계 감사가 확보되지 않으면, 뒤이어 연결되는 판매 주문(`omni-sales`), 신용 통제(`omni-finance`), 화물 대리점 등급 관리(`omni-booking`)가 신뢰할 수 있는 원천 데이터를 잃게 됩니다.

이 문서는 **ERP 주제(WIKI-14)** 중 고객 관계 도메인의 심층 아키텍처편으로, **L1 개념과 경계 → L2 비즈니스 흐름 → L3 설계 원칙 → L4 비즈니스 아키텍처 → L5 애플리케이션 아키텍처 → L6 데이터 아키텍처 → L7 기술 아키텍처**에 따라 `omni-crm`(8104)의 설계 청사진과 6계층 심층 보안 방어선을 완전히 해부합니다.

---

## 1. L1–L3 개념 정립, 엔드투엔드 비즈니스 흐름 및 설계 경계

### 1.1 왜 CRM은 '사전 영업부터 수주 확정'까지만 담당하고 계약·주문·청구는 다루지 않는가?

Omni-Stack은 **사전 영업 퍼널(CRM)**과 **이행 및 정산(Sales / Finance)**을 의도적으로 분리합니다.
- **`omni-crm`(8104)의 책임**: 리드 수집 및 중복 검사 → 영업 활동 팔로업 → 리드 전환 → 고객/담당자 360 프로필 → 영업 기회 단계 전진 → 수주 성공/실패 마감, 그리고 항공 화물 도메인을 위한 대리점 등급 평가 지원
- **명시적 비담당 범위**: 판매 주문, 출고 배송, 3-Way 매칭, 세금계산서 발행, 수금 반제(각각 `omni-sales`와 `omni-finance`에 귀속)

이러한 경계 덕분에 'CRM 테이블 안에 반쪽짜리 ERP 주문 시스템이 기생하는' 비대화를 방지하고, CRM이 영업 파이프라인 변화에 기민하게 진화할 수 있습니다.

### 1.2 엔드투엔드 비즈니스 흐름: 리드 전환의 원자적 폐루프

```mermaid
flowchart LR
    L["1. 리드 등록 (crm_lead)<br/>tenant_config 중복 정책 검사"] --> A["2. 영업 활동 기록 (crm_activity)<br/>Lead/Customer/Opp 다형성 연결"]
    A --> C["3. 리드 전환 (crm_lead_conversion)<br/>단일 트랜잭션 멱등 고객+담당자+선택적 기회 생성"]
    C --> Cust["4. 고객 360 프로필<br/>crm_customer + crm_contact"]
    C --> Opp["5. 영업 기회 추진 (crm_opportunity)<br/>crm_pipeline_stage 단계 전이"]
    Opp --> Hist["6. 불변 단계 이력<br/>crm_opportunity_stage_history"]
    Opp --> Result["7. 수주 성공 / 실패 마감<br/>(하위 거래처 및 영업 도메인 연동)"]
```

---

## 2. L4 비즈니스 아키텍처: 7대 애그리거트 역량과 권한 역할 분담

| 비즈니스 애그리거트 | 핵심 비즈니스 역량 | 적용 직무 및 권한 통제 |
|---|---|---|
| **리드 관리(Lead)** | 리드 등록, 중복 탐지(`leadDuplicatePolicy`), 공용 풀/담당자 배정, 1회 멱등 전환 | 마케팅/인사이드 세일즈/SDR; 행 수준 `owner_user_id / owner_unit_id` 제약 |
| **고객 및 담당자(Customer)** | 고객 마스터, 다중 연락처, 고객 360 통합 뷰, 화물 대리점 등급 협업 | 영업 대표/핵심 고객 매니저(KAM); 일반 PUT에서 `owner` 직접 수정 금지 |
| **영업 기회 및 파이프라인(Opportunity & Pipeline)** | 다중 영업 파이프라인 구성, 단계별 수주 확률 및 예상 매출 예측, 단계 전진 및 수주/실주 감사 | 영업 관리자/사업 본부장; 파이프라인·단계 설정은 테넌트 공용 자원 |
| **영업 활동(Activity)** | 전화/방문/이메일 일정 계획, 완료 및 취소, `root_type + root_id` 다형성 바인딩 | 쓰기 전 대상 루트 레코드의 존재, 동일 테넌트 여부, 현재 사용자 접근 권한 강제 검증 |
| **소유권 감사(Ownership Audit)** | 담당자 이관 내역을 불변 테이블 `crm_owner_change_log`에 전량 기록 | 퇴사 인수인계 및 영업 중복 충돌 분쟁 방지 |

---

## 3. L5 애플리케이션 아키텍처: 독립 마이크로서비스 경계와 엔진 무침투

```mermaid
flowchart LR
    UI["omni-frontend<br/>views/crm/**"] --> GW["omni-gateway :8102<br/>JWT 서명 검증 + X-Gateway-Assertion"]
    GW -->|"/api/crm/** (StripPrefix 미적용)"| CRM["omni-crm :8104<br/>관리 포트 19904 · 실행기 9904"]
    CRM -->|"OpenFeign + X-Internal-Token"| Auth["omni-auth :8100<br/>사용자/조직/DataScope/XSS 설정"]
    CRM --> DB[("omni_crm MySQL")]
    CRM --> Redis[("Redis DB 0<br/>Auth XSS 캐시 키 공유")]
    CRM --> Outbox["sys_mq_message<br/>(mqRelayHandler 전달)"] --> MQ["RocketMQ"]
    MQ --> Base["omni-base :8101<br/>@OperLog 운영 로그 집계"]
```

- **`omni-common-workflow` 미도입**: Flowable 엔진을 CRM에 절대 내장하지 않으며, CRM은 사전 영업 파이프라인과 내부 상태 전이에 집중합니다.
- **`omni_auth` 크로스 DB 조회 금지**: `userId / unitId` 숫자 ID만 영속화하고, 표시 이름과 조직 범위는 모두 OpenFeign 내부 통제 API를 통해 해석합니다.

---

## 4. L6 데이터 아키텍처: 10개 핵심 비즈니스 테이블 ER 모델과 필드 규범

```mermaid
erDiagram
    crm_pipeline ||--o{ crm_pipeline_stage : "defines_stages"
    crm_lead ||--o| crm_lead_conversion : "converted_once_into"
    crm_lead_conversion }o--|| crm_customer : "creates_or_links"
    crm_lead_conversion }o--|| crm_contact : "creates_or_links"
    crm_lead_conversion }o--o| crm_opportunity : "optionally_creates"
    crm_customer ||--o{ crm_contact : "has_contacts"
    crm_customer ||--o{ crm_opportunity : "owns_opportunities"
    crm_opportunity ||--o{ crm_opportunity_stage_history : "logs_stage_changes"
    crm_customer ||--o{ crm_owner_change_log : "audits_owner_transfer"

    crm_lead {
        bigint id PK
        bigint tenant_id
        varchar lead_no UK
        bigint owner_user_id
        bigint owner_unit_id
        int version
        tinyint deleted
    }
    crm_customer {
        bigint id PK
        bigint tenant_id
        varchar customer_no UK
        bigint owner_user_id
        bigint owner_unit_id
        int version
    }
    crm_opportunity {
        bigint id PK
        bigint tenant_id
        varchar opportunity_no UK
        bigint customer_id FK
        bigint stage_id FK
        decimal amount "DECIMAL(18,2)"
        varchar currency_code "ISO 4217"
        bigint owner_user_id
        bigint owner_unit_id
        int version
    }
    crm_activity {
        bigint id PK
        bigint tenant_id
        varchar root_type "LEAD/CUSTOMER/OPPORTUNITY"
        bigint root_id
        bigint owner_user_id
    }
```

### 필드 및 번호 부여 필수 제약
- **번호 생성**: `lead_no / customer_no / opportunity_no`는 DB 자동 증가/Snowflake ID 기반으로 생성되어 테넌트 내 유일성을 보장하며, `SELECT MAX(id) + 1` 방식은 엄금합니다.
- **금액과 시각**: 금액은 `DECIMAL(18,2)` / `BigDecimal` 고정, 통화는 ISO 4217 3자리 코드를 사용하며, 시각 포맷은 `yyyy-MM-dd HH:mm:ss`로 통일합니다.
- **일반 PUT을 통한 핵심 상태 변조 금지**: 일반 수정 API는 `owner_user_id`, `status`, `stage_id` 직접 변경을 무시하거나 거부하며, 반드시 전용 담당자 이관, 리드 전환, 단계 전진 커맨드 엔드포인트를 거쳐야 합니다.

---

## 5. L7 기술 아키텍처: 6계층 심층 보안 방어선과 실패 닫힘(Fail-Closed)

CRM은 멀티테넌트 + 행 수준 데이터 권한(DataScope)의 표준 레퍼런스 구현체로, 모든 요청은 우회 불가능한 6단계 보안 관문을 통과해야 합니다.

```text
1. Gateway RS256 JWT 검증 + 외부 헤더 제거 + X-Gateway-Assertion 서명
2. omni-common-service: GatewayPreAuthenticationFilter + ServiceIdentityFilter
3. Controller: @PreAuthorize("crm:xxx:action") 기능 권한 검증
4. Aspect: @ServiceDataScope(permissionCode)가 Auth를 호출해 현재 작업의 유효 범위 실시간 해석
5. MyBatis-Plus 인터셉터 체인: TenantLine(crm_*만) → DataPermission(owner_*) → OptimisticLock → Pagination
6. Service 쓰기 방어선: CrmRecordAccessGuard의 명시적 행 수준 쓰기 소유권 검증 + 낙관적 락 version
```

### 실패 닫힘 철칙(절대 폴백 허용 금지)
- 유효한 테넌트 컨텍스트 누락 → 즉시 `401` 반환
- 유효한 DataScope 누락 → SQL에 `1 = 0`(`id = -1`, 가시 레코드 0건) 자동 주입
- `omni-auth` 장애/비가용 → 즉시 `503` 반환, **필터 없는 전체 테이블 조회로 폴백 엄금**
- 외부 요청 경로에서 `selectById / updateById / deleteById` 직접 호출 금지, 그리고 Outbox 릴레이의 정상 스캔을 위해 `sys_mq_message`는 두 계층 권한 인터셉트에서 명시적 제외

---

## 함께 읽기

- [CRM 영업 파이프라인 사용 튜토리얼](./usage-crm.kr.md)
- [멀티테넌트와 데이터 격리 4계층 아키텍처](./tenancy-architecture-and-data.kr.md)
- [ERP 전체 지도와 7개 서비스 업무·재무 폐루프](./erp-architecture-panorama.kr.md)
- [CRM 엔지니어링 팩트 문서](../crm.md)
