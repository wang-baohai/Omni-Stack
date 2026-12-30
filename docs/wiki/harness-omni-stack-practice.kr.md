# Omni-Stack의 실제 Harness

이 글은 저장소에서 가리키고 실행할 수 있는 것만 다룹니다. 능력의 청사진이 아니며 업계 개념을 이 프로젝트의 구현으로 쓰지도 않습니다. 판단은 단순합니다. 모든 서술은 파일이나 실제 검사로 이어져야 합니다.

## 문맥: 사실 문서와 진입점

Omni-Stack은 현재 동작을 대화가 아니라 저장소에 씁니다.

- 루트 [AGENTS.md](../../AGENTS.md)는 전역 아키텍처와 실행 경계를 간결하게 유지하며, `omni-backend/`, `omni-frontend/`, `database/`, `tools/omni-cli/` 및 핵심 서비스 하위에 계층형 `AGENTS.md`를 두어 필요 시 로컬 문맥을 로드합니다.
- [아키텍처와 엔지니어링 사실](../architecture.kr.md), [API 계약](../api-contract.kr.md), 각 모듈 문서가 유지보수자의 현재 기준이며, 가드레일과 에이전트 도구 설계 결정은 `docs/adr/0007-ai-harness-guardrails-and-agent-tooling.md`에 기록되어 있습니다.
- [소스 진입점 색인](../reference/source-map.kr.md)이 클래스와 메서드 위치를 알려 주어 디렉터리 맹검색을 줄입니다.
- [문서 매니페스트](../docs-manifest.yaml)가 각 문서의 소스, 번역, 검토 증거, 상태를 기록합니다.

이들은 "지금 무엇인가"에 답하며 "한때 무엇이었나"가 아닙니다. 과거 수용 기록은 현재 단계의 검증을 대체할 수 없습니다.

## 도구: 실행할 수 있는 행위

| 행위 | 진입점 | 결과 |
|---|---|---|
| 백엔드 빌드와 정적 가드레일 | omni-backend/mvnw(컨테이너 내 JDK 25, Checkstyle 14.6 + ArchUnit 1.5 + SpotBugs 4.10 + JaCoCo 0.8.16) | 컴파일, 테스트, 아키텍처/코드/보안 정적 검사 |
| 프런트엔드와 경고 제로 검사 | omni-frontend의 npm run build, npm run lint(--max-warnings 0), npm run test:unit | 타입, 빌드, 경고 제로 ESLint, 단위 테스트 |
| 서비스와 다중 도메인 CRUD 생성 | tools/omni-cli(통일 --json 계약 출력 지원) | 새 모듈 골격, 전 업무 도메인 CRUD 또는 축소 프로젝트 |
| 증분 검증과 Git 훅 | omni verify --changed, omni hooks install, .githooks/ | 변경 도메인별 최소 검증 라우팅, 커밋 전 비밀/규칙 차단 |
| 계약 내보내기와 타입 생성 | omni contract export/gen-types/check/diff, contracts/openapi/ | 17개 Servlet 서비스 1,205개 엔드포인트 OpenAPI 3.0 기준선 및 프런트엔드 타입 동기화 |
| 프리셋 구조 검증 | CLI 프리셋 생성과 구조 단언 | 모듈, Compose, 게이트웨이, 시드 일치 |
| 문서와 사실 드리프트 검사 | tools/omni-cli의 docs 스크립트와 fact-drift-check.mjs | 링크, README, 국제화, 민감 정보, 스크린샷 및 문서-코드-모니터링 불일치 |
| 로컬 MCP와 평가 기준선 | tools/omni-mcp(stdio JSON-RPC 2.0)와 tools/omni-eval | 에이전트용 읽기 전용 도구 7종 제공 및 결정론적 작업 8건 pass@1 회귀 평가 |
| 사이트 빌드 | docs의 npm test, npm run build | 문서 테스트와 VitePress 빌드 |

