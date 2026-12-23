# ERP 크로스 모듈 업·재무 파노라마: 7개 서비스, 3개 협업 경로 및 각각의 근거 경계

> 이 문서는 아키텍처 가이드이며, 현재 체인이 엔드투엔드로 실행되었거나 업무 검수를 완료했다는 증명이 아닙니다. 현재 사실은 [마스터 데이터](usage-master.kr.md), [재고](usage-inventory.kr.md), [영업](usage-sales.kr.md), [제조](usage-manufacturing.kr.md), [재무](usage-finance.kr.md), [프로젝트](usage-project.kr.md), [인사](usage-hr.kr.md) 및 [핵심 흐름](../core-flows.kr.md)을 참고하세요. 검증되지 않은 구버전 경로를 사실로 보완하지 않습니다.

## 1. 일곱 개 서비스가 각자 데이터를 소유한다

| 서비스 | 데이터베이스 | 현재 구현 경계 |
|---|---|---|
| `omni-master` | `omni_master` | 통합 거래처, SKU, 법인, 소스 매핑, 거래처 거버넌스 및 이벤트; [사실](../master.kr.md) |
| `omni-inventory` | `omni_inventory` | 수불·재고, 예약/불출, 반품, 이동, 실사 등의 내부 인터페이스 및 재고 변동 이벤트; [사실](../inventory.kr.md) |
| `omni-finance` | `omni_finance` | 전표, 채권·채무, 정산, 결산, 자동 전기 결과 및 재무 이벤트; [사실](../finance.kr.md) |
| `omni-sales` | `omni_sales` | 견적, 주문, 예약/출하/반품 이행 및 결과 소비; [사실](../sales.kr.md) |
| `omni-manufacturing` | `omni_manufacturing` | 생산 제조 전표와 실행; catalog에 현재 실행기 `appName`, 업무 `handler` 또는 MQ producer/consumer가 미등록 상태; [사실](../manufacturing.kr.md) |
| `omni-project` | `omni_project` | 프로젝트와 작업, 재무 위임 및 권한 경계; [사실](../project.kr.md) |
| `omni-hr` | `omni_hr` | 인사 및 급여 기반, Workflow 이벤트 소비; catalog에 현재 업무 MQ producer 미등록 상태; [사실](../hr.kr.md) |

위 링크는 해당 모듈의 사실 문서(중국어 사실 원천과 동기화)를 가리키며, 맞춤(pruned) 프로젝트 생성 시 CLI가 선택된 모듈에 따라 해당 행을 제거하거나 일반 텍스트로 전환합니다. 맞춤 프로젝트의 업무 사실은 해당 프로젝트에 실제 유지된 모듈만을 기준으로 합니다.

일곱 개 데이터베이스는 [MigrationTargetCatalog](../../omni-backend/omni-db-migrator/src/main/java/com/omni/dbmigrator/migration/MigrationTargetCatalog.java)가 관리합니다. 각 서비스는 자신의 데이터베이스 내부에서만 로컬 트랜잭션을 보유하며, 크로스 DB 호출이 동일 트랜잭션을 공유하거나 어떤 단일 고유 멱등 키가 모든 단계의 정확히 한 번 실행을 보장한다는 근거는 없습니다.

## 2. 먼저 검증 가능한 세 가지 경계 보기

```mermaid
flowchart LR
    CRM["CRM 고객 이벤트"] --> INBOX["MasterSourceSyncConsumer<br/>md_sync_inbox"]
    INBOX --> MDM["omni-master<br/>importSources"]
    MDM --> OUT["거래처 이벤트 Outbox"]
    INV["재고 예약/불출/반품"] -->|내부 호출| INVDB["omni_inventory<br/>로컬 재고 트랜잭션"]
    INVDB --> EVT["inventory.stock-movement.confirmed.v1<br/>inventory.supplier-return.confirmed.v1"]
    EVT --> FIN["FinanceStockMovementConsumer<br/>FinanceSupplierReturnConsumer"]
    FIN --> RESULT["finance.posting.result.v1"]
```

