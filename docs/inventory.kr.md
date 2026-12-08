# 재고 서비스(omni-inventory) 엔지니어링 사실

## 1. 모듈 경계 및 런타임 속성

| 속성 | 현재 값 |
|---|---|
| 서비스 식별자 / 포트 | `omni-inventory` / HTTP `8109`(내부 거버넌스 `19909`) |
| Java 패키지 / API 접두사 | `com.omni.inventory` / `/api/inventory` |
| 데이터베이스 / 테넌트 테이블 접두사 | `omni_inventory` / `inv_`(`sys_mq_message`는 테넌트 인터셉트 제외) |
| 필수 의존성 | `platform`, `auth`, `base`, `master` |
| MQ 기능 | 프로듀서 `inventory-domain-event`(Transactional Outbox), 컨슈머는 구매 입고·판매 예약/출고·제조 출고/완공 이벤트와 연동 |
| 감사 및 보안 | 쓰기 엔드포인트에 `@PreAuthorize` + `@OperLog` 선언, `XssConfigProvider` SPI 연동, 테넌트 격리 |

## 2. 핵심 도메인 모델 및 불변식

- **창고 및 로케이션 참조 데이터**: `inv_warehouse`와 `inv_location`으로, `WarehouseController`(`GET/POST/PUT /api/inventory/warehouses` 및 `/locations`)가 통제된 거버넌스 API와 프론트엔드 독립 메뉴 `inventory:warehouse`를 제공합니다.
- **재고 잔액 및 이동가중평균 원가**: `inv_balance`는 가용(`availableQty`), 검수대기(`pendingQty`), 예약(`reservedQty`), 반품/불합격(`rejectedQty`) 수량과 재고 금액/가중평균 단가를 구분하며, 모든 잔액 변동은 반드시 불변 원장 `inv_movement`(멱등 키 `sourceActionId` 포함)를 동반해야 합니다.
- **마이너스 재고 금지**: 출고와 예약 모두 행 단위 잠금과 가용 수량 검증을 통해 초과 판매를 방지하며, 가용 재고가 음수로 차감되는 것을 허용하지 않습니다.
- **재고 실사 및 차이 처리**: `inv_stocktake`은 실사 수량과 장부 수량의 차이를 기록하며, 확정 시 실사 이동 내역을 생성하고 재무 도메인(`fin_stocktake_pending`)으로 이벤트를 전송해 승인 및 재분류 절차를 진행합니다.
- **수치 정밀도**: 모든 수량, 단가, 금액 필드는 데이터베이스에서 `DECIMAL`을 사용하며 JSON API에서는 10진 문자열로 전송합니다.

## 3. 권한 및 프론트엔드 진입점

- 권한 루트: `inventory`.
- 프론트엔드 독립 라우트 페이지: `inventory:overview`(재고 개요), `inventory:balance`(재고 잔액), `inventory:stocktake`(재고 실사), `inventory:receipt-status`(입고 전기 상태), `inventory:warehouse`(창고 및 로케이션, API 권한 `inventory:warehouse:list` / `inventory:warehouse:manage`).

## 4. 관련 문서

- 공통 개발 규범은 [백엔드 패턴](backend-patterns.kr.md) 및 [API 계약](api-contract.kr.md), MQ 트랜잭셔널 아웃박스 규범은 [MQ 신뢰성](mq-reliability.kr.md)을 참조하십시오.
