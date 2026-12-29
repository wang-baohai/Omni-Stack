# 2. 영업 이행(O2C), 주문 4중 방어선과 거래처 여신 연동

풀스택 ERP에서 영업 서비스(omni-sales, 포트 8111)는 고객 영업기회(CRM), 마스터 데이터 허브(Master), 창고 재고(Inventory), 재무 여신/매출채권(Finance) 네 영역이 교차하는 핵심 허브입니다. 방어선 설계가 느슨하면 '블랙리스트 고객 판매', '여신 한도 초과 출고', '마이너스 재고 출고', '매출채권 귀속 거래처 누락'이라는 4대 사고가 즉시 발생합니다. 본 장에서는 omni-sales의 Outbox 발행 제로 동기 협업 경계, 견적 생성 409 매핑 복구, 주문 확정 4중 방어선, 그리고 여신 동결/롤백 보상/반품 해제 메커니즘을 해부합니다.

## 1. 왜 omni-sales는 'Outbox 발행 제로 + 전면 동기 가드레일'을 선택했는가

재고 서비스와 달리 omni-sales는 MQ로 어떠한 업무용 Outbox 이벤트도 발행하지 않습니다(세무 설정 스냅샷 erp_tax_configuration_projection 등 3종 상위 읽기 전용 프로젝션만 구독). 영업 생명주기의 모든 핵심 동작은 그 자리에서 확정적인 허용 또는 거부 판정을 받아야 하기 때문입니다.

```mermaid
sequenceDiagram
    participant UI as 영업 담당 / 매니저
    participant SAL as omni-sales (8111)
    participant MDM as omni-master (8108)
    participant FIN as omni-finance (8110)
    participant INV as omni-inventory (8109)

    UI->>SAL: 1. createQuote() 부가세 포함 견적 생성
    SAL->>MDM: CRM 고객 ACTIVE 거래처 매핑 동기 조회
    alt 매핑 누락
        MDM-->>SAL: 매핑 없음
        SAL-->>UI: 409 MASTER_MAPPING_MISSING:CRM:CUSTOMER:{id}
    else 매핑 유효
        SAL-->>UI: 세율 스냅샷이 고정된 견적 초안 생성
    end

    UI->>SAL: 2. confirmQuote() 주문 확정(4중 방어선)
    SAL->>MDM: 방어선 1-2: 법인 권한 + 거래처 미차단/활성/법인 바인딩 확인
    SAL->>FIN: 방어선 3-4: 연체 채권 강제 차단 + SO_FREEZE 여신 동기 동결
    SAL->>SAL: 로컬 트랜잭션 sal_order (credit_frozen=1) 저장<br/>TransactionSynchronization 롤백 보상 해제 등록

    UI->>SAL: 3. reserve / deliver / returnGoods
    SAL->>INV: 재고 예약, 출고 인도 또는 반품 입고 동기 호출
    INV-->>FIN: Outbox 비동기로 매출원가 재고 전표 전달
    SAL->>FIN: returnGoods만 SO_RETURN_UNFREEZE 여신 해제 트리거
    FIN->>SAL: 재무 측이 이행 전표를 능동 조회하여 매출채권 청구서 발행
```

## 2. 견적 생성(createQuote): 세율 스냅샷과 409 매핑 사전 차단

### 1. 세율 스냅샷 포함 견적과 선택적 projectId
견적서 생성 시 시스템은 로컬 읽기 전용 프로젝션 erp_tax_configuration_projection에서 대상 법인과 통화의 승인·배포된 매출 세율 구성을 읽어 견적 라인에 고정(taxSnapshot)합니다. 따라서 이후 세율이 개정되어도 과거 견적서가 소급 변경되지 않습니다. 또한 라인 단위로 선택적 프로젝트 projectId를 연결해 프로젝트 수익성 대시보드의 모듈 간 매출 집계에 활용할 수 있습니다.

![부가세 포함 판매 견적서 신규 생성 대화상자: 영업기회 ID, 법인, 통화, SKU, 프로젝트 및 세무 설정 입력](../images/ko-KR/sales-quote-create-dialog.png)

### 2. 왜 주문 전환이 아닌 createQuote 단계에서 409를 차단하는가?
CRM에서 신규 등록한 고객의 비동기 마스터 동기화가 아직 완료되지 않았거나 기존 고객에 ACTIVE 거래처 매핑이 누락된 경우, SalesOrderServiceImpl.createQuote()는 즉시 비즈니스 코드 409 와 구조화된 진단 접두사 `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<customerId>`를 반환해 차단합니다. 영업 담당자가 긴 견적 승인 절차를 다 거친 뒤 마지막 주문 전환 단계에서 거래처 마스터 누락을 발견하는 낭비를 막아줍니다. /admin/master/source-mapping에서 매핑을 보완하고 다시 제출하면 정상 복구됩니다.

