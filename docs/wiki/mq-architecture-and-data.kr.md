# 7. 신뢰성 있는 비동기 메시지 4계층 아키텍처, 14개 서비스 이벤트 카탈로그 및 상태 머신 모델

앞선 6편에서 Transactional Outbox(트랜잭션 아웃박스), 지수 백오프, 멱등 소비, 데드레터 수동 복구를 하나씩 분해했습니다. 이 문서는 **신뢰성 있는 비동기 메시지 주제(WIKI-12)**의 종합 정리편으로, **L4 비즈니스 아키텍처 → L5 애플리케이션 아키텍처 → L6 데이터 아키텍처 → L7 기술 아키텍처**에 따라 Omni-Stack의 14개 비즈니스 DB 간 이벤트 협업 전체도, 원자적 상태 머신 전이, 운영 장애 대응 레드라인을 정리합니다.

---

## 1. L2 엔드투엔드 비즈니스 흐름: 비즈니스 커밋부터 하위 멱등 반영까지

'구매 입고 확정이 자산 카드 생성 및 재고 입고를 트리거하는 흐름'을 예로 들어, 단일 비즈니스 쓰기 작업이 분산 트랜잭션(2PC/Seata) 없이 어떻게 DB 간 최종 일관성을 달성하는지 살펴봅니다.

```mermaid
sequenceDiagram
    autonumber
    participant Proc as omni-procurement (8106)
    participant DB as omni_procurement DB
    participant Relay as mqRelayHandler (XXL-JOB 10초 주기)
    participant Broker as RocketMQ Broker
    participant Ast as omni-asset (8107)

    Proc->>DB: BEGIN 로컬 트랜잭션
    Proc->>DB: 1. proc_goods_receipt를 확정 상태로 갱신
    Proc->>DB: 2. ReliableMessageRelay.send(binding, payload, tenantId)<br/>sys_mq_message에 PENDING (status=0) 기록
    Proc->>DB: COMMIT (비즈니스 상태와 발송 대기 메시지 동일 DB 원자 커밋)
    Relay->>DB: 3. 만기 PENDING/FAILED 또는 임대 만료 PROCESSING 스캔 (최대 100건)
    Relay->>DB: 4. CAS 원자 선점으로 PROCESSING (status=5, 120초 임대) 전환
    Relay->>Broker: 5. RocketMqMessageSender가 StreamBridge로 발행<br/>omniMessageId 및 omniProducerTraceId 헤더 첨부
    Broker-->>Relay: Broker ACK
    Relay->>DB: 6. CAS로 SENT (status=1) 갱신
    Broker-->>Ast: 7. 소비자 그룹으로 전달
    Ast->>Ast: 8. 로컬 ast_event_inbox 고유 키 중복 검증 후 멱등 카드 생성 및 커밋
```

> [!NOTE]
> **커밋 성공이 소비 완료를 뜻하지는 않습니다**: Outbox가 보장하는 것은 **At-Least-Once(최소 1회)** 전달 의미론입니다. 5단계에서 브로커 저장은 끝났지만 6단계에서 `SENT`를 기록하기 전에 노드가 중단되면, 120초 임대 만료 후 릴레이가 동일한 `msgId`를 재발행합니다. 따라서 **모든 하위 소비자는 반드시 로컬 `*_event_inbox` 고유 인덱스 또는 비즈니스 고유 키로 멱등성을 구현해야 합니다**.

---

## 2. L4 비즈니스 아키텍처: 14개 서비스 Outbox 이벤트 토폴로지와 Base 집계 경계

현재 부모 POM에는 총 **14개 비즈니스 서비스**가 `omni-common-mqlog`를 직접 도입하고 있으며, Liquibase `database/changelog/common/0001-mq-schema.yaml`이 각자의 독립 데이터베이스에 `sys_mq_message`를 생성합니다.

| 비즈니스 도메인 그룹 | `omni-common-mqlog` 도입 서비스 | 대표 신뢰 이벤트 및 하위 소비자 |
|---|---|---|
| **플랫폼 기반 및 인증** | `omni-auth`, `omni-base`, `omni-workflow` | `tenant.provision-requested.v1`(신규 테넌트 오케스트레이션), `operlog-out-0`(운영 로그 비동기 저장), `workflow.process.completed.v1`(7대 도메인 결재 결과 회신) |
| **고객 및 공급망·자산** | `omni-crm`, `omni-srm`, `omni-procurement`, `omni-asset` | 공급업체 온보딩 및 포털 Saga 이벤트, 구매 입고 확정 이벤트(자산 카드 생성 및 창고 입고 트리거), 자산 변경 영수증 |
| **핵심 ERP 업무·재무** | `omni-master`, `omni-inventory`, `omni-finance`, `omni-sales` | 거래처/SKU 마스터 변경 브로드캐스트, 재고 입출고·실사 이벤트(재무 자동 기표 트리거), 판매 출하 및 신용 통제 이벤트, 재무 대사 영수증 |
| **항공 화물 부킹** | `omni-flight`, `omni-pricing`, `omni-booking` | 항공편 동태/기종 탑재량 변경 이벤트(선복 재계산 및 쿼터 재산정 트리거), 부킹 상태 및 오프로드(Pull-Goods) 이벤트 |

