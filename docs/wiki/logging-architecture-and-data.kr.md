# 7. 통합 로그 4계층 아키텍처, 3트랙 거버넌스 매트릭스 및 데이터 모델

앞선 6편에서는 런타임 로그, 운영 로그, 보안 감사의 차이, 컨테이너 로그 수집 파이프라인, 변경 Diff 마스킹, 실전 장애 추적을 하나씩 다루었습니다. 이 문서는 **통합 로그 주제(WIKI-11)**의 종합 아키텍처 레퍼런스로, **L4 비즈니스 아키텍처 → L5 애플리케이션 아키텍처 → L6 데이터 아키텍처 → L7 기술 아키텍처**에 따라 3종 로그의 역할 분담 매트릭스, 콜드/핫 아카이빙, 민감 정보 유출 제로 가드를 정리합니다.

---

## 1. L2 엔드투엔드 비즈니스 흐름: 하나의 비즈니스 쓰기 요청이 3트랙 로그를 생성하는 과정

처음 접하는 개발자들은 '컨테이너 콘솔 로그가 있는데 왜 `@OperLog`와 `sys_audit_log`가 따로 필요한가?'라고 묻곤 합니다. 아래는 인증과 비즈니스 변경이 이어지는 전체 경로에서 3트랙 로그가 각기 어떤 책임과 저장 경로를 갖는지 보여줍니다.

```mermaid
sequenceDiagram
    autonumber
    actor User as 테넌트 작업자
    participant GW as omni-gateway (8102)
    participant Auth as omni-auth (8100)
    participant Biz as 비즈니스 서비스 (예: omni-crm :8104)
    participant Alloy as Alloy → Loki
    participant Base as omni-base (8101)

    User->>GW: 1. 비밀번호/SSO 로그인
    GW->>Auth: 인증 요청 전달
    Auth->>Auth: sys_audit_log 기록 (보안 감사 사실)<br/>@OperLog 사용 엄금
    Auth-->>Alloy: stdout으로 ECS JSON 런타임 로그 출력 (traceId 포함)
    User->>GW: 2. 고객 등급 수정 (Bearer JWT 포함)
    GW->>Biz: X-Tenant-Id + traceparent 전달
    Biz->>Biz: 비즈니스 메서드 실행 + @OperLog 애스펙트가 변경 전/후 스냅샷 포착
    Biz->>Biz: OperLogSanitizer 민감 필드 마스킹 → 로컬 Outbox 기록
    Biz-->>Alloy: stdout으로 ECS JSON 런타임 로그 출력 (traceId 포함)
    Biz-->>Base: RocketMQ 비동기 전달 operlog-out-0 → operlog-topic
    Base->>Base: OperLogConsumer가 eventId 기준 멱등으로 sys_oper_log 저장
```

---

## 2. L4 비즈니스 아키텍처: 3트랙 로그 거버넌스 매트릭스와 서비스 적용 범위

| 로그 트랙 | 비즈니스 목적 및 대상 | 저장 매체 및 보존 정책 | 현재 서비스 적용 범위 및 필수 제약 |
|---|---|---|---|
| **트랙 1: 런타임 로그(Runtime Log)** | 개발·운영 장애 진단: 예외 스택, 소요 시간, 의존 호출 컨텍스트 | 컨테이너 stdout → Alloy가 `OMNI_COMPOSE_PROJECT` 필터링 → Loki(로컬 기본 7일) | 전체 18개 마이크로서비스 + 마이그레이터가 **ECS 8.11 구조화 JSON** 일괄 출력 |
| **트랙 2: 운영 로그(Operation Log)** | 비즈니스 관리자 및 내부 통제 감사: 누가 언제 어떤 전표의 어떤 필드를 바꿨는지 추적 | `@OperLog` 애스펙트 → Outbox → RocketMQ → `omni_base.sys_oper_log`(콜드/핫 아카이빙) | 13개 POM이 `omni-common-operlog` 도입(9개 서비스가 `@OperLog` 선언: `base / crm / srm / procurement / asset / master / inventory / finance / sales`, `workflow / flight / pricing / booking`은 라이브러리 역량 보유); `manufacturing / project / hr`는 미도입 |
| **트랙 3: 보안 감사 로그(Security Audit)** | 보안 컴플라이언스 및 리스크 관리: 로그인 성공/실패, 로그아웃, 강제 퇴출, 토큰 폐기, 소셜 연동 | `omni_auth.sys_audit_log`(로그인 기록은 해당 테이블의 읽기 전용 프로젝션 뷰) | **`omni-auth` 전용이며 `omni-common-operlog` 및 `@OperLog` 도입 엄금**, 인증 흐름과 업무 운영 로그의 의미 혼동 차단 |

