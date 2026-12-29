# Omni-Stack 프로젝트 문서

Omni-Stack 공식 위키에 오신 것을 환영합니다. 전체 문서는 **입문 체험에서 아키텍처 심화까지** 자연스럽게 이어지는 **14개의 최상위 메뉴**로 구성되어 있습니다. 단일 **프로젝트 소개** 메뉴에서 플랫폼 개요·프리셋 선택·Docker 구동을 확인한 뒤 곧바로 **이미지로 배우는 전체 기능 안내**로 진입해 각 기능이 왜 존재하며 무엇을 해결하는지 실제 화면으로 이해하고, 이어서 기반부터 업무 영역 순으로 정리된 **12대 심화 특집**을 단계적으로 탐색할 수 있습니다.

[简体中文](index.md) · [English](index.en.md) · [日本語](index.jp.md) · [프로젝트 개요 (README)](../../README.kr.md)

![클라우드 콘솔 워크스페이스 개요 및 업무 앱 카탈로그](../images/ko-KR/platform-workspace.png)

## 역할별 빠른 진입

| 목적 | 추천 시작 경로 |
|---|---|
| 최초 체험 및 로컬 기동 | [프로젝트 개요 (README)](../../README.kr.md) -> [프리셋 개요](presets-overview.kr.md) -> [Docker 배포 가이드](../docker-deployment.kr.md) |
| 업무 컨설턴트 및 화면 실습 | [플랫폼 및 워크스페이스](usage-platform.kr.md) -> [CRM](usage-crm.kr.md) / [SRM 포털](usage-srm.kr.md) / [구매](usage-procurement.kr.md) / [자산](usage-asset.kr.md) -> [항공 화물 튜토리얼 (5편)](usage-cargo.kr.md) -> [ERP 기능 튜토리얼 (7편)](usage-master.kr.md) |
| 아키텍트 및 플랫폼 개발자 | [마스터 데이터 특집](mdm-why-hub-and-spoke.kr.md) -> [인증·권한 및 콘솔](authentication-principles.kr.md) -> [멀티테넌시](tenancy-principles.kr.md) -> [결재 워크플로](workflow-principles.kr.md) -> [신뢰성 비동기 메시징](mq-principles.kr.md) -> [분산 스케줄링](distributed-jobs-principles.kr.md) -> [통합 로그](logging-principles.kr.md) -> [관측 가능성](observability-principles.kr.md) -> [Common 공통 역량](common-core.kr.md) |
| AI 엔지니어링 및 산업 도메인 | [Harness·AI 및 기술 사실](harness-what-and-why.kr.md) -> [시스템 아키텍처](../architecture.kr.md) -> [ERP 특집](erp-fundamentals-basics.kr.md) -> [항공 화물 특집](cargo-fundamentals-basics.kr.md) |

> 튜토리얼의 화면 캡처와 전표 번호는 실제 로컬 Docker 실행 환경에서 수집한 예시이며, 실제 데이터와 번호는 배포 환경에 따라 달라집니다.

## 전체 14개 최상위 메뉴 구성