1. **마스터 데이터 수렴**: `MasterSourceSyncServiceImpl.syncSourceEvent`는 로컬 트랜잭션에서 서비스 신원을 설정하고 먼저 `md_sync_inbox`(`(tenant_id,event_id)` 고유 제약)에 기록한 뒤 `importSources`로 마스터를 생성하거나 수동 검토로 전환합니다. 중복 키는 건너뛰고 예외 발생 시 롤백 후 `finally`에서 신원을 정리합니다. 인바운드 실패와 업무 거부는 동일한 결과가 아닙니다.
2. **재고에서 재무로**: Inventory의 재고 변동/공급업체 반품 이벤트는 Finance의 컨슈머가 처리하고, Finance가 전기 결과를 발행합니다. CRM이 Finance를 직접 호출해 매출채권을 생성하는 구조가 아닙니다. 이벤트명, 엔벨로프, 멱등 Inbox 및 실패 재시도는 해당 도메인 소스 코드와 테스트 기준으로 확인해야 합니다.
3. **마스터 데이터에서 하위로**: `MasterDomainEventPublisher`가 업무 로컬 트랜잭션에서 Outbox에 기록하고 `mqRelayHandler`가 비동기로 전송합니다. 최소 1회 전달(at-least-once)이 하위 처리 완료를 의미하지는 않으며, 영업·재무 등이 각자 소비와 재시도를 처리하고 매핑 누락 시 동작은 도메인 진입점마다 다릅니다.

## 3. 잘못 적기 쉬운 네 가지 포인트

| 오해 | 올바른 서술 방식 |
|---|---|
| 모든 JSON 숫자가 문자열이다 | 재무 및 자산의 일부 금액 필드만 10진수 문자열을 명시적으로 요구하며, 모든 수량·일반 ID·전체 API로 일반화할 수 없다. 요청 DTO, DB 타입, 직렬화 규칙을 항목별로 확인한다. |
| 모든 크로스 도메인 쓰기가 일괄 Outbox다 | 동기 내부 호출도 있고 Outbox, 도메인 이벤트, 결과 이벤트도 있다. 큐 적재·전달·소비·기표는 각각 별도의 상태를 갖는다. Outbox는 로컬 트랜잭션으로 적재 원자성을 보장할 뿐 커밋 즉시 도달을 보장하지 않는다. |
| 재고와 전표 모두 자유롭게 수정할 수 있다 | 수불/전기 완료 전표의 불변성과 적색 역분개, 실사 차이, 취소/복원은 각자 상태 머신을 가진다. 이번 재무 데이터 권한 수정은 6개 테이블로 한정되며 전체 테이블이 보호된다고 확대할 수 없다. |
| `sourceActionId`는 모든 호출에 통용되는 만능 키다 | 구체적인 멱등 키, Inbox 고유 제약, 테넌트 및 애그리게잇 귀속은 도메인 구현이 결정한다. 하나의 명칭으로 모든 호출을 설명하거나 모든 장애·동시성 조건에서 100회 재실행 시 완전히 동일하다고 단정할 수 없다. |

## 4. 주제별 이어 읽기

- [자동 전기와 월말 마감](erp-auto-posting-closing.kr.md): 먼저 업무 이벤트, 전기 결과, 전표, 예외 재실행을 구분하세요. 재무 기능 범위는 [재무 사실](../finance.kr.md)을 기준으로 하며, 해당 모듈이 제외된 맞춤 프로젝트에는 이 기능이 포함되지 않습니다.
- [재고 평가](erp-inventory-valuation.kr.md): 재고 수량/금액의 기표 경계와 검증된 동작을 구분하며, 설계 비전에서 정밀 원가 알고리즘이 모든 시나리오를 포괄한다고 추론하지 마세요.
- [제조, 프로젝트 및 인사](erp-mfg-project-hr-integration.kr.md): 범용 재무 집계 능력과 현재 도메인에 구현된 연계 진입점을 구분하세요. producer가 없는 모듈을 이벤트 발행 중인 것처럼 그려서는 안 됩니다.
- 조작 진입점은 [마스터 데이터](usage-master.kr.md), [영업](usage-sales.kr.md), [재고](usage-inventory.kr.md), [제조](usage-manufacturing.kr.md), [재무](usage-finance.kr.md)를 참고하세요. 튜토리얼 스크린샷과 메뉴 존재가 전 구간 검수를 의미하지는 않습니다.
