# 프로젝트 관리 서비스(omni-project) 엔지니어링 사실

## 1. 모듈 경계 및 런타임 속성

| 속성 | 현재 값 |
|---|---|
| 서비스 식별자 / 포트 | omni-project / HTTP 8113(내부 거버넌스 19913) |
| Java 패키지 / API 접두사 | com.omni.project / /api/project |
| 데이터베이스 / 테넌트 테이블 접두사 | omni_project / prj_(sys_mq_message 없음, MQ Outbox에 의존하지 않음) |
| 필수 의존성 | platform, auth, base(finance, procurement, sales와 동기 내부 API로 느슨한 결합 연동) |
| 감사 및 보안 | 쓰기 엔드포인트에 @PreAuthorize 선언, XssConfigProvider SPI 연동, TenantLine(`prj_*`) 및 ProjectDataPermissionHandler 행 수준 데이터 권한(프로젝트 구성원 테이블과 결합 필터링) 활성화; 현재 omni-common-operlog 미도입(@OperLog 없음) |

## 2. 핵심 도메인 모델 및 업무-재무 연계

- 프로젝트 원장, 작업 분해 및 구성원/예산 경계: 프로젝트 입안, 시작/종료 기간 및 WBS 작업 분해를 관리합니다. 프로젝트 구성원 관리 및 예산 관리는 현재 백엔드 API만 제공하며, 프론트엔드 작업 목록 페이지는 “상단 프로젝트 목록 + 하단 선택 프로젝트 작업 테이블”의 상하 레이아웃을 사용합니다.
- 프로젝트 공수는 관리 원가(총계정원장 전표 자동 생성 안 함): 구성원이 공수를 등록하고 확정(confirmTimesheet)하면 시스템은 당기 임률을 prj_rate_snapshot 스냅샷 테이블에 고정하여 프로젝트 노무 관리 원가를 산출합니다. 공수 확정은 omni-finance로 자동 전기를 푸시하지 않으며 voucherId는 항상 null입니다.
- 서비스 간 HMAC 손익 위임 및 4계층 권한 트리밍:
  - 구매 주문 품목, 판매 주문 품목 및 재무 프로젝트 가불/경비 정산 지급(finance:project-finance) 모두 projectId를 연결할 수 있습니다;
  - 프로젝트 손익 뷰는 omni-common-service가 제공하는 HMAC 서명 위임 메커니즘 ProjectProfitDelegation을 통해 재무 손익 집계 API를 서비스 간 호출하며, 백엔드는 호출자가 보유한 권한(finance:project-profit:read / 상세 권한 / voucher:list 등 4계층)에 따라 반환 필드와 전표 목록을 엄격하게 트리밍합니다;
  - 프론트엔드 프로젝트 손익 페이지는 프로젝트 선택 및 회계 기간 입력(기본값 2026-11)으로 조회를 트리거하며, 총계정원장 근거의 수익/비용 전표와 관리 기준의 공수 원가를 구분하여 표시합니다.

## 3. 권한 및 프론트엔드 진입점

- 권한 루트: project(project:create, project:task:create, `project:timesheet:*` 등 포함).
- 프론트엔드 독립 라우트 페이지: project:overview(프로젝트 및 공수), project:list(프로젝트 원장 및 작업), project:timesheet(프로젝트 공수), project:profit(프로젝트 손익).

아래 그림은 프로젝트 대장, 공수 정산 및 프로젝트 수익성 바로가기 진입점을 요약한 프로젝트 관리 개요 화면을 보여줍니다.

![프로젝트 관리 개요 화면](images/ko-KR/project-overview.png)

## 4. 관련 문서

- 업무-재무 협업 및 이중 기준 손익은 [프로젝트 회계: WBS, 관리 기준 공수 및 HMAC 4계층 손익 트리밍](wiki/erp-project-profitability.kr.md), 재무 프로젝트 경비 지급은 [재무 서비스](finance.kr.md), 일상 화면 조작은 [프로젝트 관리 사용 튜토리얼](wiki/usage-project.kr.md)을 참조하십시오.
