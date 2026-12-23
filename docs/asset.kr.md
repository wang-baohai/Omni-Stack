# 고정자산 엔지니어링 사실 및 런타임 경계

> 본 문서는 `omni-asset`의 현행 서비스 경계, 6개 핵심 비즈니스 테이블, 권한 및 데이터 범위, 자산 실사 및 재무 제각 연동, 실물 자산 기초 임포트 및 API 계약을 유지 관리하며, 중국어 문서가 유일한 진실 원천입니다. 최초 MVP 설계 결정과 과거 이력은 [자산 설계 기준선](design/asset-design.kr.md)에 보존되며, 일상 화면 조작은 [고정자산 사용 튜토리얼](wiki/usage-asset.kr.md)을 참조하십시오.

---

## 1. 서비스 및 영속성 경계

| 항목 | 현재 값 |
|---|---|
| Maven 모듈 / 서비스명 | `omni-asset` |
| 비즈니스 포트 / 관리 포트 | `8107` / `19907` |
| XXL-JOB 실행기 | `omni-asset` / `9907` |
| 데이터베이스 | `omni_asset`(마이그레이션 `0001`, `0003`–`0005`) |
| Gateway 라우트 | `/api/asset/**` → `lb://omni-asset`(`StripPrefix` 없음) |
| 결재 런타임 | 독립 `omni-workflow`(Flowable 또는 `omni-common-workflow` 도입 **금지**) |
| 의존 공통 라이브러리 | `omni-common-service`, `omni-common-core`, `omni-common`, `omni-common-mybatis`, `omni-common-redis`, `omni-common-operlog`, `omni-common-job`, `omni-common-mqlog` |

### 1.1 하드 제약 및 보안 경계

- **TenantLine 범위**: `ast_*` 테이블만 인터셉트하며, Outbox 릴레이의 전 테넌트 스캔을 보장하기 위해 `sys_mq_message`는 반드시 테넌트 인터셉트에서 제외해야 합니다.
- **데이터 권한(DataScope)**:
  - 자산 관리 뷰(원장/배정/이관/처분/실사)는 `owner_user_id` / `owner_unit_id` 기준으로 필터링;
  - 「내 자산」, 개인 수령 확인(accept) 및 반납(return)은 `current_user_id`에 강제 바인딩;
  - 이관(`ast_transfer`), 처분(`ast_disposal`) 및 실사(`ast_stocktake`) 자식 레코드는 `ast_asset` 연관을 통해 가시성을 상속하며, owner 열이 없는 자식 테이블에 owner SQL을 추가하는 것을 엄격히 금지합니다.
- **원자적 점유 잠금**: 이관과 처분은 `ast_asset`의 `active_operation_type` / `active_operation_id` 원자적 점유 비트를 공유하며, 결재 취소 또는 반려 시 동일 트랜잭션 내에서 `previous_asset_status`를 복원하고 점유 비트를 비워야 합니다.
- **금액 전송 규범**: `purchaseAmount`, `residualValue` 및 자산 이벤트 단가 등 모든 화폐 JSON 필드는 일괄 **10진 문자열**로 전송하며 JSON Number 사용을 금지합니다.

---

## 2. 데이터 모델(6개 `ast_*` 테이블 + Outbox / Inbox)

| 테이블명 | 출처 마이그레이션 | 책임 |
|---|---|---|
| `ast_asset` | `0001` | 고정자산 카드 원장(구매 추적, 상태, 사용자, 담당자, 원자적 점유 비트, 취득원가/잔존가치 포함) |
| `ast_asset_event` | `0001` | 자산 전 생애주기 불변 이벤트 스트림(입고, 배정, 수령, 반납, 이관, 처분, 실사, 기초) |
| `ast_transfer` | `0001` | 자산 이관 전표 및 결재 프로세스 연동 |
| `ast_disposal` | `0001` | 자산 폐기/처분 전표 및 결재 프로세스 연동 |
| `ast_event_inbox` | `0001` | 구매 입고 이벤트 및 워크플로 완료 이벤트 소비 멱등 수신함 |
| `ast_stocktake` | `0003` / `0004` | 고정자산 실사 전표, 실사 잉여/손실 판정 및 연관 재무 제각 전표 번호(`voucher_id`) |

