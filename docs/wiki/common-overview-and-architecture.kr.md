# 0. Common 역량 전체도: 왜 10개 공용 라이브러리로 분리했는가 및 4계층 아키텍처

많은 개발 팀이 마이크로서비스 스캐폴딩을 구축할 때 가장 먼저 저지르는 실수는 MyBatis, Redis, WebFlux, Flowable, XXL-JOB, RocketMQ를 전부 한데 몰아넣은 거대한 `company-common` 단일 모듈을 만드는 것입니다. 그 결과 게이트웨이가 블로킹 Servlet과 데이터베이스 드라이버를 강제로 끌어안게 되고, 비즈니스 서비스가 Flowable 엔진의 수십 개 테이블을 떠안게 되며, 사소한 수정 하나에도 전체 저장소가 다시 빌드됩니다.

이 문서는 **Common 역량 주제(WIKI-08)**의 총론편으로, **L1 기초 입문 → L2 요청 및 이벤트 생명주기 → L3 설계 원칙 → L4 비즈니스 아키텍처 → L5 애플리케이션 아키텍처 → L6 데이터 및 계약 모델 → L7 기술 아키텍처**에 따라 Omni-Stack이 공용 역량을 **10개의 고응집 공용 라이브러리**로 정밀 분리한 이유와, 각 마이크로서비스가 지켜야 할 선택적 도입 레드라인을 설명합니다.

---

## 1. L1 기초 입문: 왜 '거대한 단일 common'을 만들면 안 되는가?

건축에 비유해 보면 이해가 쉽습니다.
- **`omni-common-core`**는 **건축 표준 도면과 인터페이스 규격**입니다(콘센트 규격과 전압 표준만 정의할 뿐 시멘트나 철근은 포함하지 않으며 Spring 프레임워크조차 의존하지 않습니다).
- 나머지 **9개 통합 라이브러리**는 **전문 설비 모듈**(배관, 강전, 약전, 소방, 승강기를 각각 독립 패키징)이며, 각 비즈니스 빌딩(마이크로서비스)이 실제 필요에 따라 장착합니다.

이를 억지로 1개의 거대한 모듈로 합치면 즉시 3대 엔지니어링 사고가 발생합니다.
1. **Servlet vs WebFlux 스레드 모델 충돌**: `omni-gateway`는 Netty 논블로킹 이벤트 루프 위에서 동작하므로, 블로킹 방식의 `omni-common-redis`나 Spring MVC를 잘못 도입하면 고동시성 환경에서 Netty 스레드가 순식간에 기아 상태에 빠집니다.
2. **결재 엔진의 비즈니스 DB 오염**: Flowable을 공용 라이브러리에 넣으면 14개 비즈니스 서비스가 기동할 때마다 엔진 테이블 연결을 시도하게 되어 '오직 `omni-workflow`만 엔진을 호스팅한다'는 경계가 완전히 무너집니다.
3. **순환 의존성과 빌드 눈사태**: 순수 DTO나 예외 클래스 하나만 고쳐도 18개 서비스 전체를 다시 컴파일하고 테스트해야 합니다.

---

## 2. L2 엔드투엔드 생명주기: 하나의 요청과 비동기 이벤트가 Common 모듈을 통과하는 경로

```mermaid
sequenceDiagram
    autonumber
    participant GW as omni-gateway<br/>(common-redis-reactive)
    participant Sec as omni-common-service<br/>(사전 인증 / 신원 / DataScope / XSS)
    participant Web as omni-common<br/>(TraceId / Jackson / 통합 예외)
    participant AOP as omni-common-operlog<br/>(@OperLog 마스킹 애스펙트)
    participant DB as omni-common-mybatis<br/>(TenantLine → DataPermission → 페이지네이션)
    participant Outbox as omni-common-mqlog<br/>(ReliableMessageRelay)
    participant Job as omni-common-job<br/>(XXL-JOB 실행기)

    GW->>Sec: 1. JWT + 리액티브 블랙리스트 검증, X-Gateway-Assertion 주입
    Sec->>Web: 2. 어설션 서명 검증, ServiceIdentityContext 및 MDC traceId 바인딩
    Web->>AOP: 3. Controller 진입 (Jackson 통합 역직렬화 및 XSS 정화 통과)
    AOP->>DB: 4. 비즈니스 실행: tenant_id 및 행 수준 DataScope 자동 결합
    DB->>Outbox: 5. 동일 트랜잭션으로 sys_mq_message (PENDING) 기록
    AOP-->>Outbox: 6. 마스킹된 운영 로그 이벤트 기록
    Outbox-->>Web: 7. 표준 R(T) 응답 반환 및 finally에서 ThreadLocal 정리
    Job->>Outbox: 8. 백그라운드 mqRelayHandler가 10초마다 RocketMQ로 비동기 전달
```

