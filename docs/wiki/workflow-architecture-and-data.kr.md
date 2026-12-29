# 8. 결재 워크플로 4계층 아키텍처, 서비스 간 디커플링 및 핵심 데이터 모델

앞선 7편에서는 결재의 직관적 개념부터 Flowable 소스 메커니즘, 이중 버전 모델 배포, 후보자 해석, 다자 합의(Multi-Instance)까지 다루었습니다. 이 문서는 **결재 워크플로 주제(WIKI-07)**의 종합 정리편으로, 결재 플랫폼을 **L4 비즈니스 아키텍처 → L5 애플리케이션 아키텍처 → L6 데이터 아키텍처 → L7 기술 아키텍처** 4계층 청사진으로 분해해 `omni-workflow`가 '엔진 무침투' 방식으로 7대 비즈니스 도메인, 12개 내장 통제 결재 모델의 고신뢰 폐루프를 어떻게 지원하는지 전체적으로 제시합니다.

---

## 1. L4 비즈니스 아키텍처: 7대 비즈니스 도메인 및 12개 통제 결재 모델 전체도

Omni-Stack에서는 **오직 `omni-workflow`(8103)만 Flowable 8.0.0 엔진을 구동**합니다. 모든 비즈니스 도메인은 Flowable 의존성을 도입하지 않으며 각자 흩어진 결재 상태 테이블을 유지하지도 않고, 표준 프로토콜을 통해 결재 허브에 연동합니다.

### 1.1 도메인 횡단 결재 역량 매트릭스

| 비즈니스 도메인 | 기동 서비스 | 내장 모델 키(`model_key`) | 핵심 결재 특성 및 컴플라이언스 가드 |
|---|---|---|---|
| **공급업체 온보딩** | `omni-srm` | `supplier-onboarding` | `category == businessType` 강제; 승인 완료 후 SRM 활성화 및 포털 Saga 트리거 |
| **구매 요청/발주** | `omni-procurement` | `procurement-approval` | 구매 요청/발주 결재 라우팅; 전표 결재 상태 회신 및 하위 RFQ/PO 구동 |
| **고정자산 변동** | `omni-asset` | `asset-transfer`, `asset-disposal` | 결재 전 `ast_asset` 원자 점유 락 설정; 반려/취소 시 동일 트랜잭션으로 이전 상태 복원 및 점유 해제 |
| **마스터 거래처 거버넌스** | `omni-master` | `partner_onboarding_two_stage`, `partner_change_approval` | 2단계(마스터 1차 심사 → 재무 최종 검토); 기안자 기피(SoD) 및 법인 권한 실시간 재검증 강제 |
| **재무 지급 및 여신** | `omni-finance` | `erp-payment-approval`, `erp-stocktake-resolution`, `credit_temp_limit_approval` | 금액/법인/원장/통화 스냅샷 `intentHash` 동결; 추가 변수 금지(400) 및 동적 결재선 변경/위임 금지(409); `omni-master` 법인 권한 재검증 |
| **인사 휴가** | `omni-hr` | `erp-hr-leave-approval` | 고용 조직 `ABSOLUTE_UNIT` 기준 직속 상사 `ERP_LEAVE_MANAGER` 해석, 공석/기피 시 `ERP_LEAVE_HR` 자동 폴백 |
| **항공 화물 운임** | `omni-pricing` | `PRICING_AGREEMENT`, `PRICING_AGREEMENT_DELETE` | 계약 운임 배포 및 배포 완료 계약 삭제 결재; 승인 후 `prc_event_inbox` + `publishTime != null` 이중 멱등으로 3테이블 읽기 모델 배포 및 이중 계층 캐시 무효화 트리거 |

> [!TIP]
> **왜 10개 이상의 통제 전용 모델을 별도 '통제 가드 분기'로 분리했을까요?**
> 일반 행정 프로세스(일상 경비 청구, 직인 신청 등)는 결재자가 동적으로 결재자를 추가하거나 위임하거나 폼 변수를 수정할 수 있습니다. 그러나 재무 지급, 재고 실사 차이 처리, 거래처 온보딩, 임시 여신, HR 휴가 같은 고컴플라이언스 프로세스에서 결재자가 승인 시 몰래 숨겨진 변수를 주입하거나 법인 권한이 없는 사람에게 전표를 넘길 수 있다면 내부 통제선이 무너집니다. 따라서 `WorkflowApprovalServiceImpl`은 통제 전용 프로세스에 대해 변수 변조 차단(400), 동적 추가/제거 및 위임 차단(409)을 강제하고, `complete()` 직전에 직무와 법인 권한을 실시간 재검증(403)합니다.

