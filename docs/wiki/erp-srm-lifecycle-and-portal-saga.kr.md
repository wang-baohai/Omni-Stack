# SRM 공급업체 전체 생명주기, 포털 Saga 및 4계층 아키텍처

제조업과 현대 공급망에서 **SRM(공급업체 관계 관리)은 전체 구매·조달 체인의 초석**입니다. 적격 심사 없이 공급업체가 발주를 받거나, 공급업체가 외부 포털에 가입하면서 내부 구매 담당자의 소유 권한을 변조할 수 있다면, 뒤이은 구매 발주(`omni-procurement`), 입고 적재(`omni-inventory`), 대금 지급(`omni-finance`) 전반에 심각한 부정 위험이 스며들게 됩니다.

이 문서는 **ERP 주제(WIKI-14)** 중 공급업체 거버넌스 도메인의 심층 아키텍처편으로, **L1–L7**에 걸쳐 `omni-srm`(8105)의 생명주기 상태 머신, **포털 입점 서비스 간 Saga**, 평가·리스크 모델, 하위 테이블 데이터 권한 상속 철학을 상세히 분석합니다.

---

## 1. L1–L3 개념 정립, 포털 입점 Saga 흐름 및 설계 트레이드오프

### 1.1 SRM과 구매·자산의 명확한 역할 분담

- **`omni-srm`(8105)의 책임**: 공급업체 마스터와 자격증명/은행 계좌, 초대 기반 입점, 공급업체 셀프 포털(`/supplier-portal`), 온보딩 결재 연동, 성과 평가 템플릿 및 채점, 동적 리스크 스코어링과 블랙리스트 퇴출, 구매 견적 요청에 대한 포털 견적 제출 수렴
- **명시적 경계**: 구매 요청/PO/입고는 `omni-procurement`, 고정자산 대장은 `omni-asset`, 결재 엔진은 `omni-workflow`에 귀속

### 1.2 공급업체 포털 셀프 입점 서비스 간 Saga 비즈니스 흐름

일반 가입 계정은 기본적으로 `USER` 역할만 가지므로 내부 관리 콘솔에 접근할 수 없으며, 초대 검증을 통과하기 전에는 정식 공급업체를 사칭할 수도 없어야 합니다. `omni-srm`과 `omni-auth`는 멱등 Saga로 안전한 권한 승격과 공급업체 등록을 수행합니다.

```mermaid
sequenceDiagram
    autonumber
    actor Buyer as 내부 구매 담당자
    actor Vendor as 외부 공급업체 계정 (USER 역할)
    participant SRM as omni-srm (8105)
    participant Auth as omni-auth (8100)
    participant WF as omni-workflow (8103)

    Buyer->>SRM: 1. 공급업체 초대장 발급 (일회성 inviteToken 반환, DB에는 SHA-256만 저장)
    Vendor->>SRM: 2. inviteToken + 멱등 client requestId + 신용코드로 입점 신청
    SRM->>SRM: 3. 초대장 만료/한도 검증 (version 원자 증가)<br/>active_user_guard로 동일 계정 동시 중복 입점 차단
    SRM->>SRM: 4. srm_supplier 생성 (내부 owner 비워둠!) + srm_supplier_enrollment 생성
    SRM->>Auth: 5. Saga 단계: 내부 API로 해당 계정에 SUPPLIER 역할 부여
    SRM->>SRM: 6. srm_supplier_portal_user 바인딩 생성 (tenant_id + user_id 고유)
    SRM->>WF: 7. supplier-onboarding 온보딩 결재 플로우 기동
    WF-->>SRM: 8. RocketMQ로 workflow.process.completed.v1 회신 (srm_event_inbox 멱등)
    SRM->>SRM: 9. 결재 승인 → 공급업체 APPROVED 전환, 견적 및 발주 참여 가능
```

> [!CAUTION]
> **포털 신원과 내부 소유권 혼합 기록 엄금**: 공급업체 포털 계정 ID는 **반드시** `srm_supplier_portal_user`에만 기록해야 하며, **`srm_supplier.owner_user_id / owner_unit_id`에 기록하는 것은 절대 금지**입니다! 포털을 통해 신규 입점한 공급업체의 내부 담당자는 초기에 비어 있어야 하며, 내부 구매 관리자가 인수하거나 배정한 뒤에만 내부 owner를 부여해 외부 공급업체가 내부 조직 데이터에 월권 접근하는 경로를 원천 봉쇄합니다.