![고객 마스터 매핑 누락 시 견적 생성 409 차단 화면: 서버가 쓰기를 거부하고 추적 가능한 진단 코드를 반환](../images/ko-KR/sales-quote-409-mapping-guide.png)

## 3. 주문 확정(confirmQuote)의 4중 방어선과 트랜잭션 보상

'주문 확정'을 클릭하면 omni-sales는 엄격한 순서로 4중 방어선을 실행하며 어느 단계든 실패하면 즉시 Fail-Closed로 차단합니다.

1. 법인 접근 권한 가드: 현재 작업자가 대상 법인에 대한 작업 권한을 보유했는지 엄격히 검증합니다(파일럿 우회 없음).
2. 거래처 자격 및 법인 바인딩 가드: omni-master를 동기 호출해 거래처가 직교 블랙리스트에 없고, 승인이 활성화되었으며, 업무 상태가 활성이고, 대상 법인에 유효한 바인딩(md_partner_legal_entity)이 존재하는지 확인합니다.
3. 연체 매출채권 강제 차단: omni-finance를 동기 호출해 해당 거래처가 대상 법인 아래에서 주문 차단 정책을 유발하는 연체 채권 잔액을 보유했는지 점검합니다.
4. 여신 자금풀 동기 동결 및 롤백 보상:
   - 외부 거래처(isInternal != 1, 자사 법인 자동 동기화 `INT-*` 내부 거래처는 외부 여신 통제 면제)에 대해 결정적 멱등 키 SO_FREEZE:Q{quoteId}:{confirmRequestId} 로 omni-finance를 동기 호출해 여신 한도를 동결하고 sal_order에 credit_frozen = 1을 기록합니다.
   - 분산 일관성 안전망: Spring TransactionSynchronization.afterCompletion(STATUS_ROLLED_BACK) 콜백을 등록해 omni-sales 로컬 DB 커밋이 실패해 롤백될 경우 즉시 보상 해제를 실행하여 점유된 여신 한도를 반환함으로써 '유령 동결'을 방지합니다.

## 4. 이행 출고, 고객 반품 및 기초 미결 주문 일괄 가져오기

주문 확정 후 이행 단계의 모든 출고와 반품은 멱등 키 actionId를 수반하며, 상세 드로어에서 이행 이력과 재고 전기 영수증(StockPostingResults)을 투명하게 확인할 수 있습니다.

![판매주문 상세 드로어 화면: 주문 라인, 출고/반품 진입점 및 연계된 재고 이동 전기 영수증 표시](../images/ko-KR/sales-order-detail-drawer.png)

- 재고 예약(reserve)은 절대 여신을 해제하지 않음: 예약은 omni-inventory의 가용 재고 내부에서 reservedQty 점유만 할당할 뿐 고객 채권 노출액을 바꾸지 않습니다.
- 출고 인도(deliver): 가용 재고를 동기 차감하고 재고 측이 비동기 Outbox로 재무에 매출원가 전기를 통지합니다. 매출채권 청구서는 재무 '매출채권' 화면에서 이행 전표를 능동 조회해 발행합니다.
- 고객 판매반품(returnGoods): 기존 전기된 deliverActionId 참조를 필수 요구하며, 먼저 동기 반품 입고를 완료한 뒤 credit_frozen == 1 주문에 대해 SO_RETURN_UNFREEZE:{orderId}:{actionId} 로 해당 여신 한도를 정밀하게 해제합니다.

![고객 판매반품 대화상자 화면: 재고 반품과 여신 해제의 중복 방지를 위해 원 출고 액션 ID 연계를 강제](../images/ko-KR/sales-order-return-dialog.png)

- 기초 미결 판매주문 가져오기: POST /api/sales/order/opening(sales:order:opening 권한 필요)으로 오픈 전 미결 주문을 일괄 가져와 재무 4차원 기초 전환 대사에 편입할 수 있습니다.

## 더 읽어보기

- 이전 장: [1. ERP 아키텍처 파노라마와 7개 서비스 협업 경계](erp-architecture-panorama.kr.md)
- 다음 장: [3. 재고 수불 원장, 3 물리 버킷과 이동가중평균 평가](erp-inventory-valuation.kr.md)
- 일상 실무: [영업 관리 튜토리얼](usage-sales.kr.md) · 엔지니어링 기준: [영업 서비스 명세](../sales.kr.md)
