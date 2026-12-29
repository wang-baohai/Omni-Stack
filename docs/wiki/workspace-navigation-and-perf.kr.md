# 통합 앱 서랍, 5도메인 16앱 분류 및 첫 화면 무차단 로딩

> 한 줄 요약: 16개 앱을 첫 화면에서 걷어낸 뒤, 워크스페이스 안에서 "2초 안에 어떤 모듈로도 이동"할 수 있으면서 독립 업무 탭에서는 모듈 간 전환 방해 없이 현재 모듈에 집중하고, 메뉴 요청이 첫 화면 렌더링을 늦추지 않게 하려면 어떻게 해야 할까요? 이 문서는 Omni-Stack의 5도메인 단일 소스 앱 카탈로그, 워크스페이스 헤더 전역 앱 서랍, 첫 화면 무차단 단계적 동시성 전략을 분석합니다.

## 1. 왜 16개 앱을 "5대 업무 도메인"으로 묶었는가?

인지심리학의 고전적 결론에 따르면 분류되지 않은 긴 목록에서 7~9개 항목을 넘기면 탐색 시간이 비선형적으로 급증합니다. Omni-Stack 풀스택 ERP는 16개 코어 및 업무 모듈을 포함하므로 알파벳순이나 출시순으로 평면 나열하면 "고정자산"이나 "마스터 데이터 거버넌스"를 찾을 때마다 어지러운 서랍을 뒤지는 느낌을 줍니다.

따라서 워크스페이스 apps 뷰와 워크스페이스 헤더 전역 앱 서랍은 하나의 선언적 분류 규격(omni-frontend/src/utils/workspace-domains.ts)을 공유하며, 16개 앱 전체를 기업 조직 분업에 맞는 5개 업무 도메인으로 정리했습니다.

```mermaid
flowchart LR
    REGISTRY["단일 앱 카탈로그<br/>apps & 헤더 서랍 공유"] --> D1["재무 및 세무<br/>재무 회계"]
    REGISTRY --> D2["공급망 및 영업<br/>CRM/SRM/구매/영업/재고"]
    REGISTRY --> D3["제조 및 프로젝트<br/>제조 · 프로젝트 · 자산"]
    REGISTRY --> D4["인사 및 조직<br/>인적 자원"]
    REGISTRY --> D5["플랫폼 및 거버넌스<br/>MDM/관리/사전/감시/Job/WF"]
```

| 업무 도메인(코드) | 포함 핵심 앱(권한 루트 코드) | 주요 대상 역할 | 권한 및 배포 트리밍 연동 |
| --- | --- | --- | --- |
| 재무 및 세무(finance-tax) | 재무 회계(finance) | 회계, 자금, 재무 관리자 | 비활성 프리셋이나 메뉴 권한 없는 앱 자동 필터링 |
| 공급망 및 영업(supply-sales) | CRM(crm), SRM(srm), 구매 관리(procurement), 영업 관리(sales), 재고 관리(inventory) | 영업 담당자, 구매 담당, 창고 담당 | 모듈 간 연동 진입점 직행 지원 및 인가 모듈 동적 표시 |
| 제조 및 프로젝트(mfg-project) | 생산 제조(manufacturing), 프로젝트 관리(project), 고정자산(asset) | 계획 담당, 현장 관리자, PM, 자산 관리자 | 해당 모듈이 활성화된 테넌트/역할에만 표시 |
| 인사 및 조직(hr-org) | 인적 자원(hr) | HR 담당자, 인사 관리자 | 조직·인사 및 급여 민감 진입점 엄격 격리 |
| 플랫폼 및 거버넌스(platform-gov) | 마스터 데이터 거버넌스(master), 시스템 관리(system), 사전 및 코드(base), 운영 모니터링(monitor), 스케줄링(job), 워크플로(workflow) | MDM 관리자, 플랫폼·운영 관리자 | 거버넌스/운영 권한 계정에만 민감 진입점 개방 |

::: tip 단일 소스 설계와 워크스페이스/업무 페이지 경계 격리
워크스페이스 apps 뷰와 워크스페이스 헤더 "전체 앱" 서랍(ConsoleHeader의 비-moduleOnly 모드)은 동일한 앱 메타데이터, 권한 필터 함수, 즐겨찾기 상태(localStorage + 반응형 Store)를 읽습니다. apps 뷰에서 "마스터 데이터 거버넌스"를 즐겨찾기한 뒤 overview 뷰로 돌아와 헤더 앱 서랍을 열면 상단 즐겨찾기 바에 즉시 동기화되어 이름 불일치나 동기화 어긋남이 없습니다.

반면 특정 앱을 클릭해 열린 독립 업무 모듈 탭에서는 ConsoleHeader가 moduleOnly 모드로 동작해 전역 앱 서랍을 의도적으로 숨기고 상단 검색을 현재 업무 모듈 내부로 제한합니다. 전표 처리 중 모듈 간 이동에 방해받지 않도록 하며, 다른 업무 도메인으로 전환하려면 워크스페이스 탭으로 돌아오면 됩니다.
:::

