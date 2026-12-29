# 3. Harness + AI 자산과 엔지니어링 팩트 4계층 아키텍처 전체도

앞선 두 편에서는 'Harness 엔지니어링이란 무엇이며, 왜 AI 협업에는 구두 당부가 아닌 자동화 가드레일이 필요한가'를 살펴보았습니다. 이 문서는 **Harness + AI 주제 + 엔지니어링 팩트(WIKI-02)**의 핵심 아키텍처편으로, 저장소 전체의 **공용 AI 규범 자산(`ai/`)**, **스캐폴딩 CLI 게이트 엔진(`tools/omni-cli/`)**, **37편의 권위 엔지니어링 팩트 문서(`docs/*.md`, `docs/design/`, `docs/adr/`)**를 **L4 비즈니스 아키텍처 → L5 애플리케이션 아키텍처 → L6 데이터 및 대장 아키텍처 → L7 기술 아키텍처** 4계층 청사진으로 통합 정리합니다.

---

## 1. L4 비즈니스 아키텍처: 3대 거버넌스 기둥과 37편의 엔지니어링 팩트 지도

Omni-Stack에서 '엔지니어링 규범'은 먼지 쌓인 Word 문서가 아니라, **AI 협업 자산, 코드/문서 자동화 게이트, 단일 진실 공급원(Single Source of Truth)**으로 구성된 폐루프 거버넌스 시스템입니다.

| 거버넌스 기둥 | 저장소 위치 | 해결하는 실제 개발 페인포인트 |
|---|---|---|
| **기둥 1: 공용 AI 엔지니어링 자산** | `ai/`(`skills/`, `prompts/`, `knowledge/`, `adapters/`, `manifest.yaml`) | 개발자마다 Codex / Qoder / Claude / Antigravity를 쓸 때 규칙이 드리프트되고, 프롬프트가 개인 PC에 흩어지며, 파생 프로젝트로 엔지니어링 경험을 가져가지 못하는 문제 해결 |
| **기둥 2: 스캐폴딩 및 프리셋 게이트** | `tools/omni-cli/` + `scaffold/catalog/` + `docs/scripts/` | '코드를 고치고 문서를 안 고침, SQL을 고치고 체크섬 갱신을 잊음, 중국어를 고치고 영/일/한 동기화를 누락함, 프리셋 경량화 시 모듈 의존성을 빠뜨림' 같은 장기적 엔트로피 증가 차단 |
| **기둥 3: 권위 엔지니어링 팩트(37편)** | 이 주제 하위의 '플랫폼 기반 엔지니어링 팩트(17편)' 및 '비즈니스 도메인 엔지니어링 팩트(20편)' | '독자용 튜토리얼(Wiki)'과 '구현·검수를 강제하는 하드 계약(엔지니어링 팩트 + ADR)'을 명확히 분리하며, 충돌 시 엔지니어링 팩트와 소스 코드를 최우선 기준으로 삼음 |

### 이 주제의 4개 문서 그룹 읽기 가이드

1. **Harness 엔지니어링과 AI 협업**(현재 그룹): Harness 입문, 내부 해부, 4계층 아키텍처(본 문서), 업계 사례, Omni-Stack 실전, 팩트 유지보수 및 확장 개발
2. **스캐폴딩과 커스텀 프리셋**: 스캐폴딩 개발 핸드북, 커스텀 프리셋 튜토리얼, 프리셋 업그레이드 및 호환 가이드, 프리셋 유지보수 규범
3. **플랫폼 기반 엔지니어링 팩트(17편)**: 시스템 아키텍처, API 계약, 핵심 흐름, 프론트엔드·백엔드 패턴, Workflow / Scheduling / MQ / Observability 팩트, 소스 인덱스, 저장소 거버넌스 및 핵심 ADR 6편(`ADR-0001` ~ `ADR-0006`)
4. **비즈니스 도메인 엔지니어링 팩트(20편)**: CRM / SRM / 구매 / 자산 / 항공 화물 부킹, 마스터 데이터/재고/재무/영업/제조/프로젝트/인사 7대 ERP 서비스 팩트, 거래처 신용 통제 및 워크스페이스 IA 명세

---

## 2. L5 애플리케이션 아키텍처: 규범 소스 → 어댑터 → 다층 게이트 → 배포 폐루프

