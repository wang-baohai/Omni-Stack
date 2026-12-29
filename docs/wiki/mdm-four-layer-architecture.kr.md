# 5. 마스터 데이터 4계층 아키텍처와 데이터 모델 (비즈니스 / 애플리케이션 / 데이터 / 기술)

앞선 글들에서는 입문, 설계 동기, 권위 경계, 이벤트 수렴을 통해 마스터 데이터 거버넌스의 '이유'를 살펴보았습니다. 이 문서는 아키텍트 관점에서 `omni-master`(8108)와 BP-MDM-2026 통합 거래처·신용 통제 체계를 **비즈니스 아키텍처 → 애플리케이션 아키텍처 → 데이터 아키텍처 → 기술 아키텍처** 4계층 전체 뷰로 전개합니다.

## 1. 비즈니스 아키텍처(L4): 역량 지도와 직교 거버넌스 경계

Omni-Stack은 마스터 데이터 비즈니스 역량을 **4대 핵심 거버넌스 도메인 + 1개의 양보 불가한 재무 신용 통제 경계**로 수렴합니다.

```mermaid
flowchart TB
    subgraph CAP["omni-master 4대 비즈니스 역량 도메인"]
        C1["법인 주체 도메인<br/>당사 법인 / 기준 통화 / INT-* 내부 거래처"]
        C2["표준 품목 SKU 도메인<br/>통합 코드 / 통제 단위 사전 / 환산"]
        C3["통합 거래처 BP 도메인<br/>공통 주체 / 이중 역할 / 법인 뷰 / 6종 하위 리소스 / 그룹 편성"]
        C4["거버넌스 및 수렴 도메인<br/>사전 중복 검사 / 정책 엔진 / 필드 Diff 결재 / 소스 매핑 충돌 검토"]
    end
    subgraph EXT["도메인 간 협업 및 명확한 비귀속 경계"]
        E1["CRM / SRM<br/>각 도메인의 리드/포털/평가 및 행 수준 귀속 유지"]
        E2["omni-finance<br/>신용 통제 자금 풀과 Append-Only 원장 단독 소유"]
        E3["omni-workflow<br/>2단계 온보딩 및 민감 변경 BPMN 결재 수행"]
    end
    C3 --- E1
    C3 --- E2
    C4 --- E3
```

### 거래처 직교 3상태 온보딩 매트릭스

'결재 반려'와 '업무 중지' 또는 '블랙리스트 등재' 상태가 서로 덮어쓰이는 사고를 막기 위해, 시스템은 **직교 3상태**를 독립적으로 모델링합니다.

| 차원 | 상태 열거값 | 비즈니스 의미 | 거래 발주 차단 여부 |
|---|---|---|---|
| `approval_status` | `DRAFT` / `PENDING` / `APPROVED` / `REJECTED` | 온보딩 또는 변경 결재 진행 상태 | `APPROVED`가 아니면 거래 활성화 불가 |
| `business_status` | `ACTIVE` / `SUSPENDED` / `INACTIVE` | 일상 운영 활성화/정지 상태 | `ACTIVE`가 아니면 신규 주문 차단 |
| `blacklisted` | `0`(정상) / `1`(차단) | 독립 리스크 관리 블랙리스트 플래그 | `1`이면 모든 신규 판매/구매 주문 강력 차단 |
| 법인 뷰 `cooperation_status` | `ACTIVE` / `SUSPENDED` / `TERMINATED` | 당사 단일 법인에 대한 협력 상태 | 해당 법인 하위에서만 차단하며 타 법인에 영향 없음 |

## 2. 애플리케이션 아키텍처(L5): Hub-and-Spoke 및 동기/비동기 토폴로지

- **동기 채널(거래 방어선 수호)**: `omni-sales`가 견적을 확정하거나 `omni-procurement`가 구매 발주를 발행하기 전에 내부 OpenFeign으로 `omni-master`를 실시간 호출해 거래처 역할, 법인 바인딩, 블랙리스트 상태를 검증합니다. 동시에 `omni-sales`는 `omni-finance`를 동기 호출해 `sourceActionId` 기준으로 신용 한도를 멱등 동결합니다.
- **비동기 채널(마스터 데이터 수렴)**: `omni-crm`(`crm-domain-event`), `omni-srm`(`srm-domain-event`), `omni-procurement`는 각 DB의 `sys_mq_message` Transactional Outbox를 통해 변경 사항을 발행하고, `omni-master`는 `md_sync_inbox`의 고유 키로 중복을 제거하며 수렴합니다. 마스터 변경은 다시 `master-domain-event`로 하위 캐시와 읽기 전용 플래그에 역방향 브로드캐스트됩니다.
- **프론트엔드 재사용 아키텍처**: `omni-frontend`는 `PartnerCreateWizard`, `PartnerOverviewDrawer`, `PartnerFieldDiffViewer`를 모듈 횡단 공용 컴포넌트로 추출하여 CRM 고객 페이지, SRM 공급업체 페이지, 마스터 데이터 허브가 동일한 거래처 360 경험을 공유하도록 합니다.
- **선택적 조합 및 자율 경계**: 프로젝트가 경량 프리셋(예: `crm` 단독 프리셋)으로 배포되어 `omni-master`가 포함되지 않은 경우, `omni-crm`의 마스터 데이터 클라이언트는 선택적 주입(Optional Injection)을 통해 자동 폴백 자율 모드로 전환되므로 경량 프리셋 기동을 절대 방해하지 않습니다.

