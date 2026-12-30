# 엔지니어링 가드레일과 Agent 도구 체인 실전

이 문서는 Omni-Stack에 처음 합류하는 개발자와 AI 코딩 에이전트 운영자를 위해 **저장소를 클론한 뒤 5분 만에 모든 가드레일과 도구 체인을 연결하는 방법**과 **가드레일 차단 시 표준 해결 절차**를 정리합니다. 전체 경계는 [Omni-Stack의 실제 Harness](harness-omni-stack-practice.kr.md), 아키텍처 결정은 `docs/adr/0007-ai-harness-guardrails-and-agent-tooling.md`를 참고하세요.

## 종단 간 폐루프 전체 흐름

최초 클론부터 커밋, 단일 버전 컨테이너 납품까지 Omni-Stack은 6개 기계적 단계로 AI 개발 루프를 연결합니다.

```mermaid
flowchart LR
    S1["1. 로컬 연결<br/>omni hooks + bootstrap"] --> S2["2. 문맥과 도구<br/>계층 AGENTS + MCP 7종 도구"]
    S2 --> S3["3. 구현과 생성<br/>수직 스킬 6종 + 다중 도메인 CRUD"]
    S3 --> S4["4. 시프트 레프트 검증<br/>verify --changed + pre-commit"]
    S4 --> S5["5. 하드 게이트와 평가<br/>ArchUnit/SpotBugs + OpenAPI + Eval"]
    S5 -->|"게이트 실패 시"| S3
    S5 -->|"전체 통과"| S6["6. 단일 버전 납품<br/>Docker 제자리 교체 + 4개 언어 Wiki"]
```

## 5분 최초 온보딩 절차

모든 빌드, 테스트, 문서 게이트는 로컬 Docker 도구 컨테이너(`compose.tools.yaml`)에서 실행하며 호스트에서 Spring Boot, Vite, VitePress를 직접 기동하지 않습니다.

### 1단계: 버전 관리된 Git 훅 설치

저장소에 포함된 `.githooks/pre-commit`과 `.githooks/commit-msg`를 활성화해 커밋 전 비밀값, JWT 토큰, 만료된 시드 다이제스트를 자동 차단합니다.

```bash
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- hooks install
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- hooks check
```

### 2단계: 사용 중인 AI 코딩 도구 설정 일괄 파생

`ai/`가 모든 AI 자산의 단일 규범 소스이며, `bootstrap.mjs`로 Codex, Qoder, Claude Code, Cursor, GitHub Copilot용 진입점을 한 번에 파생합니다. SHA-256 보호로 수동 수정 파일 덮어쓰기를 거부합니다.

```bash
# 파생 대상 미리보기(codex / qoder / claude / cursor / copilot / all 지원)
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node /workspace/ai/adapters/bootstrap.mjs --tool=all --check

# 파생 설정 적용
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node /workspace/ai/adapters/bootstrap.mjs --tool=all --apply
```

- 루트 [AGENTS.md](../../AGENTS.md)는 전역 규칙과 공통 명령만 유지하고, `omni-backend/`, `omni-frontend/`, `database/`, `tools/omni-cli/` 및 핵심 서비스 하위의 로컬 `AGENTS.md`를 필요할 때 로드합니다.
- 권한 추가, Liquibase 마이그레이션, MQ Outbox, DataScope, CRUD 생성, Docker 디버깅 등 6개 수직 스킬은 `ai/skills/`에 위치하며 [ai/README.md](../../ai/README.kr.md)에 색인이 있습니다.

### 3단계: 프로젝트 MCP Server(읽기 전용 도구 7종) 연결

공개 템플릿 `ai/mcp/omni-mcp.template.json`을 참고해 MCP 지원 클라이언트에 `tools/omni-mcp/server.mjs`(외부 의존성 없는 stdio JSON-RPC 2.0, 워크스페이스 경로 격리 및 민감 정보 마스킹 내장)를 연결합니다.

| MCP 도구명 | 용도 | 기반 사실 소스 |
|---|---|---|
| `omni_catalog_query` | 모듈 토폴로지, 의존성, 포트, MQ, 프리셋 조합 조회 | `scaffold/catalog/modules.yaml` |
| `omni_verify_changed` | `git diff` 기반 최소 증분 검증 계획 산출(dry-run) | `tools/omni-cli` `verify` |
| `omni_fact_drift_check` | 모듈 수, Prometheus 대상, 사실 문서 간 드리프트 검사 | `fact-drift-check.mjs` |
| `omni_contract_diff` | OpenAPI 3.0 계약 스냅샷과 생성 프런트엔드 타입 정합 검사 | `contracts/openapi/` |
| `omni_seed_manifest` | DB 시드 LF SHA-256과 마이그레이션 기준선 조회 | `database/seed/manifest.yaml` |
| `omni_docker_inspect` | `omni-stack` 컨테이너 상태와 단일 버전 이미지 ID 읽기 조회 | 로컬 Docker Engine |
| `omni_observability_query` | Prometheus 18개 서비스 스크랩 대상과 관리 포트 매핑 조회 | `observability/prometheus/prometheus.yml` |

### 4단계: 일상 변경 후 검증 루프 실행

코드나 문서를 수정한 뒤 "최소 증분 → 계약 → 회귀 평가" 순서로 실행합니다.

