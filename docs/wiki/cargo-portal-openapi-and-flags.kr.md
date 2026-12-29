# 5. 대리점 포털, OpenAPI 및 6개 테넌트 기능 플래그

항공 화물은 외부 포워더에게 편리한 셀프 부킹 및 운임 시뮬레이션을 제공하면서, 외부 ERP/포워더 시스템에 표준 OpenAPI 연동 채널을 개방하고, 항공사 전환기별 규칙 차이를 안전하게 수용해야 합니다. 이 장에서는 omni-booking의 외부 신원 격리 아키텍처, OpenAPI 검증 코어 재사용 메커니즘, 6개 테넌트 수준 기능 플래그의 보안 설계를 분석합니다.

## 1. 외부 대리점 포털의 이중 격리 설계

SRM 공급업체 포털과 마찬가지로 외부 화물 대리점은 항공사 내부 운항 통제 콘솔에 절대 진입할 수 없어야 합니다. 시스템은 라우팅, 권한, 서버 측 데이터 바인딩의 3계층에서 강제 격리를 수행합니다.

```mermaid
flowchart LR
    U["CARGO_AGENT 계정<br/>booking:portal:access만 보유"] --> ROUTER["프런트엔드 독립 라우트<br/>/agent-portal"]
    ROUTER --> CTRL["BookingPortalController<br/>/api/booking/portal/**"]
    CTRL --> GUARD["AgentPortalAccessGuard<br/>bkg_agent_portal_user.status=ACTIVE 검증"]
    GUARD --> BIND["권위 신원 고정<br/>agentCode=AGT001 / accAgentCode=SH0001"]
    BIND --> ENGINE["BookingValidationEngine<br/>12단계 검증 코어 재사용"]
```

1. 권한 교차 제로: 시드 스크립트 scripts/sql/seed/cargo-permissions.sql은 SUPER_ADMIN/CARGO_CONTROLLER 관리자 메뉴에서 booking:portal:access를 명시적으로 제외하고, CARGO_AGENT에는 booking:portal:access만 부여합니다. 대리점이 `/api/booking/approve/**`나 `/api/booking/cba/**`를 수동 호출하더라도 @PreAuthorize가 즉시 HTTP 403으로 차단합니다.
2. 백엔드 권위 신원 덮어쓰기(클라이언트 파라미터 절대 불신): 모든 포털 요청은 먼저 AgentPortalAccessGuard를 거쳐 bkg_agent_portal_user에서 로그인 user_id 존재 여부와 status = ACTIVE를 확인한 뒤, DB의 agent_code / acc_agent_code로 조회 필터와 부킹 소유자 필드를 강제 덮어씁니다. 이로써 패킷 변조를 통한 타 대리점 사칭이나 수평 권한 상승 취약점을 원천 차단합니다.
3. 이벤트 기반 포털 알림: 부킹 생성, SS/UU 승인, 무번호 ALLOCATE_SS/ALLOCATE_NN, 단건·연동 이관(TRANSFER/CASCADE_TRANSFER) 모두 BookingPostProcessConsumer가 자동으로 bkg_portal_notification에 기록하여 대리점이 포털 「포털 알림」 탭에서 실시간 확인하고 읽음 처리할 수 있습니다.

![대리점 포털 알림 실제 화면: 권위 대리점 신원 기준으로 승인·배정·이관 상태 회신을 실시간 푸시](../images/ko-KR/cargo-agent-portal-notify.png)

## 2. OpenAPI 개방 채널: 단일 검증 코어 공유, 규칙 분기 제로

외부 포워더 시스템이나 연동 허브용 `/api/booking/open/**`(booking:open:read / booking:open:write 권한 제어)은 별도의 간소화 로직을 두지 않고 관리자 콘솔·대리점 포털과 완전히 동일한 BookingValidationEngine 12단계 검증 및 실시간 요율 산정 코어를 공유합니다. 따라서 웹 관리자, 대리점 포털, OpenAPI 어느 경로로 부킹이 들어와도 다음 방어선이 100% 일치합니다.
- IATA Mod-7 및 112 증표 번호 대역 소유권 검증
- 금수 규칙(REX), 공항 컷오프/환적 MCT, CRM 대리점 신용 및 전세 스페이스 보호
- RFS 트럭 자동 보완 및 첨부 파일 검증, 계약 쿼터 및 자동 확정 판정