> [!IMPORTANT]
> **Base 통합 관리 화면의 현재 집계 경계**: `omni-base`의 `MqMessageAggregationServiceImpl`이 내부 클라이언트로 집계 조회·조작하는 기본 범위는 현재 **`omni-base`와 `omni-crm`**이며, 14개 서비스 전체를 자동 포괄하지 않습니다. 나머지 12개 서비스의 Outbox 적체나 데드레터를 점검할 때는 Grafana `MQ and Outbox` 대시보드 지표, 해당 서비스의 내부 Outbox 관리 엔드포인트, 또는 대상 DB의 `sys_mq_message`를 함께 확인해야 합니다.

---

## 3. L5 애플리케이션 아키텍처: SPI 디커플링, 릴레이 전략 및 다중 서비스 실행기 격리

`omni-common-core`와 `omni-common-mqlog` 사이에는 엄격한 **SPI 무프레임워크 결합(Zero Framework Coupling)** 설계가 유지됩니다.

```mermaid
flowchart LR
    subgraph Core["omni-common-core (Spring 의존성 없음)"]
        SPI["ReliableMessageRelay 인터페이스<br/>send(bindingName, payload, tenantId)"]
    end

    subgraph MqLog["omni-common-mqlog (자동 구성)"]
        Tpl["ReliableMessageTemplate<br/>msgId 생성 + tenantId>0 검증 + Outbox 기록"]
        Reg["MqRelayJobRegistrar<br/>기동 시 XXL-JOB에 mqRelayHandler 자동 등록"]
        Svc["MqMessageRelayService<br/>CAS 선점 → 라우팅 전송 → 백오프/데드레터 상태 머신"]
        Sender["MessageSender 전략 인터페이스"]
        RMQ["RocketMqMessageSender<br/>Spring Cloud StreamBridge"]
        Met["MqLogMetrics<br/>omni_mq_outbox_* 저카디널리티 지표"]
        Ctrl["MqMessageInternalController<br/>/internal/mq-message/** (tenantId 필수)"]
    end

    subgraph BaseUI["omni-base (8101) 관리 집계"]
        Ext["MqMessageController<br/>X-Tenant-Id + resend / skip"]
    end

    SPI -.구현.-> Tpl
    Reg --> Svc
    Svc --> Sender --> RMQ
    Svc --> Met
    Ext -->|"X-Internal-Token + tenantId"| Ctrl
```

### 왜 14개 서비스가 모두 같은 이름 `mqRelayHandler`를 선언해도 충돌하지 않을까요?

XXL-JOB 스케줄링 라우팅은 `(Executor AppName, JobHandler)` 쌍으로 주소를 지정합니다. 각 비즈니스 서비스는 `application.yml`에 고유한 `xxl.job.executor.appname`(예: `omni-procurement-executor`, `omni-booking-executor`)을 설정하므로, 14개 서비스가 자동 등록한 `mqRelayHandler`는 자연스럽게 각자의 실행기 그룹에 귀속되어 자기 서비스 데이터소스의 `sys_mq_message`만 스캔하며 서로 간섭하지 않습니다.

---

## 4. L6 데이터 아키텍처: `sys_mq_message`와 하위 Inbox ER 모델 및 상태 머신

### 4.1 Outbox와 Inbox 이중 테이블 계약(ER)

```mermaid
erDiagram
    sys_mq_message ||--o| domain_event_inbox : "deduplicated_by_msg_id"

    sys_mq_message {
        bigint id PK
        varchar msg_id UK "UUID idempotency correlation key"
        bigint tenant_id "explicit positive integer, never implicit"
        varchar broker_type "fixed rocketmq (strategy routing key)"
        varchar topic "stores Stream bindingName"
        mediumtext payload "JSON payload"
        tinyint status "0=PENDING,1=SENT,2=FAILED,3=DEAD_LETTER,4=SKIPPED,5=PROCESSING"
        int retry_count "atomic DB increment"
        int max_retry "default 3"
        datetime next_retry_time "exponential backoff due time"
        datetime lease_expire_time "PROCESSING 120s lease deadline"
        varchar producer_trace_id "MDC traceId at enqueue (nullable)"
        text last_error "truncated latest failure reason"
    }
    domain_event_inbox {
        bigint id PK
        bigint tenant_id
        varchar event_id UK "maps to msg_id or business eventId"
        varchar consumer_group
        varchar process_status "PROCESSED/RETRYING/FAILED"
        datetime processed_at
    }
```

### 4.2 6상태 CAS 상태 머신 전이도

