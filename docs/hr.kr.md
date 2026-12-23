# 인사 서비스(omni-hr) 엔지니어링 사실

## 1. 모듈 경계 및 런타임 속성

| 속성 | 현재 값 |
|---|---|
| 서비스 식별자 / 포트 | `omni-hr` / HTTP `8114`(내부 거버넌스 `19914`) |
| Java 패키지 / API 접두사 | `com.omni.hr` / `/api/hr` |
| 데이터베이스 / 테넌트 테이블 접두사 | `omni_hr` / `hr_`(`sys_mq_message` **없음**, MQ 컨슈머 전용이며 Outbox 미발행) |
| 소속 워크벤치 비즈니스 도메인 | `hr-org`(인사 및 조직) |
| 필수 의존성 / 선택 모듈 | `platform`, `auth`, `base`, `workflow` / 선택 `finance` |
| MQ 기능 | `workflow-domain-event`만 소비하여 휴가 결재 완료 콜백 처리 |
| 감사 및 보안 | `@PreAuthorize` + `HrDataPermissionHandler` + `@HrAnyDataScope` 행 수준 데이터 권한, `XssConfigProvider` SPI 연동; **현재 `omni-common-operlog` 미도입(`@OperLog` 없음)** |

## 2. 핵심 도메인 모델 및 경계

- **직원 인사기록 및 계정 명시적 매핑(범위 경계)**: `hr_employee`와 플랫폼 계정 `sys_user`는 명시적 연결 테이블 `hr_account_mapping`으로 바인딩하여 책임을 분리합니다. 주의: **현재 직원 관리는 등록과 조회만 지원하며 직원 수정, 전보 또는 퇴사 API는 아직 제공되지 않고, 직원 목록 페이지에도 계정 매핑 열이 표시되지 않습니다**.
- **계층형 행 수준 데이터 권한 및 `DEPT_LEADER` 축소 규칙**:
  - `@HrAnyDataScope`를 통해 다중 권한 코드의 합집합 해석을 지원하며, **급여 3개 테이블(`hr_payroll_input_batch`, `hr_payroll_batch`, `hr_payroll_handoff`)의 데이터 범위는 `ALL` / `TENANT`로 강제 제한됩니다**;
  - 서비스 계층 `HrServiceImpl`에서 비 HR 관리자 역할(`DEPT_LEADER` 포함)의 직원 및 근태/휴가 가시 범위는 전체 부서 자동 개방이 아니라 **본인 + 직속 부하(`manager_user_id` 기준 판정)**로 엄격히 축소되며, 민감 급여/신원 필드는 `HR_ADMIN` 또는 `hr:employee:sensitive` 권한 보유자에게만 반환됩니다.
- **휴가 신청 및 Flowable 전용 결재**: 휴가 신청은 전용 통제 프로세스 모델 `erp-hr-leave-approval`에 연동되며, 기안 전 해당 모델이 `PUBLISHED` 상태여야 합니다(`DRAFT` 모델은 자동 기동 불가). 결재는 `ERP_LEAVE_MANAGER`(유효한 직속 상급자이며 본인/대리 제출자가 아닌 자)에게 우선 배정되고 부재 또는 제척 시 동일 조직의 권한 보유자 `ERP_LEAVE_HR`로 전환되며, 결과는 `workflow-domain-event`를 통해 비동기적으로 휴가 신청서와 휴가 잔여일수에 반영됩니다.
- **급여 3단계 및 3중 지문 위변조 방지 체인**: 급여 처리는 입력 동결 후 곧바로 지급으로 넘어가지 않고 3개 SHA-256 지문으로 연결된 위변조 방지 3단계를 엄격히 따릅니다:
  1. **입력 봉인(`hr_payroll_input_batch`)**: 근태 및 휴가 데이터를 집계해 불변 입력 배치로 봉인하고 `sourceSha256`을 계산;
  2. **외부 급여 계산 결과 임포트 및 승인(`hr_payroll_batch`)**: 외부 급여 계산 엔진이 생성한 지급/공제/실지급 결과를 임포트하고 `contentSha256`을 계산해 내부 승인 실행;
  3. **재무 충당 인계(`hr_payroll_handoff`)**: `requestSha256`을 동반해 `omni-finance`로 동기 인계하여 미지급 급여 충당 전표를 생성한 뒤, 재무 측 `finance:payroll-payment`에서 급여 지급 결재 및 지급 전기 전표를 기안.

## 3. 권한 및 프론트엔드 진입점

- 권한 루트: `hr`(`hr:employee:sensitive`, `hr:leave:self`, `hr:leave:balance:manage`, `hr:payroll:*` 등 포함).
- 프론트엔드 독립 라우트 페이지: `hr:overview`(직원 및 근태), `hr:employee`(직원 인사기록), `hr:attendance`(근태 관리), `hr:leave`(휴가 및 잔여일수), `hr:payroll`(급여 및 계산 입력).

## 4. 관련 문서

- 결재 워크플로 엔진은 [워크플로 엔진](workflow.kr.md#62-erp-전용-휴가-모델), 급여 3단계 및 재무 전기는 [제조·프로젝트·인사 업무-재무 협업](wiki/erp-mfg-project-hr-integration.kr.md) 및 [재무 서비스](finance.kr.md), 일상 화면 조작은 [인사 관리 사용 튜토리얼](wiki/usage-hr.kr.md)을 참조하십시오.
