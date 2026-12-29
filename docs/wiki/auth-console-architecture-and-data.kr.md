# 3. 통합 인증과 콘솔 4계층 아키텍처 및 데이터 모델

인증 입문과 OAuth2 설계 원리를 읽었다면, 이제 전역 아키텍처 관점에서 **인증 센터(`omni-auth`) + 게이트웨이 인가 계층(`omni-gateway`) + 콘솔 기반 서비스(`omni-base`) + 클라우드 콘솔 프론트엔드(`omni-frontend`)**의 비즈니스, 애플리케이션, 데이터, 기술 4계층 전체 아키텍처를 통합 정리하여 이후 소스 분석과 장애 진단의 전체 지도로 활용합니다.

## 1. 비즈니스 아키텍처(L4): 신원, 권한, 콘솔 3대 역량 도메인

```mermaid
flowchart TB
    subgraph ID["신원 인증 도메인 (omni-auth :8100)"]
        I1["비밀번호 + 일회성 캡차 로그인"]
        I2["엔터프라이즈 SSO (OAuth2 인가 코드 + PKCE)"]
        I3["디바이스 코드 인가 / GitHub & Gitee 소셜 로그인"]
        I4["공개 셀프 회원가입 / 공급업체 및 화물 대리점 포털 인증"]
    end
    subgraph RBAC["권한 및 거버넌스 도메인 (omni-base :8101)"]
        R1["사용자 / 조직 부서 / 직무 소속"]
        R2["역할 / 메뉴 트리 / 세분화 기능 권한"]
        R3["사전 코드 / 시스템 설정 / XSS 방어 정책"]
    end
    subgraph CON["클라우드 콘솔 경험 도메인 (omni-frontend :3000)"]
        C1["4개 뷰 워크스페이스 (개요/카탈로그/결재/작업)"]
        C2["동적 라우트 가드 + v-permission 버튼 표시 제어"]
        C3["독립 외부 공급업체/대리점 포털 격리"]
    end
    ID --> RBAC --> CON
```

## 2. 애플리케이션 아키텍처(L5): 제로 트러스트 경계와 게이트웨이 어설션 전달

1. **단일 진입점 제로 트러스트 검증**: 모든 외부 브라우저 및 서드파티 요청은 반드시 `omni-gateway`(8102, WebFlux 리액티브 아키텍처, `omni-common-redis-reactive` 의존, 블로킹 Redis 클라이언트 혼용 엄금)를 통과해야 합니다.
2. **게이트웨이 서명 검증 및 서명 어설션 주입**: 게이트웨이는 `omni-auth`가 노출하는 JWKS 공개키로 RS256 JWT 서명을 로컬 검증하고, 동시에 Redis 토큰 블랙리스트 `token:blacklist:{jti}`를 비동기 조회합니다. 검증을 통과하면 클라이언트가 위조한 임의의 `X-User-*`/`X-Tenant-*` 요청 헤더를 제거한 뒤, 공유 비밀키로 서명된 신뢰 신원 어설션 헤더를 새로 작성해 하위 마이크로서비스로 전달합니다.
3. **내부 경로 강제 차단**: 게이트웨이는 `no://op + 404`로 외부에서 `/api/internal/**`로 접근하려는 모든 직접 탐색을 차단합니다. 서비스 간 내부 호출은 `X-Internal-Token`을 포함해야 하며 컨테이너 내부 네트워크에서만 도달 가능합니다.
4. **인증 감사와 운영 로그 분리**: `omni-auth`는 `omni-common-operlog` 및 `@OperLog` 도입을 엄격히 금지합니다. 모든 로그인, 로그아웃, 계정 잠금, 인가 행위는 보안 감사 테이블 `sys_audit_log`에 일괄 적재되며, 콘솔의 '로그인 로그' 화면은 해당 테이블의 읽기 전용 프로젝션 뷰입니다.

## 3. 데이터 아키텍처(L6): 핵심 신원·권한 ER 및 Redis 상태 구조

```mermaid
erDiagram
    sys_tenant ||--o{ sys_user : "isolates"
    sys_tenant ||--o{ sys_role : "defines"
    sys_tenant ||--o{ sys_org_unit : "organizes"
    sys_user ||--o{ sys_user_role : "assigned"
    sys_role ||--o{ sys_user_role : "grants"
    sys_role ||--o{ sys_role_permission : "binds"
    sys_permission ||--o{ sys_role_permission : "defines menu/api"
    sys_user ||--o{ sys_user_role_scope : "scoped approver"
    sys_role ||--o{ sys_user_role_scope : "role"
    sys_org_unit ||--o{ sys_user_role_scope : "unit scope"
    oauth2_registered_client ||--o{ oauth2_authorization : "issues code/token"
    sys_user ||--o{ sys_audit_log : "security events"
```

### 핵심 데이터 테이블 및 Redis 키 계약