```mermaid
stateDiagram-v2
    [*] --> PENDING : 로컬 트랜잭션 내 입큐 (status=0)
    PENDING --> PROCESSING : CAS 선점 성공 (status=5, 120s 임대)
    PROCESSING --> SENT : Broker ACK + CAS 성공 (status=1)
    PROCESSING --> FAILED : 전송 예외 및 retryCount < maxRetry (status=2)<br/>백오프 2^retryCount * 10s
    PROCESSING --> DEAD_LETTER : maxRetry번째 실패 (status=3)<br/>next_retry_time 초기화
    PROCESSING --> PROCESSING : 120s 임대 만료 시 타 인스턴스가 CAS 회수
    FAILED --> PROCESSING : next_retry_time 도래 후 직접 CAS 선점
    FAILED --> PENDING : 관리자 수동 resend (retry_count=0 초기화)
    DEAD_LETTER --> PENDING : 관리자 수동 resend (base:mqmessage:resend)
    DEAD_LETTER --> SKIPPED : 관리자 확인 후 건너뛰기 (base:mqmessage:skip, status=4)
    SENT --> [*]
    SKIPPED --> [*]
```

### 백오프 시간 실측 계산 (기본 `max_retry = 3`)

| 실패 횟수 | `retry_count` 변화 | `next_retry_time` 백오프 계산 | 최종 확정 상태 |
|---|---|---|---|
| 1차 실패 | `0 → 1` | `2^1 × 10s = 20초` | `FAILED (2)` |
| 2차 실패 | `1 → 2` | `2^2 × 10s = 40초` | `FAILED (2)` |
| 3차 실패 | `2 → 3`(`max_retry` 도달) | `next_retry_time` 비움(80초 추가 대기 없음) | `DEAD_LETTER (3)` |

---

## 5. L7 기술 아키텍처: 강력 격리 가드, 추적 연계 및 장애 대응 체크리스트

### 5.1 4대 아키텍처 레드라인

1. **명시적 `tenantId` 철칙**: `ReliableMessageRelay.send(bindingName, payload, tenantId)`는 호출자가 반드시 양의 정수 `tenantId`를 명시적으로 전달해야 하며 ThreadLocal 조회를 엄금합니다. 동시에 모든 도메인 서비스의 `TenantLine`은 `sys_mq_message`를 제외해 백그라운드 릴레이가 전체 기업의 발송 대기 레코드를 크로스 테넌트로 스캔할 수 있도록 해야 합니다.
2. **수동 테이블 생성 SQL 작성 금지**: `sys_mq_message`의 유일한 공식 DDL 소유자는 Liquibase `database/changelog/common/0001-mq-schema.yaml`입니다. 레거시 `schema.sql`은 더 이상 테이블 생성 주 경로가 아닙니다.
3. **CAS 기반 동시 중복 발송 및 종료 상태 덮어쓰기 방지**: 동일 서비스를 다중 인스턴스로 배포할 때 동일한 `PENDING/FAILED` 배치는 DB 조건부 업데이트 `WHERE id = ? AND status IN (0, 2)`로 `PROCESSING (5)`를 원자 선점하며, 선점에 실패한 인스턴스는 절대 `MessageSender`를 호출하지 않습니다.
4. **부모-자식 Span 위조 없는 비동기 Trace 연계**: 입큐 시 `producer_trace_id`를 기록하고, 릴레이 발송 시 독립 `relayTraceId`를 생성해 `omniMessageId` + `omniProducerTraceId` 헤더로 소비자에게 전달합니다. 로그와 Loki에서는 `msgId`로 생산 → 릴레이 → 소비 3개 Trace를 연결하며, Prometheus 지표 레이블에는 절대 `tenantId`, `businessKey`, `payload`를 넣지 않습니다.

### 5.2 빈출 장애 빠른 진단표

| 장애 현상 | 근본 원인 점검 방향 | 표준 조치 |
|---|---|---|
| 메시지가 장기간 `PENDING (0)` 유지 | 1. 서비스의 `deliveryEnabled`가 비활성화됨; 2. `mqRelayHandler`가 XXL-JOB에 미등록; 3. 도메인 `TenantLine`이 `sys_mq_message`를 오차단 | 런타임 `deliveryEnabled`, XXL-JOB 실행기 하트비트, `TenantTablePolicy` 제외 테이블 확인 |
| 메시지가 `DEAD_LETTER (3)` 진입 | 브로커 연결 불가, `broker_type` 전략 미일치, 직렬화 예외 | `last_error`로 원인 수정 후 `/resend`로 `PENDING` 재설정 또는 `/skip`으로 폐기 확정 |
| 소비자에서 `DuplicateKeyException` 발생 | 브로커가 동일 `msgId`를 최소 1회 재전달 | 정상적인 멱등 차단; `OperLogConsumer` 및 각 도메인 Inbox는 기본 키 충돌 예외만 흡수하고 그 외 예외는 반드시 재전파해 재시도 유도 |

---

## 함께 읽기

- [비동기 메시지와 신뢰성 입문](./mq-principles.kr.md)
- [트랜잭션 Outbox 저장](./mq-outbox.kr.md)
- [지수 백오프와 멱등 소비](./mq-relay.kr.md)
- [데드레터 관리와 수동 복구](./mq-practice.kr.md)
- [MQ 신뢰성 엔지니어링 명세](../mq-reliability.md)
