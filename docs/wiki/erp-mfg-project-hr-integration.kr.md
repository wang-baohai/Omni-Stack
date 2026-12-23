# 제조 MRP, 작업지시 원가 및 프로젝트/인사 크로스 도메인 집계

이 문서는 Omni-Stack의 **제조(`manufacturing`), 프로젝트(`project`), 인사(`hr`)** 3대 비즈니스 도메인이 재무 총계정원장으로 느슨하게 결합된 원가 집계를 수행하는 실제 메커니즘과 기준 경계를 분석하며, 작업지시 전표 역기입 범위, 프로젝트 공수의 관리 원가 기준 및 급여 3단계·3지문 변조 방지 체인을 명확히 합니다.

## 1. 느슨하게 결합된 크로스 도메인 집계 전체 흐름

제조, 프로젝트, 인사 3개 도메인은 모두 **크로스 DB 외래 키를 두지 않고 재무 로직을 내장하지 않으며**, 명확한 동기 Feign 프로토콜이나 워크플로 콜백을 통해 각자의 도메인 자율성을 유지하면서 재무로 집계합니다.

```mermaid
flowchart LR
    MFG["제조 작업지시(동기 Feign, MQ 없음)<br/>불출/실적보고(분)/완료/폐기"] --> WIP["WIP 이중 기준 정산<br/>OPERATION/SCRAP만 voucherId 기록"]
    PRJ["프로젝트 원장과 공수(MQ 없음)<br/>prj_rate_snapshot 관리 원가"] --> PROFIT["프로젝트 손익 뷰<br/>HMAC ProjectProfitDelegation 4계층 필터"]
    HR["인사 급여 3단계(Outbox 없음)<br/>입력 동결 → 외부 가져오기 → 계상 인계"] --> PAY["재무 계상 전표 및 급여 지급<br/>finance:payroll-payment"]
    WIP --> GL["재무 총계정원장<br/>omni-finance"]
    PROFIT --> GL
    PAY --> GL
```

## 2. 세 도메인의 실제 집계 경계와 설계 세부 사항

### 1. 제조 작업지시: 동기 호출, 분 단위 실적 보고, WIP 이중 기준 및 `voucherId` 정확한 범위
- `omni-manufacturing`의 전체 테이블은 `manufacturing_` 접두사를 사용하며 **MQ 없음 / Outbox 없음 / `@OperLog` 없음** 구조로, 재고 불출·완료 입고, 구매 입고 예정 공급, 재무 전기 모두 동기 OpenFeign을 사용합니다.
- **MRP 미매핑 공급 폴백**: 구매 입고 예정 품목에 마스터 SKU 매핑이 없더라도 해당 공급을 건너뛰지 않고 `(materialCode, unit)` 기준으로 폴백 매칭하며, 현재 응답에 비영속 경고 목록 `unmappedSupplyWarnings`를 반환합니다.
- **실적 보고와 독립 품질검사**: 공정 실적 보고 공수 단위는 **분**이며, 해당 시점에 유효한 임률(`ratePerHour` + `rateApprovalRef`)로 노무비·제조간접비를 계상해 과거 임률 변경이 완료된 작업지시를 소급 재계산하지 않습니다. `OMNI_INDEPENDENT_MANUFACTURING_QUALITY_TENANT_ID`가 활성화된 테넌트는 완료 품질검사 직무 분리를 강제 검증합니다.
- **`voucherId` 실제 적용 범위**: 4가지 원가 이벤트 중 **재무가 동기적으로 `voucherId`를 회신·기록하는 것은 `OPERATION`(공정 실적 보고)과 `SCRAP`(폐기)뿐**입니다. `MATERIAL`(자재 불출)과 `COMPLETION`(완료 입고)의 `voucherId`는 항상 `null`(재고 전표는 재고 서비스가 전기 생성)이며, 프론트엔드 '제조 원가 및 이력' 페이지의 `voucherId`는 일반 텍스트로 표시됩니다.

### 2. 프로젝트 손익: 공수는 관리 원가, 크로스 서비스 HMAC 위임 4계층 트리밍
- **공수는 자동 총계정원장 기표가 아님**: 프로젝트 구성원이 공수를 확정(`confirmTimesheet`)하면 `prj_rate_snapshot`에 단가 스냅샷을 고정해 **관리 기준 노무 원가**만 산출하며 재무에 자동 총계정원장 전표를 푸시하지 않습니다(공수 측 `voucherId`는 항상 `null`).
- **경량 `projectId` + HMAC 손익 위임**: 구매 발주 행, 영업 주문 행, 재무 프로젝트 가불/경비 지급에 `projectId`를 연결합니다. 프로젝트 손익 조회 시 `omni-common-service`가 제공하는 HMAC 서명 위임 `ProjectProfitDelegation`으로 재무 손익 집계를 크로스 서비스 조회하며, 백엔드는 호출자가 보유한 `read` / 상세 / `voucher:list` 4계층 권한에 따라 반환 필드와 전표 목록을 트리밍하여 관리 원가와 총계정원장 전표 기준을 혼동하거나 허구로 채우지 않도록 합니다.

### 3. 인사 급여: 3단계 3개 SHA-256 지문 + `DEPT_LEADER` 직속 하급자 축소
- `hr_employee`와 `sys_user`는 명시적 `hr_account_mapping`으로 분리되어 있습니다. 서비스 계층 `HrServiceImpl`은 비 HR 관리자(`DEPT_LEADER` 포함)의 직원 및 근태 가시 범위를 **본인 + 직속 하급자(`manager_user_id`)**로 엄격히 축소하고, 민감 필드는 `HR_ADMIN` / `hr:employee:sensitive`에만 공개하며, 급여 3개 테이블의 데이터 권한은 `ALL` / `TENANT`로 한정합니다.
- **휴가 전용 승인**: `erp-hr-leave-approval` 모델이 게시 완료(`DRAFT` 불가) 상태여야 하며, `ERP_LEAVE_MANAGER` → `ERP_LEAVE_HR` 규칙으로 배정합니다.
- **급여 3단계와 3지문**:
  1. 급여 산정 입력 배치 `hr_payroll_input_batch` 동결(`sourceSha256` 생성).
  2. 외부 급여 계산 결과 가져오기 및 `hr_payroll_batch` 승인(`contentSha256` 생성).
  3. 재무로 인계하여 계상 전표 `hr_payroll_handoff` 생성(`requestSha256` 포함) 후, 마지막으로 재무 「급여 지급」(`finance:payroll-payment`)에서 지급 승인 및 출금 전표를 완료합니다.

## 3. 실전 검증 진입점

제조, 프로젝트, 인사 3대 모듈의 실제 화면 스크린샷은 [제조 실행 튜토리얼](usage-manufacturing.kr.md), [프로젝트 관리 튜토리얼](usage-project.kr.md), [인사 관리 튜토리얼](usage-hr.kr.md)을 참고하세요.