---

## 3. 핵심 비즈니스 흐름 및 현행 역량

1. **구매 입고 자동 카드 생성(이중 멱등성)**:
   - 입고 이벤트 행이 `qualityStatus = PASS && assetManaged = true`이고 `assetQuantity`가 정확한 양의 정수일 때만 자산 카드를 일괄 생성;
   - Inbox 이벤트 ID + 원본 입고 행/순번으로 이중 멱등성을 제공해 재전송 시 중복 카드 생성을 방지합니다.
2. **실물 자산 기초 기장(`0005-asset-opening`)**:
   - `POST /api/asset/asset/opening`(`asset:asset:opening` 권한 필요)을 통해 보유 실물 자산 카드 임포트를 지원;
   - `AssetOpeningMasterClient`로 `omni-master` 법인 주체 유효성을 검증하고, 재무 고정자산 기초 기장 및 장부-실물 대사를 위해 내부 API `GET /api/internal/asset/opening-cards/{id}`(`InternalAssetOpeningController`)를 노출합니다.
3. **수령, 반납, 이관 및 처분**:
   - 자산 관리자가 배정한 후 사용자가 「내 자산」에서 수령 확인 또는 반납 신청을 수행;
   - 이관(`ASSET_TRANSFER`)과 처분(`ASSET_DISPOSAL`)은 `omni-workflow` 결재를 거치며 `active_operation_type/id` 원자적 상호 배제 보호를 받아 동일 자산에 대한 동시 이관 및 처분 기안을 방지합니다.
4. **고정자산 실사 및 재무 제각 연동(`0003` / `0004`)**:
   - 완전한 고정자산 실사 폐쇄 루프(실사 생성, 실사 결과 등록, 실사 손실 제각 확정 및 상세 조회)가 구현되었습니다;
   - 실사 손실 확정 후 `FinanceAssetClient`를 통해 동기적으로 `omni-finance`를 트리거하여 자산 실사 손실 제각 전표를 생성하고 전표 참조를 `ast_stocktake`에 회신 기록합니다. 프론트엔드는 `StocktakeDialog.vue`와 `src/api/asset-stocktake.ts`를 제공합니다.

---

## 4. API 엔드포인트 개요(외부 37 + 내부 2)

| Controller | 경로 접두사 및 책임 |
|---|---|
| `AssetOverviewController` | `/api/asset/overview/**` — 자산 개요 통계 및 분포 |
| `AssetController` | `/api/asset/asset/**` — 자산 원장, 상세, 이벤트 이력, 배정, 수령/반납, 기초 기장 `POST /opening` |
| `AssetTransferController` | `/api/asset/transfer/**` — 이관 전표 생성, 결재 제출, 회수, 조회 |
| `AssetDisposalController` | `/api/asset/disposal/**` — 처분 전표 생성, 결재 제출, 회수, 조회 |
| `AssetStocktakeController` | `/api/asset/stocktake/**` — 4개 실사 엔드포인트(목록, 생성, 실사 판정 등록/확정, 재무 제각 연동) |
| `AssetOptionsController` | `/api/asset/options/**` — 자산 담당자/사용자/결재 모델 옵션 |
| `InternalAssetOpeningController`(내부) | `GET /api/internal/asset/opening-cards/{id}` — `omni-finance`의 실물 자산 기초 카드 대사용 |
| `InternalProcurementBackfillController`(내부) | 구매 백필 및 내부 추적 대사용 |

---

## 5. 프론트엔드 진입점 및 소스 탐색

- 프론트엔드 페이지는 `omni-frontend/src/views/asset/`에 위치합니다(개요, 자산 원장 및 실사 대화상자 `StocktakeDialog.vue`, 내 자산, 자산 이관, 자산 처분). API 정의는 `src/api/asset*.ts`(`asset-stocktake.ts` 포함)에 있습니다.
- 소스 진입점은 [소스 인덱스](reference/source-map.kr.md), 전체 화면 조작 및 스크린샷은 [고정자산 사용 튜토리얼](wiki/usage-asset.kr.md)을 참조하십시오.
