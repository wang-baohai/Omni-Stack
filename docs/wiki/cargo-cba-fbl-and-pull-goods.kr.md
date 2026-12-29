# 4. CBA 프리로딩 스냅샷, FBL/4 전문 및 오프로드 수익 이월

출발 전 마지막 두 관문은 "항공기가 안전하고 정시에 이륙할 수 있는가"와 "항공사의 수익 정산이 정확한가"를 직접 결정합니다. 첫 번째 관문이 CBA 탑재 계획(프리로딩 발행 및 IATA FBL/4 전문)이고, 두 번째 관문이 터미널 오프로드 보완 및 익일 수익 이월입니다. 이 장에서는 두 마감 엔진의 데이터 모델과 산정 기준을 해부합니다.

## 1. CBA 프리로딩의 불변 버전 스냅샷 모델

마감 직전에는 긴급 추가 부킹, 변경, 오프로드로 인해 화물 명세가 수시로 바뀝니다. 발행할 때마다 동일 레코드를 덮어쓰면 터미널과 운항 통제 사이에 "한 시간 전 버전을 보고 있었다"는 분쟁이 끊이지 않습니다. omni-booking은 5개 테이블로 CBA 프리로딩을 엄격히 단조 증가하는 불변 스냅샷 체계로 구현했습니다.

| 테이블명 | 책임 | 핵심 불변 조건 |
|---|---|---|
| bkg_cba_publish | 단일 발행 메인 스냅샷(publish_count v1/v2/... 증가) | 발행 시점의 total_pcs, total_weight, total_vol, load_rate_pct, volume_rate_pct, overload_warning 고정 |
| bkg_cba_publish_leg | 해당 발행 대상 레그 스냅샷 | 기종 actype, 예정 출발 시각 및 경유 구조 고정 |
| bkg_cba_publish_content | AWB별 탑재 화물 상세 스냅샷 | 일반 부킹(BOOKING)과 보완 화물(PULL_GOODS)을 구분해 AWB 번호, 품목 및 확정 수량·중량·부피 보존 |
| bkg_cba_flight_remark | 항공편 수준 프리로딩 비고(FBL의 OSI 행 대응) | 운항일별로 지속 유지하고 발행 버전마다 스냅샷으로 고정 |
| bkg_cba_msg_log | 표준 IATA FBL/4 송신 및 재전송 로그 | 전문 전체 텍스트, 송신 타임스탬프 및 재전송 이력 보존 |

### 적재율 산정 및 과적 경보

미리보기(GET /api/booking/cba/preview)와 발행(POST /api/booking/cba/publish) 모두 omni-flight에서 대상 기종의 최대 페이로드(예: B77F 102000.000 kg / 612.000 m³)를 실시간 조회해 산출합니다.
- loadRatePct = plannedWeight / maxPayloadWeight × 100%(실측 1350.000 / 102000.000 = 1.32%)
- volumeRatePct = plannedVolume / maxPayloadVolume × 100%(실측 8.000 / 612.000 = 1.31%)
- 어느 지표든 100%를 초과하면 즉시 overloadWarning = true를 설정하고 ULD 탑재 밸런스 경고를 표시합니다.

![CBA 탑재 계획 프리로딩 및 이력 버전 실제 화면](../images/ko-KR/booking-cba-publish.png)

## 2. 표준 IATA FBL/4 전문 조합 및 재전송 메커니즘

CBA 발행 시 전문 빌더가 IATA Cargo-IMP FBL/4(Freight Booked List Version 4) 규격에 따라 전체 텍스트를 동기 조합해 bkg_cba_msg_log에 영속화합니다.

```text
FBL/4
1/CK221/27DEC/PVG/B77F
LAX
112-10253843PVGLAX/T10K150.0MC0.90/WP10 E2E ELECTR
112-10254462PVGLAX/T12K150.0MC0.90/WP10 E2E ELECTR
112-NOAWB000PVGLAX/T50K500.0MC3.00/WP10 PARENT BLO
112-10254484PVGLAX/T40K550.0MC3.20/CHILD 1 WITHIN
OSI/WP10 E2E CBA
LAST
```

- 무번호 대용량 모부킹은 표준 플레이스홀더 접두사 112-NOAWB000으로 자동 인코딩됩니다.
- 과거 어느 버전이든 POST /api/booking/cba/{pubId}/resend-fbl을 통해 멱등 재전송 및 전문 미리보기를 지원하여 하류 출항 탑재 시스템의 네트워크 장애 복구 후에도 누락 없이 재수신할 수 있습니다.

![IATA FBL/4 전문 미리보기 팝업 실제 화면](../images/ko-KR/booking-cba-fbl4.png)

## 3. 터미널 오프로드 재고 풀 및 익일 pullGoodsFee 수익 이월

기상 감재, ULD 과중량 또는 반입 지연으로 오프로드가 발생하면 "오프로드 입고 → 보완 편 배정 → 익일 보드 수익 이월"의 3단계 폐쇄 루프를 실행합니다.

```mermaid
flowchart LR
    ORIG["원편 확정 화물<br/>CK221 / 2026-12-27<br/>112-10254462 (150kg / 5400 CNY)"] --> STOCK["1. 터미널 오프로드 재고 풀<br/>bkg_cargo_stock_uld + bkg_cargo_stock_awb<br/>보드 PULL-D153572F (PMC / IN_STOCK)"]
    STOCK --> ITEM["2. 보완 상세 등록<br/>bkg_pull_goods_item<br/>대상 편 CK221 / 2026-12-28"]
    ITEM --> NEXT["3. 익일 승인 보드 실시간 집계<br/>pullGoodsFee = +5400.0000 CNY<br/>marginContribution에 동시 합산"]
```

- 2계층 재고 모델: bkg_cargo_stock_uld가 보드/ULD 단위 재고 상태를 관리하고 bkg_cargo_stock_awb가 ULD 내부 AWB별 재고를 관리해 "전체 보드 보완(wholeBoardMode = true)"과 "해체 후 AWB 단위 부분 보완" 두 모드를 모두 지원합니다.
- 중복 계상 없는 정확한 수익 이월: bkg_pull_goods_item은 원 AWB에서 산정된 fee(5400.0000 CNY)를 보존합니다. 익일 CK221 / 2026-12-28 승인 워크벤치를 열면 집계 쿼리가 해당 일자의 모든 보완 운임을 pullGoodsFee로 합산해 marginContribution에 반영하며, 공 ULD 이송(booking:uld-transfer)은 별도 무번호 채널로 탑재 중량에만 반영하고 상업 운임은 부풀리지 않습니다.

![익일 승인 보드 오프로드 수익 이월 실제 화면: pullGoodsFee와 한계 이익에 5400.0000 동시 반영](../images/ko-KR/booking-pull-goods-revenue.png)

## 이어서 읽기

- 이전 장: [3. 5패널 승인, 120% 탄력 배정 및 4전략 변경 엔진](cargo-approval-allocation-and-change.kr.md)
- 다음 장: [5. 대리점 포털, OpenAPI 및 6개 테넌트 기능 플래그](cargo-portal-openapi-and-flags.kr.md)
- 일상 실습: [항공 화물 튜토리얼 (3): 변경 심사, CBA 프리로딩 및 오프로드 보완](usage-cargo-change-cba-pull.kr.md)
