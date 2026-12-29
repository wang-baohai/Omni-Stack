# 고정자산 전체 생명주기, 원자 점유 및 4계층 아키텍처

기업이 수억 원을 들여 도입한 서버, 노트북, 생산 설비가 구매 입고 전표와 Excel 파일에만 머물러 있으면 금세 '누가 수령했는지 추적 불가, 동일 장비에 이관과 폐기 신청이 동시 상신됨, 재무 장부에는 잔존 가치가 남았는데 실물은 사라짐' 같은 자산 블랙홀이 발생합니다.

이 문서는 **ERP 주제(WIKI-14)** 중 자산 관리 도메인의 심층 아키텍처편으로, **L1–L7**에 걸쳐 `omni-asset`(8107)가 **구매 입고 자동 카드 생성(이중 멱등)**, **관리 뷰와 본인 사용 이중 소유권 분리**, **이관/처분 공유 원자 점유를 통한 동시성 충돌 방지**를 어떻게 구현하는지 전면 해부합니다.

---

## 1. L1–L3 개념 정립, 자산 전체 생명주기 및 핵심 설계 철학

### 1.1 자산 1대의 전체 생애 궤적

```mermaid
stateDiagram-v2
    [*] --> IN_STOCK : 구매 합격 입고 카드 생성 / 실물 기초 임포트 / 수동 생성
    IN_STOCK --> PENDING_ACCEPT : 관리자가 사용자에게 배정
    PENDING_ACCEPT --> IN_USE : 사용자가 수령 확인 (current_user_id)
    PENDING_ACCEPT --> IN_STOCK : 배정 철회 / 반려
    IN_USE --> IN_STOCK : 사용자 반납 요청 및 검수 입고
    IN_STOCK --> TRANSFERRING : 이관 결재 상신 (원자 점유 active_operation)
    IN_USE --> TRANSFERRING : 이관 결재 상신 (원자 점유 active_operation)
    TRANSFERRING --> IN_STOCK : 승인 완료 이관 / 또는 반려·취소 시 previous_asset_status 복원
    TRANSFERRING --> IN_USE : 승인 완료(사용자 지정) / 또는 반려·취소 시 previous_asset_status 복원
    IN_STOCK --> DISPOSING : 폐기/처분 결재 상신 (원자 점유 active_operation)
    IN_USE --> DISPOSING : 폐기/처분 결재 상신 (원자 점유 active_operation)
    DISPOSING --> DISPOSED : 승인 완료 처분 (종료 상태)
    DISPOSING --> IN_STOCK : 반려/취소 시 동일 트랜잭션으로 이전 상태 복원 및 점유 해제
    DISPOSING --> IN_USE : 반려/취소 시 동일 트랜잭션으로 이전 상태 복원 및 점유 해제
    DISPOSED --> [*]
```

### 1.2 가장 자주 발생하는 함정이지만 Omni-Stack이 근본 차단한 3대 설계 난제

1. **난제 1: 동일한 구매 입고에 대해 MQ가 두 번 재전달되면 어떻게 되는가?**
   - 해법: **이중 멱등 방어선** — 소비 인박스 `ast_inbox_event`가 `(consumer_name, event_id)`로 동일 이벤트 재전달을 차단하고, 자산 마스터 테이블 `ast_asset`에 `(tenant_id, source_gr_line_id, source_unit_sequence)` 고유 인덱스를 추가로 걸어 이벤트 ID가 바뀌거나 이력 보상이 실행되어도 실물 단위 1대당 최대 1장의 카드만 생성됩니다.
2. **난제 2: 자산을 관리하는 총무 담당자와 자산을 사용하는 직원의 권한 컬럼이 섞이면 어떻게 되는가?**
   - 해법: **관리 소유권과 사용 소유권의 물리적 분리** — `owner_user_id / owner_unit_id`는 관리 대장의 DataScope 필터링에 사용하고, `current_user_id / current_unit_id`는 '내 자산', 수령 확인, 반납 신청 전용으로 고정하여 두 쓰기 권한이 절대 혼용되지 않도록 합니다.
