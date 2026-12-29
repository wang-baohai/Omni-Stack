# 2. 12단계 직렬 검증 엔진 및 실시간 구간 요율 산정

항공 화물 부킹 생성에서 가장 흔한 장애 원인은 "검증 규칙이 Controller 곳곳에 흩어져 하나를 고치면 셋이 누락되는" 구조입니다. 폭발물 특수 화물이 통과하거나, RFS 트럭 확인서 검사를 빠뜨리거나, 다른 대리점 소유의 112 AWB를 수락하거나, 부피 중량 비교를 누락해 운임을 과소 청구하는 문제를 방지하기 위해 Omni-Stack은 omni-booking 코어 내부에 결정론적인 BookingValidationEngine 12단계 직렬 검증 엔진을 캡슐화하여, 단일 부킹 요청 안에서 omni-flight, omni-pricing, omni-crm과 연동해 방어선 차단, 실시간 구간 요율 산정 및 자동 확정 라우팅을 일괄 완료합니다.

## 1. 12단계 직렬 검증 파이프라인 전체 흐름

```mermaid
flowchart TD
    S1["1. 기본 필드 및 수량·중량·부피 정합성 검증"] --> S2["2. AWB 유형 분기<br/>유번호(B): IATA Mod-7 + 112 번호 대역 소유권 및 중복 방지<br/>무번호(A): 번호 대역 점유 검증 건너뜀"]
    S2 --> S3["3. 금수 규칙 차단<br/>예: 전 노선 특수 화물 코드 REX 폭발물 금지"]
    S3 --> S4["4. 공항 개방 및 공유 컷오프 시간 검증<br/>flt_airport / flt_airport_share_config 조회"]
    S4 --> S5["5. 다구간 환적 최소 연계 시간 (MCT)<br/>flt_transit_connect_rule 조회"]
    S5 --> S6["6. 대리점 CRM 신용등급 및 블랙리스트<br/>omni-crm customer-rating 동기 호출"]
    S6 --> S7["7. 상품—특수 화물—품목 호환성 검증<br/>omni-pricing 동기 호출"]
    S7 --> S8["8. 전세 스페이스 보호 차단<br/>예: CK221 PVG→FRA는 CEAIR_CHARTER_CO 전용"]
    S8 --> S9["9. 승인 정책 및 항공편 판매 정책 스위치<br/>bkg_flight_sp_sale / bkg_approve_rule 검증"]
    S9 --> S10["10. RFS 트럭 자동 구간 보완 및 첨부 강제<br/>PVG→HGH/NKG 첨부 누락 시 즉시 롤백"]
    S10 --> S11["11. 계약 쿼터 검증<br/>CONTRACT 정책 월간/일간 잔여량 확인"]
    S11 --> S12["12. 실시간 구간 요율 산정 + 자동 확정 판정<br/>bkg_auto_confirm_rule 일치 및 잔여량 충분→SS, 그 외→NN"]
```

### 핵심 방어선 설계 해부

1. IATA Mod-7 알고리즘 및 active_awb_key 고유 중복 방지(2단계):
   - 번호 부여 부킹(awb_type = B)은 프런트엔드와 백엔드가 함께 IATA Mod-7 검증(앞 7자리를 7로 나눈 나머지가 8번째 검증 자리와 일치)을 수행한 뒤, omni-pricing을 호출해 해당 대리점의 유효 국내/국제 대역(예: AGT001 국제 112-1000000~1099999) 소속 여부를 확인합니다.
   - DB 계층에서는 bkg_reservation.active_awb_key(예: 112-10254462)에 활성 AWB 고유 제약을 걸어 동일 AWB 번호의 동시 중복 제출을 원천 차단합니다.

![부킹 생성 Mod-7 검증 차단 실제 화면: 잘못된 검증 자리 번호를 프런트엔드와 서버 양쪽에서 이중 차단](../images/ko-KR/booking-validation-blocked.png)

