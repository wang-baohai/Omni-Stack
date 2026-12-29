# 프리셋이란: 소스 하위 집합과 생성 프로젝트의 선택

"프리셋"은 또 다른 코드베이스가 아니라 모듈 선택에 붙인 이름입니다. `scaffold/presets/*.yaml`은 명시 모듈만 나열하고, 실제 구성은 scaffold/catalog/modules.yaml의 의존성에서 계산됩니다. 이 이해가 축소의 이익과 비용을 판단하는 토대입니다.

## 명시 모듈과 의존성 폐쇄

core를 예로 봅니다.

```yaml
id: core
displayName: 코어 플랫폼
description: 인증, RBAC, 조직, 사전, 로그, 기본 작업.
modules: [base, gateway, mysql, redis, nacos]
```

파일에는 명시 모듈 5개만 있지만 base는 auth에, auth와 nacos는 platform에, gateway는 base에 의존합니다. 현재 CLI 해석 결과는 7개 모듈입니다.

```text
platform, auth, base, nacos, gateway, mysql, redis
```

따라서 두 가지를 반드시 구분합니다.

- 명시 모듈: 사람이 프리셋 파일에 쓴 선택.
- 의존성 폐쇄: catalog가 의존성으로 계산한 실제 모듈 집합.

명시 목록만 바꾸고 폐쇄를 확인하지 않으면 "선택하지 않았으니 없다"고 오해하기 쉽습니다. 예를 들어 auth는 직접 쓰지 않았지만 로그인과 권한은 기반의 전제이므로 core 폐쇄에 포함됩니다.

## 프리셋을 쓰는 두 방법

| 방법 | 명령 형태 | 산출물 | 용도 |
|---|---|---|---|
| 소스 하위 집합 | dev up --preset core | 현재 소스 트리에서 폐쇄 서비스만 기동 | 소스 읽기, 디버깅, 같은 저장소에서 개발 |
| 생성 프로젝트 | preset create core --output ... | 자체 잠금, 문서, AI 진입점을 가진 새 축소 프로젝트 | 독립 프로젝트 납품, 더 작은 코드베이스에서 시작 |

둘은 같은 뜻이 아닙니다.

- 소스 하위 집합은 전체 소스 트리를 유지하고 기동 서비스만 줄입니다. 선택하지 않은 모듈이 디스크에 남을 수 있습니다.
- 생성 프로젝트는 모듈, 프런트엔드 자산, 문서, 시드, 설정 참조를 축소합니다. 산출물은 자족해야 하며 원 저장소 경로에 의존해서는 안 됩니다.
- 둘 다 DB 마이그레이션, 시드, 사설 설정, Nacos 인증이 필요합니다. 축소가 줄이는 것은 구성이지 이런 전제가 아닙니다.

아래 그림은 표준 omni-stack Docker Compose 프로젝트에서 모든 컨테이너가 정상(healthy) 상태일 때의 실행 현황을 보여줍니다.

![Docker Compose 클러스터 내 25개 서비스 컨테이너의 정상 실행 상태](../images/ko-KR/evidence-docker-compose-ps.png)

## 이익과 비용

이익

- 서비스, 포트, 프로세스 수가 줄어 기동과 조사의 범위가 작아집니다.
- 권한, 메뉴, 게이트웨이 라우트, 마이그레이션이 선택한 폐쇄 주변으로 한정되어 읽기 잡음이 줄어듭니다.
- 생성 프로젝트는 불필요한 업무를 싣지 않고 독립 납품할 수 있습니다.

비용

- 프리셋은 모듈 선택만 나타내며 비밀, 테넌트, 포트 충돌 처리, 외부 의존성을 채우지 않습니다.
- 축소한 프로젝트도 마이그레이션과 시드가 필요합니다. DB가 없으면 인증과 권한은 동작하지 않습니다.
- 자원은 0이 아닙니다. catalog는 모듈별 최소/권장 메모리 힌트를 가지며 core 7개 모듈 합계는 최소 3328 MB, 권장 5632 MB입니다. 이는 설정 힌트의 산술 합이며 실측값이 아닙니다. 실제 값은 JVM, DB 캐시, 빌드, 호스트 부하에 따라 달라집니다.
- 구성이 줄어도 복잡성이 0이 되지는 않습니다. Nacos 설정, 게이트웨이 단언, DB 연결, 로그를 이해해야 합니다.

