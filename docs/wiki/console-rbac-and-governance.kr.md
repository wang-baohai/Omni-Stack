# 1. 클라우드 콘솔 RBAC와 플랫폼 기초 거버넌스 (omni-base)

로그인 인증은 단지 '당신이 누구인가'에만 답할 뿐입니다. 로그인 이후 **좌측에 어떤 메뉴가 보이는지, 화면에서 어떤 버튼을 누를 수 있는지, 부서 조직은 어떻게 나뉘는지, 전역 사전과 보안 정책은 어떻게 배포되는지, 악성 스크립트는 어떻게 차단하는지**는 모두 플랫폼 기반 콘솔 서비스 `omni-base`(8101)와 프론트엔드 클라우드 콘솔이 협력해 통합 거버넌스합니다.

## 1. 기초 개념: RBAC, 조직 트리, 3계층 방어선

| 핵심 개념 | 쉬운 설명 | 왜 반드시 이렇게 설계해야 하는가 |
|---|---|---|
| **RBAC(역할 기반 접근 제어)** | 수백 개의 권한을 직원에게 일일이 붙이지 않고 먼저 '역할'(예: 구매 관리자, 운항 통제원)로 묶은 뒤 역할을 직원에게 부여 | 직원이 부서를 이동하거나 퇴사해도 역할만 변경하면 되므로 유령 권한이 남지 않음 |
| **메뉴 권한 vs 버튼/API 권한** | 메뉴 권한은 좌측에서 어떤 페이지를 열 수 있는지 제어하고, 버튼 권한(예: `pricing:agreement:approve`)은 화면 버튼 표시와 백엔드 API 통과를 제어 | 버튼 숨김은 UX 최적화일 뿐이며, 진짜 보안 레드라인은 서버 측 `@PreAuthorize` |
| **시스템 설정 및 사전 캐시** | 전사 드롭다운 선택지와 비즈니스 스위치를 중앙에서 관리하고 Redis에 캐시해 모든 마이크로서비스가 밀리초 단위로 조회 | 각 서비스에 상수를 하드코딩하지 않아도 사전 수정 즉시 전사 반영 |
| **3계층 XSS 방어** | 응답 헤더, 요청 파라미터 필터, JSON 역직렬화 정화의 3계층으로 악성 `<script>` 주입을 협공 차단 | 악성 입력값이 다른 동료가 목록을 열 때 실행되어 인증 정보를 탈취하는 사고 방지 |

## 2. 엔드투엔드 인가 및 보안 요청 비즈니스 흐름

```mermaid
sequenceDiagram
    participant U as 브라우저 (omni-frontend)
    participant GW as 게이트웨이 (omni-gateway :8102)
    participant AUTH as 인증 센터 (omni-auth :8100)
    participant BASE as 콘솔 기반 서비스 (omni-base :8101)
    participant BIZ as 비즈니스 마이크로서비스 (8103~8117)

    U->>AUTH: 1. 로그인하여 RS256 JWT 발급 (roles 및 scope 권한 코드 포함)
    U->>BASE: 2. 동적 메뉴 트리 및 사전 열거값 조회 (역할·테넌트 기준 필터링)
    U->>U: 3. 프론트엔드 동적 라우트 등록, v-permission으로 버튼 표시/숨김
    U->>GW: 4. 쓰기 작업 요청 전송 (Bearer JWT 포함)
    GW->>GW: 5. JWT 서명/블랙리스트 검증, 서명 어설션 헤더 및 보안 응답 헤더 주입
    GW->>BIZ: 6. 대상 비즈니스 서비스로 전달
    BIZ->>BIZ: 7. XssFilter + Jackson 정화 → @PreAuthorize 인가 → @OperLog 기록
```

## 3. 핵심 설계 원칙과 엔지니어링 레드라인

### 3.1 프론트엔드 `v-permission`은 왜 `removeChild` 대신 `display:none`을 사용하는가?
Vue 3 반응형 렌더링 트리에서 커스텀 디렉티브가 DOM `removeChild`로 권한 없는 버튼을 직접 제거하면, 컴포넌트가 반응형 재렌더링이나 상태 전환을 수행할 때 Vue 가상 DOM Diff가 원래 마운트 앵커를 찾지 못해 런타임 오류나 렌더링 어긋남이 발생할 수 있습니다. Omni-Stack은 `v-permission`이 일관되게 `display:none`으로 요소를 숨기도록 규정하는 동시에, **모든 쓰기 API가 백엔드 Controller에 `@PreAuthorize("hasAuthority('resource:action')")`를 선언**하도록 강제해 프론트엔드·백엔드 이중 안전장치를 구축합니다.

### 3.2 신규 사용자 기본 `USER` 역할 장애 허용 원칙
관리자 콘솔에서의 사용자 생성, 공개 셀프 회원가입(`POST /api/auth/register`), GitHub/Gitee 소셜 로그인 자동 계정 생성(`gh_` / `ge_` 접두사로 중복 방지) 등 모든 계정 생성 경로는 반드시 `assignDefaultRole()`을 호출해 기본 `USER` 역할을 부여해야 합니다. 또한 역할 할당 중 오류가 발생하더라도 경고 로그만 남기고 사용자 생성 주 흐름을 차단하지 않아, 일시적인 역할 설정 변동으로 전체 서비스 가입이 마비되는 상황을 방지합니다.

### 3.3 3계층 XSS 방어와 캐시 일관성
1. **게이트웨이 응답 헤더 계층**: `SecurityHeadersFilter`가 모든 응답에 `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy` 헤더를 주입합니다.
2. **Servlet 필터 계층 + Jackson 역직렬화 계층**: `omni-common`이 XSS Filter와 JSON 문자열 정화 역직렬화기를 자동 구성하므로, 새로 합류하는 마이크로서비스는 `XssConfigProvider` SPI만 구현하면 별도 코드 없이 3계층 방어를 그대로 상속합니다.
3. **쓰기 즉시 무효화 일관성**: 콘솔이 `XssConfigServiceImpl`에서 전역 스위치를 전환하거나 XSS 규칙을 추가·삭제할 때, **반드시 Redis 키 `xss:enabled:{tenantId}`와 `xss:rules:{tenantId}`를 능동적으로 삭제**해야 하며, TTL 자연 만료에 의존해 멀티 노드 간 정책 불일치가 생기도록 방치해서는 안 됩니다.

## 4. 워크스페이스 4개 뷰 정보 아키텍처와의 협업

`omni-base`는 기반 사용자, 역할, 메뉴, 조직, 사전, 보안 정책의 '권위 저장소와 인가 공급'을 담당합니다. 프론트엔드 클라우드 콘솔은 그 위에 **개요 / 앱 카탈로그 / 결재 대기 / 개인 작업** 4개 뷰 워크스페이스를 구축해(이 주제의 후속 3편 워크스페이스 IA 분석 참조) '플랫폼 거버넌스 중앙화, 업무 실행 분산화'를 실현합니다.

## 계속 읽기

- 다음 글: [2. 워크스페이스 4개 뷰 IA 진화](workspace-ia-evolution.kr.md) · [3. 통합 앱 서랍과 첫 화면 무차단](workspace-navigation-and-perf.kr.md) · [4. 4장 카드 거버넌스와 무 PII 텔레메트리](workspace-signal-governance-telemetry.kr.md)
- 통합 인증 및 콘솔 4계층 전체도와 데이터 모델 보기: [3. 통합 인증과 콘솔 4계층 아키텍처 및 데이터 모델](auth-console-architecture-and-data.kr.md)
