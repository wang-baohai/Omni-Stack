# 7. 관측 가능성 4계층 아키텍처, 포트 격리 및 3대 기둥 데이터 모델

앞선 7편에서는 '대시보드 하나만 설치해서는 왜 부족한가'부터 메트릭, 분산 추적, 로그 연계, Alertmanager 알림, 실전 장애 대응까지 살펴보았습니다. 이 문서는 **관측 가능성 주제(WIKI-10)**의 종합 정리편으로, **L4 비즈니스 아키텍처 → L5 애플리케이션 아키텍처 → L6 데이터 아키텍처 → L7 기술 아키텍처**에 따라 Omni-Stack의 관측 청사진, 관리 포트 물리 격리, 7대 내장 Grafana 대시보드, 저카디널리티 메트릭 계약을 체계적으로 정리합니다.

---

## 1. L2 엔드투엔드 장애 진단 흐름: 알림 발화부터 코드 라인 특정까지

관측 가능성의 궁극적인 가치는 화면 가득 그래프를 그리는 것이 아니라, 운영 장애 발생 시 원인 파악 경로를 **3분 이내 폐루프**로 단축하는 데 있습니다.

```mermaid
sequenceDiagram
    autonumber
    participant Prom as Prometheus (alerts.yml 평가)
    participant AM as Alertmanager UI (4개 국어 :9093)
    actor OnCall as 당직 엔지니어
    participant Graf as Grafana (7대 대시보드)
    participant Tempo as Grafana Tempo (Trace)
    participant Loki as Grafana Loki (ECS Log)

    Prom->>AM: 1. 알림 발화 (예: Outbox 데드레터 / 5xx 급증 / P95 초과)
    AM-->>OnCall: 2. 라우팅 그룹 알림 전달 (한/영/일/중 네이티브 UI 지원)
    OnCall->>Graf: 3. Platform Overview 열기 → Service RED / MQ & Outbox 드릴다운
    Graf-->>OnCall: 4. 이상 서비스, 라우트 템플릿, 장애 시간대 특정
    OnCall->>Tempo: 5. 오류 상태 또는 고지연 조건으로 Trace 필터링, 느린 Span/실패 하위 호출 특정
    Tempo-->>OnCall: 6. traceId 복사 (비동기 메시지는 msgId + producerTraceId 추가 조회)
    OnCall->>Loki: 7. service.name + traceId로 ECS JSON 예외 스택 및 비즈니스 컨텍스트 정밀 조회
```

---

## 2. L4 비즈니스 아키텍처: SLO 계약과 7대 내장 Grafana 대시보드 지도

### 2.1 7개 읽기 전용 자동화 대시보드의 비즈니스 책임

`observability/grafana/dashboards/`는 Provisioning을 통해 기동 시 7개의 읽기 전용 대시보드를 자동 로드하며, 인프라부터 ERP/MQ/워크플로 핵심 비즈니스 경로까지 포괄합니다.

| 대시보드 이름 | 대상 역할 | 핵심 관측 차원 및 비즈니스 패널 |
|---|---|---|
| **Platform Overview** | 당직 총괄 / 아키텍트 | 전체 플랫폼 서비스 가동 상태(UP/DOWN), 전역 QPS, 5xx 오류율, 핵심 지연 시간 개요 |
| **Service RED** | 비즈니스 개발자 / SRE | **20개 패널**(범용 Rate/Errors/Duration 3개 패널 + **ERP 특화 관측 17개 패널**: 구매 품질검사/반품, 재고 제로 잔차, 기초 개시 및 전환, 실사 대기/처리, 제조 품질검사/공정 원가, 급여 배치/지급, 은행 대사, 외부 세무 대사/기표, 프로젝트 수익성 집계) |
| **JVM and Pools** | 성능 튜닝 엔지니어 | 힙 메모리/GC 정지, 스레드 및 데드락, HikariCP DB 커넥션 풀 활성/대기 수 |
| **Feign Clients** | 마이크로서비스 개발자 | 서비스 간 내부 동기 호출 성공률, 지연 분포 및 서킷 브레이커 폴백 현황 |
| **MQ and Outbox** | 플랫폼 및 비즈니스 운영 | **5개 패널**: Outbox 대기/실패/데드레터 적체, 최장 미발송 메시지 경과 시간, `omni_inbox_operations_total` 및 창고 품질검사 후속 복구 상태 |
| **Workflow** | 프로세스 및 행정 운영 | 프로세스 기동/결재 처리량, 대기 적체(`omni_workflow_approval_backlog`), 단건 결재 및 엔드투엔드 소요 시간 |
| **Database Migrations** | 릴리스 담당자 / DBA | 일회성 마이그레이터 `omni-db-migrator`가 Pushgateway로 보고한 마이그레이션 결과, 소요 시간, 스키마 버전 |

### 2.2 운영 SLO 보정 프레임워크