---

## 2. L5 애플리케이션 아키텍처: Flowable 무침투 '동기 기동 + 비동기 회신' 토폴로지

비즈니스 서비스와 `omni-workflow` 간 협업은 **'동기 요청 멱등 예약 + 비동기 Outbox 래치 회신'** 이중 채널 아키텍처를 따릅니다.

```mermaid
flowchart TB
    subgraph Biz["비즈니스 마이크로서비스 군 (Flowable 의존성 0)"]
        B1["omni-srm / omni-procurement / omni-asset"]
        B2["omni-master / omni-finance / omni-hr"]
        B3["omni-pricing (항공 화물 운임)"]
    end

    subgraph WF["결재 엔진 허브 (omni-workflow :8103)"]
        API["InternalWorkflowController<br/>/api/internal/workflow/** (X-Internal-Token)"]
        Model["WorkflowModelServiceImpl<br/>BpmnXmlValidator + SELECT FOR UPDATE"]
        Start["WorkflowProcessStartRequestServiceImpl<br/>멱등 예약 + intentHash 다이제스트 검증"]
        Engine["Flowable 8.0.0 Runtime / Task / History<br/>ScopedRoleAssignmentListener"]
        Approve["WorkflowApprovalServiceImpl<br/>범용 결재 / 통제 전용 SoD 가드"]
        Latch["WorkflowCompletionEventServiceImpl<br/>completion_event_id 원자 래치"]
        Outbox["sys_mq_message (Transactional Outbox)"]
    end

    subgraph AuthMaster["신원 및 법인 권위 소스"]
        Auth["omni-auth (8100)<br/>역할 / 조직 트리 / 후보자 조회"]
        Master["omni-master (8108)<br/>활성 법인 및 사용자 법인 권한 재검증"]
    end

    MQ["RocketMQ<br/>workflow.process.completed.v1"]

    Biz -->|"1. 동기 내부 API 결재 기동<br/>(requestId + businessKey + snapshot)"| API
    API --> Start --> Engine
    Model --> Engine
    Engine -->|"2. 태스크 시작 시 후보자 동적 해석"| Auth
    Approve -->|"3. 통제 프로세스 완료 전 실시간 재검증"| Auth
    Approve -->|"3. 재무/거래처/여신 법인 권한 재검증"| Master
    Approve --> Engine
    Engine -->|"4. 인스턴스 완료/종료 시 래치 트리거"| Latch --> Outbox
    Outbox -->|"5. mqRelayHandler 비동기 전달"| MQ
    MQ -->|"6. 비즈니스 소비자 Inbox 멱등 상태 회신"| Biz
```

### 동기와 비동기의 명확한 책임 분리

1. **동기 내부 API(8개 통제 엔드포인트)**: 모델 버전 조회, 일괄 버전 해석, 프로세스 다이어그램 미리보기, 멱등 결재 기동, 결재 자격 사전 점검, 프로세스 강제 종료를 포함합니다. `X-Internal-Token` + `X-Tenant-Id` 검증을 사용하며 내부 공유 토큰을 최종 사용자 JWT와 절대 혼용하지 않습니다.
2. **비동기 완료 회신(`workflow.process.completed.v1`)**: 인스턴스가 종료되거나 기안자가 회수할 때 로컬 트랜잭션 안에서 `wf_process_instance_ext.completion_event_id` 원자 업데이트 래치를 통해 `sys_mq_message`(`workflow-domain-out-0`)에 기록합니다. 이후 `mqRelayHandler`가 최소 1회(At-Least-Once) 비즈니스 소비자에게 전달하며, 비즈니스 측은 각자의 `*_event_inbox`로 멱등 반영합니다.

---

## 3. L6 데이터 아키텍처: 이중 버전 비즈니스 확장 테이블 × Flowable 엔진 테이블 ER 모델

`omni_workflow` 데이터베이스는 **3개 구역**으로 엄격히 구분됩니다. 프로젝트 자체 구축 `wf_*` 비즈니스 거버넌스·프로젝션 테이블, Flowable 8.0.0 기본 `ACT_*` 엔진 테이블, 그리고 공용 신뢰 메시지 테이블 `sys_mq_message`입니다.