```mermaid
flowchart TB
    subgraph Sources["권위 규범 소스 (사람과 통제된 AI 공동 유지보수)"]
        A1["AGENTS.md<br/>루트 실행 제약 및 명령어"]
        A2["ai/ 공용 자산 규범 소스<br/>skills / prompts / knowledge / manifest.yaml"]
        A3["docs/ 엔지니어링 팩트 + Wiki 4개 국어 본문<br/>docs-manifest.yaml + 리뷰 증거"]
        A4["database/ + scripts/sql/seed/<br/>Liquibase 마이그레이션 + seed/manifest.yaml"]
    end

    subgraph Adapters["도구 어댑터 (덮어쓰기 방지 파생)"]
        AD["ai/adapters/bootstrap.mjs<br/>--tool=codex / qoder --apply / --check"]
        Derived[".agents/skills/ 및 .qoder/skills/<br/>네이티브 탐색 진입점 (수동 직접 수정 금지)"]
    end

    subgraph Gates["컨테이너화 자동 품질 게이트 (compose.tools.yaml)"]
        G1["docs npm test (29개 계약 테스트)<br/>사이드바 순서 / usage 레드라인 / 소스 참조 / 아키텍처 팩트"]
        G2["cli docs:preset:check<br/>4개 프리셋 4개 국어 사이드바 및 깨진 링크 검증"]
        G3["cli docs:quality + test:quality-gates<br/>SHA-256 해시 / 5차원 리뷰 증거 / 한자 누출 0 / 미검토 0"]
        G4["VitePress 4개 국어 빌드 + Playwright browser-check<br/>404 0건 / Mermaid 잘림 0건 / 가로 넘침 0건"]
    end

    subgraph Runtime["단일 버전 Docker 배포면"]
        Docker["omni-stack 로컬 Docker 단일 버전 구동<br/>omni-frontend:latest + 18개 마이크로서비스"]
    end

    A2 --> AD --> Derived
    A1 --> G1
    A3 --> G1 --> G2 --> G3 --> G4 --> Docker
    A4 --> G3
```

### AI 어댑터 보안 및 드리프트 방지 메커니즘

- **유일한 규범 소스**: `ai/`가 유일하게 편집 가능한 규범 소스이며, `bootstrap.mjs --apply`를 실행해야 `.agents/skills/` 또는 `.qoder/skills/`가 파생 생성됩니다.
- **덮어쓰기 방지 보호**: 개발자가 파생 디렉터리를 수동 수정한 경우 어댑터가 콘텐츠 다이제스트 불일치를 감지해 덮어쓰기를 거부하고 규범 소스로 역반영하도록 안내합니다.
- **민감 정보 제외 커밋 철칙**: 공용 자산에는 공개 템플릿과 지식만 포함해야 하며, 토큰, Cookie, OAuth 비밀키, 사설 주소, 실행 로그, 개인 대화 메모리를 `ai/`에 커밋하는 것은 엄격히 금지됩니다.

---

## 3. L6 데이터 및 대장 아키텍처: 3권의 암호화 해시 대장(ER)

Harness가 '사람의 기억에 의존하지 않고 기계가 검증할 수 있는 거버넌스'를 실현하는 핵심은 저장소 내부에 유지되는 **SHA-256 지문이 결합된 3권의 선언적 대장**에 있습니다.

```mermaid
erDiagram
    DOCS_MANIFEST ||--o{ REVIEW_EVIDENCE_JSON : "verifies_sha256"
    DOCS_MANIFEST ||--|| I18N_REVIEW_QUEUE : "generates_0_pending"
    SEED_MANIFEST ||--o{ SQL_SEED_FILE : "hashes_and_asserts"
    AI_MANIFEST ||--o{ SKILL_ADAPTER_ENTRY : "bootstraps_and_checks"
    ADR_AUTHORIZATION ||--o{ REVIEW_EVIDENCE_JSON : "authorizes_ai_review"

    DOCS_MANIFEST {
        string id PK
        string wiki_section "WIKI-01..WIKI-17"
        string article_kind "usage or omitted"
        string source_sha256 "LF-normalized SHA-256"
        string reviewed_source_sha256 "must match source_sha256"
        string translation_sha256 "per locale en/ja/ko"
        string review_evidence_sha256 "binds 5-dim JSON"
    }
    REVIEW_EVIDENCE_JSON {
        string document_id FK
        string review_type "HUMAN_REVIEW or AI_REVIEW"
        string authorization_sha256 "ADR-0005 SHA-256"
        object checks "5 mandatory dimensions"
    }
    SEED_MANIFEST {
        string file_path PK
        string sha256 "must match scripts/sql/seed/*.sql"
        array assertions "post-migration row checks"
    }
    AI_MANIFEST {
        string asset_id PK
        string version
        string license "e.g. MIT"
        array tools "codex / qoder"
    }
```