---

## 3. L5 애플리케이션 아키텍처: 상호 무간섭 3대 수집·이송 파이프라인

```mermaid
flowchart TB
    subgraph Pipe1["파이프라인 A: 런타임 로그 (비즈니스 무침투)"]
        A1["각 마이크로서비스 Logback ECS JSON stdout<br/>TraceIdFilter가 MDC traceId 관리"] --> A2["Docker 컨테이너 로그"]
        A2 --> A3["Grafana Alloy<br/>com.docker.compose.project=OMNI_COMPOSE_PROJECT 필터"]
        A3 --> A4["Grafana Loki (저장 및 LogQL 조회)"]
    end

    subgraph Pipe2["파이프라인 B: 운영 로그 (AOP + Outbox 비동기 디커플링)"]
        B1["Controller @OperLog 애스펙트<br/>변경 전/후 스냅샷 + Diff"] --> B2["OperLogSanitizer<br/>27개 민감 필드 + 휴대폰/이메일/자격증명 마스킹"]
        B2 --> B3["OperLogProducer<br/>ReliableMessageRelay로 Outbox 우선 기록, 미존재 시 StreamBridge 폴백"]
        B3 --> B4["RocketMQ operlog-topic"]
        B4 --> B5["omni-base OperLogConsumer<br/>eventId 고유 제약 멱등으로 sys_oper_log 저장"]
        B5 --> B6["operLogArchiveHandler (XXL-JOB)<br/>주기적 콜드/핫 아카이빙"]
    end

    subgraph Pipe3["파이프라인 C: 인증 보안 감사 (Auth 독립 폐루프)"]
        C1["omni-auth 로그인 / OAuth2 / 강제 퇴출 이벤트"] --> C2["omni_auth.sys_audit_log 직접 기록"]
        C2 --> C3["콘솔 '로그인 로그' 읽기 전용 프로젝션 조회"]
    end
```

### 아키텍처 디커플링 핵심 포인트

- **비즈니스 무차단**: `OperLogProducer.send()`는 내부적으로 전송 예외를 포착해 경고 로그(`log.warn`)로 폴백하므로, 운영 로그 발행 실패가 주 비즈니스 API를 롤백하거나 차단하지 않습니다.
- **프로젝트 간 간섭 제로**: Alloy는 `com.docker.compose.project` 레이블로 현재 Compose 프로젝트의 컨테이너만 정밀 필터링해 호스트의 다른 Docker 프로젝트 로그를 잘못 수집하지 않습니다.
- **Trace 자동 정렬**: `TraceIdFilter`는 모든 요청 진입점에서 W3C `traceId`를 MDC에 주입하고 `finally`에서 정리합니다. 트레이싱이 활성화된 경우 Tempo 분산 추적과 동일한 `traceId`를 공유해 Grafana 로그에서 분산 추적으로 원클릭 이동할 수 있습니다.

---

## 4. L6 데이터 아키텍처: ECS 런타임 로그 계약 × 운영/감사 테이블 ER 모델

```mermaid
erDiagram
    sys_oper_log ||--o| sys_oper_log_archive : "archived_by_xxl_job"
    sys_audit_log ||--o| login_log_projection : "readonly_view"

    sys_oper_log {
        bigint id PK
        bigint tenant_id "mandatory tenant query isolation"
        varchar event_id UK "OperLogConsumer idempotency key"
        varchar module_name
        varchar business_type "CREATE/UPDATE/DELETE/EXPORT"
        varchar operator_name
        varchar request_uri
        text before_snapshot "sanitized before-change JSON"
        text after_snapshot "sanitized after-change JSON"
        text diff_summary "field-level change diff"
        tinyint status "1=success, 0=failed"
        varchar trace_id "correlates Loki / Tempo"
        datetime oper_time "yyyy-MM-dd HH:mm:ss"
    }
    sys_oper_log_archive {
        bigint id PK
        bigint tenant_id
        varchar event_id UK
        datetime oper_time
        datetime archived_at
    }
    sys_audit_log {
        bigint id PK
        bigint tenant_id
        varchar event_type "LOGIN_SUCCESS/LOGIN_FAIL/LOGOUT/KICK"
        bigint user_id
        varchar username
        varchar client_ip
        varchar user_agent
        tinyint success
        datetime created_at
    }
```

