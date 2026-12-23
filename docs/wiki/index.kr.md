# Omni-Stack 프로젝트 문서

Omni-Stack 공식 Wiki에 오신 것을 환영합니다. 문서는 **5개 채널**로 구성됩니다: **빠른 시작**(개요·프리셋·Docker 배포) → **사용 튜토리얼**(12편 풀스택 실화면 안내) → **아키텍처**(ERP 업무·재무 폐루프, MDM, 워크스페이스 IA 및 플랫폼 기반 원리) → **2차 개발**(Harness 방법론과 스캐폴드 확장) → **기술 참조**(시스템 경계, API 계약, 도메인 규범).

[简体中文](index.md) · [English](index.en.md) · [日本語](index.jp.md) · [프로젝트 개요 및 특징](../../README.kr.md)

## 역할별 빠른 진입 경로

| 목적 | 추천 읽기 경로 |
|---|---|
| **첫 체험 / 로컬 기동** | [프로젝트 개요](../../README.kr.md) → [프리셋 개요](presets-overview.kr.md) → [프리셋 빠른 선택](../preset-quick-selection.kr.md) → [Docker 배포 가이드](../docker-deployment.kr.md) |
| **업무 컨설턴트 / 제품 체험** | [플랫폼 및 워크스페이스](usage-platform.kr.md) → [CRM](usage-crm.kr.md) / [SRM 포털](usage-srm.kr.md) / [구매](usage-procurement.kr.md) / [자산](usage-asset.kr.md) → [마스터](usage-master.kr.md) → [영업](usage-sales.kr.md) → [재고](usage-inventory.kr.md) → [제조](usage-manufacturing.kr.md) → [재무 월마감](usage-finance.kr.md) → [프로젝트 관리](usage-project.kr.md) / [인사](usage-hr.kr.md) |
| **아키텍트 / 기술 심층 평가** | [ERP 업무·재무 파노라마](erp-architecture-panorama.kr.md) → [마스터 데이터 거버넌스(MDM)](mdm-why-hub-and-spoke.kr.md) → [워크스페이스 IA](workspace-ia-evolution.kr.md) → [인증·인가](authentication-principles.kr.md) / [멀티테넌시](tenancy-principles.kr.md) / [워크플로](workflow-principles.kr.md) |
| **개발자 / AI 협업 2차 개발** | [Harness 개념과 필요성](harness-what-and-why.kr.md) → [2차 개발 실전 흐름](harness-secondary-development.kr.md) → [스캐폴드 확장 가이드](../guides/scaffold-development.kr.md) → [시스템 아키텍처](../architecture.kr.md) & [API 계약](../api-contract.kr.md) |

> 튜토리얼의 스크린샷과 전표 번호는 실제 컨테이너 검증 결과의 예시입니다. 실제 실행 결과는 로컬 환경에서 반환되는 ID를 기준으로 확인하세요.

## 5대 채널 및 장 구성 맵

| 채널 | 주요 진입점 | 핵심 내용 |
|---|---|---|
| **1. 빠른 시작** | [개요](../../README.kr.md) · [프리셋 및 Docker](presets-overview.kr.md) | 기술 기반, 6종 프리셋(`core`~`erp-full`) 비교, [의존성 매트릭스](../preset-dependency-matrix.kr.md), [Docker 배포](../docker-deployment.kr.md) |
| **2. 사용 튜토리얼** | [전체 기능 그림 튜토리얼](usage-platform.kr.md) | 4개 그룹(플랫폼 / CRM·공급망·자산 / ERP 핵심 업무·재무 / 프로젝트·인사)으로 정리한 12편 실화면 안내 |
| **3. 아키텍처 (업무)** | [ERP 업무·재무](erp-architecture-panorama.kr.md) · [MDM](mdm-why-hub-and-spoke.kr.md) · [워크스페이스 IA](workspace-ia-evolution.kr.md) | 비XA 업무·재무 폐루프, 이동가중평균 원가, 자동 전기와 월마감, Hub-and-Spoke 마스터 동기화, 4개 뷰 IA와 4카드 거버넌스 |
| **3. 아키텍처 (기반)** | [인증·인가](authentication-principles.kr.md) · [멀티테넌시](tenancy-principles.kr.md) · [워크플로](workflow-principles.kr.md) · [MQ](mq-principles.kr.md) · [분산 작업](distributed-jobs-principles.kr.md) · [로그](logging-principles.kr.md) · [관측 가능성](observability-principles.kr.md) · [Common 라이브러리](common-core.kr.md) | 기초 원리부터 프레임워크 구현·장애 진단까지 보안, 격리, Flowable, Outbox, XXL-JOB, 로그 수집, 관측·알림 및 10개 공통 라이브러리 해설 |
| **4. 2차 개발** | [Harness 및 2차 개발](harness-what-and-why.kr.md) | Harness 사상과 실천, 작은 과제 기반 2차 개발 실습, [스캐폴드 서비스/CRUD 생성](../guides/scaffold-development.kr.md), AI 협업 규칙 |
| **5. 기술 참조** | [플랫폼 사실](../architecture.kr.md) · [업무 도메인 사실](../crm.kr.md) | 공식 조회 기준: 시스템 경계, API 계약, 백엔드/프런트엔드 규약, 관측 기준, CRM/SRM/구매/자산 및 7대 ERP 서비스 사실 |

