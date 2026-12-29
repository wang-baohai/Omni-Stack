# 구매 전체 흐름(P2P) 아키텍처, 애그리거트 권한 및 서비스 간 경계

구매 실행(Procure-to-Pay, P2P)은 기업 지출이 가장 집중되는 프로세스입니다. 구매 요청이 금액 기준 결재 라우팅을 거치지 않거나, 견적 비교·업체 선정 절차가 빠지거나, 입고와 품질검사를 동일인이 혼자 처리할 수 있다면 기업은 예산 통제 상실, 입찰 담합, 장부·실물 불일치 위험에 노출됩니다.

이 문서는 **ERP 주제(WIKI-14)** 중 구매 실행 도메인의 심층 아키텍처편으로, **L1–L7**에 걸쳐 `omni-procurement`(8106)가 **SRM 공급업체 기반**과 **Workflow 결재 엔진**을 어떻게 연결하고, 하위의 **재고(`omni-inventory`), 자산(`omni-asset`), 재무(`omni-finance`)**로 전표를 깔끔하게 인계하는지 해부합니다.

---

## 1. L1–L3 개념 정립, 엔드투엔드 P2P 흐름 및 책임 경계

### 1.1 구매 전체 흐름 7대 핵심 단계

```mermaid
flowchart LR
    M["1. 자재 및 품목 분류 카탈로그<br/>proc_material / category"] --> REQ["2. 구매 요청<br/>proc_requisition (requester_*)"]
    REQ -->|"품목 분류+금액 라우팅"| WF["3. 결재 워크플로<br/>omni-workflow (8103)"]
    WF -->|"APPROVED 회신"| RFQ["4. 견적 요청 및 비교<br/>proc_rfq + SRM 포털 견적"]
    RFQ -->|"낙찰 선정 / 또는 직구매"| PO["5. 구매 발주서<br/>proc_purchase_order (owner_*)"]
    PO --> GR["6. 입고 및 독립 품질검사<br/>proc_goods_receipt (SoD 기피)"]
    GR -->|"Outbox 이벤트"| INV["7A. 재고 입고<br/>omni-inventory"]
    GR -->|"PASS + assetManaged"| AST["7B. 고정자산 카드 생성<br/>omni-asset"]
    GR -->|"3-Way 매칭 원천 전표"| FIN["7C. 미지급 임시 계상 및 정산<br/>omni-finance"]
```

### 1.2 명확한 서비스 간 설계 트레이드오프

| 단계 | 유일한 권위 서비스 | 왜 `omni-procurement`에 합치지 않는가? |
|---|---|---|
| 공급업체 자격 및 포털 견적 | `omni-srm`(8105) | 공급업체 온보딩·성과·리스크 평가는 독립 거버넌스 폐루프이므로 구매는 `APPROVED` 공급업체 조회와 견적 스냅샷 동기화만 수행 |
| 결재 모델 및 런타임 인스턴스 | `omni-workflow`(8103) | 구매 DB에 Flowable 내장 엄금; 구매는 `proc_approval_route`로 모델 버전을 해석해 내부 API로 멱등 기동하고 완료 이벤트만 소비 |
| 실물 재고 이동평균 원가 | `omni-inventory`(8109) | 입고 확정 후 이벤트로 창고 입고와 원가 재계산을 구동하며, 구매는 재고 잔량을 직접 관리하지 않음 |
| 고정자산 실물 카드 | `omni-asset`(8107) | `qualityStatus=PASS && assetManaged=true`이며 양의 정수 수량인 입고 행에 한해 카드 생성을 트리거해 자산 대장 독립성 유지 |
| 3-Way 매칭, 세금계산서, 지급 | `omni-finance`(8110) | PO + 입고 전표 + 세금계산서 3자 검증 및 회계 기표는 총계정원장·채권채무 도메인에서 일괄 통제 |

---

## 2. L4 비즈니스 아키텍처: 애그리거트 역량 매트릭스와 독립 품질검사 SoD 방어선

