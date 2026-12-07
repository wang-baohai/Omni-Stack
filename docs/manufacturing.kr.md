# Manufacturing 모듈 유지 관리

<!-- @omni-stack/cli 0.6.1에서 생성. 템플릿 1.5.1. -->

## 모듈 경계

- 서비스: `omni-manufacturing`
- Java 패키지: `com.omni.manufacturing`
- API 접두사: `/api/manufacturing`
- 데이터베이스: `omni_manufacturing`
- 테넌트 테이블 접두사: `manufacturing_`
- DataScope: `false`
- OperLog / Job / MQ: `false / false / false`

## 생성 범위

안전한 서비스 골격과 통합 선언을 제공합니다. 도메인 엔터티, 상태 머신, Saga, 승인 보상 또는 서비스 간 멱등성은 구현하지 않습니다. `ModuleInfoController`는 최초 통합 확인용이며 실제 업무 API가 완성되면 삭제할 수 있습니다.

## 통합 순서

1. `integration/`의 상위 POM, catalog, Gateway, Compose, 권한 및 프런트엔드 조각을 검토합니다.
2. 프로젝트 루트에서 `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- service integrate manufacturing --source generated/manufacturing`을 실행합니다. 계획을 확인한 뒤 `--apply`를 추가합니다. 패키지 경로는 실제 생성 위치와 일치해야 합니다.
3. 스키마 변경에는 forward-only Liquibase changeSet을 추가합니다. SQL seed 디렉터리에는 정식 초기 데이터를 보관합니다.
4. 업무 쓰기 API를 공개하기 전에 도메인 규칙, 권한 및 DataScope를 구현합니다.
5. `compose.tools.yaml`의 `backend`와 `frontend` 서비스로 로컬 Docker 안에서 빌드와 lint를 실행합니다. 이어서 Compose와 401/403/503 동작을 검증합니다. 애플리케이션도 Docker 안에서 실행합니다.

## 문서 및 인수 검증 범위

통합 트랜잭션은 네 언어 문서, 중국어 원문의 SHA-256과 검토 대기열을 등록합니다. 생성은 파일·구조 검사만 증명하며 업무 인수 검증이나 의미 검토를 대신하지 않습니다. 번역의 초기 상태는 `present-unverified`입니다. 대상 프로젝트의 `docs/docs-manifest.yaml`에 있는 `release_policy`를 따릅니다. 이 프로젝트 소유자가 승인한 실제 `AI_REVIEW`로 번역 검토를 충족할 수 있으므로 사람의 검토는 필수가 아닙니다. 검토자·날짜·원문 및 번역 해시, 문서별 `review_evidence`와 그 해시를 기록합니다. AI 검토를 `HUMAN_REVIEW`로 기록해서는 안 됩니다.

[스캐폴드 가이드](guides/scaffold-development.kr.md)와 [백엔드 규칙](backend-patterns.kr.md)을 참고하세요. 최초 인수 검증에는 독립 Docker 프로젝트와 합성 데이터를 사용합니다. 요청, 예상 결과와 복구 절차를 기록하고 스크린샷에서 토큰과 비공개 자격 증명을 제외합니다.

## 직접 작성한 코드

생성기는 도메인 Entity, DTO, Mapper, Service 구현 및 업무 Controller를 소유하지 않습니다. 등록된 생성 파일을 수정하면 `omni service validate`가 해시 차이를 보고합니다. 새 생성 계획을 검토할 때 직접 작성한 변경을 보존해야 합니다.
