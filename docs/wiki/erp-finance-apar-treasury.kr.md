# 6. 채권채무 정산, 무오차 3자 대사, 여신 자금풀과 은행·세무 대사

총계정원장 엔진이 재무의 '심장'이라면 채권채무 정산(finance:ap-ar)과 자금·세무(finance:treasury-tax)는 외부 고객, 공급업체, 은행, 세무 시스템과 연결되는 '동맥'입니다. 본 장에서는 omni-finance의 구매 무오차 3자 대사, 3계층 상속 결제 규칙과 거래처 전용 환율, 여신 자금풀(방안 A 선수금 버퍼 및 AR 수금 취소 동일 트랜잭션 롤백), 6개 테이블 행 수준 법인 데이터 권한 격리, 그리고 은행·세무 대사 폐루프를 설명합니다.

## 1. 구매 매입채무: 무오차 3자 대사와 감사 재대사

기업 구매 자금 누수의 가장 흔한 허점은 공급업체 송장이 실제 합격 입고 수량보다 몇 개 더 청구되거나 단가가 슬쩍 인상되었는데도 재무팀이 대조 없이 그대로 미지급 계상·지급하는 경우입니다. omni-finance는 구매 매입 송장에 PO(구매주문) / GR(합격 입고전표) / Invoice(공급업체 송장) 무오차 3자 대사를 적용합니다.

```mermaid
flowchart LR
    INV["공급업체 송장 등록"] --> MATCH{"3자 무오차 대사<br/>PO / GR / Invoice 수량 및 단가"}
    MATCH -- "완전 일치" --> AP["입고 가계정 상계<br/>정식 매입채무 + 총계정원장 전표 생성"]
    MATCH -- "수량 초과 또는 단가 차이" --> EX["차이 예외 큐로 격리<br/>fin_invoice_exception (OPEN)"]
    EX -- "검토 근거·사유 입력 후 수정 재대사" --> MATCH
    AP --> PAY["공급업체 지급 Flowable 결재<br/>출납 지급 확정 → 은행 후보 내역"]
```

- 차이가 발생한 송장은 조용히 계상되지 않고 fin_invoice_exception 차이 큐에 머뭅니다. 재무 담당자는 검토 근거 번호와 정정 사유를 입력하고 구매 라인 수량과 부가세 제외 단가를 확인한 뒤 원 송장에 대해 멱등 재대사(rematch)를 실행해야 합니다. 대사를 통과해야만 입고 가계정을 정리하고 '공급업체 지급' Flowable 결재 출금으로 넘깁니다.

![매입 송장 3자 대사 차이 정정 및 재대사 대화상자: 검토 근거, 사유 입력과 구매 라인 수량·단가 대조 강제](../images/ko-KR/finance-invoice-match-rematch-dialog.png)

## 2. 거래처 결제조건 3계층 상속 규칙과 전용 환율

그룹사 다법인·다통화 정밀 정산을 지원하기 위해 omni-finance는 BP-MDM-2026에서 두 가지 구조화된 파라미터 기반을 마련했습니다.

1. 3계층 상속 결제 규칙(fin_partner_settlement_rule): 테넌트 단위 결제조건 템플릿(fin_payment_term, 예: NET30, EOM+15)을 관리하며, 청구서 발행 시 매출채권 기간 및 만기일(due_date)을 산정할 때 PARTNER_ENTITY(법인+거래처 전용) → PARTNER_DEFAULT(거래처 기본) → ENTITY_DEFAULT(법인/테넌트 기본) 3계층 우선순위로 엄격히 폴백합니다.
2. 거래처 전용 환율(fin_partner_fx_rate): 특정 법인과 거래처의 약정 환율을 관리하며 일반 다중 장부 외화 환율(fin_exchange_rate)보다 우선 적용됩니다. 또한 거래처 매출채권 연체 현황을 제공하여 연체 한도 초과 시 영업 confirmQuote()의 강제 주문 차단 방어선을 직접 발동시킵니다.

![재무 거래처·결제조건·환율 화면: 결제조건, 3계층 상속 결제 규칙 및 거래처 전용 환율 관리](../images/ko-KR/finance-partner-finance.png)

## 3. 거래처 여신 자금풀, 방안 A 선수금 버퍼 및 AR 수금 취소 롤백

