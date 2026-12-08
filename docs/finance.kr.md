# 재무 서비스(omni-finance) 엔지니어링 사실

## 1. 모듈 경계 및 런타임 속성

| 속성 | 현재 값 |
|---|---|
| 서비스 식별자 / 포트 | `omni-finance` / HTTP `8110`(내부 거버넌스 `19910`) |
| Java 패키지 / API 접두사 | `com.omni.finance` / `/api/finance` |
| 데이터베이스 / 테넌트 테이블 접두사 | `omni_finance` / `fin_`(`sys_mq_message`는 테넌트 인터셉트 제외) |
| 필수 의존성 | `platform`, `auth`, `base`, `master`, `workflow` |
| MQ 기능 | 구매·재고·판매·제조·프로젝트·인사의 업무 전기 이벤트를 소비하고, 세무 설정 배포 및 재무 마감 이벤트를 생성 |
| 감사 및 보안 | 쓰기 엔드포인트에 `@PreAuthorize` + `@OperLog` 선언, `XssConfigProvider` SPI 연동, 테넌트 및 원장 격리 |

## 2. 핵심 도메인 모델 및 업무-재무 불변식

- **다중 원장 및 기초 참조 데이터**: `fin_ledger`, `fin_account`(`AccountController`: `/api/finance/accounts`), `fin_exchange_rate`(`MultiLedgerController`: `/api/finance/multibook/rates`), `fin_tax_configuration`(`TaxConfigurationController`: `/api/finance/tax/configurations`).
- **불변 전표 및 역분개**: `fin_voucher`와 `fin_voucher_line`은 대차 평균(`totalDebit == totalCredit`)을 강제하며, 전기 완료된 전표의 직접 수정이나 물리 삭제는 엄격히 금지됩니다. 오류 정정은 `/api/finance/voucher/{id}/reverse`를 통해 역분개 전표를 생성하는 방식으로만 수행합니다.
- **전표 기반 자동 전기 및 예외 재처리**: 각 업무 도메인 이벤트는 전기 규칙 버전과 멱등 키 `sourceActionId`에 따라 자동으로 전표를 생성합니다. 검증 실패 또는 마감 기간 지연 도착 이벤트는 `fin_posting_exception` 예외 큐로 들어가 원인 분석 후 멱등 재처리(Replay)할 수 있습니다.
- **3자 대조, 채권/채무 정산 및 은행 대사**: 구매 송장 3자 대조(무허용 오차 차단 및 승인 후 재매칭), 공급업체 지급(Flowable 결재 연동), 고객 매출채권 원장 및 수금 반제, 은행 거래내역 임포트 및 현금 흐름 자동/수동 매칭, 외부 세무 영수증 대사.
- **재고 실사 차이 회계 및 월말 마감**: 실사 차이는 먼저 미결 보조원장에 계상한 뒤 승인을 거쳐 재분류합니다. 월말 마감 전 보조원장-총계정원장 자동 대사 및 미결 항목 차단 검사를 수행하며, 마감 후 불변 스냅샷·시산표·3대 재무제표를 생성하고 기간을 잠급니다.

## 3. 권한 및 프론트엔드 3그룹 진입점

- 권한 루트: `finance`(최상위 개요 `finance:overview`), 하위에 3개 2차 그룹 디렉터리와 14개 독립 업무 페이지로 구성:
  - **총계정원장 및 회계(`finance:gl`)**: `finance:voucher`, `finance:exception`, `finance:closing`, `finance:stocktake`, `finance:account`(`finance:account:list` / `finance:account:manage`).
  - **채권/채무 및 정산(`finance:ap-ar`)**: `finance:invoice-match`, `finance:supplier-payment`, `finance:ar`, `finance:payroll-payment`, `finance:project-finance`.
  - **자금 및 세무(`finance:treasury-tax`)**: `finance:bank-statement`, `finance:tax-receipt`, `finance:exchange-rate`, `finance:tax-config`.

## 4. 관련 문서

- 공통 규범은 [백엔드 패턴](backend-patterns.kr.md), [API 계약](api-contract.kr.md) 및 [워크플로 엔진](workflow.kr.md)을 참조하십시오.
