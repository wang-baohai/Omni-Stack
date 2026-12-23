# 구매 실행 엔지니어링 사실 및 런타임 경계

> 본 문서는 `omni-procurement`의 현행 서비스 경계, 테이블 구조, 권한 매트릭스, 핵심 흐름, 서비스 간 연동 및 API 계약을 유지 관리하며, 중국어 문서가 유일한 진실 원천입니다. 최초 MVP 설계 배경과 과거 설계 결정은 [구매 설계 기준선](design/procurement-design.kr.md)에 보존되며, 일상 조작 및 화면 안내는 [구매 관리 사용 튜토리얼](wiki/usage-procurement.kr.md)을 참조하십시오.

---

## 1. 서비스 및 영속성 경계

| 항목 | 현재 값 |
|---|---|
| Maven 모듈 / 서비스명 | `omni-procurement` |
| 비즈니스 포트 / 관리 포트 | `8106` / `19906` |
| XXL-JOB 실행기 | `omni-procurement` / `9906` |
| 데이터베이스 | `omni_procurement`(마이그레이션 `0001`–`0012`) |
| Gateway 라우트 | `/api/procurement/**` → `lb://omni-procurement`(`StripPrefix` 없음) |
| 결재 런타임 | 독립 `omni-workflow`(`omni-procurement`에 Flowable 또는 `omni-common-workflow` 도입 **금지**) |
| 의존 공통 라이브러리 | `omni-common-service`, `omni-common-core`, `omni-common`, `omni-common-mybatis`, `omni-common-redis`, `omni-common-operlog`, `omni-common-job`, `omni-common-mqlog` |

### 1.1 멀티테넌시 및 데이터 권한 경계

- `TenantLineInnerInterceptor`는 **`proc_*` 테이블만 인터셉트**합니다. `sys_mq_message` 및 `erp_tax_configuration_projection` 등 시스템/프로젝션 테이블은 각자의 규칙을 따르며, Outbox는 테넌트 인터셉트에 절대 포함되지 않아 릴레이가 모든 테넌트를 스캔할 수 있도록 보장합니다.
- **애그리게이트 수준 DataScope**:
  - 구매요청서(`proc_requisition`)는 요청자/요청조직(`requester_user_id` / `requester_unit_id`) 기준으로 필터링;
  - 견적요청(`proc_rfq`), 구매주문(`proc_purchase_order`), 입고전표(`proc_goods_receipt`) 및 구매반품(`proc_purchase_return`)은 담당자/담당조직(`owner_user_id` / `owner_unit_id`) 기준으로 필터링;
  - 모든 상세 행 테이블은 애그리게이트 루트를 통해 가시성을 상속하며, owner 열이 없는 자식 테이블에 owner SQL을 조립하는 것을 엄격히 금지;
  - 자재(`proc_material`), 자재 분류(`proc_material_category`), 결재 경로(`proc_approval_route`) 및 테넌트 설정은 테넌트 공유 리소스입니다.

---

## 2. 데이터 모델 진화(마이그레이션 `0001`–`0012`)

MVP 기본 테이블(자재, 분류, 구매요청, 결재 경로, RFQ/초대/견적 스냅샷, PO, GR, Inbox) 외에 `0004`–`0012` 마이그레이션으로 엔터프라이즈급 구매 역량 전반이 구현되었습니다:

| 마이그레이션 | 추가 역량 및 테이블/필드 |
|---|---|
| `0004-direct-purchase` | 직접 구매 주문(`RFQ_AWARD` / `DIRECT` / `REPLACEMENT` / `OPENING` 4종의 PO 출처 지원) |
| `0005-purchase-return` | 구매 반품 전표 `proc_purchase_return` 및 품목 테이블(반품 환불 및 교환 지원) |
| `0006-contract` | 구매 계약 `proc_contract`(백엔드 CRUD/상태 전이 API 가동 완료, 프론트엔드 독립 관리 페이지 보완 예정) |
| `0007-stock-posting` | 재고 전기 회신 프로젝션 `proc_stock_posting`(프론트엔드 입고/반품 페이지에서 `StockPostingResults`로 표시) |
| `0008-receipt-quality-actors` | 독립 검수 수행자 이력 기록으로 입고와 검수의 직무 분리(SoD) 지원 |
| `0009-closed-order-replacement` | 마감된 구매 주문에 교환 반품 기안 시 `REPLACEMENT` 보충 초안 주문을 자동 생성(삭제 금지) |
| `0010-order-line-project` | 전 구간 행 단위 `project_id` 귀속 및 `(materialId, projectId)` 행 유일 제약 |
| `0011-order-line-tax` | 구매 주문 행 세무 스냅샷 및 재무 세무 설정 읽기 전용 프로젝션 `erp_tax_configuration_projection` |
| `0012-order-opening` | 미결 구매 주문 기초 이월 임포트(`POST /api/procurement/purchase-order/opening`) |

---

## 3. 핵심 비즈니스 규칙 및 현행 역량

1. **구매 주문 4가지 출처**:
   - `RFQ_AWARD`: 견적요청 낙찰에서 생성;
   - `DIRECT`: `POST /api/procurement/purchase-order/direct`로 직접 생성(사전 RFQ 불필요);
   - `REPLACEMENT`: 마감된 구매 주문에 교환 반품 실행 시 시스템이 자동 생성하는 보충 초안 주문으로 **직접 삭제 불가**;
   - `OPENING`: `POST /api/procurement/purchase-order/opening` 기초 임포트로 생성된 미결 구매 주문.
2. **주문 마감(Close)**: `POST /api/procurement/purchase-order/{id}/close`를 통해 부분 입고되었거나 더 이상 진행하지 않는 구매 주문을 마감하고 연관 재무 예산 점유를 해제합니다.
3. **구매 반품 및 교환 자동 보충**: `PurchaseReturnController`를 통해 반품 전표를 생성·제출·진행하며 재고와 양방향 MQ 연동(`procurement.supplier-return.requested.v1` 발행, `InventorySupplierReturnConsumer` 회신 소비); 원 구매 주문이 마감되었고 교환을 선택한 경우 `REPLACEMENT` 초안 PO를 자동 생성합니다.
4. **독립 검수 및 직무 분리(SoD)**: 입고 확정과 검수 합격/불합격을 분리 통제하며 검수 API는 독립 권한 `procurement:goods-receipt:quality`를 요구합니다. 독립 검수가 활성화된 테넌트에서는 동일 수행자가 입고 확정과 검수 판정을 모두 수행할 수 없습니다(`same_actor` / `actor_unverified` 거부는 `omni_procurement_receipt_quality_denials_total`에 집계).
5. **서비스 간 강제 검증**:
   - **Master 거래처 거버넌스 연동**: `RfqServiceImpl`과 `PurchaseOrderServiceImpl`은 견적요청 발송, 주문 생성 및 확정 전 공급업체의 법인 바인딩 및 블랙리스트 상태를 실시간 검증;
   - **Finance 예산 연동**: `FinanceBudgetClient`를 통해 구매 예산 점유 및 마감/취소 시 해제 수행;
   - **Project 귀속 검증**: 주문 행에 `project_id`가 포함된 경우 `ProjectOrderClient`로 프로젝트 귀속을 검증하고 `(materialId, projectId)` 행 유일성 제약 적용;
   - **세무 설정 동결**: `erp_tax_configuration_projection`에서 유효 세율과 과세 기준을 주문 행에 동결.
6. **구매 계약 경계**: `ContractController`가 완전한 백엔드 계약 API와 권한 검증을 이미 제공하며, 프론트엔드에는 독립 계약 관리 페이지가 아직 개설되지 않았습니다.

---

## 4. API 및 권한 계약 개요