## 여섯 프리셋의 위치

| 프리셋 | 한 줄 | 상세 페이지 |
|---|---|---|
| core | 인증, RBAC, 조직, 사전, 로그, 기반 | [core 프리셋](preset-core.kr.md) |
| workflow | 기반에 독립 승인 서비스 추가 | [workflow 프리셋](preset-workflow.kr.md) |
| crm | CRM 영업 파이프라인 추가 | [crm 프리셋](preset-crm.kr.md) |
| supply-chain | 마스터 데이터, SRM, 구매, 자산 추가 | [supply-chain 프리셋](preset-supply-chain.kr.md) |
| full | 코어 플랫폼, 워크플로, CRM, 공급망, 마스터 데이터의 합집합 | [full 프리셋](preset-full.kr.md) |
| erp-full | 전체 7대 ERP 업무 도메인(마스터, 재고, 재무, 영업, 제조, 프로젝트, 인사) 풀스택 조합 | [erp-full 프리셋](preset-erp-full.kr.md) |

이 표는 위치만 보여 주며 의존성 매트릭스를 복제하지 않습니다. 가로 비교는 [프리셋 선택 가이드](../preset-quick-selection.kr.md)와 [의존성 매트릭스](../preset-dependency-matrix.kr.md)를 보세요. 선택 전에 명시 모듈, 폐쇄, 서비스, 포트, 자원 힌트를 보고 이름만으로 결정하지 마세요.

아래 그림은 원본 저장소 scaffold/presets/ 디렉터리에 있는 6종 정식 프리셋 YAML 선언과 모듈 목록을 보여줍니다.

![6종 정식 프리셋의 scaffold/presets YAML 설정 개요](../images/ko-KR/evidence-omni-cli-presets.png)

## 과거 검증 스냅샷과 경계

erp-full 도입 이전에 기존 다섯 프리셋(core / workflow / crm / supply-chain / full)을 대상으로 수행한 소스 경로·생성 경로 실측 기록은 저장소 내 증적 docs/evidence/historical-five-presets-snapshot.md에 보관되어 있습니다. 과거 스냅샷은 당시 컨테이너 수와 단계별 과정 단서만 보존하며, 현재 버전의 빈 DB 최초 설치, 전체 커버리지 게이트 또는 모듈 간 업무 폐루프 검증을 대체할 수 없습니다.

## 선택 전 네 가지 질문

1. 어떤 신원과 권한이 필요한가? 업무 모듈이 없을 때 core가 로그인, 테넌트, 역할, 조직, 사전을 덮는가.
2. 어떤 런타임 의존성이 필요한가? DB, Redis, Nacos가 폐쇄에 있고 스케줄러와 메시지 큐가 선택되었는가.
3. 설정은 어디서 오는가? .env, Nacos 설정, DB 초기화를 누가 제공하는가.
4. 소스 하위 집합인가 생성 프로젝트인가? 전자는 개발, 후자는 납품에 맞고 검증 기준이 다릅니다.

## 놓치기 쉬운 경계

core 설명에는 "기본 작업"이 포함되지만 현재 core 폐쇄에는 xxl-job이 없습니다. platform은 공통 작업 모듈을, base는 작업 관련 코드와 API를 포함하지만 스케줄러 서비스는 core의 Compose 서비스 집합에 없습니다. 시스템/개인 정기 작업을 실제로 실행하려면 xxl-job을 포함한 프리셋을 선택하거나 "작업 코드는 있으나 스케줄러는 없음" 제약을 명시적으로 받아들여야 합니다. 모듈 코드의 존재를 스케줄러 동작으로 쓰지 마세요.

다음은 [core 프리셋의 실제 구성](preset-core.kr.md), [full 프리셋의 조합 기능](preset-full.kr.md), 또는 [erp-full 프리셋](preset-erp-full.kr.md)을 읽거나 [프리셋 선택 가이드](../preset-quick-selection.kr.md)로 돌아가세요.