`observability/prometheus/alerts.yml`의 `5%`, `1s`, `2s`, `85%`는 로컬 데모용 예시 임계값일 뿐입니다. 운영 출시 전에는 각 핵심 사용자 여정마다 독립 SLO 카드를 수립해야 합니다. 헬스 체크와 클라이언트 자발적 취소를 제외한 **유효 요청 SLI**를 정의하고, 시간 가용률과 혼동하지 않는 요청 수 기반 **30일 오류 예산**을 산정하며, **고속 소진(1h / 14.4x) + 저속 소진(6h / 6x)** 이중 윈도우 번레이트(Burn Rate) 알림을 연동합니다.

---

## 3. L5 애플리케이션 아키텍처: 비즈니스 포트 vs 관리 포트 격리 및 수집 토폴로지

```mermaid
flowchart TB
    subgraph Apps["18개 마이크로서비스 + 1개 마이그레이터 (컨테이너 비즈니스 포트 8080 통일)"]
        A1["상주 마이크로서비스 관리 포트<br/>MANAGEMENT_SERVER_PORT: 19900–19917<br/>/actuator/prometheus (내부망 전용)"]
        A2["Micrometer / OTel Tracer<br/>OTLP HTTP (기본 비활성, 명시적 샘플링 활성화)"]
        A3["Logback ECS JSON → stdout"]
        A4["omni-db-migrator (일회성 작업)<br/>종료 직전 마이그레이션 지표 푸시"]
    end

    subgraph Collectors["수집 및 집계 계층 (observability profile 온디맨드 활성)"]
        Prom["Prometheus<br/>199xx 관리 포트 + Node/cAdvisor 스크래핑"]
        PGW["Pushgateway<br/>일회성 마이그레이터 지표 수신"]
        OTel["OpenTelemetry Collector<br/>4318 Trace 수신/배치 처리"]
        Alloy["Grafana Alloy<br/>OMNI_COMPOSE_PROJECT 기준 컨테이너 로그 필터"]
    end

    subgraph StorageUI["저장, 시각화 및 4개 국어 알림"]
        Tempo["Grafana Tempo<br/>로컬 보존 24h"]
        Loki["Grafana Loki<br/>로컬 보존 7d"]
        Grafana["Grafana<br/>7대 읽기 전용 대시보드 + Explore"]
        AM["Alertmanager + 네이티브 4개 국어 UI (:9093)<br/>/zh-CN /en-US /ja-JP /ko-KR"]
    end

    A1 -->|"내부망 주기적 스크래핑"| Prom
    A4 -->|"Push"| PGW --> Prom
    A2 --> OTel --> Tempo --> Grafana
    A3 --> Alloy --> Loki --> Grafana
    Prom --> Grafana
    Prom -->|"alerts.yml 평가"| AM
```

### 아키텍처 격리 필수 제약

1. **비즈니스 포트와 관리 포트의 물리적 분리**: 모든 마이크로서비스 컨테이너의 비즈니스 포트는 `8080`(호스트 매핑 `8100–8117`)이며, Actuator 관리 포트는 별도 포트 **`19900–19917`**로 고정됩니다. 관리 포트는 **절대 게이트웨이를 경유하지 않고 호스트 공용망에 노출하지 않으며**, Docker 내부 네트워크에서만 Prometheus가 스크래핑합니다.
2. **기본 추가 오버헤드 제로(Opt-in)**: 관측 백엔드는 Compose `observability` 프로파일로 제어되며, 애플리케이션 기본값은 `OTLP_EXPORT_ENABLED=false` 및 `TRACING_SAMPLING_PROBABILITY=0.0`입니다. 관측 스택을 띄우지 않은 상태에서는 차단이나 연결 경고가 전혀 발생하지 않습니다.
3. **네이티브 4개 국어 Alertmanager UI(ADR-0006)**: 공식 v0.30.1 Elm 소스에서 4개 국어 정적 UI를 빌드해 동일한 `alertmanager:9093` 백엔드로 프록시하며, 언어 전환 시 Hash 라우트와 필터 조건을 유지하고 API 및 상태 열거값도 업스트림과 100% 호환됩니다.

---

## 4. L6 데이터 아키텍처: 3대 기둥 연관 모델과 저카디널리티 메트릭 레드라인

### 4.1 Metrics × Traces × Logs 연관 모델(ER)

```mermaid
erDiagram
    TRACE_SPAN ||--o{ LOG_ENTRY : "correlates_by_trace_id"
    TRACE_SPAN ||--o| OUTBOX_MESSAGE : "records_producer_trace_id"
    OUTBOX_MESSAGE ||--o{ RELAY_CONSUMER_SPAN : "correlates_by_msg_id"
    METRIC_SERIES ||--o{ ALERT_EVENT : "evaluated_by_promql"

    METRIC_SERIES {
        string metric_name "omni_* / http_server_requests_seconds"
        string service_name "low-cardinality fixed enum"
        string uri_template "route template, no raw URL with IDs"
        string result_enum "closed enum: success/failed/retry"
    }
    TRACE_SPAN {
        string trace_id PK "W3C traceparent 32-hex"
        string span_id PK
        string parent_span_id
        string service_name
        int duration_ms
    }
    LOG_ENTRY {
        datetime timestamp
        string service_name
        string trace_id FK
        string msg_id "async message correlation key"
        string message "sanitized ECS JSON"
    }
    OUTBOX_MESSAGE {
        string msg_id PK
        string producer_trace_id FK
        string destination "bindingName"
    }
```

