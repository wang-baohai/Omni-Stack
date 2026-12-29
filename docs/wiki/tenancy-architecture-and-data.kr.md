# 7. 멀티테넌트와 데이터 격리 4계층 아키텍처 및 17개 DB 격리 매트릭스

앞선 6편에서는 일상적인 '공유 빌딩과 출입 통제' 비유부터 MyBatis-Plus 인터셉터 소스 코드, 게이트웨이 서명 어설션, 행 수준 데이터 범위, 백그라운드 비동기 컨텍스트까지 살펴보았습니다. 이 문서는 **멀티테넌트와 데이터 격리 주제(WIKI-06)**의 종합 아키텍처 레퍼런스로, 플랫폼 전체를 **L4 비즈니스 아키텍처 → L5 애플리케이션 아키텍처 → L6 데이터 아키텍처 → L7 기술 아키텍처**로 정리하고, 전체 스택 **18개 상주 서비스 / 17개 비즈니스 데이터베이스**의 실제 격리 정책 매트릭스와 신규 테넌트 프로비저닝 오케스트레이션을 보완합니다.

---

## 1. L2 엔드투엔드 비즈니스 흐름: 신규 테넌트 개통부터 최초 격리 쓰기까지

많은 팀이 '멀티테넌트'를 단순히 '테이블에 `tenant_id` 컬럼 하나 추가하는 것'으로 오해합니다. 하지만 실제 SaaS 및 그룹사 배포 환경에서 신규 기업이 가입 개통되어 첫 비즈니스 전표를 저장하기까지는 **개통 오케스트레이션 → 로그인 테넌트 선택 → 게이트웨이 어설션 서명 → 인터셉터 자동 조립 → 서비스 간 이벤트 명시적 전달**이라는 5단계 폐루프를 반드시 거쳐야 합니다.

```mermaid
sequenceDiagram
    autonumber
    actor Admin as 플랫폼 최고 관리자
    participant Auth as omni-auth (8100)
    participant Outbox as sys_mq_message / RocketMQ
    participant Domain as 구독 모듈 (Base/Workflow/CRM/SRM/Procurement)
    participant GW as omni-gateway (8102)
    participant Biz as 비즈니스 도메인 서비스 (8104~8117)

    Admin->>Auth: POST 신규 테넌트 생성 (템플릿 테넌트 지정)
    Auth->>Auth: PROVISIONING 전환, 역할/sys_permission/기본 관리자 복제
    Auth->>Outbox: 동일 트랜잭션으로 tenant.provision-requested.v1 기록
    Outbox-->>Domain: 초기화 이벤트 비동기 전달
    Domain->>Domain: 기본 설정 및 라우팅 멱등 초기화, 결과 영수증 작성
    Domain->>Outbox: tenant.provision-result.v1 발행
    Auth->>Auth: 모든 필수 영수증 검증 (sys_tenant_provision_receipt) → ACTIVE 전환
    Note over Auth: ACTIVE 미도달(PROVISIONING/FAILED) 신규 테넌트 로그인은 즉시 409 반환
    Admin->>GW: 테넌트 관리자 로그인으로 tenant_id 포함 JWT 발급
    GW->>GW: 서명 검증+블랙리스트 조회, 클라이언트 외부 헤더 제거, X-Gateway-Assertion 서명
    GW->>Biz: X-Tenant-Id + X-Gateway-Assertion 전달
    Biz->>Biz: GatewayPreAuthenticationFilter → ServiceIdentityFilter → TenantLine + DataPermission
    Biz-->>GW: 현재 테넌트 및 행 수준 범위 레코드만 반환, finally에서 ThreadLocal 정리
```

> [!IMPORTANT]
> **7대 ERP 비즈니스 모듈의 신규 테넌트 초기 개시 경계**: `scaffold/catalog/modules.yaml`에 따르면 `auth / base / workflow / crm / srm / procurement`는 `tenant.provision-requested.v1`을 통해 비동기 초기화를 자동 완료합니다. 반면 `master / inventory / finance / sales / manufacturing / project / hr`는 명시적으로 `none`(비즈니스 시드 자동 주입 안 함)으로 선언되어 있으므로, 신규 테넌트가 `ACTIVE` 상태에 진입한 뒤 테넌트 관리자가 '마스터 데이터 법인 → 회계 계정과목/원장 → 창고/품목 → 결재 라우팅'의 공식 개시 순서에 따라 비즈니스 기준선을 직접 구성해야 합니다.

---

## 2. L4 비즈니스 아키텍처: 4중 테넌트 및 데이터 권한 방어선

