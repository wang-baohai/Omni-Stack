# 프로젝트 프리셋 빠른 선택

프리셋은 Omni-Stack 소스 저장소에서 경계가 명확한 새 프로젝트 디렉터리를 생성하는 데 사용됩니다. 명령은 현재 저장소 내용을 제자리에서 삭제하지 않습니다. 모듈, 의존성, 포트 및 리소스 사용량의 사실 출처는 scaffold/catalog/modules.yaml이며, 전체 결과는 [프리셋 의존성 매트릭스](preset-dependency-matrix.kr.md)를 참조하십시오.

## 선택 권장사항

| 요구사항 | 선택 | 포함된 비즈니스 경계 |
|---|---|---|
| 로그인, RBAC, 조직, 사전, 로그 및 기본 작업 | core | 워크플로 및 비즈니스 도메인 제외 |
| BPMN, 결재, 할 일 및 프로세스 인스턴스 필요 | workflow | core + Workflow |
| 영업, 고객 및 영업기회 시스템 구축 | crm | core + CRM(공급망 제외) |
| 공급업체, 구매, 자산 폐쇄 루프 구축 | supply-chain | Workflow + Master + SRM + Procurement + Asset |
| CRM + 공급망 + 자산 전체 업무 구축 | full | CRM + 공급망 + 자산 + Master 및 전체 인프라 |
| 풀스택 엔터프라이즈 ERP 업무-재무 통합 폐쇄 루프 구축 | erp-full | full + 마스터 데이터 + 재고 + 재무 + 판매 + 제조 + 프로젝트 + 인사(21 모듈 / 23 서비스) |

아직 확실하지 않다면 단기 요구사항을 충족하는 최소 프리셋부터 시작하십시오. 전체 프로젝트에서 수동으로 모듈을 삭제하는 것보다 나중에 모듈을 추가하는 것이 더 안전합니다.

아래 그림은 선택 시 경계를 빠르게 비교할 수 있도록 원본 저장소 scaffold/presets/에 있는 6종 정식 프리셋의 명시적 모듈 선언을 보여줍니다.

![scaffold/presets 내 6종 정식 프리셋 모듈 선언](images/ko-KR/evidence-omni-cli-presets.png)

## 사용 단계

다음 명령은 소스 저장소 루트 디렉터리에서 실행합니다. 의존성 설치, CLI 빌드 및 실행은 모두 로컬 Docker 도구 컨테이너 안에서 수행되며, 학습 산출물은 저장소 하위의 독립된 generated/my-workflow에 기록됩니다.

~~~bash
docker compose -p omni-stack-tools -f compose.tools.yaml build cli
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm ci
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run build
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset list
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset explain workflow
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset create workflow --output generated/my-workflow --dry-run
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset create workflow --output generated/my-workflow
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset validate workflow --output generated/my-workflow
~~~

생성 전 의존성 폐포, 백엔드 모듈, Compose 서비스, 포트, 데이터베이스, 권한 루트 및 메모리 추정치가 표시됩니다. 출력 디렉터리는 존재하지 않거나 비어 있어야 합니다. 생성이 완료되면 scaffold.lock에 소스 버전, 프리셋 버전, 모듈 버전 및 템플릿 버전이 기록됩니다.

## 생성 후 필수 검증

먼저 생성된 프로젝트에서 포함된 .env.example을 참고해 .env를 만들고 임의의 비밀 값을 채워 넣으십시오(필수 항목 및 project/포트/볼륨/이미지 네임스페이스 격리는 《커스텀 프리셋 튜토리얼》 4절 참조; .env가 없으면 docker compose config가 required variable missing으로 실패합니다). 그다음 백엔드 빌드, npm ci, 프론트엔드 lint/build 및 docker compose config --quiet를 실행합니다. 저장소 유지관리자는 다음도 함께 실행해야 합니다:

~~~bash
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run test:preset-structure
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run test:preset-smoke
~~~

test:preset-golden은 6개 프리셋 전체의 빌드 매트릭스를 실행하므로 야간 또는 릴리스 전 실행에 적합합니다. 데이터베이스 신규 초기화, 실제 기동 및 브라우저 스모크 테스트는 런타임 인수 검증에 해당하며 구조 검사로 대체할 수 없습니다.

## 중요 경계

- core, workflow, crm은 RocketMQ와 XXL-JOB Admin을 기동하지 않습니다. 관련 기능은 설정으로 비활성화하거나 필요에 따라 커스텀 프리셋에 추가해야 합니다.
- supply-chain은 의존성 폐포를 통해 Workflow, SRM 및 Procurement를 자동으로 포함하므로 중간 의존성을 건너뛸 수 없습니다.
- 커스텀 조합은 catalog에 존재하는 모듈을 참조해야 하며, 자세한 내용은 [커스텀 프리셋 튜토리얼](custom-preset-tutorial.kr.md)을 참조하십시오.
- 현재 저장소의 제자리 축소는 지원되지 않으며, 생성된 프로젝트의 관리 대상 파일을 수동으로 삭제하지 마십시오.