### 4.2 메트릭 레이블 화이트리스트와 고카디널리티 금지 목록

Prometheus 시계열 데이터베이스의 최대 안정성 위협은 **고카디널리티 레이블 폭발(Cardinality Explosion)**입니다. Omni-Stack은 커스텀 메트릭에 엄격한 반입 기준을 적용합니다.

| 분류 | 허용되는 저카디널리티 레이블(화이트리스트) | **레이블 삽입이 엄격히 금지된 고카디널리티 필드(레드라인)** |
|---|---|---|
| **공통 차원** | `service.name`, `environment`, `instance` | `tenantId`, `userId`, `username` |
| **HTTP 차원** | `method`, 라우트 템플릿(예: `/api/finance/vouchers/{id}`), `status` | 실제 전표 번호/ID가 포함된 원시 URL, 요청 본문, 클라이언트 IP |
| **비즈니스 및 MQ 차원** | `destination`, 코드에 닫힌 열거형 `operation / result / status / direction / currency`, 통제된 `schema version` | `businessKey`, 전표 번호, 외부 세금계산서 번호, 메시지 `payload`, 동적 SQL, 테이블명, 연결 문자열 |

> [!TIP]
> **통계 추세와 개별 전표 상세를 동시에 추적하려면 어떻게 해야 하나요?**
> 황금 분업 원칙은 **Metrics는 집계 카운트와 알림(저카디널리티)을 담당하고, Logs & Traces는 개별 전표와 상세 정보(`service.name + traceId / msgId / 전표 번호` 기준 Loki 드릴다운)를 담당**하는 것입니다. 예를 들어 재무 세무 대사 패널은 `omni_finance_tax_reconciliation_total{result="aligned|review_required"}`만 집계하고, 이상이 감지되면 `inputSha256`과 `traceId`로 Loki에서 개별 세금계산서 상세를 조회합니다.

---

## 5. L7 기술 아키텍처: W3C 전파, 비동기 단절 브리징 및 운영 하드닝 체크리스트

### 5.1 동기 W3C 전파와 비동기 MQ 3구간 추적

- **동기 경로**: 게이트웨이와 Feign 호출 전반에 표준 **W3C `traceparent`** 헤더로 컨텍스트를 전파합니다. `X-Trace-Id`는 하위 호환용 응답 헤더로만 유지되어 프론트엔드 오류 팝업에서 사용자가 장애 문의를 접수할 때 표시됩니다.
- **비동기 경로**: MQ 전달은 대기, 재시도, 데드레터 복구까지 수 시간이 걸릴 수 있으므로 무리하게 긴 동기 부모-자식 Span을 위조하지 않습니다. 입큐 시 `producer_trace_id`를 저장하고, 릴레이 시 독립 `relayTraceId`를 생성해 `omniMessageId` + `omniProducerTraceId` 메시지 헤더로 소비자에게 전달함으로써 `msgId`가 3개의 독립 Trace를 매끄럽게 연결합니다.

### 5.2 로컬 검증 vs 운영 하드닝 점검표

| 하드닝 항목 | 로컬 기본 구성(개발 검증 전용) | 운영 출시 필수 강화 조치 |
|---|---|---|
| **컨테이너 로그 수집 권한** | Alloy가 Docker socket을 읽기 전용 마운트 | 제한된 로그 에이전트/DaemonSet 및 최소 권한 독립 수집 노드로 전환 |
| **자격증명 및 접근 제어** | Grafana 기본 로컬 계정, 내부망 비 TLS | `.env`/Secret으로 강력한 비밀번호 주입, SSO/TLS 활성화, 관리 포트와 관측 컴포넌트 공용망 노출 전면 금지 |
| **Pushgateway 보안** | 내부망 무인증 푸시 | TLS + 기본 인증/IP 화이트리스트 적용, 마이그레이터만 푸시 허용 |
| **데이터 보존 및 샘플링** | Prometheus 7d, Loki 7d, Tempo 24h | 용량 계획에 맞춰 원격 오브젝트 스토리지, 테일 샘플링(Tail Sampling) 및 서비스별 샘플링 비율 구성 |

---

## 함께 읽기

- [관측 가능성 입문](./observability-principles.kr.md)
- [메트릭 체계와 비즈니스 대시보드](./observability-metrics.kr.md)
- [분산 추적과 비동기 연계](./observability-tracing.kr.md)
- [알림과 4개 국어 Alertmanager](./observability-alerts.kr.md)
- [관측 가능성 운영 및 유지보수 명세](../observability.md)