멀티테넌트 격리는 단일 스위치가 아니라 단계적으로 범위를 좁히는 4중 비즈니스 방어선입니다.

| 방어선 계층 | 비즈니스 의미 | 차단 대상 | 대표 장애 위험 |
|---|---|---|---|
| **방어선 1: 테넌트 개통 게이트** | `provisioning_status = 'ACTIVE'`인 테넌트만 로그인 및 토큰 발급 허용 | 초기화 미완료 또는 실패 상태의 테넌트 | 반쯤 초기화된 테넌트에 오염된 비즈니스 데이터가 조기 유입됨 |
| **방어선 2: 기업 경계 격리(Tenant)** | A 기업과 B 기업의 데이터는 절대 상호 조회 불가 | `TenantLineInnerInterceptor` 또는 명시적 `WHERE tenant_id = ?` | 테넌트 컨텍스트 누락 시 기본값 폴백 또는 `tenant_id` 누락으로 타 테넌트 데이터 노출 |
| **방어선 3: 조직 및 개인 행 수준 범위(DataScope)** | 동일 기업 내에서 `SELF / DEPT / DEPT_AND_BELOW / CUSTOM / TENANT / ALL` 기준으로 가시 행 제어 | `ServiceDataScopeAspect` + 도메인 `DataPermissionHandler` | 영업 사원이 타 부서 대형 고객을 열람하거나, 권한 간 넓은 역할 범위가 혼용됨 |
| **방어선 4: 비즈니스 소유권 및 직무 분리(Ownership & SoD)** | 본인 대기 결재, 내 자산, 개인 작업 및 결재 기피 규칙 | `verifyOwnership()` / `current_user_id` / SoD 기안자 기피 | 같은 부서 동료가 타인 초안을 오조작하거나 본인이 상신한 전표를 스스로 승인함 |

---

## 3. L5 애플리케이션 아키텍처: 서비스 간 테넌트 컨텍스트 전파 토폴로지

진입 경로(브라우저 요청, 내부 Feign 호출, MQ 소비자, XXL-JOB 실행기)마다 테넌트 컨텍스트를 수립하는 컴포넌트 경로가 완전히 다르므로 엄격히 구분해야 합니다.

```mermaid
flowchart TB
    subgraph Entry["4가지 진입 채널"]
        E1["브라우저 / SPA 요청<br/>Bearer JWT"]
        E2["마이크로서비스 내부 호출<br/>X-Internal-Token + X-Tenant-Id"]
        E3["RocketMQ 소비자<br/>Event Payload 명시적 tenantId"]
        E4["XXL-JOB 실행기<br/>UserJobMessage.tenantId / 전체 테넌트 스캔"]
    end

    subgraph GW["게이트웨이 위변조 방지 계층 (omni-gateway)"]
        G1["AuthFilter (order=-100)<br/>외부 헤더 제거 + JWT 서명 검증 + HMAC 어설션 서명"]
        G2["TenantHeaderValidationFilter (order=100)<br/>/api/** 의 X-Tenant-Id 누락 차단 → HTTP 400"]
    end

    subgraph Svc["도메인 서비스 보안 및 영속성 체인 (omni-common-service)"]
        S1["GatewayPreAuthenticationFilter<br/>X-Gateway-Assertion 검증 (±300s)"]
        S2["ServiceIdentityFilter<br/>ServiceIdentityContext 바인딩 (finally 정리)"]
        S3["@ServiceDataScope 애스펙트<br/>permissionCode 기준으로 omni-auth에서 실제 범위 해석"]
        S4["MyBatis-Plus 인터셉터 체인<br/>TenantLine → DataPermission → OptimisticLock → Pagination"]
    end

    E1 --> G1 --> G2 --> S1 --> S2 --> S3 --> S4
    E2 --> S2
    E3 -->|"명시적 인자 전달 또는 이벤트 테넌트 기반 컨텍스트 수립"| S4
    E4 -->|"시스템 작업 크로스 테넌트 스캔 / 개인 작업 소유권 검증"| S4
```

### 핵심 아키텍처 차이 (일괄 일반화 금지)