![워크스페이스 apps 앱 카탈로그 뷰: 5대 업무 도메인별로 인가된 업무 앱을 검색하고 즐겨찾기 등록](../images/ko-KR/platform-workspace-apps.png)

![워크스페이스 상단 글로벌 앱 서랍: apps 뷰와 동일한 5개 도메인 카탈로그 및 실시간 즐겨찾기 상태를 공유](../images/ko-KR/platform-app-drawer.png)

## 2. 첫 화면 무차단 로딩: "직렬 대기"를 "단계적 동시성"으로

전통적인 관리자 홈이 버벅거리는 흔한 원인은 "동적 메뉴 트리 조회 → 응답 대기 → 좌측 내비게이션 렌더링 → 업무 통계 요청 → 결재 테이블 동시 마운트"를 긴 직렬 워터폴로 묶고 심지어 전체 화면 로딩으로 덮어버리기 때문입니다.

Omni-Stack 워크스페이스는 3단계 분리 로딩 전략을 사용합니다.

```mermaid
sequenceDiagram
    participant U as 브라우저 첫 화면
    participant STORE as Workspace Store
    participant SIG as WorkspaceSignals Store
    participant AUTH as 권한·메뉴 API
    participant BIZ as 업무 개요 API(최대 4건)

    U->>STORE: 페이지 스켈레톤 + 계정 카드 즉시 렌더링(무차단)
    par 병렬 독립 조회
        U->>AUTH: 사용자 권한 코드 및 동적 메뉴 조회
    and
        U->>STORE: 결재 대기 건수 및 개인 작업 건수 조회
    end
    AUTH-->>SIG: 권한 코드 및 배포 모듈 플래그 준비 완료
    SIG->>SIG: 이중 게이트 검증(moduleCode + *:overview:list)
    SIG->>BIZ: 검증 통과 카드만 읽기 전용 개요 병렬 요청
    BIZ-->>U: 각 카드 독립 렌더링 또는 조용히 unavailable로 강등
```

### 세 가지 핵심 엔지니어링 디테일

1. 메뉴 로딩이 계정·상태 카드를 차단하지 않음: 계정 신원은 디코딩된 세션 컨텍스트에서 오고, 결재 대기·작업 건수 API는 메뉴 트리와 독립적이므로 메뉴 API 지연 때문에 흰 화면이 뜨지 않습니다.
2. 독립 시그널 Store와 무요청 게이트: 업무 시그널 카드 데이터는 전용 stores/workspaceSignals.ts에 보관해 기반 시스템 카드(stores/workspace.ts)와 완전히 분리했습니다. 각 카드는 요청 전 배포 모듈 플래그와 백엔드 개요 권한 코드(`*:overview:list`) 이중 검사를 통과해야 하며, 미통과 시 즉시 unavailable로 표시하고 네트워크 요청을 0회만 보내 권한 없는 계정의 콘솔에 403 Forbidden 오류가 쏟아지는 문제를 근절했습니다.
3. 무거운 패널의 mountedTabs 최초 활성화 지연 로딩: approvals와 jobs 뷰의 페이지네이션 테이블은 overview를 열 때 v-show로 몰래 사전 마운트하지 않고 mountedTabs 집합으로 기록합니다. 사용자가 실제로 탭을 클릭하거나 #approvals / #my-tasks 앵커로 진입할 때만 최초 마운트·조회하여 탭 전환 시 상태 유지와 첫 화면 요청 최소화를 모두 얻습니다.

![워크스페이스 jobs 개인 작업 전체 폭 뷰: 최초 전환 또는 #my-tasks 앵커 진입 시에만 마운트와 목록 조회를 수행](../images/ko-KR/platform-jobs.png)

::: warning 왜 매번 v-if로 파괴하거나 순수 v-show로 첫 화면 전체 마운트하면 안 되나요?
순수 v-if는 overview와 approvals를 오갈 때마다 테이블을 재생성해 필터 조건을 잃어버리고, 순수 v-show는 첫 화면에서 숨겨진 테이블의 onMounted 요청까지 모두 발사합니다. "최초 활성화 시 mountedTabs 등록(v-if) + 활성화 후 유지(v-show)"로 첫 화면 경량화와 전환 시 무재로딩을 동시에 달성합니다.
:::

## 3. 함께 읽기

- 이전 문서: [개인 워크스페이스 정보 아키텍처(IA) 진화](workspace-ia-evolution.kr.md) — 4개 뷰 분리와 업무/운영 라우팅 분기 이해
- 다음 문서: [업무 시그널 카드 4장 상한 거버넌스, 동기 A/B 버킷팅 및 무 PII 비콘 텔레메트리](workspace-signal-governance-telemetry.kr.md) — 단위 테스트로 4장 상한과 프라이버시 안전 계측을 강제하는 소스 분석
- 그림 튜토리얼: [플랫폼 전역 및 워크스페이스 사용 가이드](usage-platform.kr.md)
