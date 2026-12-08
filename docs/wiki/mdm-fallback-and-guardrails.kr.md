# 매핑 누락 시 두 가지 철학: 영업 409 엄격 차단 vs 제조 MRP 소프트 경고, 그리고 CLI 드리프트 방지

이 문서는 마스터 데이터 비동기 동기화에 일시적 지연이나 과거 데이터 누락이 발생했을 때의 **단계별 폴백 전략(엄격 차단 vs 소프트 경고)과 스캐폴딩 의존성 드리프트 방지 가드레일**을 설명하며, '일괄 강제 오류로 공장 전체 일정 마비'와 '조용한 통과로 주인 없는 매출채권 생성'을 모두 방지하고 CLI 정적 단위 테스트로 모듈 의존성 무결성을 지키는 방법을 다룹니다.

## 1. 일괄 처리가 실패하는 이유: 비즈니스 리스크별 차등 대응

비동기 이벤트 동기화는 우아하지만, 엔지니어링 현장에는 언제나 '만약'이 존재합니다. 예를 들어 영업 담당자가 CRM에서 고객을 등록하자마자 1초 만에 영업 화면으로 넘어가 주문을 넣어 MQ Relay 전달이 아직 끝나지 않았거나, 과거 구매 발주에 아직 SKU 매핑이 없는 구형 자재가 남아 있는 경우입니다. '마스터 데이터 매핑 누락'에 대해 서로 다른 비즈니스 시나리오를 똑같이 처리해서는 안 됩니다.

Omni-Stack은 비즈니스 리스크의 경중에 따라 의도적으로 정반대의 두 엔지니어링 철학을 적용합니다. 재고 차감과 매출채권 계상에 직결되는 영업 주문은 무관용 409 엄격 차단을 시행하고, 수백 건의 수급 명세를 집계하는 제조 MRP 계획은 연산을 멈추지 않는 소프트 경고로 통과시키며, 두 경로 모두 사용자가 소스 매핑 페이지로 원클릭 이동해 누락을 보완할 수 있도록 안내합니다.

```mermaid
flowchart TD
    MISS["마스터 매핑 누락<br/>비동기 지연·과거 누락"] --> RISK{"비즈니스 리스크 평가"}
    RISK -- "재고 차감·매출채권" --> HARD["영업 주문: 409 엄격 차단<br/>접두사로 보완 화면 유도"]
    RISK -- "일괄 수급 MRP 연산" --> SOFT["제조 MRP: 소프트 경고<br/>로그 기록·상단 경고 표시"]
    HARD --> FIX["소스 매핑 페이지 이동<br/>보완 후 재시도로 완료"]
    SOFT --> FIX
```

## 2. 영업 주문: 무관용 구조화 409 엄격 차단 + 원클릭 보완 이동

영업 주문은 재고 차감과 매출채권 계상으로 직결되므로 권위 거래처 매핑이 누락되면 '주인 없는 매출채권'이 생깁니다. 따라서 `SalesOrderServiceImpl`은 매핑 누락 시 기계가 파싱할 수 있는 접두사를 담은 HTTP 409를 단호히 발생시킵니다.

<!-- omni:source path="omni-backend/omni-sales/src/main/java/com/omni/sales/service/impl/SalesOrderServiceImpl.java" -->
```java
        if (response == null || response.getCode() != 200 || response.getData() == null
                || response.getData().getTargetId() == null) {
            throw new BusinessException(409,
                    "MASTER_MAPPING_MISSING:CRM:CUSTOMER:" + customerId + " CRM 客户未映射到主数据伙伴");
        }
```

프론트엔드 견적 화면이 `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<id>`를 포착하면 차가운 '작업 실패' 메시지 대신 파라미터가 미리 채워진 `/admin/master/source-mapping`으로 원클릭 이동하도록 안내하며, 매핑을 보완한 뒤 원 주문으로 돌아와 재시도하면 즉시 성공합니다.

## 3. 제조 MRP: 전 공장 일정 중단 없이 명시적 로그 + 화면 노란 경고

반면 제조 MRP 계획은 한 번의 연산에서 수백 건의 판매 수요와 구매 입고 예정 행을 집계합니다. 과거 구매 입고 예정 자재 1건에 SKU 매핑이 없다고 API 전체가 409로 실패하면 공장 전체 생산 계획이 마비됩니다. 그렇다고 과거처럼 '조용히 무시하고 진행'하는 것도 위험합니다. 계획 담당자가 모든 입고 예정 공급이 반영되었다고 오해하기 때문입니다.

그래서 `ManufacturingPlanServiceImpl`은 **'연산 중단 없음 + 이중 명시적 경고'**를 택했습니다. 백엔드는 `@Slf4j` `log.warn`을 남기고 누락 목록을 `PlanView.unmappedSupplyWarnings`에 담아 반환하며, 프론트엔드는 계획 화면 상단에 눈에 띄는 노란색 `<el-alert type="warning">`과 소스 매핑 페이지 직통 링크를 표시합니다.

<!-- omni:source path="omni-backend/omni-manufacturing/src/main/java/com/omni/manufacturing/service/impl/ManufacturingPlanServiceImpl.java" -->
```java
            if (skuId == null) {
                log.warn("MRP 采购在途物料未建立主数据 SKU 映射: tenantId={}, materialId={}, materialCode={}",
                        tenantId, line.materialId(), line.materialCode());
                unmappedSupplyWarnings.add(line.materialCode() + " (ID:" + line.materialId() + ")");
            }
```

## 4. 모듈 의존성 드리프트 방지를 CLI 단위 테스트에 고정

과거 `sales`, `manufacturing`, `procurement` 코드는 모두 `omni-master`를 호출하고 있었지만 `scaffold/catalog/modules.yaml`에 `master` 의존성 선언이 빠지고 7개 ERP 모듈의 프론트엔드 globs도 누락되어, 생성된 프로젝트에 마스터 서비스가 빠지는 문제가 있었습니다. 이제 `tools/omni-cli/test/catalog.test.ts`에 두 가지 정적 스캔 단위 테스트가 고정되어 있습니다.
- 모든 백엔드 `@FeignClient` / `masterClient` 호출을 자동 스캔하여 `modules.yaml` 의존성 폐포를 검증;
- `omni-frontend/src/views/<module>`에 실제 뷰가 있는 비즈니스 모듈은 `viewGlobs`와 `apiGlobs`가 절대 빈 배열이 아니도록 자동 검증.

## 5. 실전 검증 가이드

영업 409 복구 안내와 제조 MRP 계획 화면의 실제 동작은 [영업 관리 튜토리얼](usage-sales.kr.md) 및 [제조 실행 튜토리얼](usage-manufacturing.kr.md)에서 확인하세요.
