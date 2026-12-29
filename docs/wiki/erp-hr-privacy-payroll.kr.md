# 8. 인적자원: 계정 분리, 프라이버시 축소와 3단계 3지문 급여

인적자원 서비스(omni-hr, 포트 8114)는 기업에서 가장 민감한 직원 신원, 직속 보고 체계, 휴가 결재 및 급여 지급 데이터를 다룹니다. 직원 테이블을 시스템 로그인 계정 sys_user와 하나로 합치거나 부서장에게 하위 전체 조직 직원의 급여 명세를 기본 공개하면 곧바로 심각한 권한 초과 유출과 감사 사고로 이어집니다. 본 장에서는 omni-hr의 명시적 계정 분리, 서비스 계층 직속 부하 강제 축소, Flowable 전용 휴가 결재, 그리고 3단계 3 SHA-256 지문 위변조 방지 급여 파이프라인을 설명합니다.

## 1. 직원 마스터와 로그인 계정 분리 및 계층형 프라이버시 격리

### 1. 명시적 hr_account_mapping 책임 분리
- hr_employee는 인사 마스터 정보(사번, 성명, 법인, 직위, 입사일, 직속 상사 등)만 기록하고, 독립 테이블 hr_account_mapping을 통해 플랫폼 로그인 계정 sys_user와 명시적으로 바인딩합니다.
- 덕분에 시스템 계정이 없는 현장 생산직 직원도 먼저 인사 기록을 등록할 수 있으며, 퇴사 시 로그인 계정을 비활성화하더라도 과거 근태 및 급여 감사 이력이 훼손되지 않습니다.
- 현행 범위 안내: 직원 대장은 현재 등록과 조회 기능을 제공하며(목록에 계정 매핑 컬럼은 미표시), 수정·전보·퇴사 전이는 아직 독립 API로 개방되지 않았습니다.

![신규 직원 등록 대화상자: 사번, 법인, 직위, 직속 상사 및 시스템 계정 매핑을 독립적으로 관리](../images/ko-KR/hr-employee-create-dialog.png)

### 2. 3계층 행 수준 프라이버시 축소와 급여 3테이블 ALL/TENANT 강제 제약
omni-hr는 HrDataPermissionHandler와 @HrAnyDataScope(다중 권한 코드 합집합 해석 지원)를 활성화하고, 여기에 두 가지 핵심 심층 방어 레드라인을 중첩합니다.
- 서비스 계층 DEPT_LEADER 강제 축소: HrServiceImpl에서 HR 관리자가 아닌 역할(부서장 DEPT_LEADER 포함)의 직원 대장·근태·휴가 가시 범위는 '본인 + 직속 부하(manager_user_id 기준 판정)' 로 강제 축소되며, 하위 부서 트리 전체가 자동 개방되지 않습니다.
- 민감 필드 및 급여 3테이블 강력 격리: 휴대폰 번호, 주민/신분증 번호, 기본급 등 민감 필드는 HR_ADMIN 또는 hr:employee:sensitive 권한 보유자에게만 반환됩니다. 급여 3개 테이블(hr_payroll_input_batch, hr_payroll_batch, hr_payroll_handoff)의 데이터 범위는 ALL 또는 TENANT로 강제 제한하여 부분 범위에 따른 전 법인 급여 오산·누락을 방지합니다.

## 2. Flowable 전용 휴가 결재와 비동기 콜백

omni-hr는 전체 DB에 sys_mq_message 제로(Outbox 미발행) 이며, 컨슈머로서 workflow-domain-event만 구독해 휴가 결재 콜백을 수신합니다.

- 배포 상태 사전 가드: 직원이 휴가를 신청하기 전에 전용 통제 워크플로 모델 erp-hr-leave-approval이 반드시 PUBLISHED 상태여야 합니다(DRAFT 모델은 자동 시작하지 않으며 화면에 재시도 시작 진입점을 유지).
- 직속 상사 우선 + 자동 제척 폴백: 결재 노드는 먼저 ERP_LEAVE_MANAGER 역할을 보유한 유효 직속 상사에게 배정되며, 상사 부재·본인 신청·대리 신청으로 직무 제척 규칙에 해당할 경우 동일 조직의 ERP_LEAVE_HR 권한자에게 자동 라우팅됩니다.
- 비동기 멱등 역기입: 결재 승인 후 workflow-domain-event를 통해 휴가 신청 상태를 자동 갱신하고 해당 직원의 해당 연도 휴가 잔여일수를 차감합니다.

