# Omni-Stack

Omni-Stack은 Spring Boot 4.0.6, JDK 25, Vue 3 기반으로 구축된 엔터프라이즈 마이크로서비스 스캐폴드이자 풀스택 업무 플랫폼입니다. 백엔드 서비스, 프런트엔드 콘솔, 데이터베이스 마이그레이션, 모듈형 재단 도구, 4개 언어 Wiki 문서를 하나의 저장소에서 통합 관리하므로, 전체 업무 스택을 바로 기동해 체험하거나 프리셋에 따라 독립 납품 가능한 프로젝트로 재단할 수 있습니다.

[简体中文](README.md) · [English](README.en.md) · [日本語](README.jp.md) · [전체 Wiki 문서 홈으로 이동](docs/wiki/index.kr.md)

## 플랫폼 개요와 핵심 역량

로컬 홈 화면을 열면 로그인 없이 4개 언어 프로젝트 문서를 바로 열람할 수 있습니다. 로그인 후에는 클라우드 콘솔 워크스페이스로 진입하며, 개요·앱 디렉터리·내 결재·개인 작업의 4가지 관점으로 일상 업무를 구성하고 업무 작업대와 시스템 운영 대시보드를 명확히 분리합니다.

![로그인 없이 열람하는 공식 4개 언어 문서 포털 실화면](docs/images/ko-KR/platform-site-home.png)

![클라우드 콘솔 개인 워크스페이스 실화면](docs/images/ko-KR/platform-workspace.png)

플랫폼 기반 계층은 멀티테넌트 데이터 격리, 역할 기반 메뉴 권한, 행 수준 데이터 범위 제어를 기본 내장하고 있습니다. CAPTCHA 로그인, OAuth2 및 PKCE 단일 로그인, 디바이스 코드 인가, 외부 소셜 로그인, 셀프 회원가입, 보안 감사, 3계층 XSS 방어를 지원합니다.

<!-- omni:modules:workflow -->
결재 워크플로는 독립 배포되는 omni-workflow 서비스가 담당하며, Flowable 8.0.0 기반으로 시각적 BPMN 모델링, 이중 버전 게시, 동적 후보자 해석, 다중 합의 기능을 제공합니다.
<!-- omni:modules:end -->

<!-- omni:modules:xxl-job -->
분산 스케줄링은 XXL-JOB 3.3.1 기반으로 시스템 유지보수 작업과 개인 셀프 작업의 이중 트랙을 구성하여, 백그라운드 배치 운영과 현업 담당자의 워크스페이스 자체 스케줄 관리를 모두 지원합니다.
<!-- omni:modules:end -->

<!-- omni:modules:crm -->
고객 관계 관리(CRM)는 리드 추적, 고객 및 담당자 관리, 영업 기회 단계 추진, 수주 전환을 포괄하며, 하류 영업 및 항공 화물 부킹에 고객 신용 등급과 마스터 데이터 소스를 제공합니다.
<!-- omni:modules:end -->

<!-- omni:modules:srm,procurement,asset -->
공급망 및 자산 협업은 공급업체 입점 심사, 독립 공급업체 포털, 성과 평가, 구매 요청 승인, 견적 비교, 구매 입고부터 고정자산 카드 생성, 불출·이관·처분까지의 전 과정을 연결합니다.
<!-- omni:modules:end -->

<!-- omni:modules:master,inventory,finance,sales,manufacturing,project,hr -->
풀스택 ERP 업무는 omni-master 마스터 데이터 허브를 중심으로 영업 이행, 다중 창고·로케이션 및 이동가중평균 평가, BOM/MRP 제조 실행, 재무 총계정원장 자동 전기와 3자 대조, 프로젝트 공수·수익성 정산, 인사 및 3단계 급여 인계를 연결합니다. 서비스 간 협업은 동기 가드레일과 Outbox 비동기 멱등 수렴 패턴을 사용해 크로스 DB 분산 잠금으로 인한 결합 위험을 피합니다.
<!-- omni:modules:end -->