## 3. 6개 테넌트 기능 플래그 및 온디맨드 워크플로 분리

항공사가 레거시 시스템에서 전환하는 초기에는 일시적인 호환성 요구(구 증표 검증 임시 우회, 외부 승인 워크플로 연동 전 로컬 즉시 반영 등)가 발생합니다. omni-booking은 bkg_config_flag에 테넌트별로 격리된 6개 기능 플래그를 정의하고 "기본 전체 꺼짐(enabled = 0) + Flowable 강결합 제로" 원칙을 지킵니다.

| 플래그 키(flag_key) | 기본값 | 활성화 시 런타임 동작 | 운영 보안 권장 |
|---|---|---|---|
| SPC_BOOKING_FLIGHT_DEP_SS | 0(꺼짐) | 출발 완료 항공편 시간창 검증 건너뛰기(승인·이관·변경·보완·무번호 24시간·비고 수정 48시간을 미출발 처리) | 과거 데이터 보정이나 연동 훈련 시에만 임시 활성화 |
| SPC_BOOKING_SALES_POLICY_EXTERNAL_VALIDATION | 0(꺼짐) | 로컬 항공편 정책 스위치만 조회하고 omni-pricing과 외부 교집합을 구하지 않음 | 운임과 스페이스 정책 일관성 유지를 위해 운영에서 꺼짐 유지 |
| SPC_AGENT_TICKET_SKIP_VALIDATION | 0(꺼짐) | 생성, 수정, 무번호 배정 시 112 증표 대리점 소유권 검증 건너뛰기 | 번호 대역 무단 도용 방지를 위해 운영 장기 활성화 엄금 |
| SPC_AGENT_TICKET_USE_INTERNAL | 0(꺼짐) | 112 증표 검증 시 내부 정산 번호 대역 채널 우선 조회 | 항공사 증표 정산 아키텍처에 따라 설정 |
| SPC_BOOKING_CHANGE_TRIGGER_WORKFLOW | 0(꺼짐) | 부킹 변경 승인 워크플로 트리거 건너뛰기; 변경 요청은 APPLYING 상태로 운항 통제 수동 처리 대기 | omni-workflow 미배포 시 필요에 따라 활성화 |
| SPC_BOOKING_ENABLE_WORKFLOW_APPROVAL | 0(꺼짐) | 워크플로를 생략하고 제출 트랜잭션 내에서 즉시 실행 반영 후 AGREED 설정 | 2단계 승인이 필요 없는 소규모 훈련 환경으로 제한 |

- Flowable 비침투: omni-booking은 Flowable 런타임이나 omni-common-workflow 강결합을 절대 도입하지 않으며, 모든 승인 워크플로 오케스트레이션은 독립 마이크로서비스 omni-workflow(8103)에 유지하고 플래그와 신뢰성 메시지로 느슨하게 협업합니다.

![규칙 및 플래그 설정 실제 화면: 기본 꺼짐 6개 테넌트 호환 플래그와 금수·자동 확정 규칙 중앙 관리](../images/ko-KR/booking-approve-rules.png)

![항공 화물 6개 테넌트 기능 플래그 시드 정의 실증](../images/ko-KR/evidence-cargo-booking-flags-sql.png)

## 이어서 읽기

- 이전 장: [4. CBA 프리로딩 스냅샷, FBL/4 전문 및 오프로드 수익 이월](cargo-cba-fbl-and-pull-goods.kr.md)
- 일상 실습: [항공 화물 튜토리얼 (4): 대리점 포털 및 승인·기능 규칙](usage-cargo-portal-rules.kr.md)
- 전체 규약: [항공 화물 부킹 도메인 엔지니어링 사실](../cargo-booking.kr.md)
