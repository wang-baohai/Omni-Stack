# 재고 서비스(omni-inventory) 엔지니어링 사실

## 1. 모듈 경계 및 런타임 속성

| 속성 | 현재 값 |
|---|---|
| 서비스 식별자 / 포트 | `omni-inventory` / HTTP `8109`(내부 거버넌스 `19909`) |
| XXL-JOB 실행기 | `omni-inventory` / `9909`(`mqRelayHandler` 및 `warehouseReceiptRetryHandler` 2개 시스템 작업 포함) |
| Java 패키지 / API 접두사 | `com.omni.inventory` / `/api/inventory` |
| 데이터베이스 / 테넌트 테이블 접두사 | `omni_inventory` / `inv_`(`sys_mq_message`는 테넌트 인터셉트 제외) |
| 필수 의존성 | `platform`, `auth`, `base`, `master` |
| MQ 및 동기 호출 경계 | **`inventory-domain-event` 토픽은 존재하지 않음**. 실제 Outbox 발행 토픽은 `inventory-stock-movement-event`(재무 자동 전표 및 구매 전기 회신 구동)와 `inventory-supplier-return-event`(구매 반품 회신 구동)이며, MQ 컨슈머는 2개뿐(구매 입고/검수 및 구매 반품). **판매 예약/출고/매출 반품과 제조 자재 불출/완공 입고는 모두 동기 HTTP Feign으로 연동하며 MQ를 경유하지 않음** |
| 감사 및 보안 | 쓰기 엔드포인트에 `@PreAuthorize` + `@OperLog` 선언, `XssConfigProvider` SPI 연동, `TenantLine`(`inv_*`) 활성화, **`omni.service.data-scope.enabled=false`**(행 수준 데이터 권한 인터셉트 없음) |

## 2. 핵심 도메인 모델 및 불변식

- **창고 및 로케이션 참조 데이터**: `inv_warehouse`와 `inv_location`은 `WarehouseController`(`GET/POST/PUT /api/inventory/warehouses` 및 `/locations`)에서 유지 관리합니다. **로케이션은 현재 참조 마스터 데이터로만 관리되며 아직 장부/실물 재고 잔액 및 입출고 원가 계산 차원에는 반영되지 않았습니다**.
- **재고 잔액 및 이동가중평균 원가**: 핵심 테이블은 **`inv_stock_balance`**와 불변 원장 **`inv_stock_movement`**(멱등 키 `sourceActionId` 포함)입니다. 잔액은 가용(`availableQty`), 검수대기(`pendingQty`), 불합격(`rejectedQty`)의 3개 물리 수량 버킷과 재고 금액·가중평균 단가를 포함하며, **`reservedQty`는 독립된 네 번째 물리 버킷이 아니라 `availableQty` 내부의 판매 주문 예약 점유량**입니다(자유 가용량 = `availableQty - reservedQty`, 현재 생산 작업지시 예약은 없음).
- **마이너스 재고 금지 및 잔량 제로 출고 단수 보호**: 출고와 예약은 행 단위 잠금과 가용 수량 검증을 통해 마이너스 재고를 엄격히 금지합니다. 재고가 0이 되는 출고에서 미세 소수점 단수가 발생할 경우 `<= 0.01` 단수를 흡수하여 `omni_inventory_issue_rounding_total{result="absorbed"}`에 집계하며, 한도 초과 또는 이상 평가 시 출고를 거부하고 `inv_issue_valuation_exception`에 등록함과 동시에 통제된 과거 평가 재계산을 지원합니다.
- **재고 기초 이월 임포트**: `inv_opening_batch` 및 내부 진입점 `/api/internal/inventory/openings`를 통해 재무 주도의 재고 기초 기장 및 통제 대사를 수용합니다.
- **재고 실사 2단계 폐쇄 루프**: `inv_stocktake`은 창고/배치 단위 슬라이스 실사를 지원하며, 실사 잉여/손실 확정 즉시 실사 이동 내역을 생성하여 재무 미처리 보조원장(`fin_stocktake_pending`)으로 전송하고, 이후 재무 측에서 전용 `erp-stocktake-resolution` 결재 워크플로를 기동하여 재분류 2차 전표를 완료합니다.
- **역순 검수 자동 재시도**: `warehouseReceiptRetryHandler`가 `waiting_receipt` 상태의 역순 검수 이벤트를 주기적으로 스캔해 자동으로 입고를 이어가며, 상태는 `omni_inbox_operations_total{destination="inventory-warehouse-receipt"}`로 관측합니다.
- **수치 정밀도**: 모든 수량, 단가, 금액 필드는 데이터베이스에서 `DECIMAL`을 사용하며 JSON API에서는 10진 문자열로 전송합니다.

## 3. 권한 및 프론트엔드 진입점

- 권한 루트: `inventory`.
- 프론트엔드 독립 라우트 페이지: `inventory:overview`(재고 개요), `inventory:balance`(재고 잔액), `inventory:stocktake`(재고 실사), `inventory:receipt-status`(입고 전기 상태), `inventory:warehouse`(창고 및 로케이션, API 권한 `inventory:warehouse:list` / `inventory:warehouse:manage`).

## 4. 관련 문서

- 평가 알고리즘과 2단계 실사는 [재고 다중 버킷 평가 및 실사 폐쇄 루프](wiki/erp-inventory-valuation.kr.md), 일상 화면 조작은 [재고 관리 사용 튜토리얼](wiki/usage-inventory.kr.md), MQ 트랜잭셔널 아웃박스 규범은 [MQ 신뢰성](mq-reliability.kr.md)을 참조하십시오.