자동화가 많다고 좋은 것은 아닙니다. 문서 사이트 빌드 성공은 페이지 생성만 뜻하며 번역 검토 완료를 뜻하지 않습니다. 종료 코드와 그것이 덮는 범위는 따로 기록해야 합니다.

아래 그림은 저장소가 compose.tools.yaml을 통해 통합 캡슐화한 문서 및 CLI 품질 게이트 진입점을 보여줍니다.

![compose.tools.yaml에 선언된 자동 품질 게이트 파이프라인](../images/ko-KR/evidence-harness-quality-gates.png)

## 제약: 저장소에 적힌 하드 규칙

다음은 AGENTS.md와 사실 문서에서 온 현재 제약이며 제안이 아닙니다.

- 컨트롤러는 `R<T>`를 반환하고 페이지네이션은 `R<PageResult<T>>`를 반환합니다.
- @Autowired 필드 주입을 쓰지 않고 서비스는 인터페이스와 구현으로 나눕니다.
- 쓰기 작업은 resource:action 권한 코드를 선언하고 권한 시드와 프런트엔드 지시자를 동기화합니다.
- Gateway 5.x는 spring.cloud.gateway.server.webflux 접두사를 씁니다.
- WebFlux 서비스는 리액티브 Redis 모듈에만 의존합니다.
- 데이터 권한 인터셉터는 페이지네이션보다 먼저 등록하고 DataScopeContext는 finally에서 지웁니다.
- 4개 언어, 테넌트, 권한, 모듈 경계는 각 모듈 문서를 따릅니다.

제약은 검사될 때만 의미가 있습니다. 저장소는 `omni-common-archunit`(전체 18개 마이크로서비스 장착), Checkstyle 14.6, SpotBugs 4.10, 경고 제로 프런트엔드 ESLint 기준선, OpenAPI 계약 검사, 매니페스트 검증을 통해 제약을 컴파일·테스트 단계의 하드 게이트로 연결합니다.

예를 들어 백엔드 부모 POM은 전체 하위 모듈(현재 30개 하위 모듈, 공용 가드레일 `omni-common-archunit` 포함)의 의존 계층과 컴파일 순서를 고정하며, 아래 그림은 이전 29개 모듈 기준선의 계층 스냅샷입니다.

![부모 POM 내 29개 백엔드 모듈과 공용 의존 계층 구조](../images/ko-KR/evidence-backend-pom-modules.png)

## 검증: 단일 지점이 아닌 계층

현재 저장소에는 최소한 다음 계층이 있습니다.

1. 단위·아키텍처·정적 분석: 백엔드 ArchUnit/Checkstyle/SpotBugs/JaCoCo 게이트, 프런트엔드 단위 및 내비게이션 테스트, 프리셋 잔여와 매트릭스 단언.
2. 빌드와 계약: Maven reactor, 프런트엔드 vue-tsc + Vite, OpenAPI 3.0 계약 스냅샷 및 생성 프런트엔드 타입 드리프트 검사, 문서 사이트 빌드.
3. 문서와 사실 진실성: docs/scripts/source-excerpts.test.mjs가 원리 페이지의 로컬 발췌를 실제 파일과 비교하고, fact-drift-check.mjs가 Prometheus 스크랩 대상·문서 서비스 수·포트 표·모듈 카탈로그를 자동 대조합니다. 상류 발췌는 버전 출처 표시를 검사하지만 상류 원문 대조를 증명하지는 않습니다.
4. 내용 품질과 보안: 링크, README 책임, 국제화, 비밀 스캔(`.githooks/pre-commit` 및 PR 필수 `security-and-hygiene` 작업 포함), 스크린샷 범위를 docs-quality.mjs와 CLI 게이트가 스코프별로 검사합니다.
5. 에이전트 회귀 평가와 납품: tools/omni-eval이 결정론적 golden/workspace 작업 8건과 부정 트랩을 검증하며, 로컬 Docker의 서비스 상태·단일 버전 이미지 교체·실제 로그인·화면 조작은 별도 증빙합니다.