현재 `omni-procurement`는 **63개 외부 엔드포인트**(9개 외부 Controller)와 **9개 내부 엔드포인트**(5개 내부 Controller, `X-Internal-Token` + `X-Tenant-Id`로만 접근 가능하며 Gateway `no://op`으로 차단)를 포함합니다:

| 외부 Controller | 제공 역량 및 핵심 권한 |
|---|---|
| `OverviewController` | 구매 개요 및 반품 진입점 집계(`procurement:overview:list`) |
| `MaterialController` | 자재 카탈로그 및 분류 관리(`procurement:material:*`) |
| `ApprovalRouteController` | 구매요청 결재 경로 설정(`procurement:approval-route:*`) |
| `RequisitionController` | 구매요청 CRUD, 제출/회수/결재 재시도(`procurement:requisition:*`) |
| `RfqController` | 견적요청, 초대 공급업체, 견적 비교 및 낙찰(`procurement:rfq:*`) |
| `PurchaseOrderController` | PO 목록/상세, 직접 구매 `/direct`, 확정, 마감 `/{id}/close`, 기초 `/opening`(`procurement:purchase-order:*`) |
| `GoodsReceiptController` | 입고 생성/확정, 독립 검수 합격/불합격(`procurement:goods-receipt:create/confirm/quality`) 및 전기 회신 조회 |
| `PurchaseReturnController` | 구매 반품 생성/확정/교환 보충 및 전기 결과(`procurement:purchase-return:*`) |
| `ContractController` | 구매 계약 백엔드 API(`procurement:contract:*`) |

**내부 Controller(5개 / 9개 엔드포인트)**: `InternalRfqInvitationController`(SRM 포털 초대 조회용), `InternalAssetCandidateController`(Asset 자산 카드 후보 조회용), `InternalPurchaseOrderController`(Finance 3자 대사 및 매입채무 대조용), `InternalOpenSupplyController`(Manufacturing MRP 운송 중 구매 공급 조회용), `InternalSupplierPerformanceController`(SRM 공급업체 구매 이행 통계 조회용).

---

## 5. 서비스 간 MQ 계약(15종 발행 / 7종 소비)

- **Outbox 발행**(`ReliableMessageRelay.send(..., tenantId, eventId)`를 통해 `sys_mq_message`에 기록): 구매요청(`submitted`/`approved`/`rejected`/`cancelled`), 견적요청(`sent`/`awarded`), 구매주문(`created`/`confirmed`), 입고 및 창고 검수(`goods-receipt.confirmed`/`quality-passed`, `warehouse-receipt.confirmed`/`quality-released`/`quality-rejected`), 공급업체 반품 요청(`supplier-return.requested.v1`) 및 테넌트 초기화 결과 등 총 **15종 이벤트**를 포괄합니다.
- **소비 함수(7개)**: 워크플로 완료 이벤트(`WorkflowProcessCompletedConsumer`), SRM 포털 견적 제출(`QuotationSubmittedConsumer`), 재고 전기 회신(`ProcStockPostingConsumer`), 재고 공급업체 반품 완료(`InventorySupplierReturnConsumer`), 마스터 데이터/재무 세무 설정 프로젝션 및 테넌트 개통 요청 이벤트를 소비합니다. 모든 컨슈머는 로컬 Inbox 또는 유일 키로 멱등성을 보장합니다.

---

## 6. 프론트엔드 진입점 및 소스 탐색

- 프론트엔드 페이지는 `omni-frontend/src/views/procurement/`에 위치합니다(개요, 자재 카탈로그, 구매요청, 구매요청 결재 규칙, 견적 비교, 구매주문, 입고 확정; **구매 반품 진입점은 개요 페이지 하단과 전표 흐름에 통합되며 전기 회신은 `StockPostingResults.vue`를 재사용**).
- 소스 진입점은 [소스 인덱스](reference/source-map.kr.md), 전체 화면 단계는 [구매 관리 사용 튜토리얼](wiki/usage-procurement.kr.md)을 참조하십시오.
