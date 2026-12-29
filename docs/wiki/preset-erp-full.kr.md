# erp-full 프리셋: 풀스택 7대 ERP 업무 도메인과 플랫폼 전체 역량

> 한 줄 요약: erp-full은 풀스택 엔터프라이즈 ERP 시나리오를 위한 Omni-Stack의 완전 조합입니다. full 프리셋(코어 플랫폼, 워크플로, CRM, SRM, 구매, 자산, 마스터 데이터) 위에 재고(Inventory), 재무 회계(Finance), 영업 관리(Sales), 생산 제조(Manufacturing), 프로젝트 관리(Project), 인적 자원(HR)을 한 번에 기동하여 "마스터 데이터 거버넌스 → 영업·구매·생산·재고 체인 → 총계정원장 및 월말 결산" 전 구간 폐루프를 연결합니다.

## 누구에게 맞는가

- O2C(영업 견적~수금), P2P(구매 요청~지급), M2I(생산 계획~완제품 입고), R2R(자동 전표 및 기말 마감) 전 구간 폐루프를 검증하려는 기업 및 팀.
- 단일 환경에서 도메인 간 마스터 데이터(품목, 거래처, 창고, 계정과목, 법인) 동기화와 멀티테넌트 데이터 권한 격리를 검증하려는 아키텍트 및 구축 컨설턴트.
- 5대 업무 도메인, 16개 앱, 4개 뷰 개인 워크스페이스 클라우드 콘솔을 통째로 체험하려는 개발자.

::: warning 언제 erp-full을 선택하지 말아야 하나요?
호스트 가용 메모리가 16 GiB 미만이거나 로그인·RBAC·워크플로만 먼저 확인하려면 [core 프리셋](preset-core.kr.md) 또는 [workflow 프리셋](preset-workflow.kr.md)을 우선 선택하세요. 제조·재무·인사 없이 공급망(SRM/구매/자산)만 필요하다면 [supply-chain 프리셋](preset-supply-chain.kr.md) 또는 [full 프리셋](preset-full.kr.md)이 더 가볍습니다.
:::

## 명시 15개 모듈에서 폐쇄 21개 모듈로

scaffold/presets/erp-full.yaml은 15개 명시 모듈을 선언합니다:

```text
crm, asset, master, inventory, finance, sales, manufacturing, project, hr, gateway, mysql, redis, nacos, rocketmq, xxl-job
```

scaffold/catalog/modules.yaml 의존성 해석 후 실제 폐쇄에는 21개 모듈이 포함됩니다:

```text
platform, auth, base, workflow, crm, srm, master, procurement, asset, nacos, xxl-job, gateway, mysql, redis, rocketmq, inventory, finance, sales, manufacturing, project, hr
```

의존성 토폴로지 한눈에 보기:

```mermaid
flowchart LR
    CORE["기반 베이스<br/>auth · base · gateway"] --> MDM["master (8108)<br/>마스터 데이터 허브"]
    CORE --> WF["workflow (8103)<br/>결재 엔진"]
    CORE --> CRM["crm (8104)<br/>고객 및 영업기회"]
    MDM --> SALES["sales (8111)"]
    CRM --> SALES
    MDM --> INV["inventory (8109)"]
    SALES --> INV
    MDM --> PROC["srm / procurement / asset<br/>(8105–8107)"]
    MDM --> MFG["manufacturing (8112)"]
    PROC --> MFG
    INV --> MFG
    MDM --> FIN["finance (8110)"]
    WF --> HR["hr (8114)"]
    CORE --> PROJ["project (8113)"]
    SALES --> FIN
    INV --> FIN
    PROC --> FIN
```

## 실제 서비스와 포트 일람

21개 폐쇄 모듈은 23개 Compose 서비스(백엔드 마이크로서비스 15개, 프런트엔드 1개, 일회성 마이그레이터 omni-db-migrator 1개, 인프라 컨테이너 6개)에 대응합니다. 백엔드 컨테이너 내부 수신 포트는 8080이며 호스트 기본 매핑 포트는 아래와 같습니다(브라우저는 프런트엔드 `http://localhost:3000`에서 omni-gateway를 통해 통합 접속):