각 계층은 자기 범위만 증명합니다. 단위 테스트 통과는 실제 로그인 가능성을, 사이트 빌드는 번역 검토를, 올바른 생성 구조는 생성물의 독립 기동을 증명하지 않습니다.

## 피드백과 체크포인트: 무효화를 보이게 하기

네 가지 장치가 변화를 보이는 상태로 만듭니다.

- 사실 드리프트 감지: fact-drift-check.mjs가 품질 게이트 실행마다 모듈 카탈로그, Prometheus 설정, 문서 서술을 대조해 불일치 시 실패시킵니다.
- 소스 다이제스트 갱신: refresh-source-digests.mjs가 중국어 사실 소스의 SHA-256 차이를 감지해 영향을 받는 번역을 present-unverified로 되돌리고 오래된 검토 다이제스트를 삭제합니다. 오래된 서명이 유효한 척 계속할 수 없습니다.
- 문서 매니페스트: docs/docs-manifest.yaml이 번역 상태, 검토 증거, 공개 정책을 기록하고 docs-review-queue.mjs가 검토 대기를 만듭니다.
- 소스와 계약 검사: 글의 Java/TypeScript 발췌는 source-excerpts.test.mjs로, REST 엔드포인트와 생성 타입은 omni contract check로 검증해 "문서나 타입은 남고 코드는 움직였다"를 막습니다.

이 장치들은 읽을 수 있는 대상만 덮습니다. 실제 화면 스크린샷, 외부 인가 흐름, 실행 시 동작은 별도 증거가 필요합니다. 증거가 없으면 문서 상태로 대체하지 말고 미완료 목록에 기록합니다.

## AI 자산: 규범 소스와 파생 진입점

[ai/README.md](../../ai/README.kr.md)는 ai/가 규범 소스이며 루트 AGENTS.md, 디렉터리별 AGENTS.md 및 엔지니어링 사실이 제약을 정의한다고 설명합니다. ai/skills(수직 개발 스킬 6종 포함), ai/prompts, ai/knowledge, ai/mcp, ai/adapters가 각각 스킬, 프롬프트 템플릿, 출처가 있는 프로젝트 경험, 로컬 MCP 템플릿, 도구 발견 진입점을 담당합니다. bootstrap 어댑터는 Codex, Qoder, Claude Code, Cursor, GitHub Copilot으로 파생하며 SHA-256으로 사용자 수정을 보호해 차이가 있으면 덮어쓰기를 거부합니다.

따라서 AI 자산도 Harness의 일부입니다. 출처, 버전, 라이선스, 무효화 조건을 가지며 흩어진 프롬프트가 아닙니다. 저장소는 개인 계정, 토큰, 기억을 포함하지 않고 자동 웹 연구 플랫폼도 제공하지 않습니다.

## 아직 구현하지 않은 것

- 상주하는 자율 에이전트 런타임이 없고, 모델이 자동으로 커밋, 공개, 프로덕션 조작을 하는 경로도 없습니다.
- 외부 자료를 자동 수집하는 연구 플랫폼이 없습니다. 외부 소스는 사람이 열고 날짜를 기록하고 지지 범위를 판단해야 합니다.
- "빌드 성공"을 "기능 검증 완료"로 동일시하는 장치가 없습니다. 둘은 따로 기록합니다.
- 모든 페이지의 스크린샷이나 실제 외부 인가 증거는 없습니다. 부족분은 미완료 목록에 남습니다.

경계를 적는 것이 Harness를 유지보수 가능하게 합니다. 다음은 [엔지니어링 가드레일과 Agent 도구 체인 실전](harness-guardrails-and-tooling.kr.md)에서 5분 온보딩과 차단 해결표를 확인하거나, [사실 유지와 무효화](harness-fact-maintenance.kr.md) 및 [2차 개발의 작은 작업](harness-secondary-development.kr.md)으로 이어가세요.
