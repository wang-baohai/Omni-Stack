# 8. 분산 예약 작업 4계층 아키텍처, 서비스 간 실행기 및 이중 DB 일관성

앞선 7편에서는 알람 시계 비유부터 XXL-JOB 트리거 메커니즘, 시스템 작업과 개인 작업 이중 트랙 모델, 워크스페이스 실전 조작까지 살펴보았습니다. 이 문서는 **분산 예약 작업 주제(WIKI-13)**의 종합 아키텍처 레퍼런스로, **L4 비즈니스 아키텍처 → L5 애플리케이션 아키텍처 → L6 데이터 아키텍처 → L7 기술 아키텍처**에 따라 전 플랫폼 시스템 스케줄링 지도, 이중 DB 보상 상태 머신, 확장 개발 철칙을 정리합니다.

---

## 1. L4 비즈니스 아키텍처: 시스템 작업 × 개인 작업 이중 트랙 역량 매트릭스

엔터프라이즈 플랫폼에서 '플랫폼 백그라운드 운영 배치'와 '직원이 본인용으로 만든 알림/내보내기 작업'을 한 스케줄링 테이블에 섞어 두면 심각한 권한 통제 실패를 초래합니다. Omni-Stack은 스케줄링 역량을 물리적·권한적으로 완전히 분리된 두 트랙으로 나눕니다.

| 비교 항목 | 트랙 A: 시스템 작업(System Job) | 트랙 B: 개인 작업(User Job / 내 작업) |
|---|---|---|
| **대상 및 소유권** | 플랫폼 운영 및 각 비즈니스 마이크로서비스 백그라운드 배치(개별 서비스 귀속) | 일반 테넌트 직원이 워크스페이스에서 셀프 생성하는 예약 알림·업무 도우미(`tenantId + createBy` 귀속) |
| **등록 방식** | 코드에 `@XxlJob` + `@SystemJobMeta` 이중 애노테이션 선언, 기동 시 자동 스캔 등록 | 사용자가 '내 워크스페이스'에서 양식 입력, `omni-base`가 로컬 DB 기록 후 `XxlJobAdminClient`로 등록 |
| **권한 가드** | 관리 API에 `job:system-job:list/manage` 강력 검증 | **`@PreAuthorize` 추가 엄금**; 모든 엔드포인트에서 행 단위 `MyJobController.verifyOwnership(id, tenantId, username)` 강제 |
| **XXL-JOB Handler** | 작업마다 독립 `handlerName` 보유(서비스 실행기 AppName으로 격리) | **모든 개인 작업이 단일 진입점 `userJobExecuteHandler` 공유**, JSON `executorParam`의 `jobType`으로 라우팅 |
| **로그 저장소** | XXL-JOB Admin 스케줄링 로그 직접 조회 | `omni_base.sys_user_job_log`에 저장, 부모 작업 소유권 기준으로 워크스페이스에 표시 |

### 전 플랫폼 내장 시스템 작업 전체 카탈로그

| 소속 서비스 | 실행기 Handler(`@XxlJob`) | 스케줄링 책임 및 비즈니스 의미 |
|---|---|---|
| **14개 Outbox 서비스**(공통) | `mqRelayHandler` | 10초마다(`0/10 * * * * ?`) 각 DB의 `sys_mq_message`를 스캔해 Transactional Outbox 비동기 신뢰 전달 구동 |
| **`omni-base`(8101)** | `operLogArchiveHandler` | 콜드 데이터 운영 로그를 주기적으로 아카이빙해 핫 테이블 크기를 억제하고 감사 조회 성능 유지 |
| **`omni-inventory`(8109)** | `warehouseReceiptRetryHandler` | 입고 대기/예외 보류 상태의 창고 품질검사 후속 이벤트를 스캔해 자동 재시도 복구 |
| **`omni-finance`(8110)** | `creditReconciliationJobHandler`, `creditTempLimitExpiryJobHandler` | 거래처 신용 통제 자금 풀 잔액 정합성을 주기적으로 대조하고, 만료된 임시 여신 한도를 자동 회수 |
| **`omni-flight`(8115)** | `flightScheduleGenerateHandler` | 운항 시즌 템플릿에 따라 향후 14일 동적 항공편 인스턴스와 탑재 기준선을 자동 롤링 생성 |
| **`omni-pricing`(8116)** | `guideGenerateJobHandler`, `quotaFlightAdjustJobHandler`, `quotaCheckCalcJobHandler` | 운임 가이드표 자동 일괄 생성, 항공편 변동에 따른 계약 쿼터 재산정, 주기별 대리점 계약 실적 정산 |

---

## 2. L5 애플리케이션 아키텍처: XXL-JOB Admin과 마이크로서비스 실행기 협업 토폴로지