## 3. 데이터 아키텍처(L6): SAP BP 3계층 ER 및 생성 열 고유성 가드

```mermaid
erDiagram
    md_legal_entity ||--o| md_partner : "syncs INT-* internal"
    md_partner ||--o{ md_partner_role : "has roles (CUSTOMER/SUPPLIER)"
    md_partner ||--o{ md_partner_legal_entity : "company code view"
    md_legal_entity ||--o{ md_partner_legal_entity : "scopes"
    md_partner ||--o{ md_partner_address : "addresses"
    md_partner ||--o{ md_partner_tax_profile : "tax profiles"
    md_partner ||--o{ md_partner_bank_account : "bank accounts"
    md_partner ||--o{ md_partner_qualification : "qualifications"
    md_partner ||--o{ md_partner_ext_code : "external codes"
    md_partner_group ||--o{ md_partner_group_member : "contains"
    md_partner ||--o{ md_partner_group_member : "joins"
    md_partner ||--o{ md_source_mapping : "maps CRM/SRM IDs"
    md_partner ||--o{ md_partner_change_request : "approval diff"
```

### 핵심 테이블 귀속 및 데이터 불변식

| 테이블명 | 소속 서비스 | 핵심 고유 가드 및 데이터 불변식 |
|---|---|---|
| `md_partner` | `omni-master` | `active_credit_code_guard` 저장 생성 열(`deleted=0`이고 국내 주체인 경우의 대문자·공백 제거 정규화 신용코드만 고유 제약 참여, 소프트 삭제 시 고유 키 미점유); `active_internal_entity_guard`로 내부 거래처 고유성 보장 |
| `md_partner_role` | `omni-master` | `(tenant_id, partner_id, role_code)` 고유; 타 도메인 간 연동 시 자기 역할만 추가/수정 가능하며 타 도메인 역할 삭제 금지 |
| `md_partner_legal_entity` | `omni-master` | `active_ple_guard = partner_id:legal_entity_id:role_code` 고유; `owner_user_id` / `owner_unit_id` 및 `version` 낙관적 락 포함 |
| `md_partner_address` / `tax_profile` / `ext_code` | `omni-master` | 생성 열 가드로 동일 용도 기본 주소 최대 1건, 기본 세무 프로필 최대 1건 보장; 외부 코드는 `ext_system:legal_entity_id:ext_code` 기준 테넌트 내 고유 |
| `md_source_mapping` / `md_sync_inbox` | `omni-master` | `(tenant_id, source_domain, source_type, source_id)` 고유 매핑; `event_id` 고유 인덱스로 MQ 소비의 절대 멱등성 보장 |
| `fin_credit_pool` / `fin_credit_ledger` | `omni-finance` | **신용 통제 자금 풀은 마스터 데이터가 아니라 재무 서비스에 귀속**되어 주문 동결, 청구 FIFO 점유, 마이너스 상계, 수금 해제, 매출채권 전표가 동일 MySQL ACID 로컬 트랜잭션에서 처리되며 `fin_credit_ledger`는 엄격한 Append-Only로 수정 불가 |

## 4. 기술 아키텍처(L7): 보안 격리, 마스킹, 동시성 락 및 거버넌스 방어선

1. **멀티테넌트 및 행 수준 법인 격리**: `omni-master`는 MyBatis-Plus `TenantLine`을 활성화해 모든 `md_*` 테이블을 인터셉트합니다(`sys_mq_message` 제외). 법인 회계 뷰 `md_partner_legal_entity`와 변경 요청서 `md_partner_change_request`에는 `MasterDataPermissionHandler`를 중첩 적용해 인가된 법인과 행 수준 범위 기준으로 필터링하며, 공통 헤더 테이블 `md_partner` / `md_sku`는 테넌트 내 공유 읽기를 유지합니다.
2. **PII 민감 정보 마스킹 가드**: `MasterPiiMasker`가 담당자 휴대전화 번호와 `md_partner_bank_account.account_no`를 일괄 인터셉트합니다. `master:pii:view` 권한을 보유한 계정만 평문 조회를 요청할 수 있으며 감사 추적이 남고, 일반 조회에서는 기본 마스킹 처리됩니다.
3. **Flowable 무침투 결재 오케스트레이션**: `omni-master`는 Flowable 엔진 의존성을 도입하지 않고, 내부 OpenFeign으로 `omni-workflow`의 `partner_onboarding_two_stage` 및 `partner_change_approval` 프로세스를 기동한 뒤 `workflow.process.completed.v1` 이벤트를 소비해 필드 단위 Diff를 원자적으로 반영합니다.
4. **동시성 제어 및 드리프트 방지**: 거래처 및 법인 뷰 갱신에는 `version` 낙관적 락을 적용해 동시 덮어쓰기를 방지합니다. 소스 매핑과 이벤트 인박스는 모두 데이터베이스 고유 인덱스로 재시도 지터를 방어하며, 전체 필드와 서비스 간 계약은 `omni-cli` 품질 게이트로 지속 점검해 드리프트를 방지합니다.

## 함께 읽기

- 권위 아키텍처 의사결정 원문 보기: [도메인 횡단 거래처 및 신용 통제 아키텍처 결정](../design/partner-mdm-architecture.md) · [마스터 데이터 거버넌스 명세](../design/mdm-governance.md)
- 마스터 데이터 엔지니어링 명세 보기: [마스터 데이터(omni-master)](../master.md)
- 실화면 튜토리얼로 돌아가기: [마스터 데이터 및 참조 데이터 거버넌스 튜토리얼](usage-master.kr.md)
