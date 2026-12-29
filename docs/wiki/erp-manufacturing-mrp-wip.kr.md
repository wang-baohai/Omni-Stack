# 4. 제조 실행: MRP 순부족량, 작업지시 흐름과 WIP 원가

제조 실행 서비스(omni-manufacturing, 포트 8112)는 '영업 수요, 구매 미입고 공급, 현장 재고 소비 및 재무 재공품(WIP) 원가'를 잇는 핵심 엔진입니다. 자재 초과 출고, 완제품 입고 중복 계산, 공정 실적 노무비 누락을 방지하기 위해 omni-manufacturing은 17개 비즈니스 테이블 전체에 `manufacturing_*` 접두사를 사용하며 MQ 제로 / Outbox 제로 / @OperLog 제로 구조로 모든 크로스 서비스 연동을 결정적 동기 OpenFeign 프로토콜로 수행합니다.

## 1. 작업장 임률에서 MRP 자재소요량계획까지

```mermaid
flowchart LR
    RATE["1. 작업장 임률<br/>manufacturing_work_center_rate<br/>시간당 임률 + 승인 증빙"] --> MRP["2. MRP 순소요량 계산<br/>영업 수요 - 가용 재고 - 구매 미입고 공급"]
    MRP -- "미입고 자재 SKU 매핑 누락" --> FALL["(materialCode, unit) 폴백 매칭<br/>비영속 노란색 경고 반환"]
    MRP --> WO["3. 생산 작업지시 전체 생명주기<br/>발행 → 자재출고 → 분 단위 실적 → 독립 검수 → 완공입고"]
    WO -- "동기 Feign 출고/완공입고" --> INV["omni-inventory<br/>재고 수불 및 원가 전표"]
    WO -- "동기 Feign 실적/폐기" --> FIN["omni-finance<br/>OPERATION/SCRAP voucherId 역기입"]
```

### 1. 기초 엔지니어링 데이터와 프런트/백엔드 경계
- 백엔드는 다중 버전 자재명세서(BOM), 공정 경로 및 작업장 노무/제조간접비 임률(manufacturing_work_center_rate, ratePerHour와 rateApprovalRef 기록; 임률 변경은 신규 실적 보고에만 적용되며 이미 완료된 작업지시의 원가를 소급 재계산하지 않습니다)을 완전하게 관리합니다.
- 화면 경계 안내: 현재 프런트엔드는 제조 개요, 작업장 임률, 생산 계획(MRP), 생산 작업지시, 작업지시 원가 및 추적 5개 관리 화면을 제공하며, BOM 등록과 작업지시 자재 반납은 통제된 백엔드 API로 제공됩니다.

### 2. MRP 순부족량 연산과 미매핑 공급 폴백 경고
MRP 계획 실행 시 ManufacturingPlanServiceImpl은 대상 수요 기간 내 판매주문 수요, 현재 가용 재고 및 구매 미입고 공급(omni-procurement InternalOpenSupplyController 호출)을 집계하여 자체 생산 제안(MAKE)과 구매 보충 제안(BUY)을 산출합니다.
- 전체 공장 생산계획을 멈추지 않는 폴백 철학: 미입고 구매주문의 자재가 아직 omni-master에 SKU 매핑이 없더라도 해당 공급을 건너뛰지 않고(결품 오판에 따른 중복 발주 방지), (materialCode, unit) 기준으로 폴백 매칭한 뒤 log.warn을 기록하고 응답에 unmappedSupplyWarnings 목록을 반환해 화면 상단에 노란색 경고를 띄웁니다(비영속 경고이며 매핑 보완 후 재실행하면 사라집니다).

![MRP 계획 제안 펼침 및 실행 파라미터 대화상자: 법인, 창고, 수요 기간 기준으로 자체 생산 및 구매 보충 제안 산출](../images/ko-KR/manufacturing-mrp-unmapped-warning.png)

## 2. 생산 작업지시 실행, 분 단위 실적 보고 및 독립 검수 직무분리

생산 작업지시는 발행(RELEASE) → 자재 출고(ISSUE) → 공정 실적 보고(CONFIRM_OPERATION) → 품질 판정(QC) → 완공 입고(COMPLETE) 순서로 엄격히 진행됩니다.

