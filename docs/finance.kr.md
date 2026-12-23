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

## 3. 권한 및 프론트엔드 페이지 진입점

- 권한 루트: `finance`(최상위 개요 `finance:overview`), 하위에 3개 2차 그룹 디렉터리와 16개 독립 업무 페이지가 있으며 개요를 포함해 총 17개 메뉴 페이지로 구성됩니다:
  - **총계정원장 및 회계(`finance:gl`)**: `finance:voucher`, `finance:exception`, `finance:closing`, `finance:stocktake`, `finance:account`(`finance:account:list` / `finance:account:manage`).
  - **채권/채무 및 정산(`finance:ap-ar`)**: `finance:partner-finance`, `finance:credit-pool`, `finance:invoice-match`, `finance:supplier-payment`, `finance:ar`, `finance:payroll-payment`, `finance:project-finance`.
  - **자금 및 세무(`finance:treasury-tax`)**: `finance:bank-statement`, `finance:tax-receipt`, `finance:exchange-rate`, `finance:tax-config`.
- 재무 거래처(`finance:partner-finance`)는 공통 `PartnerOverviewDrawer`를 재사용하여 기준정보와 재무 보충 정보를 표시합니다. 결제 조건, 거래처별 환율, 신용 풀의 진입점과 역할은 5장을 참고하십시오. `finance:ar`는 매출채권과 수금의 두 탭을 제공하며 수금 취소는 별도 권한과 실패 복구 절차를 가집니다. 메뉴 정의는 [menu.ts](../omni-frontend/src/constants/menu.ts)와 [router/index.ts](../omni-frontend/src/router/index.ts)를 기준으로 합니다.

## 4. 관련 문서

- 공통 규범은 [백엔드 패턴](backend-patterns.kr.md), [API 계약](api-contract.kr.md), [워크플로 엔진](workflow.kr.md) 및 [거래처 마스터·업무재무 신용통제 아키텍처](design/partner-mdm-architecture.md)를 참조하십시오.

## 5. BP-MDM-2026 거래처 결제 조건, 맞춤 환율 및 신용 자금 풀

- **재무 파라미터 기반**: `fin_payment_term`(결제 조건 템플릿), `fin_partner_settlement_rule`(`ENTITY_DEFAULT` → `PARTNER_DEFAULT` → `PARTNER_ENTITY` 3계층 상속 규칙), `fin_partner_fx_rate`(공통 `fin_exchange_rate`보다 우선하는 거래처 맞춤 환율)을 추가하고, `fin_ar_invoice` / `fin_ar_balance`에 `payment_term_code`와 `due_date`를 추가했습니다.
- **신용 엔진 및 방안 A(선수금 버퍼 기준)**: `fin_credit_pool`, `fin_credit_limit_request`, `fin_credit_ledger`(유니크 멱등 키 `source_action_id` 기반 추가 전용 원장), `fin_credit_invoice_alloc`, `fin_credit_reconciliation_log`를 추가했습니다. `prepaid_balance`는 신용 가용액 버퍼로만 작용하며 `fin_ar_balance.outstanding_amount`를 상계하지 않고, 청구 점유 시 `prepaid_occupied`로 동결 차감, 수금 반제 시 비례 복원, 대변 메모 시 비례 역분개합니다.
- **수금 취소 롤백**: `POST /api/finance/ar/receipt/{id}/cancel`(권한 `finance:receipt:cancel`) 및 `GET /api/finance/ar/receipts`를 추가하여 단일 트랜잭션에서 AR 반제 복원, `CreditControlService.rollbackOnReceiptCancel`(`RECEIPT_ROLLBACK` 기록, 선수금 부족 시 409) 및 총계정원장 전표 역분개를 수행합니다.
- **행·법인 데이터 권한**: `omni.service.data-scope.enabled: true`를 활성화하고 `FinanceDataPermissionHandler`와 `FinanceLegalEntityScopeAspect`를 `fin_credit_pool`, `fin_credit_ledger`, `fin_credit_limit_request`, `fin_credit_reconciliation_log`, `fin_partner_settlement_rule`, `fin_partner_fx_rate` 6개 테이블에 적용합니다. 신용 풀·원장·한도 신청·대사 로그에는 승인된 법인과 공유 풀 `*`가 포함됩니다. 한도 신청에는 신청자·조직 범위가 추가로 적용되며 대사 로그는 풀의 귀속을 상속합니다. 결제 조건 규칙과 거래처별 환율은 승인된 법인만 대상으로 하며 거래처별 환율에는 `*`를 허용하지 않습니다. 제한된 사용자는 테넌트 수준 `PARTNER_DEFAULT` 규칙(법인 코드 공백)을 읽기 전용으로 볼 수 있으나, 규칙 생성·수정은 전체/테넌트 범위이거나 대상 법인이 승인되어야 하며 그렇지 않으면 403입니다. 결제 조건 템플릿·규칙과 거래처별 환율의 조회·유지·가져오기는 컨트롤러 `@PreAuthorize`와 서비스 진입점 `@ServiceDataScope`(`finance:payment-term:list`, `finance:payment-term:manage`, `finance:partner-fx:list`, `finance:partner-fx:manage`, `finance:partner-fx:import`)가 권한을 판정합니다. 내부 청구·연체 결제 조건 확인과 전기 환율 조회는 `FinanceSystemScope`로 명시적으로 시스템 범위로 전환하고 `finally`에서 스냅샷을 복원합니다. 운영자의 매개변수 유지 범위를 상속하지 않으며, 이 6개 테이블이 다른 모든 재무 테이블과 진입점을 일괄 보호한다는 뜻은 아닙니다.
- **정기 대사 및 결재**: XXL-JOB `creditReconciliationJobHandler`(테넌트 횡단 대사)와 `creditTempLimitExpiryJobHandler`(임시 한도 만료 회수)를 등록하며, 한도 조정 요청은 `omni-workflow` `credit_limit` 프로세스를 통해 `CREDIT_LIMIT_APPROVER` 역할이 승인합니다.
