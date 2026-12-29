# Hub-and-Spoke 이벤트 수렴: Outbox + RocketMQ + md_sync_inbox

이 문서는 Omni-Stack 마스터 데이터 비동기 수렴 파이프라인의 발행 측 Transactional Outbox, 소비 측 md_sync_inbox 유니크 키 멱등성 및 충돌 검토 큐 메커니즘을 상세히 분석하며, 도메인별 DB 자율화 이후 발생하는 '수동 이중 입력 제거', '중복 마스터 생성 방지', '동명 충돌 시 조용한 덮어쓰기 방지' 세 가지 엔지니어링 과제를 해결하는 방식을 설명합니다.

## 1. 도메인 이벤트가 마스터 허브로 안전하게 수렴하는 방식

CRM, SRM, 구매가 각자의 비즈니스 테이블을 유지한다면 사용자가 고객이나 자재를 새로 등록했을 때 다시 수동 입력하지 않고도 마스터 데이터 허브에 표준 레코드와 ACTIVE 소스 매핑이 자동 생성되게 하려면 어떻게 해야 할까요? 또한 메시지가 10번 재전송되어도 중복 고객이 10개 생기지 않고, 이름·사업자번호 충돌 시 기존 데이터를 조용히 덮어쓰지 않도록 어떻게 보장할까요?

Omni-Stack의 해답은 '발행 측 Transactional Outbox + 수신 측 4개 독립 컨슈머 그룹 + md_sync_inbox 유니크 키 멱등성 + 신용코드 우선 병합 + master-domain-event 아웃바운드 브로드캐스트'입니다. 상위 도메인(CRM/SRM/구매 및 워크플로 콜백)이 로컬 동일 트랜잭션으로 업무 테이블과 sys_mq_message에 기록하면 XXL-JOB 릴레이가 RocketMQ로 전달합니다. 마스터 측 4개 독립 컨슈머 그룹은 먼저 명시적 테넌트 컨텍스트를 설정하고 수신함에 기록해 중복을 제거하며, 최초 이벤트는 통일사회신용코드 우선 병합으로 등록하거나 md_match_review(PENDING) 검토 큐로 보내고, 거래처 등록/변경 승인 콜백은 PartnerWorkflowConsumer가 멱등 반영한 뒤 MasterDomainEventPublisher가 master-domain-event로 v2 엔벨로프 아웃바운드 브로드캐스트 이벤트를 발행해 하위에 알립니다.

```mermaid
sequenceDiagram
    participant SRC as CRM/SRM/구매/Workflow
    participant OUT as sys_mq_message
    participant MQ as RocketMQ
    participant CON as 4개 독립 컨슈머 그룹
    participant INB as md_sync_inbox
    participant MDM as 병합/승인 반영 & v2 브로드캐스트

    SRC->>OUT: 동일 TX로 업무표 및 Outbox PENDING 기록
    OUT->>MQ: XXL-JOB mqRelayHandler 비동기 전달
    MQ->>CON: 소스 도메인별 독립 컨슈머 그룹이 이벤트 수신
    CON->>INB: 테넌트 설정 후 수신함 유니크 키 삽입
    alt 중복 eventId (DuplicateKeyException)
        INB-->>CON: 멱등 스킵 후 즉시 반환
    else 최초 이벤트
        CON->>MDM: 신용코드 우선 병합 / 콜백 반영, 충돌 시 PENDING 검토 전환
        MDM->>MQ: MasterDomainEventPublisher가 master-domain-event (v2) 브로드캐스트
    end
```

## 2. 소스 코드 직격: 수신함 중복 제거와 명시적 테넌트 컨텍스트

백그라운드 MQ 소비 스레드에는 HTTP 요청 헤더도 JWT 필터도 없습니다. 따라서 MasterSourceSyncServiceImpl은 먼저 메시지에 담긴 명시적 tenantId를 ServiceIdentityContext에 설정하고(스레드 재사용으로 인한 테넌트 혼선을 막기 위해 finally에서 무조건 clear()), md_sync_inbox의 (tenant_id, event_id) 유니크 인덱스로 멱등성을 보장합니다.

<!-- omni:source path="omni-backend/omni-master/src/main/java/com/omni/master/service/impl/MasterSourceSyncServiceImpl.java" -->
```java
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "mdm-sync"));
        try {
            MdSyncInbox inbox = new MdSyncInbox();
            inbox.setTenantId(tenantId);
            inbox.setEventId(eventId.trim());
            inbox.setSourceDomain(record.getSourceDomain());
            inbox.setSourceType(record.getSourceType());
            inbox.setSourceId(record.getSourceId());
            inbox.setStatus("PROCESSED");
            inbox.setCreateTime(LocalDateTime.now());
            try {
                inboxMapper.insert(inbox);
            } catch (DuplicateKeyException duplicate) {
                log.info("主数据同步事件已消费，幂等跳过: tenantId={}, eventId={}", tenantId, eventId);
                return false;
            }
            MasterRequests.SourceImportRequest request = new MasterRequests.SourceImportRequest();
            request.setRecords(List.of(record));
            MasterViews.ImportResultVO result = masterDataService.importSources(request);
```

::: tip 왜 충돌 시 '덮어쓰기 업데이트'가 아니라 '검토 큐 전환'을 선택했을까요?
CRM 고객과 SRM 공급업체의 이름이 매우 유사하지만 코드가 충돌할 때 기계가 임의로 병합하면 전혀 무관한 두 회사의 매출채권과 매입채무가 뒤섞이는 재앙이 발생합니다. importSources의 충돌 판정 로직을 재사용해 md_match_review(PENDING)으로 보내고 마스터 데이터 관리자가 원클릭으로 판정하는 것이 엔터프라이즈 거버넌스의 올바른 접근입니다.
:::

![소스 매핑 및 충돌 검토 큐 실화면: 충돌 없는 레코드는 자동 수렴하고 모호한 충돌은 조용히 덮어쓰지 않고 수동 검토 큐로 보냄](../images/ko-KR/master-source-mapping.png)

![거래처 심사 데스크 실화면: 2단계 등록 심사 및 민감 필드 변경 승인 콜백을 중앙에서 처리](../images/ko-KR/master-partner-review.png)

## 3. 실전 검증 가이드

소스 매핑 검토 큐와 수동 가져오기 팝업의 실제 조작 화면을 보려면 [마스터 데이터 및 참조 데이터 거버넌스 튜토리얼](usage-master.kr.md)을 참고하세요.
