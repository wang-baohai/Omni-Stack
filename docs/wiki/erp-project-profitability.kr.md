# 7. 프로젝트 원가회계: WBS, 관리 기준 공수와 HMAC 4계층 수익성 트리밍

프로젝트 기반 기업이 ERP 통합 시 가장 쉽게 저지르는 실수는 '구성원이 입력한 공수(Timesheet)'를 곧바로 재무로 보내 총계정원장 전표를 생성하는 것입니다. 직원 급여는 이미 월말 급여 배치에서 한 번 충당 계상되었는데 프로젝트 공수로 인건비를 또 기표하면 총계정원장이 순식간에 이중 기장됩니다. Omni-Stack 프로젝트 관리 서비스(omni-project, 포트 8113)는 'MQ 제로 / Outbox 제로 / 경량 projectId 집계 + 관리 기준 공수 스냅샷 + HMAC 크로스 서비스 4계층 권한 트리밍' 을 고수하여, 법정 총계정원장을 전혀 오염시키지 않으면서 각 프로젝트의 실제 매출총이익을 정확히 산출합니다.

## 1. 모듈 경계와 행 수준 멤버 격리

- 자율 데이터 경계: 전체 테이블에 `prj_*` 접두사(데이터베이스 omni_project)를 사용하며 MQ Outbox와 @OperLog를 도입하지 않습니다.
- 행 수준 멤버 데이터 권한: ProjectDataPermissionHandler를 활성화해 프로젝트 멤버 테이블 기준으로 비인가 프로젝트를 자동 필터링하므로 일반 구성원은 참여 중인 프로젝트만 조회합니다.
- 프런트/백엔드 기능 경계: 프런트엔드는 '프로젝트 및 공수(개요)', '프로젝트 대장 및 태스크', '프로젝트 공수', '프로젝트 수익성' 4개 화면을 제공하며, 프로젝트 멤버 관리와 프로젝트 예산 관리는 현재 통제된 백엔드 API로 제공됩니다.

![프로젝트 대장 및 WBS 태스크 생성 대화상자: 상단에서 프로젝트 마스터를 관리하고 하단에서 선택 프로젝트의 계획 공수 태스크를 분해](../images/ko-KR/project-task-create-dialog.png)

## 2. 공수 원가회계의 핵심 설계: 관리 원가 기준(prj_rate_snapshot), 총계정원장 무오염

```mermaid
flowchart LR
    TS["구성원 공수 입력<br/>project / task / workDate / hours"] --> CONFIRM["프로젝트 매니저 공수 확정<br/>confirmTimesheet(ratePerHour)"]
    CONFIRM --> SNAP["임률 스냅샷 고정<br/>prj_rate_snapshot<br/>(voucherId 항상 null)"]
    PO["구매주문 라인 / 판매주문 라인<br/>경량 projectId 부여"] --> FIN["omni-finance<br/>총계정원장 수익 및 비용 전표"]
    EXP["재무 프로젝트 가지급·경비 정산<br/>finance:project-finance"] --> FIN
    SNAP --> VIEW["프로젝트 수익성 대시보드<br/>관리 기준 공수 + 총계정원장 수지 병행 표시"]
    FIN -- "HMAC ProjectProfitDelegation<br/>4계층 권한 기준 트리밍 반환" --> VIEW
```

1. 왜 공수 확정 시 총계정원장에 자동 전기하지 않는가? 기업 직원의 법정 인건비는 HR 3단계 급여 인계를 통해 미지급급여 총계정원장 계정에 일괄 반영됩니다. 프로젝트 공수를 시간당 임률로 환산한 금액은 개별 프로젝트의 마진과 리소스 가동률을 측정하기 위한 관리회계 기준 인력 투입 원가입니다. 따라서 confirmTimesheet는 prj_rate_snapshot에 해당 시점 임률 스냅샷을 고정해 관리 원가만 산출하며 재무 전기를 호출하지 않고 공수 레코드의 voucherId는 항상 null 로 유지합니다.
2. 반려·수정 폐루프: 매니저가 오기입을 발견하면 사유와 함께 반려할 수 있고 구성원이 수정 후 재제출하며, 모든 확정·반려 동작에는 멱등 actionId가 수반됩니다.

![프로젝트 공수 입력 대화상자: 프로젝트, WBS 태스크, 작업일자, 실적 공수를 연계해 매니저 검토 상신](../images/ko-KR/project-timesheet-confirm-dialog.png)

## 3. 크로스 서비스 HMAC 수익성 위임(ProjectProfitDelegation)과 4계층 권한 트리밍

프로젝트 매출과 외부 비용은 영업, 구매, 재무 서비스에 자연스럽게 흩어져 있습니다. 크로스 DB 외래키를 만들지 않고, 또 민감한 총계정원장 전표를 일반 프로젝트 구성원에게 권한 초과 노출하지 않으면서 한 화면에서 프로젝트 손익을 파악하려면 어떻게 해야 할까요?

1. 경량 projectId 집계: 구매주문 라인, 판매주문 라인 및 재무 '프로젝트 경비·지급(finance:project-finance)'은 경량 외래 참조 projectId만 기록하여 각 도메인의 독립적 진화를 보장합니다.
2. HMAC 서명 보안 위임: 프로젝트 수익성 조회 시 omni-project는 omni-common-service가 제공하는 ProjectProfitDelegation 으로 HMAC 서명된 내부 위임 요청을 구성해 현재 사용자의 실제 권한 집합을 omni-finance 수익성 집계 API로 안전하게 전달합니다.
3. 4계층 동적 권한 트리밍: 재무 측은 호출자가 실제 보유한 권한 등급(finance:project-profit:read 기본 요약, 원가 상세 권한, voucher:list 총계정원장 전표 드릴다운 권한 등 4계층)에 따라 응답 필드와 연계 전표 목록을 동적으로 트리밍합니다. 프로젝트 매니저는 마진 요약과 관리 기준 공수를 확인하고, 재무 상세/전표 권한을 가진 회계 담당자는 개별 총계정원장 전표까지 드릴다운 대조할 수 있으며, 대시보드에서도 '총계정원장 전표 근거가 있는 수지'와 '총계정원장에 미전기된 관리 기준 공수 원가'를 명확히 구분해 보여줍니다.

![프로젝트 수익성 대시보드 및 총계정원장 전표 드릴다운 화면: 프로젝트·회계기간별 이중 기준 원가 분해 및 전표 상세 표시](../images/ko-KR/project-profit-voucher-drilldown.png)

## 더 읽어보기

- 이전 장: [6. 채권채무 정산, 무오차 3자 대사, 여신 자금풀과 은행·세무 대사](erp-finance-apar-treasury.kr.md)
- 다음 장: [8. 인적자원: 계정 분리, 프라이버시 축소와 3단계 3지문 급여](erp-hr-privacy-payroll.kr.md)
- 일상 실무: [프로젝트 관리 튜토리얼](usage-project.kr.md) · 엔지니어링 기준: [프로젝트 서비스 명세](../project.kr.md)
