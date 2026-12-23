# 제조 실행 서비스(omni-manufacturing) 엔지니어링 사실

## 1. 모듈 경계 및 런타임 속성

| 속성 | 현재 값 |
|---|---|
| 서비스 식별자 / 포트 | `omni-manufacturing` / HTTP `8112`(내부 거버넌스 `19912`) |
| Java 패키지 / API 접두사 | `com.omni.manufacturing` / `/api/manufacturing` |
| 데이터베이스 / 테넌트 테이블 접두사 | `omni_manufacturing` / **`manufacturing_`**(전체 17개 비즈니스 테이블 모두 `mfg_`가 아닌 `manufacturing_` 접두사 사용) |
| 필수 의존성 / 선택 모듈 | `platform`, `auth`, `base`, `master`, `inventory`, `procurement` / 선택 `finance`, `sales` |
| 서비스 간 연동 및 MQ 경계 | **MQ 없음 / `sys_mq_message` 없음 / Outbox 없음**; 모든 서비스 간 협업(마스터 데이터 SKU 매핑 조회, `InternalOpenSupplyController`를 통한 구매 운송 중 공급 조회, 재고 자재 불출/완공 입고 호출, 재무 WIP 공정/폐기 전기 호출)은 모두 **동기 OpenFeign** |
| 감사 및 보안 | 쓰기 엔드포인트에 `@PreAuthorize` 선언, `XssConfigProvider` SPI 연동, `TenantLine`(`manufacturing_*`) 활성화, **`omni.service.data-scope.enabled=false`**; **현재 `omni-common-operlog` 미도입(`@OperLog` 없음)** |

## 2. 핵심 도메인 역량 및 거버넌스 계약

- **기초 엔지니어링 데이터(프론트/백엔드 경계)**: 다중 버전 자재명세서(BOM), 공정 라우팅 및 작업장 노무비/제조간접비 임률(`manufacturing_work_center_rate`)을 관리합니다. 이 중 **BOM 관리와 작업지시 자재 반납은 현재 백엔드 API만 제공**하며, 프론트엔드 화면은 제조 개요, 생산 계획, 생산 작업지시, 작업지시 원가 및 작업장 임률에 집중합니다.
- **MRP 자재소요계획 및 미매핑 폴백 경고**: 판매 수요, 현존 가용 재고 및 구매 운송 중 공급을 기준으로 순소요량을 산출해 계획서를 생성합니다. 구매 운송 중 자재가 아직 `omni-master`에 SKU 매핑을 갖추지 못한 경우에도 시스템은 **해당 운송 중 공급을 건너뛰지 않고** `(materialCode, unit)` 기준 폴백 매칭으로 강등 처리하며, 동시에 `ManufacturingPlanServiceImpl`이 `log.warn`을 출력하고 `PlanView.unmappedSupplyWarnings`에 경고 목록을 반환합니다(주의: 경고 배너는 해당 응답에만 반환되고 DB에 저장되지 않으므로 페이지 새로고침 시 사라짐).
- **작업지시 실행, 실적 보고 단위 및 독립 검수**:
  - 자재 불출/출고, 공정 실적 보고(**공수 입력 단위는 분**), 검수 완공 입고, 폐기 등록을 포괄합니다;
  - 독립 제조 검수 파일럿 스위치 `OMNI_INDEPENDENT_MANUFACTURING_QUALITY_TENANT_ID`를 지원하며, 활성화된 테넌트에서는 완공 검수 담당자와 작업지시 수행자 간 직무 분리를 강제 검증합니다(`same_actor` / `actor_unverified` 거부 및 `omni_manufacturing_quality_decisions_total` 집계).
- **WIP 이중 기준 집계 및 `voucherId` 적용 범위**:
  - 원가 이벤트는 `MATERIAL`(자재 불출), `OPERATION`(공정 실적 노무비/제조간접비), `SCRAP`(폐기), `COMPLETION`(완공 입고)의 4가지 유형으로 구분되어 WIP 이중 기준으로 집계되며, 공정/폐기 재무 전기 실패 시 차단하고 복구용 이력을 남깁니다;
  - **재무 전표 번호 `voucherId`가 회신 기록되는 것은 `OPERATION`과 `SCRAP` 이벤트뿐**이며 `MATERIAL`과 `COMPLETION`의 `voucherId`는 항상 `null`입니다(관련 재고 전표는 재고 서비스의 전기로 생성). 또한 프론트엔드 작업지시 원가 페이지에서 `voucherId`는 일반 텍스트로 표시되며 클릭 이동 링크를 제공하지 않습니다.

## 3. 권한 및 프론트엔드 진입점

- 권한 루트: `manufacturing`.
- 프론트엔드 독립 라우트 페이지: `manufacturing:overview`(제조 실행), `manufacturing:plan`(생산 계획), `manufacturing:work-order`(생산 작업지시), `manufacturing:cost`(작업지시 원가 및 추적), `manufacturing:rate`(작업장 임률).

## 4. 관련 문서

- 업무-재무 협업 메커니즘은 [제조·프로젝트·인사 업무-재무 협업](wiki/erp-mfg-project-hr-integration.kr.md), 일상 화면 조작은 [생산 제조 사용 튜토리얼](wiki/usage-manufacturing.kr.md), 재고 및 재무 연계는 [재고 서비스](inventory.kr.md) 및 [재무 서비스](finance.kr.md)를 참조하십시오.