```mermaid
erDiagram
    wf_process_model ||--o{ wf_process_model_version : "versions"
    wf_process_model_version ||--o{ wf_process_start_request : "pinned_by"
    wf_process_start_request ||--|| wf_process_instance_ext : "starts"
    wf_process_instance_ext ||--o{ wf_todo_task : "projects_todos"
    wf_process_instance_ext ||--o{ wf_cc_record : "records_cc"
    wf_process_instance_ext ||--o| sys_mq_message : "completion_event_id"

    wf_process_model {
        bigint id PK
        bigint tenant_id UK
        varchar model_key UK "match BPMN process id"
        varchar category
        bigint draft_version_id
        bigint published_version_id
        tinyint status
    }
    wf_process_model_version {
        bigint id PK
        bigint model_id FK
        int version "0=DRAFT, >=1=PUBLISHED/ARCHIVED"
        varchar status "DRAFT/PUBLISHED/ARCHIVED/FAILED"
        mediumtext designer_json
        mediumtext bpmn_xml
        varchar xml_sha256
        varchar flowable_deployment_id
        varchar flowable_proc_def_id
    }
    wf_process_start_request {
        bigint id PK
        bigint tenant_id UK
        varchar request_id UK
        varchar business_type UK
        varchar business_key UK
        bigint model_version_id FK
        varchar intent_hash "SHA-256 of frozen snapshot"
        varchar status "PENDING/STARTED/FAILED"
        varchar process_instance_id
    }
    wf_process_instance_ext {
        bigint id PK
        bigint tenant_id
        varchar process_instance_id UK
        varchar business_type
        varchar business_key
        bigint start_user_id
        tinyint status "1=RUNNING,2=COMPLETED,0=CANCELLED"
        varchar completion_event_id "idempotent_latch"
    }
    wf_todo_task {
        bigint id PK
        bigint tenant_id
        varchar task_id UK
        varchar process_instance_id FK
        bigint assignee_id
    }
    wf_cc_record {
        bigint id PK
        bigint tenant_id
        varchar process_instance_id FK
        bigint recipient_user_id
    }
    sys_mq_message {
        bigint id PK
        bigint tenant_id
        varchar binding_name "workflow-domain-out-0"
        varchar status "PENDING/SENT/FAILED/DEAD_LETTER"
    }
```

### 3대 테이블 파티션의 설계 경계

| 테이블 군 | 관리 방식 및 테넌트 인터셉트 | 핵심 책임 및 제약 |
|---|---|---|
| **`wf_*`(8개 비즈니스 테이블)** | Liquibase `database/changelog/workflow/`; `MybatisPlusConfig` 테넌트 인터셉터 보호 | Flowable 기본 모델에 없는 '초안/배포 이중 포인터', 서비스 간 기동 멱등 테이블, 처리자별 경량 대기 프로젝션 및 참조(CC) 대장 부재 문제 해결 |
| **`ACT_RE_* / ACT_RU_* / ACT_HI_*`** | Flowable 8.0.0 전용 마이그레이션(`database-schema-update: false`); **`wf_` 테넌트 플러그인 포함 엄금** | BPMN 배포 정의, 런타임 토큰/태스크/다중 인스턴스 실행 트리 및 `history-level: audit` 결재 감사 이력 저장 |
| **`sys_mq_message`** | 공통 마이그레이션 `database/changelog/common/0001-mq-schema.yaml`; **테넌트 플러그인 포함 엄금** | 인스턴스 종료 상태와 동일 트랜잭션으로 `workflow.process.completed.v1`을 기록해 '결재 결과 저장'과 '비즈니스 시스템 통지'의 원자적 일관성 보장 |

---

## 4. L7 기술 아키텍처: 비관적 배포 락, 멱등 재실행 및 합의 `MI_END` 함정

### 4.1 모델 배포 비관적 락과 보안 XML 검증

`WorkflowModelServiceImpl.publishModel()`은 **'행 잠금 → 검증 → 배포 → 원자적 포인터 전환'** 4단계 철칙을 엄격히 따릅니다.
1. **원시 JDBC 비관적 락**: `SELECT ... FROM wf_process_model WHERE id = ? FOR UPDATE`를 실행해 두 관리자가 동시에 같은 모델을 배포하면서 발생하는 버전 번호 충돌을 차단합니다.
2. **강화된 XML 검증(`BpmnXmlValidator`)**: `DOCTYPE`, 외부 엔티티(XXE 공격 방어), 외부 DTD를 비활성화하고 `<process id>`가 `wf_process_model.model_key`와 일치하는지, 유효한 시작/종료 노드가 있는지, 모든 `UserTask`에 `omni:assignment` 확장이 있는지, 배타적 게이트웨이에 기본 시퀀스 플로우가 설정되었는지 강제 검증합니다.
3. **버전 전환**: Flowable 배포 성공 후 기존 `PUBLISHED` 버전을 `ARCHIVED`로 변경하고 새 버전을 `PUBLISHED`로 승격하며 마스터 테이블의 `published_version_id`를 갱신합니다. `BpmnXmlValidator`를 우회해 검증되지 않은 BPMN을 Flowable에 직접 배포하는 것은 절대 금지됩니다.