3. **난제 3: 부서장이 이관 결재를 올린 상태에서 총무 담당자가 동시에 같은 장비의 폐기 신청을 누르면 어떻게 되는가?**
   - 해법: **단일 테이블 원자 점유 락(Active Operation Occupancy)** — `ast_asset` 마스터 테이블에 `active_operation_type`, `active_operation_id`, `previous_asset_status`를 두고 모든 이관·처분 상신 전에 점유를 선점하도록 강제해, 동일 시점에 자산 1대당 진행 중인 결재는 최대 1건으로 제한합니다.

---

## 2. L4 비즈니스 아키텍처: 6대 역량 도메인과 서비스 간 장부·실물 연동

| 역량 도메인 | 핵심 책임 | 서비스 간 연동 대상 |
|---|---|---|
| **구매 입고 자동 카드 생성** | 합격 구매 입고 이벤트를 구독해 `qualityStatus=PASS && assetManaged=true` 및 **정확한 양의 정수 수량**일 때만 단위별 카드 분할 등록 | `omni-procurement`(Outbox 이벤트 + 통제된 이력 보상) |
| **자산 대장 및 이력** | 실물 카드(번호 `AST-<id>`), 불변 변경 이력 `ast_asset_history`, 공급업체명 스냅샷 관리 | `omni-srm`(`APPROVED` 공급업체 후보 조회) |
| **배정, 수령 및 반납** | 관리자 배정 → 직원 본인 '내 자산' 수령 확인 → 퇴사/유휴 시 반납 | `omni-auth`(사용자 및 조직 소속 검증) |
| **이관 및 처분 결재** | 부서 간 이관(`asset-transfer`), 폐기/처분(`asset-disposal`) | `omni-workflow`(Flowable 무침투, 멱등 기동 + 회신 소비) |
| **실물 실사 및 재무 연동** | `ast_stocktake` 자산 실사, 부족분 차이 처분, 재무 고정자산 보조부 감가상각 연계를 위한 실물 기초 임포트 | `omni-master`(권위 법인) + `omni-finance`(보조부 감가상각 및 기표) |

---

## 3. L5 애플리케이션 아키텍처: 마이크로서비스 협업 토폴로지(엔진 내장 엄금)

```mermaid
flowchart TB
    UI["omni-frontend<br/>views/asset/** (관리 대장 + 내 자산)"] --> GW["omni-gateway :8102"]
    GW -->|"/api/asset/**"| AST["omni-asset :8107<br/>관리 포트 19907 · 실행기 9907"]

    AST -->|"신원/DataScope"| Auth["omni-auth :8100"]
    AST -->|"APPROVED 공급업체 후보"| SRM["omni-srm :8105"]
    AST -->|"권위 법인 및 관리 범위"| Master["omni-master :8108"]
    AST -->|"asset-transfer / asset-disposal"| WF["omni-workflow :8103"]
    FIN["omni-finance :8110"] -->|"실물 기초 원천 읽기 전용 조회"| AST

    PROC["omni-procurement :8106"] -->|"합격 입고 Outbox 이벤트"| MQ["RocketMQ"]
    WF -->|"workflow.process.completed.v1"| MQ
    MQ -->|"ast_inbox_event 멱등 소비"| AST
    AST --> DB[("omni_asset MySQL")]
```

---

## 4. L6 데이터 아키텍처: 핵심 자산 테이블 ER 모델과 금액 문자열 계약

```mermaid
erDiagram
    ast_asset ||--o{ ast_asset_history : "appends_immutable_history"
    ast_asset ||--o{ ast_transfer : "occupies_via_active_op"
    ast_asset ||--o{ ast_disposal : "occupies_via_active_op"
    ast_stocktake ||--o{ ast_stocktake_item : "counts_assets"
    ast_asset ||--o{ ast_stocktake_item : "referenced_by"

    ast_asset {
        bigint id PK
        bigint tenant_id
        varchar asset_no UK "AST-id unique within tenant"
        bigint owner_user_id "management view DataScope"
        bigint owner_unit_id
        bigint current_user_id "fixed column for my-assets/accept/return"
        bigint current_unit_id
        varchar status "IN_STOCK/PENDING_ACCEPT/IN_USE/TRANSFERRING/DISPOSING/DISPOSED"
        varchar previous_asset_status "lossless restore on cancel/reject"
        varchar active_operation_type "TRANSFER/DISPOSAL/NULL"
        bigint active_operation_id "atomic occupancy order ID"
        bigint source_gr_line_id UK "dual idempotency key with unit_sequence"
        int source_unit_sequence UK
        decimal purchase_amount "DECIMAL(18,2)"
        decimal residual_value "DECIMAL(18,2)"
        int version
    }
    ast_inbox_event {
        bigint id PK
        bigint tenant_id
        varchar consumer_name UK
        varchar event_id UK
        varchar process_status
    }
```

