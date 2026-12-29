# 3. 재고 수불 원장, 3 물리 버킷과 이동가중평균 평가

재고 시스템을 처음 설계할 때 흔히 떠올리는 방식은 stock(sku_id, qty) 테이블 하나를 두고 입고 시 더하고 출고 시 빼며, 실사 부족분이 생기면 수동 UPDATE로 실사 수량에 맞춰 덮어쓰는 것입니다. 겉보기엔 간단하지만 오픈 첫 달 월말에 재무팀이 전표 뭉치를 들고 와 "창고에서 30만 원어치 재고가 사라졌는데 시스템에 기록이 하나도 없는 이유가 무엇인가?"라고 따지는 순간 시스템은 무너집니다.

Omni-Stack 재고 서비스(omni-inventory, 포트 8109)는 불변 재고 이동 수불 원장(inv_stock_movement) + 3개 상호배타 물리 버킷과 영업 예약 격리 + 이동가중평균 원가 + 잔량 0화 단수 흡수 보호 + 2단계 실사 승인 5대 메커니즘으로 장부·실물 불일치, 원가 폭주, 임의 조정을 근본부터 차단합니다.

## 1. 왜 잔액 테이블이 진실이 아닌가: 3 물리 버킷과 예약 점유 흐름

omni-inventory에서 재고 잔액 테이블(inv_stock_balance)은 실시간 프로젝션이며, 불변 이동 수불 테이블(inv_stock_movement)이 감사의 진실입니다. 모든 입고, 검수 합격, 불합격, 영업 예약, 출고 인도, 제조 자재 출고, 완제품 입고, 실사 조정은 반드시 고유 멱등 키 sourceActionId를 지닌 수불 레코드를 생성해야 합니다.

```mermaid
stateDiagram-v2
    [*] --> 검수대기버킷_pendingQty: 구매 입고 시 검수대기 적재
    검수대기버킷_pendingQty --> 가용버킷_availableQty: 검수 합격 (avgCost 재계산)
    검수대기버킷_pendingQty --> 불합격버킷_rejectedQty: 검수 불합격 시 반품대기 전환
    가용버킷_availableQty --> 영업예약점유_reservedQty: 판매주문 예약 (자유가용 = available - reserved)
    영업예약점유_reservedQty --> 정식출고: availableQty & reservedQty 차감<br/>시점 avgCost로 원가 전기
    가용버킷_availableQty --> 제조자재출고: 동기 Feign 차감 (마이너스 재고 엄금)
    가용버킷_availableQty --> 실사조정수불: 실사 과부족 불변 수불 생성 → 재무 2단계 승인
```

### 혼동하기 쉬운 두 가지 경계

1. 3 물리 버킷 + 영업 예약 점유(혼합 계산 금지): inv_stock_balance의 세 상호배타 물리 버킷은 pendingQty(검수대기), availableQty(가용), rejectedQty(불합격)입니다. reservedQty는 제4의 물리 버킷이 아니라 availableQty 내부의 판매주문 예약 점유량입니다(자유 가용 수량 = availableQty - reservedQty, 현재 생산 작업지시 예약은 미포함).
2. 창고와 로케이션의 현행 거버넌스 경계: 물리 창고(inv_warehouse)와 하위 로케이션(inv_location)은 별도 참조 데이터 관리 화면을 제공하지만, 로케이션은 현재 참조 마스터 데이터 관리 용도에 국한되며 장부 재고 잔액 및 입출고 원가 집계 차원에는 아직 편입되지 않았습니다.

![창고 및 로케이션 거버넌스와 신규 창고 생성 대화상자 화면](../images/ko-KR/inventory-warehouse-create-dialog.png)

## 2. 왜 마이너스 재고와 잔액 직접 수정을 엄격히 금지하는가?

::: warning 마이너스 재고의 치명적 재앙: 이동가중평균 원가가 순식간에 붕괴합니다
재고가 -5개, 금액 -500원까지 내려가도록 허용한 뒤 단가 120원짜리 5개(총액 600원)가 새로 입고됐다고 가정해 봅시다. 수량은 0개가 되었지만 재고 평가 총액은 +100원이 됩니다—창고에 물건은 단 하나도 없는데 장부에는 100원의 유령 재고 자산이 남는 것입니다! 이것이 엔터프라이즈 ERP에서 '마이너스 재고 금지'를 행 수준 락과 비즈니스 이중 레드라인으로 못 박는 근본 이유입니다.
:::