| 저장 매체 | 테이블명 / Redis 키 | 소속 서비스 | 핵심 책임 및 제약 |
|---|---|---|---|
| MySQL `omni_auth` | `sys_user` / `sys_role` / `sys_permission` | `omni-auth` | 사용자 주체(테넌트 내 사용자명 고유), 역할 및 메뉴/API 권한 코드(`resource:action`) |
| MySQL `omni_auth` | `sys_user_role` / `sys_role_permission` | `omni-auth` | 다대다 권한 매핑, 로그인 JWT 발급 시 `roles`와 `scope` 클레임으로 집계 기록 |
| MySQL `omni_auth` | `sys_user_role_scope` | `omni-auth` | `(tenant_id, user_id, role_id, unit_id, scope_mode)` 바인딩, 워크플로 엔진의 조직 범위 결재 후보자 해석에 사용 |
| MySQL `omni_auth` | `oauth2_registered_client` / `oauth2_authorization` / `oauth2_authorization_consent` | `omni-auth` | Spring Authorization Server JDBC 영속 저장소, PKCE 인가 코드 및 동의 이력 보관 |
| MySQL `omni_auth` | `sys_audit_log` | `omni-auth` | 위변조 불가 보안 감사 이벤트(로그인 성공/실패, 잠금, 로그아웃, 인가), 로그인 기록 읽기 전용 프로젝션 지원 |
| Redis | `captcha:{uuid}` | `omni-auth` | 일회성 이미지 캡차(기본 TTL 300s), 검증 시 원자적 `GETDEL`로 재전송 공격 차단 |
| Redis | `token:blacklist:{jti}` | `omni-auth` / `omni-gateway` | 능동 로그아웃 또는 폐기된 토큰의 블랙리스트, TTL은 토큰 잔여 유효기간에 맞춤 |
| Redis | `xss:enabled:{tenantId}` / `xss:rules:{tenantId}` | `omni-base` | 테넌트 수준 XSS 스위치 및 규칙 캐시, 쓰기 작업 시 능동 무효화로 멀티 노드 드리프트 방지 |

## 4. 기술 아키텍처(L7): 보안 체인, 위조 방지 및 장애 자가 점검

1. **이중 인증 체인 격리**: 일반 REST API는 무상태(Stateless) Bearer JWT 리소스 서버 체인을 타고, OAuth2 인가 엔드포인트(`/oauth2/authorize`)와 `/api/auth/session-login`은 독립적인 상태 유지(Stateful) `HttpSession` 체인을 탑니다(인증 성공 시 세션 고정 방지를 위해 Session ID 강제 교체). 두 체인은 서로 대체하지 않습니다.
2. **하위 서비스 직접 호출 위조 방지**: 모든 비즈니스 서비스는 `omni-common-service`를 통해 `GatewayPreAuthenticationFilter`를 자동 등록하여 게이트웨이 서명 어설션 헤더를 강제 검증합니다. 헤더 누락이나 서명 검증 실패 시 즉시 신뢰를 거부하므로(`WARN` 로그 + 401/403), 컨테이너 내부 네트워크에서 비즈니스 포트가 실수로 노출되더라도 `X-User-Id`를 위조할 수 없습니다.
3. **Consent 교차 출처 검증**: `SasConsentOriginFilter`는 `Origin` 헤더가 포함된 `/oauth2/authorize` 인가 동의 POST 요청에 대해 프로토콜/호스트/포트 일치 여부를 검사하며, 불일치 시 즉시 `403`을 반환합니다.
4. **빈출 장애 3단계 진단**:
   - **401 미인증**: 먼저 JWT 만료 여부나 `token:blacklist:{jti}` 등록 여부를 확인하고, 이어서 게이트웨이와 비즈니스 서비스의 어설션 서명 비밀키 일치 여부를 대조합니다.
   - **403 권한 없음**: JWT의 `scope`와 `roles`를 디코딩해 대상 Controller `@PreAuthorize` 권한 코드와 대조합니다(역할 변경 후에는 재로그인하여 새 JWT를 재발급받아야 합니다).
   - **OAuth2 콜백 실패**: `oauth2_registered_client`의 `redirect_uri`와 PKCE `verifier`/`state`가 미리 소비되지 않았는지 확인합니다.

## 함께 읽기

- 인증 소스 코드 분석 보기: [4. 프레임워크 소스와 프로토콜 검증](authentication-framework.kr.md) · [5. 비밀번호와 캡차 로그인](authentication-password.kr.md) · [6. 엔터프라이즈 SSO와 PKCE](authentication-oauth2.kr.md)
- 클라우드 콘솔 거버넌스 보기: [클라우드 콘솔 RBAC와 플랫폼 기초 거버넌스](console-rbac-and-governance.kr.md) · [워크스페이스 4개 뷰 IA 진화](workspace-ia-evolution.kr.md)
- 인증 엔지니어링 명세 보기: [핵심 인증 및 권한 흐름](../core-flows.md)
