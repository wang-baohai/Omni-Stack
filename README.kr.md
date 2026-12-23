# Omni-Stack

Spring Boot 4 + Vue 3 기반의 엔터프라이즈 마이크로서비스 스캐폴드이자 풀스택 ERP 플랫폼입니다. 멀티테넌트 분리, RBAC 및 데이터 범위 제어, 클라우드 콘솔 워크스페이스, 통합 업무 도메인, 모듈형 프리셋 생성 기능을 제공합니다. 소스 코드, 기술적 사실, 4개 언어 그림 Wiki, AI 협업 규칙을 하나의 저장소에서 관리합니다.

[简体中文](README.md) · [English](README.en.md) · [日本語](README.jp.md)

## 핵심 기능과 특징

- **공개 Wiki와 클라우드 콘솔 워크스페이스**: 로그인 없이 4개 언어 Wiki를 열람할 수 있으며, 개인 워크스페이스는 4개 뷰 정보 아키텍처(액션 중심 개요, 도메인별 앱 디렉터리와 전역 서랍, 지연 마운트 결재 및 개인 작업), 업무 시그널 카드 최대 4개 거버넌스, 운영 대시보드와의 분리를 제공합니다.
- **멀티테넌시와 보안 기반**: 테넌트 격리, 기능 권한, 행 수준 데이터 범위. CAPTCHA 로그인, OAuth2/PKCE, 디바이스 코드 인가, GitHub/Gitee 소셜 로그인, 셀프 회원가입, 보안 감사 로그, 3계층 XSS 방어를 지원합니다.
<!-- omni:modules:workflow -->
- **독립 워크플로 엔진**: Flowable 8.0.0 기반 `omni-workflow`로 BPMN 시각 모델링, 이중 버전 게시, 동적 후보자 해석, 승인 및 다중 합의(결재)를 처리합니다.
<!-- omni:modules:end -->
<!-- omni:modules:xxl-job -->
- **이중 트랙 분산 스케줄링**: XXL-JOB 3.3.1로 시스템 유지보수 작업과 개인 셀프 작업을 통합 관리합니다.
<!-- omni:modules:end -->
<!-- omni:modules:crm -->
- **CRM 영업 파이프라인**: 리드, 고객, 담당자, 영업 기회 진행, 수주 전환 및 후속 활동을 포괄합니다.
<!-- omni:modules:end -->
<!-- omni:modules:srm,procurement,asset -->
- **SRM → 조달 → 자산 협업**: 공급업체 입점과 독립 포털, 평가·리스크 관리, 구매 요청 결재, RFQ 견적 비교, 발주·입고부터 고정자산 대장, 불출·이관·처분까지 일관되게 연결합니다.
<!-- omni:modules:end -->
<!-- omni:modules:master,inventory,finance,sales,manufacturing,project,hr -->
- **풀스택 7대 ERP 핵심 도메인과 업무-재무 통합**: `omni-master`(Hub-and-Spoke 마스터 데이터 권위 센터)가 **영업(Sales), 재고(Inventory), 제조(Manufacturing), 재무회계(Finance), 프로젝트(Project), 인사(HR)**를 연결합니다. 분산 XA 잠금 없이 ‘동기 가드레일 + Outbox 비동기 멱등 수렴’으로 O2C·P2P·M2I·R2R 폐루프(이동가중평균 평가, 전표 자동 전기, 3자 대조, 기말 마감)를 구현합니다.
<!-- omni:modules:end -->
- **신뢰성과 관측 가능성**: Transactional Outbox, RocketMQ 멱등 소비 및 데드레터 복구. 선택형 Prometheus, Grafana, Tempo, Loki, Alloy, Alertmanager 관측 스택을 제공합니다.
- **모듈형 스캐폴드와 AI Harness**: `tools/omni-cli`가 6종 프리셋으로 독립 프로젝트를 생성하고 서비스·CRUD를 스캐폴딩합니다. `AGENTS.md`, `docs/`, `ai/`에 간결한 기술적 사실, 공유 AI 스킬, 컨테이너 검증 절차를 집약합니다.

> **기술 기반**: Spring Boot 4.0.6 · JDK 25 · Spring Cloud 2025.1.1 · Spring Cloud Alibaba 2025.1.0.0 · Nacos 3.1.1 · MyBatis-Plus 3.5.16 · RocketMQ 5.3.2 · Flowable 8.0.0 · XXL-JOB 3.3.1 · Vue 3 · TypeScript · Vite 8 · Element Plus.

## 빠른 시작 (Docker)

로컬 애플리케이션, 미들웨어, 문서 사이트는 모두 Docker 내부에서 실행합니다(표준 프로젝트명 `omni-stack`, 기본 포트 고정):

```bash
# 1. 로컬 환경 변수 준비 (docs/docker-deployment.kr.md에 따라 비밀 키와 Nacos 비밀번호 입력)
cp .env.example .env

# 2. 경량 코어 플랫폼 기동 (인증, 베이스, 게이트웨이, 프런트엔드만 포함)
docker compose --profile core up -d

# 또는 저장소 전체 스택 기동 (워크플로, CRM, 공급망·자산 및 7대 ERP 서비스 전체 포함, Docker 메모리 16 GiB 이상 권장)
docker compose --profile full up -d
```