### 1. 자금풀 구조와 Append-Only 원장
- 전용 법인풀과 그룹 공유풀(`*`): 개별 거래처 또는 관계사 그룹 단위로 자금풀(fin_credit_pool)을 구성해 고정 여신 한도, 보증금/담보 한도, 임시 여신 한도(credit_temp_limit_approval / credit_limit 전용 결재 워크플로 경유) 및 선수금 잔액을 통합 관리합니다.
- 불변 여신 원장(fin_credit_ledger): 모든 동결(SO_FREEZE), 반품 해제(SO_RETURN_UNFREEZE), 청구 점유, 수금 해제, 취소 롤백(RECEIPT_ROLLBACK)은 고유 멱등 키 source_action_id로 Append-Only 기록되며 과거 스냅샷을 덮어쓰지 않습니다.
- 이중 정기 거버넌스 작업: XXL-JOB 작업 creditReconciliationJobHandler(테넌트 횡단 일일 여신 잔액 대사 및 차이 기록)와 creditTempLimitExpiryJobHandler(임시 한도 만료 자동 회수)를 함께 운영합니다.

![거래처 여신 자금풀 임시 한도 신청 대화상자: 조정 유형, 증액 금액, 만료 일시 및 신청 사유 입력으로 결재 상신](../images/ko-KR/finance-credit-temp-limit-dialog.png)

### 2. 방안 A 선수금 버퍼 기준과 수금 취소 동일 트랜잭션 롤백
- 방안 A 회계 기준: prepaid_balance(선수금 잔액)는 여신 가용 한도 버퍼로만 작동하며 fin_ar_balance.outstanding_amount(매출채권 미결 잔액)를 직접 차감하지 않습니다. 청구 점유 시 선수금을 우선 동결/차감해 prepaid_occupied를 기록하고, 수금 반제 시 비례 복원, 적자 취소 시 비례 역분개합니다.
- AR 수금 취소 롤백(POST /api/finance/ar/receipt/{id}/cancel): 오입력된 수금을 취소할 때는 매출채권 '수금 전표' 탭에서 취소를 실행·확인해야 하며, 백엔드는 동일 로컬 트랜잭션 안에서 세 가지를 원자적으로 수행합니다—매출채권 반제 잔액 복원, CreditControlService.rollbackOnReceiptCancel 호출로 RECEIPT_ROLLBACK 여신 원장 기록(선수금 부족 시 409 차단), 연계된 총계정원장 전표 역분개.

![매출채권 수금 전표 취소 및 3자 롤백 확인 대화상자: AR 반제, 여신 점유 및 총계정원장 전표를 단일 트랜잭션으로 롤백](../images/ko-KR/finance-ar-receipt-cancel-dialog.png)

### 3. 6개 테이블 행 수준 및 법인 데이터 권한 격리
omni-finance는 omni.service.data-scope.enabled: true를 활성화하고 FinanceDataPermissionHandler + FinanceLegalEntityScopeAspect로 6개 민감 거버넌스 테이블에 정밀 격리를 적용합니다.
- 4개 여신 테이블(fin_credit_pool, fin_credit_ledger, fin_credit_limit_request, fin_credit_reconciliation_log): 인가된 법인 + 공유풀 `*` 기준 필터링(한도 신청은 신청자/조직 범위 중첩, 대사 로그는 자금풀 소속 상속).
- 2개 파라미터 테이블(fin_partner_settlement_rule, fin_partner_fx_rate): 인가된 법인 기준 필터링(거래처 환율은 `*` 미개방, 결제 규칙은 제한 사용자에게 PARTNER_DEFAULT 읽기 전용 개방). 내부 청구 및 전기 환산은 FinanceSystemScope로 명시적 시스템 스코프로 전환한 뒤 finally에서 반드시 스냅샷을 복구합니다.

## 4. 자금 및 세무: 은행 거래명세서와 세무 영수증 폐루프

- 은행 거래명세서(BankController): 은행 계좌와 거래처/법인 바인딩을 검증하고 CSV 은행 거래명세서 배치를 가져와 시스템 수금/지급 후보 내역과 건별 대조합니다. 미매칭 항목은 월말 마감 차단 항목으로 직접 표시됩니다.
- 세무 설정 및 영수증(TaxConfigurationController / TaxReceiptController): 배포된 세무 설정을 구매·영업 읽기 전용 프로젝션에 동기화하고, 외부 세금계산서 영수증의 검증, 배치 대사 및 매입세액 공제/환급 전기를 일괄 처리합니다.

![은행 거래명세서 대사 화면: 은행 거래내역과 시스템 현금 후보 내역을 건별로 매칭](../images/ko-KR/finance-bank-statement.png)

## 더 읽어보기

- 이전 장: [5. 재무 총계정원장: 자동 전기, 불변 전표, 기초 전환과 월말 마감 잠금](erp-auto-posting-closing.kr.md)
- 다음 장: [7. 프로젝트 원가회계: WBS, 관리 기준 공수와 HMAC 4계층 수익성 트리밍](erp-project-profitability.kr.md)
- 일상 실무: [재무 및 월말 마감 튜토리얼](usage-finance.kr.md) · 엔지니어링 기준: [재무 서비스 명세](../finance.kr.md)