| # | 최상위 메뉴 | 바로가기 | 핵심 역할 |
|---:|---|---|---|
| 1 | 프로젝트 소개 | [README](../../README.kr.md) · [프리셋 개요](presets-overview.kr.md) · [Docker 배포](../docker-deployment.kr.md) | 단일 소개 입구: 플랫폼 정체성, 6종 프리셋 비교 및 로컬 Docker 실행 |
| 2 | 이미지로 배우는 전체 기능 안내 | [플랫폼 및 워크스페이스](usage-platform.kr.md) · [항공 화물](usage-cargo.kr.md) · [마스터·ERP](usage-master.kr.md) | 프로젝트 소개 직후 배치: 기초 개념과 실제 화면으로 기능의 존재 이유·역할·해결 과제를 설명 |
| 3 | 특집 1: 마스터 데이터 특집 | [허브 앤 스포크 MDM](mdm-why-hub-and-spoke.kr.md) | 거래처·SKU·법인·참조 데이터 거버넌스, 3계층 권한 경계, Outbox+Inbox 수렴과 안전장치 |
| 4 | 특집 2: 인증·권한 및 콘솔 특집 | [인증·권한 입문](authentication-principles.kr.md) · [4-뷰 워크스페이스 IA](workspace-ia-evolution.kr.md) | OAuth2/PKCE/SSO/소셜/포털 인증과 클라우드 콘솔 IA·RBAC 거버넌스 통합 |
| 5 | 특집 3: 멀티테넌시 및 데이터 격리 특집 | [멀티테넌시 입문](tenancy-principles.kr.md) | 공유 DB 테넌시, `TenantLine` 인터셉터, 행 수준 데이터 범위 및 비동기·잡 테넌트 경계 |
| 6 | 특집 4: 결재 워크플로 특집 | [워크플로 입문](workflow-principles.kr.md) | Flowable 실행 원리, 이중 버전 배포, 후보자 해석, 다중 합의 결재 및 비동기 콜백 |
| 7 | 특집 5: 신뢰성 비동기 메시징 특집 | [신뢰성 비동기 메시징 입문](mq-principles.kr.md) | Transactional Outbox, RocketMQ 릴레이, 지수 백오프, 멱등 소비와 데드레터 복구 |
| 8 | 특집 6: 분산 스케줄링 특집 | [분산 스케줄링 입문](distributed-jobs-principles.kr.md) | XXL-JOB 아키텍처, 시스템·개인 이중 트랙, 장애 복구 및 잡 확장 |
| 9 | 특집 7: 통합 로그 특집 | [3종 로그 구분](logging-principles.kr.md) | 실행·작업·보안 감사 3트랙 거버넌스, ECS 수집 파이프라인, 차분 마스킹과 장애 분석 |
| 10 | 특집 8: 관측 가능성 특집 | [관측 가능성 입문](observability-principles.kr.md) | 메트릭·트레이스·로그 3대 축, W3C 상관관계, 10개 대시보드, 알림 규칙 및 SLO |
| 11 | 특집 9: Common 공통 역량 특집 | [common-core 계약 및 SPI](common-core.kr.md) | 10개 공통 라이브러리 계층, Servlet 대 WebFlux 경계 및 자동 구성 SPI |
| 12 | 특집 10: Harness·AI 및 기술 사실 | [Harness 엔지니어링](harness-what-and-why.kr.md) · [시스템 아키텍처](../architecture.kr.md) · [API 계약](../api-contract.kr.md) | Harness·AI 협업, 스캐폴드 확장, 플랫폼 및 업무 도메인 기술 사실 총집합 |
| 13 | 특집 11: ERP 특집 | [ERP 기초 입문](erp-fundamentals-basics.kr.md) · [ERP 전경 아키텍처](erp-architecture-panorama.kr.md) | 4대 흐름 입문에서 영업·재고·제조·재무·프로젝트·인사의 업무-재무 통합 메커니즘까지 |
| 14 | 특집 12: 항공 화물 특집 | [항공 화물 기초 입문](cargo-fundamentals-basics.kr.md) · [3서비스와 운임 엔진](cargo-architecture-three-services.kr.md) | 동적 스케줄, 12단계 검증·운임 엔진 v2, 5패널 승인·120% 분할, CBA FBL/4 및 오프로드 보충 |

## 저장소 디렉터리 역할

| 디렉터리 | 담당 범위 | 확인 시점 |
|---|---|---|
| omni-backend/ | Spring Boot 마이크로서비스와 10개 공통 라이브러리 | 백엔드 구현, 인증, 멀티테넌시, 워크플로 및 도메인 확인 시 |
| omni-frontend/ | Vue 3 단일 앱(포털, 클라우드 콘솔 워크스페이스, 업무 화면) | 화면 컴포넌트, 라우트 권한, IA 및 프론트엔드 테스트 확인 시 |
| scaffold/ | 모듈 의존성 카탈로그와 6종 프리셋의 단일 진실 원천 | 프리셋 선택·경량화 및 의존성 점검 시 |
| database/ | Liquibase 증분 마이그레이션과 시드 검증 매니페스트 | 스키마 변경, 공식 시드 및 이력 확인 시 |
| docker/ 및 compose*.yaml | 앱·빌드 도구·문서 컨테이너 빌드 및 로컬 오케스트레이션 | 로컬 기동, 컨테이너 빌드 및 배포 진단 시 |
| docs/ | 기술 사실 문서, 설계 기준, 4개 언어 위키 및 품질 게이트 | 계약 조회, 튜토리얼 열람 및 다국어 동기화 검증 시 |
| ai/ | 공유 AI 자산 원본과 도구 어댑터 | 스킬·프롬프트·지식 워크플로 유지보수 시 |
| tools/ | `omni-cli` 프리셋 도구와 문서 품질 검증 스크립트 | 독립 프리셋 생성 및 품질 게이트 실행 시 |
| observability/ | 메트릭·트레이싱·로그 수집·알림 규칙 설정 | 로컬 관측성 스택 구성 및 디버깅 시 |
| scripts/ | 공식 SQL 시드, 화면 캡처 픽스처 및 운영 스크립트 | 데모 데이터 초기화 및 검증 픽스처 실행 시 |

## 저장소 유지보수 기준

- 단일 진실 원천: [GitHub](https://github.com/wang-baohai/Omni-Stack)을 주 원격 저장소로 두고 [Gitee](https://gitee.com/wang-baohai/Omni-Stack)와 동기화하며, 모든 위키 페이지는 `docs/`에서 직접 투영됩니다.
- 4개 언어 관리: 중국어를 기준 원문으로 삼고 영어·일본어·한국어 검토 상태는 [docs-manifest.yaml](../docs-manifest.yaml)에서 일원화 관리합니다.
- 정확한 계약 확인: 시스템 경계, API 스키마 및 핵심 흐름은 [시스템 아키텍처](../architecture.kr.md), [핵심 흐름](../core-flows.kr.md), [API 계약](../api-contract.kr.md)을 참조하세요.