![직원 휴가 신청 대화상자: 휴가 유형, 시작/종료일 및 사유를 선택해 erp-hr-leave-approval 결재 워크플로 실행](../images/ko-KR/hr-leave-apply-dialog.png)

## 3. 3단계 3 SHA-256 지문 위변조 방지 급여 파이프라인

'근태·휴가 집계 → 외부 급여 엔진 소득세·사회보험 산출 → 재무 충당 및 은행 지급' 전 구간에 걸쳐 종단간 검증 가능한 위변조 방지 사슬을 구축하기 위해, omni-hr는 '단일 단계 즉시 지급'을 거부하고 3단계 3지문 인계 프로토콜을 엄격히 집행합니다.

```mermaid
flowchart LR
    ATT["근태 기록 + 승인된 휴가"] --> S1["1단계: 입력 동결<br/>hr_payroll_input_batch<br/>sourceSha256 생성"]
    S1 -- "표준 입력 JSON 내보내기" --> EXT["외부 급여 계산 엔진<br/>소득세 / 4대보험 / 실수령액"]
    EXT --> S2["2단계: 결과 가져오기 및 승인<br/>hr_payroll_batch<br/>contentSha256 검증·고정"]
    S2 --> S3["3단계: 재무 충당 인계<br/>hr_payroll_handoff<br/>requestSha256 수반 omni-finance 동기 호출"]
    S3 --> FIN["재무 미지급급여 충당 전표 생성<br/>finance:payroll-payment 결재 출금"]
```

1. 1단계 · 급여 입력 동결(sourceSha256): 법인(예: LE-PILOT-01)과 급여 기간(예: 2026-11) 기준으로 근태 공수와 승인된 휴가 일수 집계를 미리보고, 승인 증빙을 입력한 뒤 불변 입력 배치 hr_payroll_input_batch로 동결하여 sourceSha256을 고정합니다.
2. 2단계 · 외부 급여 산출 결과 가져오기 및 승인(contentSha256): 외부 산출 결과를 배치 단위로 hr_payroll_batch에 가져와 상위 inputBatchKey 및 inputSourceSha256을 바인딩하고, 전체 명세 다이제스트 contentSha256을 계산해 내부 승인을 수행합니다.
3. 3단계 · 재무 충당 인계 및 은행 지급(requestSha256): 멱등 다이제스트 requestSha256을 싣고 omni-finance로 동기 인계하여 미지급급여 충당 전표를 생성한 뒤, 재무 출납 담당자가 '채권채무 및 정산 → 급여 지급(finance:payroll-payment)'에서 은행 출금 결재와 지급 전표 전기를 완료합니다.

![급여 3단계 인계 화면: 상단에서 1단계 근태·휴가 집계 미리보기 및 동결을 펼치고 하단에서 배치 인계와 지급 상태를 추적](../images/ko-KR/hr-payroll-three-stage-handoff.png)

![재무 급여 지급 화면: 인사 3단계 인계 배치를 인수받아 지급 결재, 은행 출금 및 총계정원장 전표 연계를 완료](../images/ko-KR/finance-payroll-payment.png)

## 더 읽어보기

- 이전 장: [7. 프로젝트 원가회계: WBS, 관리 기준 공수와 HMAC 4계층 수익성 트리밍](erp-project-profitability.kr.md)
- 총괄로 돌아가기: [1. ERP 아키텍처 파노라마와 7개 서비스 협업 경계](erp-architecture-panorama.kr.md)
- 일상 실무: [인적자원 관리 튜토리얼](usage-hr.kr.md) · 엔지니어링 기준: [인적자원 서비스 명세](../hr.kr.md)