## 저장소 디렉터리 역할

| 디렉터리 | 담당 역할 | 언제 살펴보는가 |
|---|---|---|
| `omni-backend/` | Spring Boot 마이크로서비스 및 10개 `omni-common-*` 공통 라이브러리 | 백엔드 구현, 인증, 테넌시, 워크플로, 풀스택 ERP 도메인 확인 |
| `omni-frontend/` | Vue 3 단일 앱(공개 Wiki, 워크스페이스, 관리자 콘솔, 공급업체 포털) | 화면, 라우팅, 권한, 워크스페이스 IA, 프런트엔드 테스트 확인 |
| `scaffold/` | 모듈 카탈로그 및 6종 프리셋의 단일 진실 원천 | 프리셋 선택·재단, 모듈 의존성 클로저 확인 |
| `database/` | Liquibase 마이그레이션 및 시드 검증 매니페스트 | 스키마, 공식 시드, 마이그레이션 상태 점검 |
| `docker/` · `compose*.yaml` | 앱·도구·문서 이미지 빌드 및 로컬 오케스트레이션 | 로컬 기동, 컨테이너 빌드 및 배포 진단 |
| `docs/` | 기술 사실, 설계 기준, 4개 언어 Wiki, 문서 품질 스크립트 | 계약 조회, 튜토리얼 열람, 다국어 게시 상태 확인 |
| `ai/` | 공유 AI 자산 원본과 도구 어댑터 | Skill / Prompt / Knowledge 워크플로 활용 및 유지보수 |
| `tools/` | `omni-cli`, 프리셋 생성, 문서·품질 검사 스크립트 | 독립 프리셋 프로젝트 생성 및 품질 게이트 실행 |
| `observability/` | 메트릭, 트레이싱, 로그 및 알림 설정 | 로컬 관측 스택 구성 및 디버깅 |
| `scripts/` | 공식 SQL 시드, 통제 픽스처 및 운영 스크립트 | 데이터 초기화 및 통제 검증 픽스처 실행 |

## 저장소 관계 및 기술 참조

- **원격 저장소와 단일 소스**: 소스 코드는 [GitHub](https://github.com/wang-baohai/Omni-Stack)을 `origin`, [Gitee](https://gitee.com/wang-baohai/Omni-Stack)를 `gitee` 동기화 원격으로 사용합니다. Wiki 본문은 본 저장소의 `docs/`에서 직접 생성하며 별도 사본을 유지하지 않습니다.
- **4개 언어 검토 기준**: 중국어를 원문 기준으로 하며 타 언어 검토 상태는 [문서 매니페스트](../docs-manifest.yaml)를 따릅니다. 사이트 빌드 성공이 번역 검토 완료를 의미하지는 않습니다.
- **정밀 계약 조회**: 시스템 경계, 요청 흐름, 인터페이스 형식을 정확히 확인하려면 [시스템 아키텍처](../architecture.kr.md), [핵심 흐름](../core-flows.kr.md), [API 계약](../api-contract.kr.md)을 참조하세요.
