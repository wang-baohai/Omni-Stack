# 판매 서비스(omni-sales) 엔지니어링 사실

## 1. 모듈 경계 및 런타임 속성

| 속성 | 현재 값 |
|---|---|
| 서비스 식별자 / 포트 | `omni-sales` / HTTP `8111`(내부 거버넌스 `19911`) |
| Java 패키지 / API 접두사 | `com.omni.sales` / `/api/sales` |
| 데이터베이스 / 테넌트 테이블 접두사 | `omni_sales` / `sal_`(`sys_mq_message`는 테넌트 인터셉트 제외) |
| 필수 의존성 | `platform`, `auth`, `base`, `crm`, `master`, `inventory`, `finance` |
| 서비스 간 연동 | **Outbox 비즈니스 이벤트 발행 없음**; 업스트림 읽기 전용 프로젝션 토픽 3종(마스터 데이터/재무 세무 설정 등)만 소비하며, 재고 예약/출고/매출 반품, 마스터 데이터 거래처 검증, 재무 연체 및 신용 동결은 모두 **동기 OpenFeign**으로 처리; 재무 매출채권 청구는 `omni-finance`가 내부 API로 판매 이행 전표를 능동 조회하여 생성 |
| 감사 및 보안 | 쓰기 엔드포인트에 `@PreAuthorize` + `@OperLog` 선언, `XssConfigProvider` SPI 연동, `TenantLine`(`sal_*`) 활성화, **`omni.service.data-scope.enabled=false`**(행 수준 데이터 권한 인터셉트 없음, 기능 권한·법인 권한·비즈니스 가드로 통제) |

## 2. 핵심 도메인 흐름 및 실패 복구 계약

- **세금 포함 견적 및 프로젝트 귀속**: CRM 영업기회/고객, 대상 법인, 표준 SKU 및 선택적 행 단위 `project_id`를 참조하여 세금 포함 견적서(`sal_quote`, `erp_tax_configuration_projection` 기준으로 세율 스냅샷 동결)를 생성하고, 확정 후 정식 판매 주문(`sal_order`)을 생성합니다.
- **마스터 데이터 매핑 강제 검증 및 HTTP 409 복구 가이드(트리거 시점은 견적 생성)**: **`createQuote()`**(주문 전환 단계가 아닌 견적서 생성 단계)에서 CRM 고객이 `omni-master`에 `ACTIVE` 거래처 매핑을 보유했는지 엄격히 검증합니다. 누락 시 백엔드는 HTTP 409와 구조화 오류 코드 `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<sourceId>`를 반환하며, 프론트엔드 견적 페이지는 사전 입력된 `/admin/master/source-mapping`으로 원클릭 이동하는 안내 대화상자를 띄워 매핑 보완 후 견적을 다시 제출할 수 있도록 합니다.
- **재고 예약/해제, 출하 출고 및 매출 반품**: 주문 확정 후 동기 Feign으로 `omni-inventory`를 호출하여 재고 예약, 해제, 출하 출고(`sal_fulfillment`) 및 원 출고 액션 ID 기준 고객 매출 반품을 수행합니다. 출고 원가 전표는 `omni-inventory`가 비동기 Outbox로 재무를 구동하며, 판매 매출채권 청구 및 적자 매출채권은 `omni-finance`가 능동 조회하여 세무 영수증과 연계하므로 판매 측에서는 Outbox로 매출채권을 자동 푸시하지 않습니다.
- **미결 판매 주문 기초 이월 임포트(`0007`)**: `POST /api/sales/order/opening`(`sales:order:opening` 권한 필요)을 통해 과거 미결 판매 주문을 임포트하고 재무 전체 장부 기초 전환 대사에 포함합니다.

## 3. BP-MDM-2026 주문 4중 방어선 및 신용 동결 연동

1. **법인 접근 가드**: `createQuote()`와 `confirmQuote()`에서 현재 사용자의 대상 법인 권한을 강제 검증(파일럿 우회 없음);
2. **거래처 심사 및 법인 바인딩 가드**: 주문 전환 시 동기적으로 `omni-master`를 호출해 거래처가 블랙리스트 미등록·승인 완료·활성 상태이며 대상 법인 바인딩이 유효한지 검증;
3. **연체 매출채권 하드 차단**: 주문 전환 전 `omni-finance`를 통해 고객에게 주문 차단 정책을 유발하는 연체 매출채권이 없는지 검증;
4. **동기 신용 동결, 롤백 보상 및 매출 반품 시 해제**:
   - `confirmQuote()`는 비내부 거래처(`isInternal != 1`)에 대해 견적 단위 결정적 멱등 키 `SO_FREEZE:Q{quoteId}:{confirmRequestId}`로 `omni-finance`에 신용 사전 점검 및 동결을 호출하고 `sal_order.credit_frozen = 1`을 표시하며 `TransactionSynchronization`으로 로컬 트랜잭션 롤백 보상 해제를 등록;
   - `FulfillmentServiceImpl.returnGoods()`(주문 `credit_frozen == 1`인 경우)에서만 `SO_RETURN_UNFREEZE:{orderId}:{actionId}`로 신용 해제를 호출하며, 재고 예약(`reserve`)에서는 절대 해제를 트리거하지 않습니다.

## 4. 권한 및 프론트엔드 진입점

- 권한 루트: `sales`(`sales:order:opening` 기초 임포트 권한 포함).
- 프론트엔드 독립 라우트 페이지: `sales:overview`(판매 개요), `sales:quote`(판매 견적서), `sales:order`(판매 주문 및 이행).

## 5. 관련 문서

- 마스터 데이터 매핑 및 거래처 신용통제는 [마스터 데이터 거버넌스 규범](design/mdm-governance.md) 및 [거래처 마스터·업무재무 신용통제 아키텍처](design/partner-mdm-architecture.md), CRM 업스트림 흐름은 [CRM 도메인 문서](crm.kr.md), 일상 화면 조작은 [판매 관리 사용 튜토리얼](wiki/usage-sales.kr.md)을 참조하십시오.
