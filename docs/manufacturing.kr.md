# 제조 실행 서비스(omni-manufacturing) 엔지니어링 사실

## 1. 모듈 경계 및 런타임 속성

| 속성 | 현재 값 |
|---|---|
| 서비스 식별자 / 포트 | `omni-manufacturing` / HTTP `8112`(내부 거버넌스 `19912`) |
| Java 패키지 / API 접두사 | `com.omni.manufacturing` / `/api/manufacturing` |
| 데이터베이스 / 테넌트 테이블 접두사 | `omni_manufacturing` / `mfg_`(`sys_mq_message`는 테넌트 인터셉트 제외) |
| 필수 의존성 | `platform`, `auth`, `base`, `master`, `inventory`, `procurement`, `sales`, `finance` |
| 서비스 간 연동 | 마스터 데이터 SKU 매핑, 판매 수요 및 구매 운송 중 공급을 조회하고, 이벤트를 통해 재고 출고/완공 입고 및 재무 재공품(WIP) 원가 결산과 연동 |
| 감사 및 보안 | 쓰기 엔드포인트에 `@PreAuthorize` + `@OperLog` 선언, `XssConfigProvider` SPI 연동, 테넌트 격리 |

## 2. 핵심 도메인 역량 및 거버넌스 계약

- **기초 엔지니어링 데이터**: 다중 버전 자재명세서(BOM), 공정 라우팅 및 작업장 노무비/제조간접비 임률(`mfg_work_center_rate`)을 관리합니다.
- **MRP 자재소요계획 및 미매핑 명시 경고**: 판매 주문 수요, 가용 재고 및 구매 운송 중 공급을 기준으로 순소요량을 산출해 계획서를 생성합니다. 특정 구매 자재가 `omni-master`에 SKU 매핑이 없는 경우에도 전체 계획 실행을 차단하지 않으며, `ManufacturingPlanServiceImpl`이 `@Slf4j` `log.warn`을 명시 출력하고 `PlanView.unmappedSupplyWarnings`에 목록을 반환하여 프론트엔드 생산 계획 페이지가 닫기 가능한 `<el-alert type="warning">`과 `/admin/master/source-mapping` 직접 링크로 표시합니다.
- **작업지시 실행 및 원가 집계**: 계획에서 생산 작업지시를 발행하고 자재 불출/출고, 공정 실적 보고, 품질검사 완공 입고, 불량/폐기 등록, 작업지시별 실제 재료비·노무비·제조간접비 집계 및 재공품(WIP) 재무 총계정원장 결산까지 지원합니다.

## 3. 권한 및 프론트엔드 진입점

- 권한 루트: `manufacturing`.
- 프론트엔드 독립 라우트 페이지: `manufacturing:overview`(제조 개요), `manufacturing:plan`(생산 계획), `manufacturing:work-order`(생산 작업지시), `manufacturing:cost`(작업지시 원가 및 추적), `manufacturing:rate`(작업장 임률).

## 4. 관련 문서

- 마스터 데이터 매핑 거버넌스는 [마스터 데이터 거버넌스 규범](design/mdm-governance.md), 재고 및 재무 연계는 [재고 서비스](inventory.kr.md) 및 [재무 서비스](finance.kr.md)를 참조하십시오.