스케줄링 센터(XXL-JOB Admin 3.3.1)는 '예정 시각에 HTTP 트리거 명령 전송 및 콜백 로그 수집'만 담당하며, **어떠한 비즈니스 코드도 담지 않고 개인 작업 소유권의 권위 소스도 아닙니다**. 모든 비즈니스 실행은 `omni-common-job`을 도입한 각 마이크로서비스 프로세스 내부로 분산됩니다.

```mermaid
flowchart TB
    subgraph Admin["XXL-JOB Admin (3.3.1 스케줄링 센터)"]
        Sched["Cron 스케줄링 엔진 / 라우팅 전략 / 페일오버"]
        RegCenter["실행기 레지스트리 (xxl_job_group)"]
        AdminAPI["Admin HTTP API (Cookie 세션 인증)"]
    end

    subgraph Base["omni-base (8101 · 스케줄링 거버넌스 및 개인 작업 허브)"]
        SysCtrl["SystemJobController<br/>job:system-job:*"]
        MyCtrl["MyJobController<br/>verifyOwnership() 행 단위 소유권 검증"]
        UserSvc["UserJobServiceImpl<br/>원격 선행 / 정밀 보상"]
        Exec["userJobExecuteHandler (공용 진입점)"]
        Router["UserJobHandlerRegistry<br/>type_code 기준으로 Spring Bean 라우팅"]
    end

    subgraph CommonJob["omni-common-job (각 비즈니스 서비스 도입)"]
        Client["XxlJobAdminClient<br/>volatile 메모리 Cookie + 자동 재로그인"]
        Scanner["SystemJobRegistry<br/>@XxlJob + @SystemJobMeta 스캔"]
        AutoReg["XxlJobAutoConfiguration<br/>기동 시 누락 작업 자동 등록 (기존 Cron 보존)"]
    end

    subgraph Services["비즈니스 실행기 클러스터 (독립 AppName)"]
        S1["omni-finance / omni-inventory<br/>신용 대사 · 창고 품질검사 재시도"]
        S2["omni-flight / omni-pricing<br/>14일 운항 편성 · 운임 가이드 및 쿼터 정산"]
        S3["14개 서비스 mqRelayHandler<br/>Outbox 비동기 메시지 릴레이"]
    end

    MyCtrl --> UserSvc --> Client --> AdminAPI
    SysCtrl --> Client
    Scanner --> AutoReg --> Client
    Sched -->|"HTTP 트리거 userJobExecuteHandler + JSON UserJobMessage"| Exec --> Router
    Sched -->|"AppName + handlerName 정밀 트리거"| S1
    Sched -->|"AppName + handlerName 정밀 트리거"| S2
    Sched -->|"AppName 격리 트리거"| S3
```

---

## 3. L6 데이터 아키텍처: `omni_base` 비즈니스 테이블 × `xxl_job` 스케줄링 DB 이중 ER 모델

개인 작업은 **`omni_base`(비즈니스 소유권 권위)**와 **`xxl_job`(스케줄링 실행 엔진)** 두 물리 DB에 걸쳐 있으며, `xxl_job_id`로 정확히 앵커링되고 작업명 기준 모호한 매칭은 절대 금지됩니다.

```mermaid
erDiagram
    sys_user_job_type ||--o{ sys_user_job : "defines_type_and_schema"
    sys_user_job ||--o{ sys_user_job_log : "records_executions"
    sys_user_job ||--|| xxl_job_info : "bound_by_xxl_job_id"
    xxl_job_group ||--o{ xxl_job_info : "routes_executor"
    xxl_job_info ||--o{ xxl_job_log : "triggers_callbacks"

    sys_user_job_type {
        bigint id PK
        varchar type_code UK "global unique, must match @Component Bean name"
        varchar type_name
        json param_template "JSON Schema form definition"
        tinyint status "global shared catalog, no tenant_id"
    }
    sys_user_job {
        bigint id PK
        bigint tenant_id "mandatory tenant isolation"
        varchar create_by "verifyOwnership core owner key"
        varchar job_type FK "maps to type_code"
        varchar cron_expr
        json job_params
        int xxl_job_id "remote scheduler job ID"
        tinyint status "1=enabled, 0=paused"
    }
    sys_user_job_log {
        bigint id PK
        bigint tenant_id
        bigint job_id FK
        tinyint status "1=success, 0=failed"
        text execute_result
        datetime execute_time
    }
    xxl_job_info {
        int id PK
        int job_group FK
        varchar executor_handler "fixed userJobExecuteHandler or system handler"
        text executor_param "UserJobMessage JSON (jobId/tenantId/jobType)"
        varchar schedule_conf "Cron expression"
        tinyint trigger_status "1=running, 0=stopped"
    }
```

### 3개 로컬 테이블의 테넌트 경계