| 애그리거트 모듈 | 핵심 비즈니스 역량 | 주요 컴플라이언스 및 리스크 통제 특성 |
|---|---|---|
| **설정 및 라우팅(Config & Route)** | 테넌트 기본 통화, 품목 분류 + 금액 구간별 결재 모델 매칭 | 테넌트 공용 설정, 품목/금액 구간에 따라 서로 다른 결재 플로우 자동 선택 |
| **자재 카탈로그(Material)** | 다단계 자재 분류 트리, SKU/자재 속성, `assetManaged` 자산 관리 플래그 | 테넌트 공용, `omni-master` 마스터 데이터 참조와 정합 유지 |
| **구매 요청(Requisition)** | 수요 부서의 구매 요청 생성, 품목 명세, 워크플로 기동 및 재시도 모니터링 | **요청자(`requester_*`)** 기준으로 행 수준 데이터 권한 적용 |
| **견적 요청 및 비교(RFQ)** | 다수 `APPROVED` 공급업체 초대, SRM 포털 견적 집계, 비교·낙찰 | 견적 스냅샷과 명세 동결, 품목별 분할 또는 전체 낙찰로 PO 생성 지원 |
| **구매 발주 및 계약(PO & Contract)** | 정상 낙찰 발주, 직구매 발주, 기본 계약, 기초 미결 구매 임포트, 마감 및 반품/교환 보충 발주 | 단가 및 세율 스냅샷 동결, 후속 재무 3-Way 매칭 대조 지원 |
| **입고 및 독립 품질검사(Goods Receipt)** | 발주 입고, 독립 품질검사 판정(`PASS / REJECTED`), 반품 연동 | **직무 분리(SoD)**: 입고 확정자와 독립 품질검사 판정자는 절대 동일 계정 불가(위반 시 거부 및 `omni_procurement_receipt_quality_denials_total` 지표 기록) |

---

## 3. L5 애플리케이션 아키텍처: 동기 검증 × 비동기 디커플링 협업 토폴로지

```mermaid
flowchart TB
    UI["omni-frontend<br/>views/procurement/**"] --> GW["omni-gateway :8102"]
    GW -->|"/api/procurement/**"| PROC["omni-procurement :8106<br/>관리 포트 19906 · 실행기 9906"]

    PROC -->|"OpenFeign 신원/DataScope"| Auth["omni-auth :8100"]
    PROC -->|"OpenFeign 공급업체/견적"| SRM["omni-srm :8105"]
    PROC -->|"OpenFeign 법인/자재 참조"| Master["omni-master :8108"]
    PROC -->|"OpenFeign 멱등 결재 기동"| WF["omni-workflow :8103"]

    PROC --> DB[("omni_procurement MySQL")]
    PROC --> Outbox["sys_mq_message<br/>(mqRelayHandler 전달)"] --> MQ["RocketMQ"]

    WF -->|"workflow.process.completed.v1"| MQ
    MQ -->|"proc_event_inbox 멱등 소비"| PROC
    MQ -->|"합격 자산 입고 이벤트"| AST["omni-asset :8107"]
    MQ -->|"입고 품질검사 창고 입고 이벤트"| INV["omni-inventory :8109"]
    FIN["omni-finance :8110"] -->|"3-Way 매칭 / 세무 스냅샷 대조"| PROC
```

---

## 4. L6 데이터 아키텍처: 핵심 전표 체인 ER 모델과 애그리거트별 권한 컬럼 매핑

```mermaid
erDiagram
    proc_material_category ||--o{ proc_material : "categorizes"
    proc_approval_route ||--o{ proc_requisition : "routes_model"
    proc_requisition ||--o{ proc_requisition_line : "has_lines"
    proc_requisition ||--o{ proc_rfq : "triggers_rfq"
    proc_rfq ||--o{ proc_rfq_line : "rfq_lines"
    proc_rfq ||--o{ proc_rfq_supplier : "invites_vendors"
    proc_rfq ||--o| proc_purchase_order : "awards_po"
    proc_purchase_order ||--o{ proc_purchase_order_line : "po_lines"
    proc_purchase_order ||--o{ proc_goods_receipt : "receives"
    proc_goods_receipt ||--o{ proc_goods_receipt_line : "gr_lines"

    proc_requisition {
        bigint id PK
        bigint tenant_id
        varchar req_no UK
        bigint requester_user_id "SELF scope column"
        bigint requester_unit_id "DEPT scope column"
        varchar status
        int version
    }
    proc_purchase_order {
        bigint id PK
        bigint tenant_id
        varchar po_no UK
        bigint supplier_id
        bigint owner_user_id "SELF scope column"
        bigint owner_unit_id "DEPT scope column"
        decimal total_amount
        varchar status
        int version
    }
    proc_goods_receipt_line {
        bigint id PK
        bigint tenant_id
        bigint gr_id FK
        bigint po_line_id FK
        varchar quality_status "PENDING/PASS/REJECTED"
        tinyint asset_managed "1=triggers asset card creation"
        decimal received_qty
    }
```