2. 환적 MCT 및 RFS 트럭 첨부 강한 일관성(5, 10단계):
   - 다구간 환적 부킹은 flt_transit_connect_rule에 따라 선행편 도착과 후속편 출발 간격을 강제 검증합니다(예: PVG 허브 D→I `>= 180 min`, I→D `>= 180 min`, D→D `>= 120 min`, I→I `>= 150 min`).
   - 출도착지가 PVG → HGH(3h) 또는 PVG → NKG(4h)이고 require_attachment = 1이면 엔진이 RFS 트럭 레그를 자동 보완하고 attachmentUploadIds가 비어 있지 않음을 검증하며, 누락 시 비즈니스 예외를 발생시켜 전체 부킹 트랜잭션을 롤백합니다.

3. CRM 서비스 간 신용 방어선(6단계):
   - omni-crm /api/internal/crm/customer-rating/query를 동기 호출하여 블랙리스트 대리점이나 등급 미달 대리점을 즉시 차단하므로 부킹 DB에 고객 신용 테이블을 중복 유지할 필요가 없습니다.

## 2. 실시간 구간 요율 매칭 및 계약 쿼터 차감

### 2.1 구간 요율 매칭 우선순위

omni-pricing의 /api/internal/pricing/calculate-rate는 "청구 중량(max(총중량, 부피 중량)) → 유효 기간 창 → 대리점 전용 계약 요율 우선(일반 구간 요율 대비) → 최소 운임(Min Charge) 하한 보장" 4단계로 정확히 산정합니다.

- 실측 사례 1(번호 부여 RES-873AA5FA-1): PVG → LAX, STD_112, 150.000 kg가 TF-PVG-LAX-Q45(45 ~ 299.999 kg 구간, 36.0000 CNY/kg)에 매칭되어 총 운임 5400.0000 CNY 실시간 산출
- 실측 사례 2(무번호 모부킹 RES-2451E988-2): PVG → LAX, STD_112, 500.000 kg가 TF-PVG-LAX-Q300(300 ~ 999.999 kg 구간, 28.5000 CNY/kg)에 매칭되어 총 운임 14250.0000 CNY 실시간 산출
- 계약 블록 요율: 대리점 AGT001이 CONTRACT 정책으로 `>= 100 kg` 선택 시 TF-PVG-LAX-BSA(22.5000 CNY/kg, 최소 운임 500.0000 CNY)가 적용되며 AGM-PVG-LAX-2026의 월간 50000 kg / 일간 5000 kg 쿼터를 연동 점검합니다.

![구간 요율, 판매 정책 및 항공 상품 거버넌스 실제 화면](../images/ko-KR/pricing-tariff.png)

### 2.2 운임 산정 엔진 v2: 6단계 단락, 9단계 필터링, 12종 산정 공식 및 6탭 관측 진단

실제 항공사의 복잡한 상업 운임 체계를 수용하기 위해 omni-pricing은 **RateCalculationEngine v2**로 진화했으며, `/api/internal/pricing/rates/calc`에서 완전한 하위 호환성을 유지합니다(기존 핵심 필드 10개 유지 + 매칭 출처, 기본 운임, 부대비용 내역, TACT 수수료, 환율 환산 및 추적 번호 증분 반환).

```mermaid
flowchart TD
    S1["1. 청구 후/전 단건 조정 단락<br/>ZH → ZQ(적용 시 일반 계약 건너뜀)"] --> S2["2. 연계 구간 분할 및 누적 풀<br/>FlightSegmentSplitter + AddUpUtil"]
    S2 --> S3["3. 9단계 정밀 필터링 파이프라인<br/>그룹 포함/제외 N[...] → 유효기간 → 노선 → 대리점 → 품목/특수화물 ZDTH 상향 → OptimalFlag 최적 차단"]
    S3 --> S4["4. 12종 산정 공식 평가<br/>WEIGHTLEVEL / MDBL / DBSY / ZBLJ / TACT 상위 구간 유리 적용"]
    S4 --> S5["5. 부대비용 + 수수료 + 국내 액면가 스위치 + 3홉 환율<br/>ALL-IN은 AW만 부과 · TACT 3조건 수수료 · 30일 직접/역/CNY 브리지"]
    S5 --> S6["6. 무오차 구간 배분 + 6탭 추적 영속화<br/>IncomePreallocationKeeper + prc_freight_calc_log / prc_rate_abnormal"]
```