- **메인 진입점**: `http://localhost:3000` (로그인 없이 4개 언어 Wiki 열람 가능, 로그인 후 개인 워크스페이스로 이동).
- **독립 문서 사이트**: `docker compose -f compose.docs.yaml up -d` 실행 후 `http://localhost:4173` 접속.
- 상세 배포 파라미터, 헬스 체크 및 프리셋 선택 기준은 [Docker 배포 가이드](docs/docker-deployment.kr.md)와 [프리셋 개요](docs/wiki/presets-overview.kr.md)를 참고하세요.

## 프로젝트 구조

| 경로 | 역할과 진입점 |
|---|---|
| `omni-backend/` | Maven 멀티 모듈 백엔드. `omni-backend/pom.xml`이 전체 마이크로서비스와 10개의 `omni-common-*` 공통 라이브러리를 집계합니다. |
| `omni-frontend/` | 공개 Wiki 포털, 클라우드 콘솔 워크스페이스, 공급업체 포털, 업무 관리 화면을 제공하는 Vue 3 + TypeScript 앱. |
| `database/` · `scripts/sql/seed/` | Liquibase 마이그레이션은 `database/changelog/`, 공식 시드와 검증 규칙은 `database/seed/manifest.yaml`에 등록합니다. |
| `scaffold/` · `tools/omni-cli/` | `scaffold/catalog/modules.yaml`이 모듈 의존성을, `scaffold/presets/`가 6종 프리셋을 정의하며 CLI가 독립 프로젝트·서비스·CRUD를 생성합니다. |
| `docker/` · `compose*.yaml` | Dockerfile은 `docker/`에 위치합니다. `compose.yaml`은 `infra` / `apps` / `observability`를 조합하고, `compose.docs.yaml`은 문서 사이트, `compose.tools.yaml`은 빌드·검증 도구를 제공합니다. |
| `observability/` | 선택형 메트릭, 트레이싱, 로그 수집, 대시보드 및 알림 규칙 설정. |
| `docs/` | 기술 참조 문서, 설계 명세, 4개 언어 VitePress Wiki, [소스 코드 색인](docs/reference/source-map.kr.md). |
| `AGENTS.md` · `ai/` | 프로젝트 실행 규칙과 공유 AI 자산 원본(스킬·프롬프트·지식·어댑터, 자세한 내용은 [AI 도구 안내서](ai/README.kr.md)). |
| `.github/workflows/` | GitHub Actions 품질 게이트 `quality.yml`(백엔드, 프런트엔드, CLI 계약, 문서 품질, 사이트 빌드를 컨테이너에서 실행). 워크플로 파일의 존재는 GitHub에서 실행되었거나 통과했음을 의미하지 않습니다. |

### 백엔드 서비스와 모듈

- **플랫폼 기반**: `omni-gateway`(통합 진입·라우팅), `omni-auth`(인증·인가·보안 감사), `omni-base`(사전·작업·로그·워크스페이스 집계), `omni-db-migrator`(통합 마이그레이션·시드 초기화) 및 10개의 `omni-common-*` 공통 라이브러리.
<!-- omni:modules:workflow -->
- **워크플로 엔진**: `omni-workflow`(BPMN 모델링, 게시, 후보자 해석, 승인 및 합의).
<!-- omni:modules:end -->
<!-- omni:modules:crm -->
- **고객 및 영업 파이프라인**: `omni-crm`(리드, 고객, 담당자, 영업 기회 및 후속 활동).
<!-- omni:modules:end -->
<!-- omni:modules:srm,procurement,asset -->
- **공급망 및 자산**: `omni-srm`(공급업체 및 독립 포털), `omni-procurement`(구매 전 과정), `omni-asset`(고정자산 대장 및 처분).
<!-- omni:modules:end -->
<!-- omni:modules:master,inventory,finance,sales,manufacturing,project,hr -->
- **풀스택 ERP 핵심 도메인**: `omni-master`(마스터 데이터 허브), `omni-sales`(견적·수주·출고), `omni-inventory`(다중 창고 로케이션 및 이동가중평균 평가), `omni-manufacturing`(BOM/MRP 및 작업지시 원가), `omni-finance`(총계정원장 전표, 3자 대조, 자금·세무 및 월마감), `omni-project`(프로젝트·공수·손익 정산), `omni-hr`(인사 대장, 근태 및 급여 연계).
<!-- omni:modules:end -->

### 프리셋 구성과 전체 Wiki

> `core`(최소 코어 플랫폼) · `workflow`(코어 + 결재) · `crm`(코어 + 영업 파이프라인) · `supply-chain`(코어 + 결재 + 마스터/SRM/조달/자산) · `full`(코어 + 워크플로 + CRM + 공급망·자산·마스터) · `erp-full`(7대 ERP 핵심 도메인 전체 풀스택 조합, `tools/omni-cli`로 독립 프로젝트 생성 지원).

<!-- omni:preset-table:start -->
`core` · `crm` · `erp-full` · `full` · `supply-chain` · `workflow`

[전체 Wiki: 소개, 그림 사용법, 기동, 개발](docs/wiki/index.kr.md)
<!-- omni:preset-table:end -->

[Apache License 2.0](LICENSE) · © Wang Baohai