| 서비스 | 출처 모듈 | 호스트 기본 포트 | 핵심 책임 |
| --- | --- | --- | --- |
| omni-db-migrator | platform | —(일회성 종료) | 16개 데이터베이스 대상에 대한 Liquibase 스키마 마이그레이션 및 시드 초기화 |
| omni-frontend | platform | 3000 | Vue 3 클라우드 콘솔 워크스페이스 및 전체 모듈 UI |
| omni-auth / omni-base / omni-gateway | auth / base / gateway | 8100 / 8101 / 8102 | 인증·인가, RBAC, 사전, 통합 게이트웨이 |
| omni-workflow | workflow | 8103 | Flowable BPMN 결재 런타임 |
| omni-crm / omni-srm | crm / srm | 8104 / 8105 | 고객 영업 파이프라인 및 공급업체 포털 |
| omni-procurement / omni-asset | procurement / asset | 8106 / 8107 | 구매 전 구간 및 고정자산 대장 |
| omni-master | master | 8108 | 마스터 데이터 거버넌스(법인, 품목, 거래처, 창고, 계정과목, 통화·세율) |
| omni-inventory | inventory | 8109 | 다중 창고/로케이션 재고, 입출고 전표, 이동평균 평가 및 실사 |
| omni-finance | finance | 8110 | 전표·총계정원장, 채권·채무, 은행 대조, 자동 전기 및 기말 마감 |
| omni-sales | sales | 8111 | 영업 견적, 수주, 출하 출고 및 채권 연동 |
| omni-manufacturing | manufacturing | 8112 | BOM, 작업장, MRP 계산 및 현장 생산 작업지시 |
| omni-project | project | 8113 | 프로젝트 입안, WBS 작업 분해, 공수 입력 및 예산 통제 |
| omni-hr | hr | 8114 | 직원 인사 기록, 조직·직무, 근태·교대 및 급여 계산 |
| 인프라 스택 | mysql / redis / nacos / rocketmq / xxl-job | 3306 / 6379 / 8848 / 19876 / 18080 | DB, 캐시, 서비스 발견/설정, 신뢰 메시지(namesrv+broker) 및 분산 스케줄러 |

각 업무 서비스는 독립 데이터베이스로 격리 배포되며, MigrationTargetCatalog가 전체 데이터베이스 대상과 Transactional Outbox 연동 토폴로지를 통합 관리합니다.

![MigrationTargetCatalog 내 데이터베이스 대상 및 Outbox 서비스 토폴로지](../images/ko-KR/evidence-erp-outbox-topology.png)

## 이득과 자원 예산

- 자원 힌트: scaffold/catalog/modules.yaml의 resourceHints 산술 합계에 따르면 erp-full의 최소 메모리 힌트는 10880 MB, 권장 메모리는 17152 MB입니다([프리셋 의존성 매트릭스](../preset-dependency-matrix.kr.md) 참조). 실제 실행 시 Docker Desktop에 최소 16–20 GiB 메모리 할당을 권장합니다.
- 핵심 이득: 풀스택 7대 ERP 서비스가 동일한 테넌트 격리, 데이터 권한, Transactional Outbox 신뢰 메시징 및 마스터 데이터 동기화 허브를 공유하므로 기동 즉시 엔드투엔드 업재 통합 폐루프를 시연할 수 있습니다.

## Docker에서 기동 및 검증

모든 서비스와 도구는 컨테이너를 통해 기동하며, 호스트에서 백엔드나 프런트엔드 개발 서버를 직접 실행하지 마세요.

```bash
# 1. 풀스택 7대 ERP 서비스 기동(.env에 docs/docker-deployment.md에 따라 사유 비밀번호와 키 설정 완료 필요)
docker compose --profile erp-full up -d

# 2. 또는 저장소 CLI로 erp-full 프리셋 소스 하위 집합 기동
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- dev up --preset erp-full --project-name omni-stack

# 3. 전체 서비스 헬스 상태 확인
docker compose ps
```

모든 컨테이너가 준비되면 아래 그림과 같이 docker compose ps에서 풀스택 애플리케이션과 인프라 컨테이너가 모두 정상 상태로 표시됩니다.

![풀스택 Docker Compose 서비스 헬스 체크 출력](../images/ko-KR/evidence-docker-compose-ps.png)

::: tip 다음 읽기
- 스크린샷을 보며 7대 ERP 모듈을 처음부터 끝까지 따라 해 보려면 [마스터 데이터 거버넌스 사용 튜토리얼](usage-master.kr.md) → [영업 관리](usage-sales.kr.md) → [재고 관리](usage-inventory.kr.md) → [생산 제조](usage-manufacturing.kr.md) → [재무 회계](usage-finance.kr.md) → [프로젝트 관리](usage-project.kr.md) → [인적 자원](usage-hr.kr.md)으로 이동하세요.
- 배후의 업재 통합 아키텍처를 깊이 이해하려면 [풀스택 ERP 업재 통합 아키텍처 파노라마](erp-architecture-panorama.kr.md)를 읽어보세요.
:::