### 4.2 내부 기동 이중 고유 키와 `intentHash` 드리프트 방지

비즈니스 서비스가 결재를 기동할 때 네트워크 타임아웃으로 재시도할 수 있으므로 `wf_process_start_request`는 두 개의 고유 인덱스로 동시 멱등성을 동시에 방어합니다.
- `uk_tenant_request_id (tenant_id, request_id)`: 동일 요청 재시도 시 기존 레코드에 즉시 적중합니다. 이미 `STARTED`라면 기존 `processInstanceId`를 그대로 반환하며 `replayed = true`를 표시하고, 아직 처리 중이면 비즈니스 코드 `409`를 반환합니다.
- `uk_tenant_business (tenant_id, business_type, business_key)`: 동일 비즈니스 전표가 다른 `requestId`로 동시에 두 개의 결재 플로우를 기동하는 사고를 방지합니다.
- **스냅샷 드리프트 방지(`intentHash`)**: 지급, 휴가, 실사 처리, 거래처, 여신 등 통제 프로세스에서는 동결된 금액, 법인, 통화, 조직 등 핵심 스냅샷의 SHA-256을 계산하며, 재시도 시 스냅샷 내용이 변조되었으면 기동을 즉시 거부합니다.

### 4.3 다자 합의(MI) 카운터와 `MI_END` 이력 판정 가드

병렬 다자 합의(Multi-Instance)는 Flowable 실무 구현에서 가장 함정이 많은 영역이며, Omni-Stack은 다음 3가지 저수준 규칙을 코드로 고정했습니다.

| 기술 난제 | 흔한 오류 구현 | Omni-Stack 엔지니어링 해법 |
|---|---|---|
| **연속된 두 합의 노드 간 득표 오염** | `approvedCount` / `rejectedCount`를 프로세스 인스턴스 전역 변수에 저장 | 현재 MI 루트 실행(상위 최대 32단계 탐색)에 로컬 초기화하고 로컬 플래그 `_counters_init`로 중복 초기화를 막아 다음 합의 노드가 0부터 집계하도록 보장 |
| **1표 부결 또는 조기 정족수 달성 후 건너뛴 태스크 오판** | `HistoricActivityInstance` 부모 노드 조회에 의존하거나 건너뛴 태스크를 `"deleted"` 또는 일반 승인으로 오인 | Flowable이 `completionCondition`으로 잔여 병렬 태스크를 자동 종료할 때 기록하는 `deleteReason`은 **`MI_END`**(`"deleted"`가 아님)이므로, 결재 결과 판정은 반드시 `HistoricTaskInstance.getDeleteReason()`을 직접 읽어 실제 승인과 엔진 스킵을 명확히 구분 |
| **동적 결재자 추가/제거 후 전원 승인 임계값 불일치** | 초기에 `requiredApprovals = initialSize`로 고정 | 추가/제거 시 `기 승인 인원 + 잔여 대기 인원` 기준으로 `requiredApprovals`를 실시간 재계산하며, 통제 전용 프로세스에서는 추가/제거 및 위임을 전면 금지(409) |

### 4.4 `omni:assignment` 단일 후보자 해석 파이프라인

디자이너는 모든 사용자 태스크 노드에 `${scopedRoleAssignmentListener}`를 가리키는 `ExecutionListener(event="start")`를 자동 삽입합니다. 리스너는 `omni:assignment` JSON의 `anchorType`(10종 앵커), `scopeMode`(`SAME_UNIT` / `UNIT_AND_BELOW` / `CHILDREN_ONLY`), `fallbackStrategy`(`ERROR` / `ASSIGN_ADMIN` / 상위 최대 20단계 탐색 `ESCALATE_PARENT`)를 통합 해석해 최종 사용자 ID 집합을 다중 인스턴스 `candidateUserIds`에 기록합니다. 모든 폴백 전략은 적격 결재자를 찾지 못하면 예외 없이 **실패 닫힘(Fail-Closed)**으로 동작하며 절대 묵시적 자동 승인하지 않습니다.

---

## 함께 읽기

- [결재 워크플로 입문](./workflow-principles.kr.md)
- [이중 버전 모델링과 배포](./workflow-models.kr.md)
- [기안자, 중복 방지 및 후보자 해석](./workflow-assignment.kr.md)
- [결재 액션과 다자 합의](./workflow-tasks.kr.md)
- [워크플로 엔지니어링 명세 및 운영 경계](../workflow.md)