---

## 2. L4 비즈니스 아키텍처: 6대 비즈니스 애그리거트와 생명주기 상태 머신

| 비즈니스 애그리거트 | 핵심 책임 | 주요 비즈니스 규칙 |
|---|---|---|
| **공급업체 마스터(Supplier)** | 온보딩, 분류/등급화, 정지/재개, 블랙리스트/해제, 퇴출 및 담당자 이관 | 통합사회신용코드(`credit_code`) 정규화 후 테넌트 내 고유; 유효 기본 연락처 최대 1건 + 기본 은행 계좌 최대 1건 |
| **성과 평가(Evaluation)** | 평가 템플릿, 평가 차원, 정기 평가서 및 항목별 채점 | 평가서 `owner`는 공급업체에서 상속되며 공급업체 담당자 이관 시 동일 트랜잭션으로 동기화(과거 채점 내용은 미변경) |
| **동적 리스크(Risk)** | 리스크 지표 유형, 채점 기준, 임계값 설정, 지표 입력 및 종합 리스크 평가 | 리스크 설정 테이블은 테넌트 공용 자원이므로 기능 권한으로 통제하며 내부 owner 필터 미적용 |
| **초대 및 포털(Portal)** | 일회성 초대 토큰, 입점 Saga 대장, 포털 계정 바인딩 | 기본 `USER` 역할은 입점 신청만 가능; 포털 프로필 및 평가 조회는 `SUPPLIER` 역할 + 활성 `srm_supplier_portal_user` 바인딩을 동시 충족해야 함 |
| **협업 견적(Quotation)** | `omni-procurement` 견적 초대를 수신하고 포털에서 견적 스냅샷 및 품목 명세 제출 | 견적 요청 대장을 영구 보존하며 금액은 정밀도 손실 방지를 위해 십진수 문자열로 전송 |
| **멱등 인박스(Inbox)** | Workflow 결재 완료 및 구매 협업 이벤트 수신 | `srm_event_inbox`가 이벤트 고유 키로 중복 제거 |

---

## 3. L5 애플리케이션 아키텍처: 서비스 간 협업 토폴로지 및 Flowable 무도입 원칙

```mermaid
flowchart TB
    UI["omni-frontend<br/>내부 SRM 메뉴 + /supplier-portal"] --> GW["omni-gateway :8102"]
    GW -->|"/api/srm/**"| SRM["omni-srm :8105<br/>관리 포트 19905 · 실행기 9905"]
    SRM -->|"OpenFeign + X-Internal-Token"| Auth["omni-auth :8100<br/>SUPPLIER 역할 부여 / DataScope"]
    SRM -->|"내부 supplier-onboarding 기동"| WF["omni-workflow :8103"]
    PROC["omni-procurement :8106"] <-->|"공급업체 검증 / 견적 협업"| SRM
    ASSET["omni-asset :8107"] -->|"APPROVED 공급업체 후보 조회"| SRM
    SRM --> DB[("omni_srm MySQL")]
    WF -->|"workflow.process.completed.v1"| MQ["RocketMQ"] --> SRM
```

- `omni-srm`은 `omni-common-workflow` 도입을 엄격히 금지하며 결재 런타임은 전적으로 `omni-workflow`에 위임합니다.
- `omni-procurement`, `omni-asset`과는 모두 내부 통제 HTTP + Outbox/Inbox 비동기 이벤트로 협업하며 DB 간 외래 키를 두지 않습니다.

---

## 4. L6 데이터 아키텍처: 18개 핵심 테이블 ER 모델과 고유성 제약 가드