### 애그리거트 특화 행 수준 DataScope 매핑(핵심 특징)

모든 테이블에 일괄적으로 `owner_*`를 쓰는 CRM과 달리, 구매 도메인에서는 전표 유형마다 '비즈니스 소유 의미'가 다르므로 `ProcurementDataPermissionHandler`가 **애그리거트별 차별화 컬럼 매핑**을 적용합니다.

| 테이블 / 애그리거트 | 행 수준 데이터 권한 컬럼 매핑 | 설명 |
|---|---|---|
| `proc_requisition`(구매 요청) | **`requester_user_id` / `requester_unit_id`** | 수요 부서 일반 직원은 '본인이 기안한 구매 요청'을 조회 |
| `proc_rfq`, `proc_purchase_order`, `proc_goods_receipt` | **`owner_user_id` / `owner_unit_id`** | 구매 담당자는 '본인이 담당하는 견적 요청, 발주서, 입고 전표'를 조회 |
| 각 전표 명세 행(`*_line` / `proc_rfq_supplier`) | **애그리거트 루트 경유 상속** | 명세 테이블에 owner 컬럼을 중복 저장하지 않아 헤더·명세 가시성 100% 일치 보장 |
| 자재, 품목 분류, 결재 라우팅, 테넌트 설정 | **`TenantLine`만 적용(테넌트 공유)** | 전사가 동일한 자재 및 결재 규칙 카탈로그 공유 |
| `sys_mq_message` | **`TenantLine` 및 `DataPermission` 제외** | 크로스 테넌트 Outbox 비동기 릴레이 정상 전달 보장 |

---

## 5. L7 기술 아키텍처: Flowable 무도입 가드, 이벤트 보상 및 관측 지표

1. **Flowable 의존성 제로 레드라인**: `omni-procurement/pom.xml`에는 `omni-common-workflow` 또는 Flowable 의존성을 절대 추가하지 않습니다. 결재 기동 실패 시 통제된 재시도 메커니즘이 `omni_procurement_workflow_start_retries_total` 지표를 기록합니다.
2. **이중 안전망으로 자산 카드 누락 방지**: 입고 품질검사 합격 후 주 경로는 Outbox로 신뢰 이벤트를 발행해 `omni-asset`의 카드 생성을 트리거하며, 극단적 이력 복구 시나리오를 위해 통제된 내부 후보 조회 API를 병행 제공합니다. `omni-asset`의 이중 고유 키가 중복 카드 생성을 원천 차단합니다.
3. **내장 ERP 특화 관측 지표**: 구매 서비스는 다음 저카디널리티 Prometheus 지표를 기본 노출해 Grafana `Service RED` 패널에 직결합니다.
   - `omni_procurement_receipt_quality_lines_total{status}`(품질검사 `pending / released / rejected` 행 카운트)
   - `omni_procurement_receipt_quality_denials_total{result}`(독립 품질검사 SoD 차단 `same_actor / actor_unverified`)
   - `omni_procurement_purchase_returns_total{result}`(반품 및 교환 보충 발주 흐름 카운트)
4. **금액 정밀도 계약**: 하위 자산 및 재무 서비스로 전달하는 입고 단가·금액은 일관되게 **십진수 문자열(Decimal String)**로 전송해 JSON 부동소수점 반올림 오차를 원천 제거합니다.

---

## 함께 읽기

- [구매 전체 흐름 사용 튜토리얼](./usage-procurement.kr.md)
- [고정자산 전체 생명주기와 원자 점유 아키텍처](./erp-asset-lifecycle-and-occupancy.kr.md)
- [SRM 공급업체 전체 생명주기와 포털 Saga](./erp-srm-lifecycle-and-portal-saga.kr.md)
- [구매 실행 엔지니어링 팩트 문서](../procurement.md)