1. 자재 출고: omni-inventory를 동기 호출해 원재료 재고를 차감하고 출고 시점의 이동가중평균 단가로 작업지시 재료비를 집계하며, 추후 품질 추적을 위해 원재료 로트 번호를 기록합니다.

![생산 작업지시 자재 출고 대화상자: 창고, 업무일자, 구성품 SKU, 출고 수량 및 원재료 로트 지정](../images/ko-KR/manufacturing-wo-issue-dialog.png)

2. 공정 실적 보고(공수 단위: 분): 현장은 분 단위로 실적 공수(confirmedMinutes)를 입력하고, 백엔드는 유효 작업장 시간당 임률로 환산해 노무비와 제조간접비를 계상한 뒤 omni-finance에 동기 전기합니다.

![생산 작업지시 공정 실적 보고 대화상자: 분 단위 실적 공수를 입력해 노무비 및 제조간접비 계상](../images/ko-KR/manufacturing-wo-report-minutes-dialog.png)

3. 독립 제조 품질검수(SoD 직무분리): 환경변수 OMNI_INDEPENDENT_MANUFACTURING_QUALITY_TENANT_ID로 파일럿 테넌트의 독립 검수 가드를 활성화할 수 있습니다. 활성화 시 검수 판정자와 작업지시 작업자의 분리를 강제하며, 동일인 자가 승인(same_actor)이나 신원 미검증(actor_unverified)은 즉시 거부하고 omni_manufacturing_quality_decisions_total 메트릭을 보고합니다.
4. 완제품 입고 및 로트 계보 추적: 검수 합격 후 omni-inventory를 동기 호출해 완제품을 입고하고 '완제품 로트 ← 소비된 원재료 SKU 및 로트'의 완전한 계보를 구축해 리콜 및 품질 원인 분석에 대비합니다.

![생산 작업지시 로트 계보 추적 대화상자: 완제품 로트 FG-TRACE2에 소비된 원재료 SKU와 구성품 로트 역추적](../images/ko-KR/manufacturing-wo-trace-dialog.png)

## 3. WIP 이중 경로 집계와 voucherId의 정확한 적용 범위

작업지시 원가를 재무 총계정원장과 대사할 때는 4가지 원가 이벤트의 전기 주체와 voucherId 역기입 기준을 정확히 구분해야 합니다.

| 원가 이벤트 유형 | 업무 동작 | 총계정원장 전기 주체 | 작업지시 원가 테이블 voucherId |
|---|---|---|---|
| MATERIAL | 작업지시 자재 출고 | omni-inventory가 재고 이동 Outbox로 전기 | 항상 null(재고 전표 참조) |
| OPERATION | 분 단위 공정 실적 보고 | omni-manufacturing이 omni-finance에 동기 전기 | 총계정원장 전표 번호 실시간 역기입 |
| SCRAP | 생산 폐기 상각 | omni-manufacturing이 omni-finance에 동기 전기 | 총계정원장 전표 번호 실시간 역기입 |
| COMPLETION | 완제품 완공 입고 | omni-inventory가 재고 이동 Outbox로 전기 | 항상 null(재고 전표 참조) |

- OPERATION 또는 SCRAP의 재무 동기 전기가 실패하면 시스템은 상태 전이를 차단하고 복구 흔적을 남겨 '작업지시는 완료됐는데 노무비/폐기비가 미전기된' 부유 장부를 절대 허용하지 않습니다.
- 프런트엔드 '작업지시 원가 및 추적' 화면의 voucherId는 총계정원장 검색·대사용 일반 텍스트로 표시되며 직접 클릭 이동은 제공하지 않습니다.

![작업지시 원가 및 WIP 추적 화면: 재료비/노무비 집계 내역, 배부 원가, 기말 재공품 및 전표 번호 표시](../images/ko-KR/manufacturing-cost.png)

## 더 읽어보기

- 이전 장: [3. 재고 수불 원장, 3 물리 버킷과 이동가중평균 평가](erp-inventory-valuation.kr.md)
- 다음 장: [5. 재무 총계정원장: 자동 전기, 불변 전표, 기초 전환과 월말 마감 잠금](erp-auto-posting-closing.kr.md)
- 일상 실무: [제조 실행 튜토리얼](usage-manufacturing.kr.md) · 엔지니어링 기준: [제조 서비스 명세](../manufacturing.kr.md)