### 3권의 대장이 차단하는 대표 인적 누락

| 대장 파일 | 감시 범위 | 차단하는 전형적 인적 실수 |
|---|---|---|
| `docs/docs-manifest.yaml` + `docs/reference/reviews/*.json` | 4개 국어 Wiki, 엔지니어링 팩트, 스크린샷 매니페스트 메타데이터 및 UI 카피 전체 | 원문만 고치고 3개 번역본 동기화 누락, 번역문에 원문 문자 잔류, 5차원 리뷰를 우회한 상태 조작, 깨진 링크 또는 미배포 초안 링크 포함 |
| `database/seed/manifest.yaml` | `scripts/sql/seed/*.sql`의 권한/역할/비즈니스 시드 전체 | 권한 SQL 수정 후 SHA-256 갱신 누락, 마이그레이션 후 데이터 존재성 어설션 누락 |
| `ai/manifest.yaml` | 모든 Skill, Prompt, Knowledge, 도구 어댑터 | 규범 소스 갱신 후 파생 진입점 미동기화, 라이선스 출처가 미선언된 외부 자산 유입 |

---

## 4. L7 기술 아키텍처: 인가된 AI 리뷰 메커니즘과 컨테이너화 검증 규율

### 4.1 `HUMAN_REVIEW`와 통제된 `AI_REVIEW` 구분(ADR-0005)

4개 국어 Wiki의 빠른 진화 속도와 추적 가능한 품질을 동시에 확보하기 위해 저장소는 [ADR-0005](../adr/0005-authorized-antigravity-translation-review.md)를 통해 다음 기준을 명확히 규정합니다.
- 사람이 직접 검수한 경우 `HUMAN_REVIEW`를 기록합니다.
- 저장소 소유자가 공식 인가한 AI 리뷰는 `AI_REVIEW`를 기록하되, **반드시 인가 ADR의 SHA-256, 원문과 3개 언어 번역본의 LF 정규화 SHA-256, 그리고 5개 차원의 구조화된 점검 결론**(범위 및 의미, 기술 리터럴, 보안 및 실패 의미론, 언어 및 용어, 이미지 및 링크)을 바인딩해야 하며 증거 없는 일괄 통과 표기는 절대 허용되지 않습니다.

### 4.2 컨테이너화 및 단일 버전 실행 필수 규율

1. **도구와 실행의 전면 컨테이너화**: 백엔드 `./mvnw clean install`, 프론트엔드 `npm run build/lint`, 문서 `npm test / build`, CLI 품질 게이트, Playwright 브라우저 점검을 모두 `compose.tools.yaml` 또는 Playwright 공식 컨테이너에서 실행해 '내 PC의 Node/JDK 버전 차이'로 인한 드리프트를 원천 제거합니다.
2. **호스트 앱 프로세스 제로 + Docker 단일 버전 통제**: 호스트에서 Spring Boot나 Vite 프로세스를 직접 실행하는 것을 엄금합니다. 비즈니스나 Wiki 변경이 완료될 때마다 로컬 `omni-stack` Docker에서 대상 이미지를 다시 빌드해 컨테이너를 제자리 교체하고 `docker image prune -f`를 실행하여, 이미지 ID와 실행 컨테이너가 100% 일치하고 댕글링 이미지가 `0`이 되도록 유지합니다.
3. **증거 우선 검수(Evidence-First)**: 모든 '완료' 선언에는 해당 회차에서 재현 가능한 명령 종료 코드, 통과 테스트 수, 단일 버전 이미지 해시 또는 브라우저 점검 JSON 증거를 반드시 첨부해야 하며, 과거 스크린샷이나 이전 로그는 이번 변경의 통과 근거로 인정하지 않습니다.

---

## 함께 읽기

- [Harness 엔지니어링이란 무엇이며 왜 필요한가](./harness-what-and-why.kr.md)
- [Harness 내부 해부](./harness-anatomy.kr.md)
- [Omni-Stack에서의 Harness 실전](./harness-omni-stack-practice.kr.md)
- [엔지니어링 팩트 유지보수 가이드](./harness-fact-maintenance.kr.md)
- [Harness 기반 확장 개발](./harness-secondary-development.kr.md)
- [저장소 거버넌스 가이드](../repository-governance.md)