항공 화물 부킹 도메인은 운항 적재량(omni-flight, 포트 8115), 상품 및 운임(omni-pricing, 포트 8116), 스페이스 부킹(omni-booking, 포트 8117) 3개 마이크로서비스로 구성되며, 외부 포워더용 독립 대리점 포털을 함께 제공합니다. 14일 동적 스케줄링과 스페이스 풀 초기화, 12단계 부킹 검증 및 구간 요율 실시간 시산, 5패널 톤수 통제 승인 보드와 무번호 배정·분할, 4전략 혼합 변경, CBA 탑재 계획 및 IATA FBL/4 전문 내보내기, 터미널 오프로드 보완과 익일 수익 이월까지 전 구간을 다룹니다. 상세 조작 절차는 [항공 화물 부킹 튜토리얼](docs/wiki/usage-cargo.kr.md), 내부 엔진과 테이블 설계는 [항공 화물 엔지니어링 사실](docs/cargo-booking.kr.md)을 참고하세요.

![항공 화물 5패널 스페이스 승인 작업대 실화면](docs/images/ko-KR/booking-approve-board.png)

비동기 통신과 운영 관측은 Transactional Outbox, RocketMQ 멱등 소비, 데드레터 복구로 메시지 유실을 방지하며, 필요 시 Prometheus, Grafana, Tempo, Loki, Alloy, Alertmanager로 구성된 완전한 관측 스택을 활성화할 수 있습니다. 스캐폴드 재단과 코드 생성은 tools/omni-cli가 담당하며, 6종 프리셋에 따라 독립 납품 프로젝트를 출력합니다.

기술 기준선: Spring Boot 4.0.6, JDK 25, Spring Cloud 2025.1.1, Spring Cloud Alibaba 2025.1.0.0, Nacos 3.1.1, MyBatis-Plus 3.5.16, RocketMQ 5.3.2, Flowable 8.0.0, XXL-JOB 3.3.1, Vue 3, TypeScript, Vite 8, Element Plus.

## 빠른 시작 (Docker)

로컬 개발, 애플리케이션 실행, 문서 사이트는 모두 Docker 컨테이너에서 수행하며, 프로젝트명은 omni-stack으로 고정하고 기본 포트도 고정 유지합니다.

```bash
# 1. 로컬 환경 변수 준비 (docs/docker-deployment.kr.md에 따라 비밀 키와 Nacos 비밀번호 입력)
cp .env.example .env

# 2. 기본 코어 플랫폼 기동 (인증, 베이스 플랫폼, 게이트웨이, 프런트엔드만 포함)
docker compose --profile core up -d

# 또는 전체 업무 스택 기동 (워크플로, CRM, 공급망·자산, ERP, 항공 화물 서비스 포함, Docker 메모리 16 GiB 이상 권장)
docker compose --profile full up -d
```

전체 스택이 기동되면 25개의 기반 미들웨어 및 마이크로서비스 컨테이너가 로컬 Docker에서 정상 동작하는 상태를 아래와 같이 확인할 수 있습니다.

![로컬 Docker 전체 스택 컨테이너 정상 가동 실증](docs/images/ko-KR/evidence-docker-compose-ps.png)

- 콘솔 및 내장 문서 진입점: `http://localhost:3000` (로그인 없이 4개 언어 문서를 열람할 수 있으며, 로그인 후 워크스페이스로 진입합니다).
- 독립 정적 문서 사이트: docker compose -f compose.docs.yaml up -d 실행 후 `http://localhost:4173` 접속.
- 상세 환경 변수, 헬스 체크, 프리셋 비교는 [Docker 배포 가이드](docs/docker-deployment.kr.md)와 [프리셋 개요 및 선택 기준](docs/wiki/presets-overview.kr.md)을 참고하세요.

## 프로젝트 디렉터리 구조