```bash
# 1. git diff 기반 최소 검사 세트 자동 실행(--dry-run으로 사전 확인 가능)
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- verify --changed

# 2. 17개 Servlet 서비스(1,205개 엔드포인트) OpenAPI 3.0 계약과 타입 정합 검증
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- contract check --json

# 3. 8개 결정론적 작업 AI Harness Eval(부정 트랩 검증 포함) 실행
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node /workspace/tools/omni-eval/run-eval.mjs --mode=golden
```

`omni-common-service` 기반 업무 도메인(`procurement`, `crm`, `inventory` 등)에 표준 CRUD를 생성할 때는 `omni generate crud --spec <spec.yaml> --check`로 먼저 검증한 뒤 `--apply`를 실행하세요.

## 가드레일 차단 빠른 해결표

아래 규칙은 모두 컴파일·테스트·커밋 단계에서 자동 강제됩니다. 테스트 삭제, 단언 완화, 플러그인 비활성화로 우회할 수 없습니다.

| 게이트 | 대표 실패 징후 | 규칙 출처 | 표준 해결 방법 |
|---|---|---|---|
| ArchUnit 1.5.1 | `@Autowired` 필드 주입, 컨트롤러 `R<T>` 미반환, 쓰기 API `@PreAuthorize` 누락, `serialVersionUID` 누락 | `omni-common-archunit`(전체 18개 서비스 `ArchitectureGuardTest`) | `@RequiredArgsConstructor` + `private final` 생성자 주입으로 전환, `R<T>` 래핑, `resource:action` 권한 어노테이션과 `serialVersionUID = 1L` 추가 |
| ArchUnit Redis 및 도메인 격리 | WebFlux 게이트웨이의 블로킹 Redis 의존, 비 workflow 모듈의 Flowable 참조, `omni-auth` 내 `@OperLog` 사용 | `OmniArchitectureRules.java` | 게이트웨이는 `omni-common-redis-reactive`만 사용, 승인 연동은 MQ/내부 API 경유, 인증 감사는 로그인 감사 체계 사용 |
| Checkstyle 14.6.0 | 와일드카드 import(`import ...*`), `System.out`/`printStackTrace`, `[module]` 접두사 없는 `TODO` | `omni-backend/config/checkstyle/checkstyle.xml` | 명시적 import로 전개(컨트롤러 어노테이션 패키지만 예외), `@Slf4j` 사용, `// TODO: [module] 설명` 형식 준수 |
| SpotBugs 4.10.5 | `NP_NULL_ON_SOME_PATH`, `DMI_RANDOM_USED_ONLY_ONCE`, `DM_BOXED_PRIMITIVE_FOR_PARSING`, 동적 SQL 실행 | `omni-backend/config/spotbugs/spotbugs-exclude.xml` | 명시적 null 검사 및 도메인 예외 처리, `SecureRandom`을 `private static final`로 승격, `Long.parseLong` 사용, 파라미터화 쿼리 또는 엄격한 화이트리스트 검증 |
| 프런트엔드 경고 제로 ESLint | `--max-warnings 0` 기준 경고, 세미콜론, 타입 오류 | `omni-frontend/eslint.config.mjs`, `lint-baseline.mjs` | 모든 오류와 경고를 직접 수정하고 생성 `.d.ts` 파일도 세미콜론 없음(`semi: never`) 유지 |
| 사실 드리프트 게이트 | `fact-drift-check`가 모듈 수·관리 포트·Prometheus 대상·부모 POM 버전 불일치 보고 | `tools/omni-cli/scripts/fact-drift-check.mjs` | [아키텍처와 엔지니어링 사실](../architecture.kr.md), [관측 가능성과 모니터링](../observability.kr.md), `prometheus.yml`, 부모 `pom.xml` 단일 버전 권위 동기화 |
| OpenAPI 계약 검사 | `omni contract check`가 스냅샷 만료 또는 프런트 API 경로 불일치 보고 | `contracts/openapi/manifest.yaml` | `omni contract export`와 `omni contract gen-types`로 재생성 후 프런트 호출 수정, 프로덕션 `omni.openapi.enabled=false` 유지 |
| Git 훅 / 비밀 스캔 | `pre-commit` 종료 코드 1, `secret-scan`이 JWT·개인키·자격 증명 패턴 탐지 | `.githooks/pre-commit`, `secret-scan.mjs` | 실제 비밀값 제거 후 `.env` 주입으로 전환, 테스트에는 무해한 더미 값 사용, `--no-verify` 우회 금지 |
| 문서 및 4개 언어 게이트 | `docs-quality` 또는 `docs-review-queue`가 소스 SHA-256 변경 또는 미검토 번역 탐지 | `docs/docs-manifest.yaml`, `ADR-0005` | `en-US`, `ja-JP`, `ko-KR` 번역 동기화, 5차원 검토 JSON과 매니페스트 갱신 후 `docs-review-queue.mjs --generate` 실행 |

## 다음 단계

- 전체 경계 확인: [Omni-Stack의 실제 Harness](harness-omni-stack-practice.kr.md)
- 사실 문서 신선도와 무효화 구조: [사실 유지와 무효화](harness-fact-maintenance.kr.md)
- 2차 개발 전체 절차 실습: [2차 개발의 작은 작업](harness-secondary-development.kr.md)
