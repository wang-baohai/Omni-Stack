# 마스터 데이터 서비스(omni-master) 엔지니어링 사실

## 1. 모듈 경계 및 런타임 속성

| 속성 | 현재 값 |
|---|---|
| 서비스 식별자 / 포트 | `omni-master` / HTTP `8108`(내부 거버넌스 `19908`) |
| Java 패키지 / API 접두사 | `com.omni.master` / `/api/master` |
| 데이터베이스 / 테넌트 테이블 접두사 | `omni_master` / `md_`(`sys_mq_message`는 테넌트 인터셉트 제외) |
| 소속 워크벤치 비즈니스 도메인 | `platform-gov`(플랫폼 및 거버넌스) |
| 필수 의존성 | `platform`, `auth`, `base` |
| MQ 기능 | 세 개의 독립 컨슈머 그룹: `omni-master-crm-sync-group`(`crm-domain-event`), `omni-master-srm-sync-group`(`srm-domain-event`), `omni-master-proc-sync-group`(`procurement-domain-event`) 및 `omni-master-workflow-group`(`workflow-domain-event`); `master-domain-event`와 `operlog-topic` 생산 |
| 감사 및 보안 | 쓰기 엔드포인트에 `@PreAuthorize` + `@OperLog` 선언, `@ServiceDataScope` 행·법인 데이터 권한 활성화, `XssConfigProvider` SPI 연동, `master:pii:view` 기반 PII 마스킹, JWT 테넌트 격리 |

## 2. 핵심 도메인 모델 및 데이터 테이블

- `md_legal_entity`: 법인 조직 마스터 데이터(기능 통화 및 활성/비활성 상태 포함), 파일럿 법인은 `LE-PILOT-01`.
- `md_sku` & `md_unit_conversion`: 모듈 간 표준 SKU 및 계량 단위 환산. `base_unit`, `from_unit`, `to_unit`은 사전 `proc_material_unit`의 통제를 받으며 `category_code`는 사전 `md_sku_category`의 통제를 받고, 서버 측 `MasterRequests`가 대문자 코드 정규식 검증을 강제합니다.
- `md_partner` & `md_partner_role`: 통합 거래처 마스터 데이터로, 단일 엔티티가 `CUSTOMER`와 `SUPPLIER` 역할을 동시에 보유할 수 있습니다.
- `md_source_mapping` & `md_match_review`: Hub-and-Spoke 소스 매핑 테이블(CRM 고객, SRM 공급업체, 구매 자재에서 `md_partner` / `md_sku`로의 권위 바인딩 기록) 및 충돌 수동 검토 대기열(사업자등록번호 또는 코드 충돌 시 자동으로 `PENDING`으로 전환되며 기존 마스터 데이터를 무단 덮어쓰기하지 않음).
- `md_sync_inbox`: RocketMQ 소비 멱등성 인박스로, 유니크 인덱스 `(tenant_id, event_id)`를 통해 중복 전달을 방지합니다.

## 3. 권한 및 프론트엔드 진입점

- 권한 루트: `master`(메뉴: `master:overview`, `master:legal-entity`, `master:sku`, `master:partner`, `master:partner-review`, `master:partner-policy`, `master:partner-group`, `master:source-mapping`).
- 핵심 쓰기 API: `POST /api/master/source-mappings/import`가 프론트엔드 소스 매핑 페이지에 연동되어 있습니다(일괄/단건 보완 등록 및 URL 쿼리 파라미터 사전 입력 지원).

## 4. 핵심 엔지니어링 제약 및 관련 문서