| 테이블명 | `tenant_id` 유무 | 권한 및 조회 가드 |
|---|---|---|
| `sys_user_job_type` | **없음**(플랫폼 공용 카탈로그) | 관리 API만 `job:user-job-type:*` 필요; 전체 테넌트 사용자가 활성 유형 목록 조회 |
| `sys_user_job` | **있음**(강제 귀속) | 목록 및 통계는 현재 `tenantId + createBy` 고정; 단건 조작은 전부 `verifyOwnership()` 검증 |
| `sys_user_job_log` | **있음**(`UserJobMessage` 따라 기록) | 워크스페이스 진입 시 부모 작업 `sys_user_job` 소유권을 먼저 검증한 뒤 `job_id`로 상세 로그 조회 |

---

## 4. L7 기술 아키텍처: 이중 DB 일관성, Cookie 보안 및 무음 라우팅 방지 레드라인

### 4.1 개인 작업 CRUD 이중 DB 일관성 상태 머신

`omni_base`와 `xxl_job`은 별도 물리 DB이며 HTTP로 통신하므로 로컬 ACID 트랜잭션을 사용할 수 없습니다. 따라서 `UserJobServiceImpl`은 엄격한 **'원격 선행 + 정밀 보상 + 불확실 시 보존'** 원칙을 따릅니다.

```mermaid
flowchart LR
    subgraph Create["개인 작업 신규 생성"]
        C1["1. sys_user_job 삽입<br/>로컬 jobId 생성"] --> C2["2. Admin API 등록 호출<br/>executorParam에 tenantId+jobId 포함"]
        C2 -->|"성공"| C3["3. xxl_job_id 백필"]
        C2 -->|"등록/백필 실패"| C4["4. 그룹+handler+param 정밀 역조회 후 원격 정리"]
        C4 -->|"원격 잔여 없음 확인"| C5["로컬 행 삭제, 고아 작업 원천 차단"]
        C4 -->|"원격 상태 불확실"| C6["로컬 연결 보존 및 오류 반환<br/>대사 대기, 맹목적 삭제·재생성 금지"]
    end

    subgraph Mutate["연결된 작업 수정 / 시작·중지 / 삭제"]
        M1["1. XXL-JOB Admin API 먼저 호출"] -->|"원격 실패"| M2["로컬 기존 값 및 연결 보존, 즉시 오류 반환"]
        M1 -->|"원격 성공 (삭제 시 페이지 검증으로 잔여 없음 확인)"| M3["2. 로컬 sys_user_job 변경 커밋"]
    end
```

### 4.2 5대 핵심 엔지니어링 철칙

1. **이중 애노테이션 필수**: 신규 시스템 작업은 반드시 `@XxlJob("handlerName")`과 `@SystemJobMeta(...)`를 동시에 선언해야 합니다. 둘 중 하나라도 누락되면 `SystemJobRegistry`가 스캔하지 못해 관리 콘솔 노출과 자동 등록이 불가합니다.
2. **개인 작업 핸들러 Bean 이름 정확 일치**: `UserJobHandler`를 구현한 Spring `@Component("xxx")` Bean 이름은 `sys_user_job_type.type_code`와 한 글자도 틀리지 않아야 합니다. 불일치하면 `UserJobHandlerRegistry`가 런타임에 핸들러를 찾지 못해 무음 라우팅 실패 후 실패 로그만 남깁니다.
3. **단일 진입 다중 라우팅 + 명시적 테넌트**: `UserJobMessage`는 `{ jobId, tenantId, jobType, jobName, jobParams }`를 고정 탑재합니다. 핸들러는 비즈니스 실행 시 반드시 `message.getTenantId()`를 명시적으로 소비해야 하며 HTTP 스레드 컨텍스트를 읽어서는 안 되고, Cron 자동 실행과 사용자의 '즉시 실행' 클릭이 동시 중첩될 수 있으므로 비즈니스 부작용은 반드시 멱등해야 합니다.
4. **`volatile` 메모리 세션 Cookie**: `XxlJobAdminClient`가 XXL-JOB Admin 로그인으로 획득한 세션 Cookie는 JVM 메모리(`volatile`)에만 상주하며 디스크, 설정 파일, 로그에 절대 기록하지 않습니다. `code != 200` 또는 `not login` 응답을 받으면 자동 재로그인 후 1회 재시도합니다.
5. **날짜·시간 표준 포맷 통일**: 모든 스케줄 트리거 시각, 실행 로그, 조회 조건은 `yyyy-MM-dd HH:mm:ss` 포맷으로 통일하며, 프론트엔드 `el-date-picker`에는 반드시 `value-format="YYYY-MM-DD HH:mm:ss"`를 선언합니다.

---

## 함께 읽기

- [분산 스케줄링 입문](./distributed-jobs-principles.kr.md)
- [시스템과 개인 이중 트랙 아키텍처](./distributed-jobs-project.kr.md)
- [스케줄링 센터 실화면 가이드](./distributed-jobs-admin.kr.md)
- [실패 복구와 작업 확장](./distributed-jobs-recovery.kr.md)
- [예약 작업 시스템 엔지니어링 명세](../scheduling.md)