| 디렉터리 | 역할 설명 |
|---|---|
| omni-backend/ | 18개 업무 마이크로서비스, 통합 마이그레이터, 10개 공통 라이브러리를 포함하는 Maven 멀티 모듈 백엔드 프로젝트. |
| omni-frontend/ | 공식 문서 포털, 클라우드 콘솔 워크스페이스, 공급업체 포털, 대리점 포털을 제공하는 Vue 3 + TypeScript 단일 앱. |
| database/ 및 scripts/sql/seed/ | Liquibase 증분 데이터베이스 마이그레이션 스크립트, 공식 시드 데이터 및 무결성 검증 단언. |
| scaffold/ 및 tools/omni-cli/ | 모듈 의존성 카탈로그, 6종 프리셋 정의 및 프로젝트 재단·코드 생성 CLI 도구. |
| docker/ 및 compose*.yaml | 애플리케이션, 빌드 도구, 문서 사이트용 컨테이너 이미지 정의 및 로컬 오케스트레이션 파일. |
| observability/ | 선택형 메트릭 수집, 분산 트레이싱, 로그 집계 및 알림 규칙 설정. |
| docs/ | 엔지니어링 사실 문서, 설계 기준선, 4개 언어 VitePress Wiki 및 [소스 코드 진입 색인](docs/reference/source-map.kr.md). |
| AGENTS.md 및 ai/ | 프로젝트 협업 규범과 공유 AI 스킬·프롬프트·도구 어댑터, 자세한 내용은 [AI 도구 안내서](ai/README.kr.md) 참고. |
| .github/workflows/ | 백엔드, 프런트엔드, 스캐폴드, 문서 사이트를 컨테이너 방식으로 검증하는 CI 품질 게이트 정의. |

### 백엔드 마이크로서비스 구성

- 플랫폼 기반: omni-gateway는 통합 라우팅과 보안 경계를, omni-auth는 인증·인가·감사를, omni-base는 사전·스케줄링·로그·워크스페이스 집계를, omni-db-migrator는 통합 마이그레이션과 초기화를 담당하며 10개 공통 라이브러리가 지원합니다.
<!-- omni:modules:workflow -->
- 워크플로 엔진: omni-workflow는 시각적 BPMN 모델링, 이중 버전 게시, 동적 후보자 해석, 다중 합의를 제공합니다.
<!-- omni:modules:end -->
<!-- omni:modules:crm -->
- 고객 및 영업 파이프라인: omni-crm은 리드, 고객, 담당자, 영업 기회, 후속 활동을 관리합니다.
<!-- omni:modules:end -->
<!-- omni:modules:srm,procurement,asset -->
- 공급망 및 자산: omni-srm은 공급업체 관리와 공급업체 포털을, omni-procurement는 구매 전 과정을, omni-asset은 고정자산 대장과 처분을 담당합니다.
<!-- omni:modules:end -->
<!-- omni:modules:master,inventory,finance,sales,manufacturing,project,hr -->
- 풀스택 ERP 핵심 도메인: omni-master 마스터 데이터 허브를 축으로 omni-sales, omni-inventory, omni-manufacturing, omni-finance, omni-project, omni-hr 6개 업무 서비스가 협업합니다.
<!-- omni:modules:end -->
- 항공 화물 부킹 도메인: omni-flight(포트 8115, 공항·노선·동적 스케줄링), omni-pricing(포트 8116, 상품 정책·구간 요율·운송장 번호 대역), omni-booking(포트 8117, 스페이스 풀·부킹 검증·승인 분할·변경·CBA 전문·오프로드 보완·대리점 포털) 3개 서비스가 협업합니다.

### 프리셋 조합과 전체 문서

저장소는 6종 프리셋을 제공합니다. core는 핵심 기반만 유지하며, workflow는 결재 워크플로를, crm은 영업 파이프라인을, supply-chain은 마스터 데이터와 공급망·자산을, full은 플랫폼의 주요 협업 도메인을, erp-full은 7대 ERP 업무 도메인 전체를 포함합니다. 모든 프리셋은 tools/omni-cli로 독립 프로젝트로 재단할 수 있습니다.

<!-- omni:preset-table:start -->
`core` · `crm` · `erp-full` · `full` · `supply-chain` · `workflow`

[전체 Wiki: 소개, 그림 사용법, 기동, 개발](docs/wiki/index.kr.md)
<!-- omni:preset-table:end -->

[Apache License 2.0](LICENSE) · © Wang Baohai