### 런타임 로그 ECS 8.11 표준 필드 계약

| ECS 필드 | 의미 및 출처 | 보안 제약 |
|---|---|---|
| `@timestamp` | ISO-8601 정밀 타임스탬프 | UTC / 로컬 설정 시간대 통일, 컨테이너 간 시간축 정렬 지원 |
| `service.name` | Spring 애플리케이션명(예: `omni-finance`) | 저카디널리티 고정값, Loki 핵심 스트림 레이블 |
| `log.level` | `INFO / WARN / ERROR` | 운영 기본값 `INFO`, 디스크 고갈 방지를 위해 상시 `DEBUG` 금지 |
| `trace.id` / `span.id` | Micrometer / OTel MDC 주입 | 호환용 `X-Trace-Id` 존재가 Tempo 샘플링 완료를 뜻하지는 않음 |
| `message` / `error.stack_trace` | 구조화 로그 본문 및 예외 스택 | **비밀번호, JWT, Cookie, Authorization, 전체 요청 본문, 원시 비밀키 출력 엄금** |

---

## 5. L7 기술 아키텍처: 마스킹 화이트리스트 방어선, 멱등 소비 및 처리량 보호

### 5.1 `OperLogSanitizer` 기록 전 마스킹 메커니즘

`OperLogSanitizer`는 Outbox/MQ로 직렬화되기 **직전**에 필드 단위 및 정규식 정화를 완료하므로, 평문 민감 정보가 Outbox 테이블에도, RocketMQ 브로커에도, `sys_oper_log`에도 남지 않습니다.
- **27개 내장 차단 필드**(대소문자 무시 매칭): 인증 자격증명(`password / passwd / pwd / credential / authorization / token / accesstoken / refreshtoken / secret / clientsecret`)과 개인/영업 기밀(`idcard / identityno / address / content / remark(s) / note(s) / description / customername / contactname / leadname / companyname / fullname / opportunityname / subject / reason`)을 포함합니다.
- **정규식 2차 안전망**: 휴대전화 번호, 이메일, 일반 Bearer/Secret 패턴을 자동 마스킹합니다.
- **확장 개발 레드라인**: PII나 재무 기밀을 포함한 비즈니스 필드를 새로 추가할 때는 반드시 마스킹 규칙을 함께 확장하고 단위 테스트 부정 케이스를 추가해야 합니다.

### 5.2 4대 엔지니어링 구현 철칙

1. **`System.out.println` 및 `e.printStackTrace()` 금지**: 모든 백엔드 코드는 `@Slf4j` 파라미터 플레이스홀더를 강제 사용해 모든 로그가 ECS JSON 포맷으로 Alloy에 정확히 파싱되고 `traceId`가 부착되도록 합니다.
2. **`omni-auth`의 `@OperLog` 사용 금지**: 인증 행위는 반드시 `sys_audit_log`를 사용해야 `omni-base`나 RocketMQ 장애 상황에서도 보안 로그인 감사가 로컬 권위 DB에 100% 보존됩니다.
3. **`DuplicateKeyException`만 흡수**: `OperLogConsumer`는 `operlog-topic` 소비 시 `event_id` 고유 인덱스로 중복을 차단합니다. 기본 키 충돌은 최소 1회 재전달이므로 조용히 ACK 처리하고, DB 연결 실패 등 기타 예외는 반드시 그대로 던져 브로커 재시도를 유도합니다.
4. **콜드/핫 분리로 핫 테이블 보호**: `omni-base`는 `operLogArchiveHandler` 시스템 예약 작업으로 기한이 지난 운영 로그를 아카이브 테이블로 이관해 수천만 건의 로그가 일상 테넌트 조회와 백업 속도를 저하시키지 않도록 합니다.

---

## 함께 읽기

- [런타임/운영/감사 로그 구분](./logging-principles.kr.md)
- [컨테이너 로그와 추적 수집](./logging-pipeline.kr.md)
- [운영 로그 Diff와 마스킹](./logging-audit.kr.md)
- [로그 조회와 원인 추적](./logging-practice.kr.md)
- [관측 가능성 4계층 아키텍처와 3대 기둥 모델](./observability-architecture-and-data.kr.md)
