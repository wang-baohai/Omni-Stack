# 마스터 데이터 서비스(omni-master) 엔지니어링 사실

## 1. 모듈 경계 및 런타임 속성

| 속성 | 현재 값 |
|---|---|
| 서비스 식별자 / 포트 | `omni-master` / HTTP `8108`(내부 거버넌스 `19908`) |
| Java 패키지 / API 접두사 | `com.omni.master` / `/api/master` |
| 데이터베이스 / 테넌트 테이블 접두사 | `omni_master` / `md_`(`sys_mq_message`는 테넌트 인터셉트 제외) |
| 소속 워크벤치 비즈니스 도메인 | `platform-gov`(플랫폼 및 거버넌스) |
| 필수 의존성 | `platform`, `auth`, `base` |
| MQ 기능 | 컨슈머 그룹 `omni-master-sync-group`, `crm-domain-event`·`srm-domain-event`·`procurement-domain-event` 구독 |
| 감사 및 보안 | 쓰기 엔드포인트에 `@PreAuthorize` + `@OperLog` 선언, `XssConfigProvider` SPI 연동, JWT 테넌트 격리 |

## 2. 핵심 도메인 모델 및 데이터 테이블

- `md_legal_entity`: 법인 조직 마스터 데이터(기능 통화 및 활성/비활성 상태 포함), 파일럿 법인은 `LE-PILOT-01`.
- `md_sku` & `md_unit_conversion`: 모듈 간 표준 SKU 및 계량 단위 환산. `base_unit`, `from_unit`, `to_unit`은 사전 `proc_material_unit`의 통제를 받으며 `category_code`는 사전 `md_sku_category`의 통제를 받고, 서버 측 `MasterRequests`가 대문자 코드 정규식 검증을 강제합니다.
- `md_partner` & `md_partner_role`: 통합 거래처 마스터 데이터로, 단일 엔티티가 `CUSTOMER`와 `SUPPLIER` 역할을 동시에 보유할 수 있습니다.
- `md_source_mapping` & `md_match_review`: Hub-and-Spoke 소스 매핑 테이블(CRM 고객, SRM 공급업체, 구매 자재에서 `md_partner` / `md_sku`로의 권위 바인딩 기록) 및 충돌 수동 검토 대기열(사업자등록번호 또는 코드 충돌 시 자동으로 `PENDING`으로 전환되며 기존 마스터 데이터를 무단 덮어쓰기하지 않음).
- `md_sync_inbox`: RocketMQ 소비 멱등성 인박스로, 유니크 인덱스 `(tenant_id, event_id)`를 통해 중복 전달을 방지합니다.

## 3. 권한 및 프론트엔드 진입점

- 권한 루트: `master`(메뉴: `master:overview`, `master:legal-entity`, `master:sku`, `master:partner`, `master:source-mapping`).
- 핵심 쓰기 API: `POST /api/master/source-mappings/import`가 프론트엔드 소스 매핑 페이지에 연동되어 있습니다(일괄/단건 보완 등록 및 URL 쿼리 파라미터 사전 입력 지원).

## 4. 핵심 엔지니어링 제약 및 관련 문서

- `crm_customer`, `srm_supplier`, `proc_material`을 해체하여 크로스 DB로 강제 병합하는 것은 엄격히 금지됩니다. RocketMQ 이벤트 기반 + `md_sync_inbox` 멱등 수렴을 통해 권위 매핑을 일관되게 유지합니다.
- MQ 메시지를 소비할 때는 반드시 `ServiceIdentityContext`를 명시적으로 설정하고 `finally` 블록에서 `clear()`를 호출해야 합니다.
- 상세 거버넌스 경계는 [마스터 데이터 거버넌스 규범](design/mdm-governance.md), 공통 개발 제약은 [백엔드 패턴](backend-patterns.kr.md) 및 [시스템 아키텍처](architecture.kr.md)를 참조하십시오.