- **고가용성 2계층 캐시(PricingTwoLevelCache)**: 계약 읽기 모델은 Caffeine L1 + Redis L2(지터 TTL 적용) 구조를 채택하고 `CompletableFuture` 단일 비행(single-flight) 캐시 스탬피드 방지, 널 센티널 및 **Redis 연속 5회 장애 시 30초 서킷 브레이커** 보호를 결합해 Redis 불안정 시에도 부킹 경로를 차단하지 않고 로컬 계산으로 자동 폴백합니다. 마스터 데이터와 그룹 변경은 DB `afterCommit` 이후 Redis Pub/Sub(`prc:cache:evict`)을 통해 전체 노드에서 동기 무효화됩니다.
- **국내 액면가 동적 스위치(FaceChargeSwitchService)**: Redis + Pub/Sub(`prc:switch:face_charge:sync`)과 노드 로컬 `AtomicBoolean`이 협업해 관리자 원클릭 전환 즉시 반영되며, 차감 전 원본 금액의 정밀도 `scale`을 고정하고 기본 운임 갱신 후 환산 금액을 동기 재산정하여 환율 금액 드리프트를 원천 차단합니다.
- **무오차 배분 및 이상 자가복구 루프**: 다구간 연계 운임은 `IncomePreallocationKeeper`가 비율 배분 후 끝자리 오차를 마지막 구간에 정확히 수렴시켜 구간 합계와 총 운임이 정확히 일치합니다. 환율 누락(`NO_FX_RATE`)이나 요율 부재로 실패하면 `prc_rate_abnormal`에 자동 기록되며, 담당자가 마스터 데이터를 보완한 뒤 원클릭 재산정으로 복구해 `RESOLVED` 상태로 종결할 수 있습니다.

![운임 산정 엔진 v2 모니터링 및 국내 액면가 스위치 실제 화면: AGREEMENT / TACT_N / ADJUST_ZQ 실산 추적 로그 통합 표시](../images/ko-KR/pricing-calc-monitor.png)

![6탭 운송장 진단기 서랍 실제 화면: 운송장 파라미터, 운임 환율, 부대비용 내역, 무오차 배분, 계약 드릴다운, 필터링 추적 트리 6개 관점으로 전체 산정 과정 재현](../images/ko-KR/pricing-calc-diag-drawer.png)

### 2.3 영속화 및 확정 라우팅(SS vs NN)

12단계 검증을 모두 통과하면 엔진은 bkg_auto_confirm_rule(예: 기본 시드 PEK → PVG MU5101 + STD_112 + GEN)과 대상 항공편 bkg_flight_quota 잔여량을 확인합니다.
- 자동 확정 일치 및 잔여량 충분: 레그를 즉시 SS로 확정하고 항공편 잔여 스페이스를 원자적으로 차감
- 미일치(또는 운항 통제 판단 필요): 레그를 NN 승인 대기 풀로 보내 5패널 승인 워크벤치에서 일괄 처리하도록 하며, bkg_history에 이력을 남기고 대리점 포털에 CREATE 알림을 푸시합니다.

![부킹 신청 및 관리 원장 실제 화면: 부킹 생성 후 실시간 운임 및 레그 SS/NN 상태 배지 표시](../images/ko-KR/booking-reservation-list.png)

## 이어서 읽기

- 이전 장: [1. 3개 서비스 분리, 42개 테이블 경계 및 스케줄·스페이스 동기화](cargo-architecture-three-services.kr.md)
- 다음 장: [3. 5패널 승인, 120% 탄력 배정 및 4전략 변경 엔진](cargo-approval-allocation-and-change.kr.md)
- 일상 실습: [항공 화물 튜토리얼 (2): 부킹 생성, 5패널 승인 및 120% 배정](usage-cargo-booking-approve.kr.md)
