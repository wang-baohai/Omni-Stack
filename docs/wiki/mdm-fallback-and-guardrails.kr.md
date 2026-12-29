# 매핑 누락 시 두 가지 철학: 영업 409 엄격 차단 vs 제조 MRP 소프트 경고, 그리고 CLI 드리프트 방지

이 문서는 마스터 데이터 비동기 동기화에 일시적 지연이나 과거 데이터 누락이 발생했을 때의 단계별 폴백 전략(엄격 차단 vs 소프트 경고)과 스캐폴딩 의존성 드리프트 방지 가드레일을 설명하며, '일괄 강제 오류로 공장 전체 일정 마비'와 '조용한 통과로 주인 없는 매출채권 생성'을 모두 방지하고 CLI 정적 단위 테스트로 모듈 의존성 무결성을 지키는 방법을 다룹니다.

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

## 2. 영업 견적 생성: 무관용 구조화 409 엄격 차단 + 원클릭 보완 이동

영업 전표는 후속 재고 차감과 매출채권 계상으로 직결되므로 권위 거래처 매핑이 누락되면 '주인 없는 매출채권'이 생깁니다. 따라서 SalesOrderServiceImpl.createQuote()는 견적 생성 단계에서 매핑 누락을 발견하면 기계가 파싱할 수 있는 접두사를 담은 HTTP 409를 단호히 발생시킵니다.

<!-- omni:source path="omni-backend/omni-sales/src/main/java/com/omni/sales/service/impl/SalesOrderServiceImpl.java" -->
```java
        if (response == null || response.getCode() != 200 || response.getData() == null
                || response.getData().getTargetId() == null) {
            throw new BusinessException(409,
                    "MASTER_MAPPING_MISSING:CRM:CUSTOMER:" + customerId + " CRM 客户未映射到主数据伙伴");
        }
```

프론트엔드 견적 화면이 `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<id>`를 포착하면 차가운 '작업 실패' 메시지 대신 파라미터가 미리 채워진 /admin/master/source-mapping으로 원클릭 이동하도록 안내하며, 매핑을 보완한 뒤 원 주문으로 돌아와 재시도하면 즉시 성공합니다.

![영업 견적 생성 시 고객 매핑 누락 409 엄격 차단 실화면: 전표 생성을 차단하고 추적 가능한 장애 진단 코드를 출력](../images/ko-KR/sales-quote-409-mapping-guide.png)

![소스 매핑 수동 일괄 가져오기 팝업 실화면: 소스 도메인과 소스 ID 기준으로 모듈 간 마스터 데이터 바인딩을 신속히 보완](../images/ko-KR/master-source-mapping-import.png)

## 3. 제조 MRP: 전 공장 일정 중단 없이 명시적 로그 + 화면 노란 경고

반면 제조 MRP 계획은 한 번의 연산에서 수백 건의 판매 수요와 구매 입고 예정 행을 집계합니다. 과거 구매 입고 예정 자재 1건에 SKU 매핑이 없다고 API 전체가 409로 실패하면 공장 전체 생산 계획이 마비됩니다. 그렇다고 과거처럼 '조용히 무시하고 진행'하는 것도 위험합니다. 계획 담당자가 모든 입고 예정 공급이 정확히 매칭되었다고 오해하기 때문입니다.

그래서 ManufacturingPlanServiceImpl은 '공급을 건너뛰지 않고 (materialCode, unit) 폴백 매칭으로 강등 + 이중 명시적 경고'를 택했습니다. 백엔드는 @Slf4j log.warn을 남기고 누락 목록을 PlanView.unmappedSupplyWarnings에 담아 반환하며, 프론트엔드는 계획 화면 상단에 눈에 띄는 노란색 `<el-alert type="warning">`과 소스 매핑 페이지 직통 링크를 표시합니다(참고: 이 경고는 해당 응답에 포함되어 반환되며 DB에 저장되지 않으므로 페이지 새로고침 시 사라집니다).

<!-- omni:source path="omni-backend/omni-manufacturing/src/main/java/com/omni/manufacturing/service/impl/ManufacturingPlanServiceImpl.java" -->
```java
            if (skuId == null) {
                log.warn("MRP 采购在途物料未建立主数据 SKU 映射: tenantId={}, materialId={}, materialCode={}",
                        tenantId, line.materialId(), line.materialCode());
                unmappedSupplyWarnings.add(line.materialCode() + " (ID:" + line.materialId() + ")");
            }
```

![제조 MRP 계획 실행 및 제안 펼치기 실화면: 입고 예정 자재 매핑 누락 시에도 생산 일정을 중단하지 않고 폴백하며 상단에 경고를 표시](../images/ko-KR/manufacturing-mrp-unmapped-warning.png)

## 4. BP-MDM-2026 거래처 가드레일 등급: Fail-Closed vs. Fail-Open 대조

매핑 누락 외에도 하위 서비스가 omni-master를 실시간 호출해 거래처 거버넌스 상태를 검증할 때 리스크 등급에 따라 장애 대응 정책을 구분합니다.

| 하위 호출 지점 | 검증 대상 | omni-master 장애 시 정책 | 설계 이유 |
|---|---|---|---|
| CRM 고객 삭제 / 영업 주문 전환(confirmQuote) / 구매 견적 요청 및 발주 생성 / 워크플로 지급 및 여신 승인 | 하위 참조, 블랙리스트, 승인 상태, 법인 바인딩 및 법인 권한 | Fail-Closed (거부, 403/409/503) | 마스터 장애 구간에 블랙리스트·미승인 거래처·타 법인 권한 방어선이 우회되는 것을 차단 |
| 재무 일부 내부 표시/보조 조회(PartnerMasterGuard 특정 비차단 경로) | 거래처 보조 프로필 정보 및 화면 표시 보강 | 통제된 Fail-Open / 원장 보호 강등 | 마스터의 일시적 흔들림으로 기발생 거래의 총계정원장 조회와 필수 대사가 막히지 않도록 하고 경고 로그를 남겨 후속 검토 |

## 5. 모듈 의존성 드리프트 방지를 CLI 단위 테스트에 고정

과거 sales, manufacturing, procurement 코드는 모두 omni-master를 호출하고 있었지만 scaffold/catalog/modules.yaml에 master 의존성 선언이 빠지고 7개 ERP 모듈의 프론트엔드 globs도 누락되어, 생성된 프로젝트에 마스터 서비스가 빠지는 문제가 있었습니다. 이제 tools/omni-cli/test/catalog.test.ts에 두 가지 정적 스캔 단위 테스트가 고정되어 있습니다.
- 모든 백엔드 @FeignClient / masterClient 호출을 자동 스캔하여 modules.yaml 의존성 폐포를 검증;
- `omni-frontend/src/views/<module>`에 실제 뷰가 있는 비즈니스 모듈은 viewGlobs와 apiGlobs가 절대 빈 배열이 아니도록 자동 검증.

## 6. 실전 검증 진입점

영업 409 복구 안내와 제조 MRP 계획 화면의 실제 동작은 [영업 관리 튜토리얼](usage-sales.kr.md) 및 [제조 실행 튜토리얼](usage-manufacturing.kr.md)에서 확인하세요.