1. **`omni-common-service`를 도입한 14개 도메인 서비스**: `GatewayPreAuthenticationFilter` → `ServiceIdentityFilter` → `ServicePersistenceAutoConfiguration` 인터셉터 체인을 공통 사용하며, 유효한 `ServiceIdentityContext`가 없으면 즉시 실패 닫힘(Fail-Closed) 처리합니다.
2. **`omni-auth`(8100)**: 범용 `TenantLine` 플러그인을 장착하지 않으며, 로그인 및 핵심 쿼리는 명시적 `WHERE tenant_id = #{tenantId}` SQL로 제약하고 자체 `DataPermissionHandler`와 `sys_tenant_provision_receipt` 오케스트레이션 테이블을 관리합니다.
3. **`omni-base`(8101)**: 사전, 운영 로그, MQ 조회, 개인 작업 모두 명시적 `tenantId` 파라미터 또는 요청 헤더로 필터링합니다. `MyJobController`는 `@PreAuthorize` 대신 행 단위 `verifyOwnership()`으로 `createBy == currentUser`를 검증합니다.
4. **`omni-workflow`(8103)**: 독립적으로 `Tenant → Optimistic → Pagination` 체인을 구성해 `wf_*` 비즈니스 테이블만 인터셉트합니다. Flowable 기본 `ACT_*` 테이블은 엔진 내장 테넌트 필드를 사용하며, 원시 JDBC `SELECT ... FOR UPDATE` 배포 락은 비즈니스 계층이 명시적으로 테넌트 검증을 포함해야 합니다.
5. **`omni-gateway`(8102)**: WebFlux + `omni-common-redis-reactive` 기반이며 비즈니스 DB에 직접 연결하지 않습니다. JWT 검증, 리액티브 블랙리스트 조회, 클라이언트 위조 헤더 제거, HMAC 어설션 서명만 담당합니다.

---

## 4. L6 데이터 아키텍처: 전체 스택 18개 서비스 / 17개 비즈니스 DB 격리 정책 매트릭스 및 ER 모델

### 4.1 18개 상주 서비스 테넌트 및 DataScope 권위 매트릭스

아래 표는 저장소 실제 설정(`application.yml`, `TenantTablePolicy`, 각 도메인 `DataPermissionHandler`)과 일치합니다.

| 서비스 | 비즈니스 DB | `TenantLine` 상태 및 인터셉트 접두사 | 명시적 제외 테이블(TenantLine 미적용) | `data-scope` 및 행 수준 필터 매핑 |
|---|---|---|---|---|
| `omni-auth` | `omni_auth` | 명시적 SQL `tenant_id`(전역 플러그인 없음) | `sys_tenant`, `oauth2_registered_client`(전역 카탈로그) | 자체 핸들러; 온라인 사용자는 Redis + DB 결합해 테넌트 및 조직 대조 |
| `omni-base` | `omni_base` | 명시적 `tenantId` 파라미터/요청 헤더 필터 | `sys_user_job_type`(공유 유형 카탈로그), `sys_mq_message` | 개인 작업 행 단위 `verifyOwnership()`; 로그 및 MQ는 테넌트 필터 강제 |
| `omni-gateway` | 비즈니스 DB 없음 | JWT + `TenantHeaderValidationFilter`만 수행 | — | DB 없음; 외부 신원 헤더 제거 후 `X-Gateway-Assertion` 서명 |
| `omni-workflow` | `omni_workflow` | 독립 인터셉터, `wf_*`만 인터셉트 | `ACT_*`(Flowable 엔진 테이블), `sys_mq_message` | 테넌트 + 기안자/현재 처리자(assignee) 정밀 필터 |
| `omni-crm` | `omni_crm` | `enabled=true`, `crm_*`만 인터셉트 | `sys_mq_message` | `enabled=true`; `owner_user_id` / `owner_unit_id` |
| `omni-srm` | `omni_srm` | `enabled=true`, `srm_*`만 인터셉트 | `sys_mq_message` | `enabled=true`; 공급업체/평가 헤더 `owner_*`, 하위 테이블은 헤더 상속; 포털은 내부 owner 기록 엄금 |
| `omni-procurement` | `omni_procurement` | `enabled=true`, `proc_*`만 인터셉트 | `sys_mq_message` | `enabled=true`; 구매 요청은 `requester_*`, RFQ/PO/GR은 `owner_*`, 명세 상속; 자재/분류는 테넌트 공유 |
| `omni-asset` | `omni_asset` | `enabled=true`, `ast_*`만 인터셉트 | `sys_mq_message` | `enabled=true`; 관리 뷰 `owner_*`; 내 자산은 `current_user_id` 고정; 이관/처분/실사는 `ast_asset` 상속 |
| `omni-master` | `omni_master` | `enabled=true`, `md_*`만 인터셉트 | `sys_mq_message` | `enabled=true`; `MasterDataPermissionHandler`가 인가 법인과 행 범위 기준으로 거래처 법인 바인딩 및 변경 요청 필터 |
| `omni-inventory` | `omni_inventory` | `enabled=true`, `inv_*`만 인터셉트 | `sys_mq_message` | `enabled=false`; 기능 권한, 창고/법인 경계, 전표 상태 머신으로 통제 |
| `omni-finance` | `omni_finance` | `enabled=true`, `fin_*`만 인터셉트 | `sys_mq_message` | `enabled=true`; `FinanceDataPermissionHandler`가 신용 통제·정산 매개변수 6개 테이블을 인가 법인 기준으로 필터(공유 풀 `*` 포함) |
| `omni-sales` | `omni_sales` | `enabled=true`, `sales_*`만 인터셉트 | `sys_mq_message` | `enabled=false`; 기능 권한, 법인 경계 및 영업 4중 방어선으로 통제 |
| `omni-manufacturing` | `omni_manufacturing` | `enabled=true`, `manufacturing_*`만 인터셉트 | `sys_mq_message` | `enabled=false`; 기능 권한, 공장/법인 및 작업 지시 상태로 통제 |
| `omni-project` | `omni_project` | `enabled=true`, `prj_*`만 인터셉트 | `sys_mq_message` | `enabled=true`; 프로젝트 멤버 테이블 결합해 가시 프로젝트/작업 필터; 서비스 간 수익성은 HMAC 서명 `ProjectProfitDelegation` 전달 |
| `omni-hr` | `omni_hr` | `enabled=true`, `hr_*`만 인터셉트 | `sys_mq_message` | `enabled=true`; `@HrAnyDataScope` 다중 권한 합집합; 급여 3개 테이블은 `ALL/TENANT` 제한; 비 HR 역할은 본인 및 직속 부하로 축소 |
| `omni-flight` | `omni_flight` | `enabled=true`, `flt_*`만 인터셉트 | `sys_mq_message` | `enabled=false`; 항공편/공항/기종은 항공사 테넌트 공통 운항 기반이므로 기능 권한으로 통제 |
| `omni-pricing` | `omni_pricing` | `enabled=true`, `prc_*`만 인터셉트 | `sys_mq_message` | `enabled=false`; 운임/계약/쿼터/AWB 번호대는 기능 권한 + 대리점 코드 경계로 통제 |
| `omni-booking` | `omni_booking` | `enabled=true`, `bkg_*`만 인터셉트 | `sys_mq_message` | `enabled=true`; 내부 직원 조직/담당자 범위 및 대리점 포털 `agent_code` 강제 격리 지원 |