- `crm_customer`, `srm_supplier`, `proc_material`을 해체하여 크로스 DB로 강제 병합하는 것은 엄격히 금지됩니다. RocketMQ 이벤트 기반 + `md_sync_inbox` 멱등 수렴을 통해 권위 매핑을 일관되게 유지합니다.
- MQ 메시지 소비 및 내부 백그라운드 호출은 브라우저 요청의 신원을 상속하지 않습니다. 명시적으로 관리되는 경로는 `ServiceIdentityContext` / `MasterSystemScope`를 사용하고 `finally`에서 컨텍스트를 복원하거나 정리합니다. 이 사실만으로 모든 MQ 진입점이 자동으로 보호된다고 추론할 수 없습니다.
- 상세 거버넌스 경계는 [마스터 데이터 거버넌스 규범](design/mdm-governance.md) 및 [거래처 마스터·업무재무 신용통제 아키텍처](design/partner-mdm-architecture.md), 공통 개발 제약은 [백엔드 패턴](backend-patterns.kr.md) 및 [시스템 아키텍처](architecture.kr.md)를 참조하십시오.

## 5. BP-MDM-2026 기업형 거래처, 거버넌스 및 신용 통제 확장

- **신규 테이블**: `md_partner_policy`(거버넌스 정책), `md_partner_change_request` / `md_partner_change_log`(민감 변경 결재 및 필드 Diff), `md_partner_legal_entity`(거래처×법인×역할 바인딩), `md_partner_address`, `md_partner_tax_profile`, `md_partner_bank_account`, `md_partner_qualification`, `md_partner_ext_code`, `md_partner_group` / `md_partner_group_member`; `md_partner`에 신용 코드, 국내외 구분, 약칭, 보조 코드, 직교 3상태, 내부 거래처, 거래처 분류 및 사업 부문 컬럼을 추가했습니다.
- **주요 API**: `/api/master/partners/{id}/legal-entities`, `/addresses`, `/tax-profiles`, `/bank-accounts`, `/qualifications`, `/ext-codes`, `/overview`; `/api/master/partner-groups/**`; `/api/master/partner-policies/**`; `/api/master/partner-changes/**`(제출, 조회, 철회, 재무 보완, 변경 로그); `/api/master/partners/{id}/blacklist` 및 `/restore-blacklist`; `/enterprise-suggest`, `/verify`, `/preflight-duplicate`.
- **행 수준 데이터 권한 및 PII 마스킹**: `omni.service.data-scope.enabled: true`를 활성화하여 `MasterDataPermissionHandler`와 `MasterLegalEntityScopeAspect`가 `md_partner_legal_entity` 및 `md_partner_change_request`의 행·법인 범위를 제한합니다. `@ServiceDataScope`를 선언한 진입점만 이 권한 체인에 들어가므로 모든 거래처 유지보수 진입점이 자동으로 보호된다고 판단할 수 없습니다. 납세자번호·전화·계좌·이메일은 `MasterPiiMasker`가 `master:pii:view`에 따라 마스킹합니다(내부 서비스 자격은 평문 제공).
- **내부 계약**: `InternalMasterDataController`(`/api/internal/master`)는 `GET /skus/{id}/summary`, `GET /inventory-identity`, `GET /inventory-opening-scope`, `GET /partners/{id}/summary`, `GET /partners/{id}/legal-entity-binding`(`creditPoolMode`, `creditGroupId`, 기본 세무/은행 스냅샷 포함), `POST /partners/batch-summary`, `GET /partners/{id}/active-reference-count`, `GET /source-mappings/resolve`, `GET /partner-groups/{groupId}/member-ids`를 제공합니다. `InternalLegalEntityController`(`/api/internal/master/legal-entities`)는 `GET /{id}/summary`, `/{id}/access`, `/financial-access`, `/access-by-code`, `/authorized-codes`를 제공합니다. sales/procurement/finance는 이러한 계약을 심사·데이터 범위·신용 라우팅에 사용합니다. 이전 약어 경로 `/batch-summary`와 `/groups/{groupId}/member-ids`는 실제 엔드포인트가 아닙니다.
- **이벤트 및 관측성**: `master-domain-event`(v2 봉투: `master.partner.updated.v1`, `master.partner.internal-synced.v1`, `master.partner.approved.v1` 등)를 생산하며 저카디널리티 지표 `omni_master_partner_sync_total{domain,action}`, `omni_master_partner_review_pending`, `omni_master_partner_change_total{mode,result}`를 노출합니다.