### 데이터 및 전송 4대 필수 계약
1. **통화 필드는 반드시 JSON 십진수 문자열 사용**: `purchaseAmount`, `residualValue` 및 구매 이벤트 원천 단가는 모든 API 요청/응답과 MQ 페이로드에서 **JSON Decimal String**(예: `"12999.00"`)으로 전송하며, JavaScript 배정밀도 부동소수점 손실을 막기 위해 **JSON number 전송을 엄금**합니다.
2. **입고 카드 생성 엄격 기준**: `qualityStatus == "PASS"`이고 `assetManaged == true`이며 `assetQuantity`가 **정확한 양의 정수**(`1.5`나 `0` 거부)일 때만 `1..N`의 `source_unit_sequence`로 분할해 `N`장의 독립 실물 카드를 생성합니다.
3. **통화별 분리 합산**: 자산 개요 취득원가는 통화별로 독립 합산하며, 재무가 확정하지 않은 환율로 암묵적 환산하지 않습니다.
4. **테넌트 인터셉트 화이트리스트**: `TenantLine`은 `ast_*` 테이블만 인터셉트하고 `sys_mq_message`는 제외합니다. 이관, 처분, 실사 하위 레코드는 `ast_asset`을 통해 가시성을 상속합니다.

---

## 5. L7 기술 아키텍처: 원자 점유 상태 복원과 엔진 무침투 가드

### 5.1 원자 점유(Occupancy)와 동일 트랜잭션 복원 메커니즘

이관 또는 처분 상신 시 서비스 계층은 로컬 트랜잭션 안에서 조건부 업데이트를 실행합니다.

```sql
UPDATE ast_asset
SET previous_asset_status = status,
    status = 'TRANSFERRING', -- 또는 'DISPOSING'
    active_operation_type = 'TRANSFER',
    active_operation_id = #{opId},
    version = version + 1
WHERE id = #{assetId}
  AND tenant_id = #{tenantId}
  AND active_operation_type IS NULL
  AND status IN ('IN_STOCK', 'IN_USE')
  AND version = #{version}
```

- 영향받은 행 수가 `0`이면 즉시 동시 결재 충돌 또는 부적절한 상태로 판정하고 비즈니스 충돌 예외를 발생시킵니다.
- `omni-workflow`가 `REJECTED` 또는 기안자 `CANCELLED`를 회신하면, 소비자는 **동일 로컬 트랜잭션** 내에서 신청서를 종료 상태로 전환하고, `ast_asset.status`를 `previous_asset_status`로 정확히 복원하며, `active_operation_type / active_operation_id / previous_asset_status`를 초기화하고 불변 `ast_asset_history`를 기록합니다. 이를 통해 '결재는 반려됐는데 자산은 영원히 이관 중 상태에 갇히는' 교착 현상을 원천 차단합니다.

### 5.2 Flowable 무도입 및 이중 트랙 뷰 격리

- `omni-asset`은 `omni-common-workflow`를 절대 도입하지 않습니다.
- 관리 뷰와 직원 '내 자산'은 두 개의 격리된 조회 경로를 사용합니다. 관리 뷰는 `@ServiceDataScope`로 `owner_user_id / owner_unit_id`를 필터링하는 반면, '내 자산' / 수령 확인 / 반납 신청은 `current_user_id = currentUser`로 강제 고정해 부서 관리자가 직원을 대신해 '장비 수령 완료'를 월권 클릭하는 사고를 차단합니다.

---

## 함께 읽기

- [고정자산 관리 사용 튜토리얼](./usage-asset.kr.md)
- [구매 전체 흐름 아키텍처와 결재 경계](./erp-procurement-p2p-boundaries.kr.md)
- [결재 워크플로 4계층 아키텍처와 데이터 모델](./workflow-architecture-and-data.kr.md)
- [고정자산 엔지니어링 팩트 문서](../asset.md)