```mermaid
erDiagram
    srm_supplier ||--o{ srm_supplier_contact : "contacts"
    srm_supplier ||--o{ srm_supplier_qualification : "qualifications"
    srm_supplier ||--o{ srm_supplier_bank_account : "bank_accounts"
    srm_supplier ||--o{ srm_evaluation : "evaluated_by"
    srm_supplier ||--o{ srm_risk_indicator : "tracks_indicators"
    srm_supplier ||--o{ srm_risk_assessment : "assesses_risk"
    srm_supplier ||--o{ srm_supplier_enrollment : "enrolled_via"
    srm_supplier ||--o{ srm_supplier_portal_user : "bound_portal_user"
    srm_supplier ||--o{ srm_quotation : "submits_quotes"
    srm_evaluation_template ||--o{ srm_evaluation_dimension : "dimensions"
    srm_evaluation_template ||--o{ srm_evaluation : "uses_template"
    srm_evaluation ||--o{ srm_evaluation_item : "scores"
    srm_quotation ||--o{ srm_quotation_line : "quote_lines"

    srm_supplier {
        bigint id PK
        bigint tenant_id
        varchar supplier_no UK
        varchar credit_code UK "normalized_unique_in_tenant"
        varchar status "DRAFT/PENDING/APPROVED/SUSPENDED/BLACKLISTED/ELIMINATED"
        bigint owner_user_id "internal_only_nullable_for_portal"
        bigint owner_unit_id
        int version
    }
    srm_supplier_invite {
        bigint id PK
        bigint tenant_id
        varchar token_sha256 UK "never_store_raw_token"
        int used_count
        int max_uses
        int version "atomic_usage_increment"
    }
    srm_supplier_portal_user {
        bigint id PK
        bigint tenant_id UK
        bigint user_id UK
        bigint supplier_id FK
        tinyint status
    }
```

### 정교한 데이터베이스 가드 설계
1. **유일한 기본 연락처 및 기본 은행 계좌**: `tenant_id + primary_supplier_guard` 생성 열 고유 인덱스를 활용해 취약한 메모리 락에 의존하지 않고 DB 계층에서 공급업체당 기본 연락처 1건, 기본 은행 계좌 1건 상한을 보장합니다.
2. **초대 토큰 평문 무저장**: 원시 `inviteToken`은 생성 응답 시 단 1회만 반환하고 DB에는 `SHA-256` 다이제스트만 저장하며, 소진 시 `version` 조건부 업데이트로 사용 횟수를 원자적으로 증가시킵니다.
3. **단일 계정 활성 입점 가드**: `srm_supplier_enrollment`는 `(tenant_id, request_id)` 멱등성과 함께 `active_user_guard`로 동일 사용자가 미완료 입점 신청을 동시에 여러 건 제출하는 것을 차단합니다.

---

## 5. L7 기술 아키텍처: 하위 테이블 DataScope 상속과 중첩 컨텍스트 복원

### 5.1 왜 하위 테이블에 `owner_user_id`를 무작정 추가하면 안 되는가?

SRM에는 **단 두 개의 인가 루트**만 존재합니다. `srm_supplier`와 `srm_evaluation`만 `owner_user_id / owner_unit_id`를 보유하며, 연락처, 자격증명, 은행 계좌, 리스크 지표, 견적 헤더는 모두 `EXISTS (SELECT 1 FROM srm_supplier ...)`를 통해 부모 테이블의 가시 범위를 상속합니다. 평가 항목은 `srm_evaluation`을 통해, 견적 명세는 `srm_quotation → srm_supplier` 2단계 경로를 통해 상속합니다.

이를 통해 '공급업체 담당자를 이관할 때마다 8개 하위 테이블의 owner 컬럼을 일제히 갱신해야 하는' 심각한 쓰기 증폭과 데이터 불일치를 원천 차단합니다.

### 5.2 인터셉터 체인과 중첩 컨텍스트 보호

- **인터셉터 고정 순서**: `TenantLine(srm_*만) → DataPermission → OptimisticLock → Pagination`, 그리고 `sys_mq_message`는 명시적 제외합니다.
- **중첩 컨텍스트 안전 복원**: 내부 로직이 일시적으로 포털 컨텍스트나 특정 권한 도메인으로 전환할 때 `SrmPermissionScopeExecutor`와 `SrmPortalScope`가 `finally`에서 이전 범위를 정확히 복원하고, 최외곽 필터와 애스펙트가 최종 `clear()`를 수행해 스레드 풀 재사용 시 잔류 오염을 제로로 유지합니다.

---

## 함께 읽기

- [SRM 및 공급업체 포털 사용 튜토리얼](./usage-srm.kr.md)
- [구매 전체 흐름 아키텍처와 결재 경계](./erp-procurement-p2p-boundaries.kr.md)
- [결재 워크플로 4계층 아키텍처와 데이터 모델](./workflow-architecture-and-data.kr.md)
- [SRM 엔지니어링 팩트 문서](../srm.md)