---

## 3. L3 설계 원칙: 순수 계약 커널 + Spring Boot 4 자동 구성

Omni-Stack의 Common 계층은 다음 3가지 설계 철학을 엄격히 준수합니다.

1. **커널의 프레임워크 의존성 제로**: `omni-common-core`는 프로덕션 의존성에 Spring을 포함하지 않으며, 오직 `R<T>`, `PageResult<T>`, `BaseEntity`, 표준 오류 코드, 4대 SPI(`XssConfigProvider`, `ReliableMessageRelay`, `UserJobHandler`, 내부 호출 계약)만 제공하므로 어떤 모듈이 도입해도 전이 의존성 오염이 발생하지 않습니다.
2. **설정보다 관례(`AutoConfiguration.imports`)**: 10개 모듈 중 **8개 통합 라이브러리**가 Spring Boot 4 표준 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`를 통해 즉시 사용 가능(Out-of-the-Box)하게 동작하며, 핵심 Bean(`MybatisPlusInterceptor`, `MessageSender` 등)은 `@ConditionalOnMissingBean`을 사용해 비즈니스 서비스가 깔끔하게 오버라이드할 수 있습니다.
3. **리액티브와 블로킹의 물리적 분리**: `omni-common-redis`(Servlet 블로킹)와 `omni-common-redis-reactive`(WebFlux 리액티브)를 두 개의 독립 아티팩트로 분리해 Maven 의존성 차원에서 혼용을 원천 차단합니다.

---

## 4. L4 비즈니스 아키텍처: 10개 Common 공용 라이브러리 역량 매트릭스

| 모듈 | 역량 그룹 | 핵심 책임 | 주요 소비 서비스 및 금지 구역 |
|---|---|---|---|
| [`omni-common-core`](./common-core.kr.md) | 순수 계약 커널 | `R<T>`, `PageResult<T>`, `BaseEntity`, 비즈니스 예외, XSS/MQ/Job/내부 호출 SPI | 모든 Servlet 서비스; **프로덕션 Spring 의존성 0** |
| [`omni-common`](./common.kr.md) | Web 및 횡단 기반 | Jackson 통합 직렬화(날짜 `yyyy-MM-dd HH:mm:ss` 포함), 전역 예외 처리, `TraceIdFilter`, 3계층 XSS 방어, Feign 재시도, 선택적 관측 | Gateway를 제외한 모든 Servlet 마이크로서비스 |
| [`omni-common-mybatis`](./common-mybatis.kr.md) | 영속성 기반 | MyBatis-Plus 3.5.16, MySQL 드라이버, 기본 페이지네이션 플러그인(서비스별 오버라이드 가능) | DB를 보유한 17개 비즈니스 및 기반 서비스 전체 |
| [`omni-common-redis`](./common-redis.kr.md) | 블로킹 캐시 | Servlet 블로킹 `RedisTemplate`, JSON 직렬화, `RedisUtils` | **Servlet 서비스 전용; Gateway 도입 엄금** |
| [`omni-common-redis-reactive`](./common-redis-reactive.kr.md) | 리액티브 캐시 | WebFlux 리액티브 Redis 의존성 및 기본 타임아웃 YAML(커스텀 자동 구성 없음) | **`omni-gateway`(WebFlux) 전용** |
| [`omni-common-service`](./common-service.kr.md) | 도메인 서비스 보안 키트 | 게이트웨이 HMAC 사전 인증, `ServiceIdentityContext`, 내부 API 검증, `TenantLine`/`DataScope` 조립, Auth 클라이언트, XSS 원격 조회 | **14개 도메인 비즈니스 서비스 직접 도입**; `auth/base/workflow/gateway`는 독립 구성 유지 |
| [`omni-common-operlog`](./common-operlog.kr.md) | 운영 감사 | `@OperLog` 애스펙트, 변경 전후 스냅샷 Diff, `OperLogSanitizer` 27개 필드 마스킹, Outbox 우선 프로듀서 | 13개 비즈니스 서비스; **`omni-auth` 도입 엄금**(보안 감사는 `sys_audit_log` 사용) |
| [`omni-common-job`](./common-job.kr.md) | 분산 스케줄링 | XXL-JOB 3.3.1 실행기, `XxlJobAdminClient`, `@SystemJobMeta` 스캔 및 자동 등록 | 시스템 작업 또는 Outbox 릴레이 등록이 필요한 모든 마이크로서비스 |
| [`omni-common-mqlog`](./common-mqlog.kr.md) | 신뢰 비동기 메시지 | `ReliableMessageTemplate`, CAS 상태 머신 릴레이, `RocketMqMessageSender`, 관리 조회 엔드포인트, Outbox 지표 | **Outbox를 도입한 14개 서비스** |
| [`omni-common-workflow`](./common-workflow.kr.md) | 워크플로 엔진 캡슐화 | Flowable 8.0.0 자동 구성 및 결재 핵심 SPI | **`omni-workflow` 단독 점유; 나머지 17개 서비스 도입 엄금** |

---

## 5. L5 애플리케이션 아키텍처: Maven Reactor 의존성 계층 및 레드라인 격리도

```mermaid
flowchart TB
    subgraph L0["Layer 0: 순수 계약 커널 (타 com.omni 의존성 없음)"]
        Core["omni-common-core"]
        Job["omni-common-job"]
        RReactive["omni-common-redis-reactive"]
    end

    subgraph L1["Layer 1: 단일 책임 역량 통합 라이브러리"]
        Common["omni-common"]
        MyBatis["omni-common-mybatis"]
        Redis["omni-common-redis"]
        OperLog["omni-common-operlog"]
        MqLog["omni-common-mqlog<br/>(optional common-job)"]
        WF["omni-common-workflow"]
    end

    subgraph L2["Layer 2: 도메인 서비스 조합 키트"]
        Svc["omni-common-service<br/>(신원/테넌트/DataScope/XSS/내부 호출)"]
    end

    subgraph Consumers["Layer 3: 4개 유형 마이크로서비스 소비자"]
        GW["omni-gateway (WebFlux)<br/>common-redis-reactive만 의존"]
        WFSvc["omni-workflow (8103)<br/>common-workflow 단독 점유"]
        AuthSvc["omni-auth (8100)<br/>common-operlog 도입 엄금"]
        Domain["14개 비즈니스 도메인 서비스<br/>common-service + 선택적 mqlog/job/operlog"]
    end

    Core --> Common
    Core --> MyBatis
    Core --> Redis
    Core --> OperLog
    Core --> MqLog
    Core --> WF
    Job -.optional.-> MqLog

    Core --> Svc
    Common --> Svc
    MyBatis --> Svc
    Redis --> Svc

    RReactive --> GW
    WF --> WFSvc
    MyBatis --> AuthSvc
    Redis --> AuthSvc
    MqLog --> AuthSvc
    Svc --> Domain
    MqLog --> Domain
    Job --> Domain
    OperLog --> Domain
