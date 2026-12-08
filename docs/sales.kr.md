# 판매 서비스(omni-sales) 엔지니어링 사실

## 1. 모듈 경계 및 런타임 속성

| 속성 | 현재 값 |
|---|---|
| 서비스 식별자 / 포트 | `omni-sales` / HTTP `8111`(내부 거버넌스 `19911`) |
| Java 패키지 / API 접두사 | `com.omni.sales` / `/api/sales` |
| 데이터베이스 / 테넌트 테이블 접두사 | `omni_sales` / `sal_`(`sys_mq_message`는 테넌트 인터셉트 제외) |
| 필수 의존성 | `platform`, `auth`, `base`, `crm`, `master`, `inventory`, `finance` |
| 서비스 간 연동 | Feign으로 마스터 데이터 거래처 및 SKU 매핑을 조회하고, Outbox MQ로 재고 예약/출고 및 재무 매출채권과 연동 |
| 감사 및 보안 | 쓰기 엔드포인트에 `@PreAuthorize` + `@OperLog` 선언, `XssConfigProvider` SPI 연동, 테넌트 격리 |

## 2. 핵심 도메인 흐름 및 실패 복구 계약

- **견적→주문 전환**: CRM 영업기회/고객, 파일럿 법인, 표준 SKU를 참조하여 견적서(`sal_quote`)를 생성하고 확정 시 정식 판매 주문(`sal_order`)을 생성합니다.
- **마스터 데이터 매핑 강제 검증 및 HTTP 409 복구 가이드**: 견적에서 주문으로 전환할 때 CRM 고객이 `omni-master`에 `ACTIVE` 거래처 매핑을 보유했는지 엄격히 검증합니다. 누락된 경우 백엔드는 HTTP 409와 구조화 오류 코드 `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<sourceId>`를 반환하며, 프론트엔드 견적 페이지는 사전 입력된 `/admin/master/source-mapping`으로 원클릭 이동하는 안내 대화상자를 띄워 보완 등록 후 원 견적서 재시도에 성공할 수 있게 합니다.
- **이행 출고 및 매출 반품**: 주문 확정 후 재고 예약 및 출하 출고(`sal_fulfillment`)를 구동하고, 원 출고 액션 ID 기준의 고객 반품을 지원하며 재무 매출채권 청구 및 역분개 차감을 연동 트리거합니다.

## 3. 권한 및 프론트엔드 진입점

- 권한 루트: `sales`.
- 프론트엔드 독립 라우트 페이지: `sales:overview`(판매 개요), `sales:quote`(판매 견적서), `sales:order`(판매 주문 및 이행).

## 4. 관련 문서

- 마스터 데이터 매핑 및 이벤트 동기화 경계는 [마스터 데이터 거버넌스 규범](design/mdm-governance.md), CRM 업스트림 흐름은 [CRM 도메인 문서](crm.kr.md)를 참조하십시오.