### 4.2 테넌트, 조직 트리 및 행 수준 데이터 권한 핵심 데이터 모델(ER)

```mermaid
erDiagram
    sys_tenant ||--o{ sys_tenant_provision_receipt : "tracks_init_by"
    sys_tenant ||--o{ sys_org_unit : "owns_org_tree"
    sys_tenant ||--o{ sys_user : "owns_accounts"
    sys_tenant ||--o{ sys_role : "defines_roles"
    sys_tenant ||--o{ sys_permission : "clones_perm_tree"
    sys_user ||--o{ sys_user_role : "assigned"
    sys_role ||--o{ sys_user_role : "granted_to"
    sys_role ||--o{ sys_role_permission : "grants"
    sys_role ||--o{ sys_role_data_scope_unit : "custom_scope_units"
    sys_user ||--o{ sys_user_role_scope : "workflow_org_binding"

    sys_tenant {
        bigint id PK
        varchar tenant_code UK
        varchar provisioning_status "PROVISIONING/ACTIVE/FAILED"
    }
    sys_tenant_provision_receipt {
        bigint id PK
        bigint tenant_id FK
        varchar module_code
        varchar status "SUCCESS/FAILED"
    }
    sys_org_unit {
        bigint id PK
        bigint tenant_id FK
        bigint parent_id
        varchar org_path "hierarchy_prefix"
        tinyint status
    }
    sys_role {
        bigint id PK
        bigint tenant_id FK
        varchar role_code
        varchar data_scope "SELF/DEPT/DEPT_AND_BELOW/CUSTOM/TENANT/ALL"
    }
    sys_role_data_scope_unit {
        bigint role_id FK
        bigint unit_id FK
    }
```

### 4.3 멀티테넌트 캐시 키 및 비 DB 격리 계약

