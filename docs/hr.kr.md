# 인사 서비스(omni-hr) 엔지니어링 사실

## 1. 모듈 경계 및 런타임 속성

| 속성 | 현재 값 |
|---|---|
| 서비스 식별자 / 포트 | `omni-hr` / HTTP `8114`(내부 거버넌스 `19914`) |
| Java 패키지 / API 접두사 | `com.omni.hr` / `/api/hr` |
| 데이터베이스 / 테넌트 테이블 접두사 | `omni_hr` / `hr_`(`sys_mq_message`는 테넌트 인터셉트 제외) |
| 소속 워크벤치 비즈니스 도메인 | `hr-org`(인사 및 조직) |
| 필수 의존성 / 선택 모듈 | `platform`, `auth`, `base`, `workflow` / 선택 `finance` |
| MQ 기능 | `workflow-domain-event`를 소비하여 휴가 결재 완료 콜백 처리 |
| 감사 및 보안 | `@PreAuthorize` + `@OperLog` + `HrDataPermissionHandler` 행 수준 데이터 권한, `XssConfigProvider` SPI 연동 |

## 2. 핵심 도메인 모델 및 경계

- **직원 인사기록 및 계정 명시적 매핑**: `hr_employee`와 플랫폼 계정 `sys_user`는 명시적 연결 테이블 `hr_account_mapping`으로 바인딩하여 책임을 분리합니다(직원의 인사 생애주기는 시스템 로그인 계정과 독립).
- **계층형 행 수준 데이터 권한**: 역할별 최소 권한과 행 수준 격리를 적용합니다—`EMPLOYEE`는 본인 근태/휴가만 접근 가능, `DEPT_LEADER`는 소속 부서의 직원 인사기록 및 근태/휴가 조회 가능, `HR_ADMIN`은 테넌트 내 전체 HR 메뉴 및 데이터 접근 가능.
- **휴가 신청 및 Flowable 결재**: 휴가 신청은 `erp-hr-leave-approval` 프로세스 모델(직속 상급자 결재 및 제척 규칙 포함)과 연동되며, 결재 결과는 `workflow-domain-event`를 통해 비동기적으로 휴가 신청서와 휴가 잔여일수에 반영됩니다.
- **근태 및 급여 인계**: 근태 집계와 외부 급여 계산 입력 배치 확정을 관리하며, 확정 후 `omni-finance`의 급여 지급 흐름(`finance:payroll-payment`)으로 인계하여 결재 지급과 총계정원장 전기를 완료합니다.

## 3. 권한 및 프론트엔드 진입점

- 권한 루트: `hr`.
- 프론트엔드 독립 라우트 페이지: `hr:overview`(인사 개요), `hr:employee`(직원 인사기록), `hr:attendance`(근태 관리), `hr:leave`(휴가 및 잔여일수), `hr:payroll`(급여 및 입력 배치).

## 4. 관련 문서

- 결재 워크플로 엔진은 [워크플로 엔진](workflow.kr.md), 급여 지급 및 재무 전기는 [재무 서비스](finance.kr.md)를 참조하십시오.