### 이동가중평균, 0화 단수 흡수 및 이력 재계산

- 입고 재계산 공식: 합격 입고 즉시 신규 단가 = (기존 재고 금액 + 금번 입고 금액) / (기존 가용 수량 + 금번 입고 수량)으로 avgCost를 갱신합니다. 모든 수량·단가·금액 컬럼은 DB에서 DECIMAL, JSON 인터페이스에서는 10진수 문자열을 사용합니다.
- 0화 출고 단수 흡수 보호(`<= 0.01`): 분할 출고의 소수 반올림으로 마지막 출고 시 수량이 0이 되면서 미세한 단수가 남을 수 있습니다. 시스템은 `<= 0.01` 이하의 미세 단수를 자동 흡수(메트릭 omni_inventory_issue_rounding_total{result="absorbed"} 보고)하며, 한도를 초과하거나 평가 이상이 감지되면 출고를 단호히 거부하고 inv_issue_valuation_exception 예외 테이블에 기록합니다. 통제된 이력 평가 재계산도 지원합니다.

![실시간 재고 잔액과 이동가중평균 단가 조회 화면](../images/ko-KR/inventory-balance-avg-cost.png)

## 3. 역순 검수 자동 재시도, 기초 잔액 설정 및 2단계 실사 마감

### 1. 구매 역순 검수 재시도(warehouseReceiptRetryHandler)
분산 비동기 환경에서는 구매 '검수 합격' 이벤트가 '입고 접수' 이벤트보다 먼저 재고 서비스에 도착할 수 있습니다. 시스템은 메시지를 버리거나 데드레터로 보내지 않고 waiting_receipt 상태로 안전하게 보관한 뒤, omni-inventory의 XXL-JOB 시스템 작업 warehouseReceiptRetryHandler(포트 9909)가 주기적으로 스캔하여 입고 반영 후 자동으로 출하/적치를 이어갑니다. 전 과정은 omni_inbox_operations_total{destination="inventory-warehouse-receipt"} 메트릭으로 관측할 수 있습니다.

### 2. 재무 주도의 기초 재고 반영
오픈 전 기초 재고는 테이블 수동 수정이 아니라 재무 통합 기초 전환 인터페이스를 통해 /api/internal/inventory/openings를 호출해 inv_opening_batch에 적재함으로써 재무 총계정원장 기초 잔액과 엄격히 정합을 맞춥니다.

### 3. 실사 차이 2단계 승인 폐루프
창고 실사에서 과잉/부족이 발견되면 '재고 실사' 화면에서 실사 수량과 사유를 입력합니다.
1. 1단계(재고 확정): 즉시 불변 실사 이동 수불(inv_stock_movement)을 생성하고 Outbox 토픽 inventory-stock-movement-event로 omni-finance에 발행해 미결 가계정 전표(fin_stocktake_pending)를 생성합니다.
2. 2단계(재무 승인 재분류): 재무팀이 '실사 차이 회계'에서 전용 결재 워크플로 erp-stocktake-resolution을 기안하고 ERP_STOCKTAKE_APPROVER 승인을 거쳐 재분류 2차 전표로 미결 잔액을 정산합니다. 이를 통해 창고 담당자의 임의 손실 상계를 원천 차단합니다.

![재고 실사 입력 대화상자 화면: 실사 수량, 원천 전표 번호 및 차이 사유를 입력해 불변 수불 생성](../images/ko-KR/inventory-stocktake-dialog.png)

![재고 실사 결과 추적 화면: 장부/실사/차이 수량, 조정 금액 및 연계 불변 이동 수불 ID 표시](../images/ko-KR/inventory-stocktake-result.png)

## 더 읽어보기

- 이전 장: [2. 영업 이행(O2C), 주문 4중 방어선과 거래처 여신 연동](erp-sales-o2c-credit.kr.md)
- 다음 장: [4. 제조 실행: MRP 순부족량, 작업지시 흐름과 WIP 원가](erp-manufacturing-mrp-wip.kr.md)
- 일상 실무: [창고 및 재고 관리 튜토리얼](usage-inventory.kr.md) · 엔지니어링 기준: [재고 서비스 명세](../inventory.kr.md)