| 저장소 및 시나리오 | 키 이름 / 격리 계약 | 무효화 및 원본 대조 규칙 |
|---|---|---|
| 사전 옵션 캐시 | `dict:type:{tenantId}:{typeCode}` | 사전 등록/수정/삭제 즉시 `tenantId + typeCode` 단위 무효화; 프론트엔드 `useDictOptions`에도 테넌트 차원 포함 |
| XSS 방어 스위치 및 규칙 | `xss:enabled:{tenantId}`, `xss:rules:{tenantId}` | `XssConfigServiceImpl` 쓰기 작업 시 두 키를 강제 능동 삭제, TTL 자연 만료 의존 엄금 |
| JWT 토큰 블랙리스트 | `jti`(전역 고유 토큰 ID) 기준 저장 | 로그아웃 또는 강제 퇴출 시 즉시 기록, 잔여 TTL을 토큰 만료 시간에 맞춤 |
| 온라인 사용자 상태 | `online:{userId}`(값 `username\|jti`) | 조회 및 강제 퇴출 시 반드시 사용자 테이블을 원본 대조해 테넌트 소속과 조직 범위 검증 |
| Transactional Outbox | `sys_mq_message.tenant_id` 명시 필드 | `ReliableMessageRelay.send(binding, payload, tenantId)` 명시적 인자 강제; 릴레이는 전체 테넌트 스캔, 관리 조회는 `tenantId` 엄격 필터 |

---

## 5. L7 기술 아키텍처: 인터셉터 순서, 스레드 정리 및 빈출 함정 가드

### 5.1 MyBatis-Plus 인터셉터 필수 등록 순서

데이터 권한을 활성화한 모든 Servlet 서비스에서 `MybatisPlusInterceptor` 내부 순서는 반드시 다음을 준수해야 합니다.

```text
1. TenantLineInnerInterceptor       (먼저 tenant_id = ? 조건 추가)
2. DataPermissionInterceptor        (다음으로 owner_user_id / owner_unit_id / 인가 법인 조건 추가)
3. OptimisticLockerInnerInterceptor (쓰기 작업 시 version 검증)
4. PaginationInnerInterceptor       (마지막으로 COUNT 집계 및 LIMIT 재작성)
```

`PaginationInnerInterceptor`가 `DataPermissionInterceptor`보다 먼저 등록되면 페이지네이션 `COUNT(*)`에서 행 수준 필터 조건이 누락되어, 화면에 '총 500건'으로 표시되지만 실제 페이지에는 3건만 보이거나 테넌트 전체 건수가 유출되는 문제가 발생합니다.

### 5.2 ThreadLocal 메모리 누수 및 스레드 재사용 오염 방지

Servlet 컨테이너(Tomcat/Undertow)와 비동기 스레드 풀은 워커 스레드를 재사용하므로 아래 모든 컨텍스트 홀더는 반드시 `try { set(); proceed(); } finally { clear(); }` 패턴을 강제합니다.
- `ServiceIdentityContext`(현재 신뢰 사용자 및 테넌트)
- `ServiceDataScopeContext`(현재 메서드에서 해석된 `InternalDataScopeDTO`)
- `TenantInfoHolder`(`omni-workflow` 테넌트 컨텍스트)

### 5.3 크로스 테넌트 및 하위 테이블 상속의 4대 코드 레드라인

1. **owner 컬럼이 없는 하위 테이블에 `owner_user_id` 강제 결합 금지**: `srm_supplier_contact`, `proc_po_line`, `ast_transfer_item` 같은 하위 테이블은 반드시 `EXISTS (SELECT 1 FROM parent ...)` 또는 애그리거트 루트 쿼리를 통해 가시성을 상속해야 하며, 편의를 위해 임의로 컬럼을 추가해서는 안 됩니다.
2. **`TenantLine`의 `sys_mq_message` 인터셉트 금지**: 백그라운드 `mqRelayHandler`에는 브라우저 테넌트 컨텍스트가 없으므로, `sys_mq_message`를 인터셉트하면 테넌트 2, 3, 4의 비동기 메시지가 영원히 `PENDING` 상태에 머물게 됩니다.
3. **비동기/예약 작업에서 ThreadLocal 테넌트 암묵적 조회 금지**: 모든 MQ 페이로드와 `UserJobMessage`는 `tenantId`를 명시적으로 직렬화해야 하며, 소비자와 작업 실행기는 `tenantId > 0`을 검증한 뒤 처리해야 합니다.
4. **클라이언트가 보낸 `X-Tenant-Id`를 신뢰 출처로 간주 금지**: 게이트웨이를 우회해 하위 서비스에 직접 접근하려는 모든 시도는 `GatewayPreAuthenticationFilter`의 HMAC 어설션 검증에 의해 차단(401/403 반환)됩니다.

---

## 함께 읽기

- [멀티테넌트 입문과 격리](./tenancy-principles.kr.md)
- [행 수준 데이터 범위 제어](./tenancy-permissions.kr.md)
- [캐시, MQ 및 작업 테넌트](./tenancy-background.kr.md)
- [통합 인증과 콘솔 4계층 아키텍처](./auth-console-architecture-and-data.kr.md)
