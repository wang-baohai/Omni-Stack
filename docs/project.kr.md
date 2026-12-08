# 프로젝트 관리 서비스(omni-project) 엔지니어링 사실

## 1. 모듈 경계 및 런타임 속성

| 속성 | 현재 값 |
|---|---|
| 서비스 식별자 / 포트 | `omni-project` / HTTP `8113`(내부 거버넌스 `19913`) |
| Java 패키지 / API 접두사 | `com.omni.project` / `/api/project` |
| 데이터베이스 / 테넌트 테이블 접두사 | `omni_project` / `prj_`(`sys_mq_message`는 테넌트 인터셉트 제외) |
| 필수 의존성 | `platform`, `auth`, `base`(`finance`, `procurement`, `sales`와 느슨한 결합 연동) |
| 감사 및 보안 | 쓰기 엔드포인트에 `@PreAuthorize` + `@OperLog` 선언, `XssConfigProvider` SPI 연동, 테넌트 격리 |

## 2. 핵심 도메인 모델 및 업무-재무 연계

- **프로젝트 원장 및 작업 분해**: 프로젝트 입안 정보, 예산 기준선, 시작/종료 기간 및 작업 분해(WBS)를 관리합니다.
- **프로젝트 공수 입력 및 승인**: 프로젝트 구성원의 공수 기록 등록 및 승인 요청을 지원하며 프로젝트 노무비 원가 계산의 근거로 활용합니다.
- **모듈 간 원가/수익 집계 및 수익성 분석**: 구매 주문 품목, 판매 주문 품목 및 재무 프로젝트 가불/경비 정산 지급(`finance:project-finance`) 모두 `projectId`를 연결할 수 있습니다. 프로젝트 손익 뷰는 수익, 공수 원가, 경비 정산, 구매/재고 원가를 집계하고 재무 총계정원장 전표로의 드릴다운 대사를 지원하며 집계 기준을 투명하게 공개합니다(가공 데이터 없음).

## 3. 권한 및 프론트엔드 진입점

- 권한 루트: `project`.
- 프론트엔드 독립 라우트 페이지: `project:overview`(프로젝트 개요), `project:list`(프로젝트 원장 및 작업), `project:timesheet`(프로젝트 공수), `project:profit`(프로젝트 손익).

## 4. 관련 문서

- 재무 프로젝트 경비 지급은 [재무 서비스](finance.kr.md), 공통 개발 규범은 [백엔드 패턴](backend-patterns.kr.md) 및 [API 계약](api-contract.kr.md)을 참조하십시오.