```

> [!WARNING]
> **Maven 빌드 순서 및 의존성 철칙**: 백엔드 빌드 시에는 반드시 저장소 루트 또는 `omni-backend/`에서 `./mvnw clean install`을 실행하여 Maven Reactor가 실제 의존성 토폴로지에 따라 `omni-common-core`를 먼저 설치하고, 이어서 나머지 9개 공용 라이브러리를 설치한 뒤 비즈니스 마이크로서비스를 컴파일하도록 해야 합니다. `omni-gateway`에 Servlet / 블로킹 Redis 모듈을 도입하거나, 일반 비즈니스 서비스에 `omni-common-workflow`를 도입하는 것은 엄격히 금지됩니다.

---

## 6. L6 데이터 및 계약 아키텍처: 전 플랫폼 표준 데이터 봉투와 기본 엔티티 모델

Common 계층을 통해 합류하는 모든 마이크로서비스는 4가지 핵심 데이터 계약을 공유하므로, 프론트엔드와 서비스 간 호출에서 모듈별 별도 어댑터 로직을 작성할 필요가 없습니다.

| 계약 유형 | 핵심 클래스 / 구조 | 필수 제약 |
|---|---|---|
| **표준 HTTP 응답 봉투** | `R<T> { code, message, data, timestamp }` | 모든 Controller는 반드시 `R<T>` 반환; 페이지네이션 응답은 `R<PageResult<T>>` 고정; 프론트엔드 타입은 `src/types/api.ts`에만 단일 정의 |
| **표준 감사 기본 클래스** | `BaseEntity { id, createTime, updateTime, createBy, updateBy, deleted, version }` | 모든 `Serializable` 클래스는 `serialVersionUID` 필수 선언; 시각 포맷은 `yyyy-MM-dd HH:mm:ss` 통일 |
| **신뢰 메시지 아웃박스** | `sys_mq_message`(Liquibase `common/0001-mq-schema.yaml`) | 명시적 `tenant_id`, 6상태 CAS, `producer_trace_id`, 전 플랫폼 14개 DB 동일 스키마 |
| **운영 로그 페이로드** | `OperLogMessage { eventId, tenantId, module, before, after, diff }` | 저장 전 `OperLogSanitizer` 마스킹 적용, `eventId`로 `omni-base` 멱등 소비 보장 |

---

## 7. L7 기술 아키텍처: 5대 핵심 SPI 확장 포인트와 온보딩 자가 점검

신규 비즈니스 마이크로서비스가 Omni-Stack에 합류할 때는 인터셉터나 필터 코드를 복사·붙여넣기하지 않고 아래 표준 SPI만 구현하면 전체 기반 역량을 자동으로 획득합니다.

| 확장 목표 | 구현 인터페이스 / 애노테이션 | 자동 구성 효과 |
|---|---|---|
| **3계층 XSS 방어** | `XssConfigProvider` SPI 구현(또는 `omni-common-service` 도입으로 Auth 원격 조회 재사용) | `omni-common`이 요청 필터 + Jackson 역직렬화 정화기 자동 등록 |
| **멀티테넌트 자동 필터링** | `TenantTablePolicy` Bean 선언 + `omni.service.tenant.enabled=true` 활성화 | `ServicePersistenceAutoConfiguration`이 `TenantLineInnerInterceptor` 자동 결합(`sys_mq_message` 제외) |
| **행 수준 데이터 권한** | 도메인 `MultiDataPermissionHandler` 선언 + `omni.service.data-scope.enabled=true` 활성화 | `PaginationInnerInterceptor`보다 반드시 먼저 실행되어 페이지 총건수 유출 방지 |
| **신규 MQ 브로커 어댑팅** | `MessageSender` 전략 인터페이스 구현(`broker_type` 기준 라우팅) | `MqMessageRelayService` 릴레이 및 백오프 로직 수정 불필요 |
| **신규 예약 작업 연동** | 시스템 작업은 `@XxlJob` + `@SystemJobMeta` 이중 선언; 개인 작업은 `UserJobHandler` 구현 및 Bean 이름과 `type_code` 일치 | 기동 시 자동 스캔·등록되어 플랫폼 통합 작업 관리 콘솔에 편입 |

---

## 다음 읽기

모듈별 소스 코드와 설정 상세 살펴보기:
- [omni-common-core](./common-core.kr.md) · [omni-common](./common.kr.md) · [omni-common-service](./common-service.kr.md)
- [omni-common-mybatis](./common-mybatis.kr.md) · [omni-common-redis](./common-redis.kr.md) · [omni-common-redis-reactive](./common-redis-reactive.kr.md)
- [omni-common-operlog](./common-operlog.kr.md) · [omni-common-job](./common-job.kr.md) · [omni-common-mqlog](./common-mqlog.kr.md) · [omni-common-workflow](./common-workflow.kr.md)
