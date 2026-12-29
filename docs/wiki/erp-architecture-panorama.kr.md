# 1. ERP 아키텍처 파노라마와 7개 서비스 협업 경계

평소 단일 업무 애플리케이션 위주로 개발했다면 엔터프라이즈 ERP 문서의 O2C, P2P, M2I, R2R, MRP, WIP, Hub-and-Spoke, Transactional Outbox 같은 용어가 낯설게 느껴질 수 있습니다. 하지만 ERP가 다루는 본질은 모든 실물 기업이 매일 마주하는 소박한 질문입니다. **무엇을 팔고, 무엇을 사며, 어떻게 만들고, 어디에 보관하며, 대금을 제대로 회수했는지, 결국 이번 달에 얼마나 남겼는지를 한눈에 맞추는 것입니다.**

이 문서는 먼저 쉬운 말로 ERP 기초 상식과 4대 업무·재무 주축을 정리한 뒤, Omni-Stack 7개 ERP 마이크로서비스의 역할 분담, 3대 크로스 서비스 협업 경계, 그리고 자주 겪는 아키텍처 오해를 안내합니다.

> 본 문서는 'ERP 주제(WIKI-14)'의 전체 아키텍처 총괄편으로, 앞선 3편의 기초 입문 가이드를 잇고 뒤이어 11대 비즈니스 도메인 심층 해부(CRM / SRM / 구매 / 자산 / 영업 / 재고 / 제조 / 총계정원장 / 채권채무·여신 / 프로젝트 / 인사)로 연결됩니다. 각 도메인의 실행 계약은 해당 엔지니어링 기준 문서([CRM](../crm.kr.md), [SRM](../srm.kr.md), [구매](../procurement.kr.md), [자산](../asset.kr.md), [마스터 데이터](../master.kr.md), [재고](../inventory.kr.md), [재무](../finance.kr.md), [영업](../sales.kr.md), [제조](../manufacturing.kr.md), [프로젝트](../project.kr.md), [인사](../hr.kr.md))를 따르며, 경량 프리셋 프로젝트에서 제외된 모듈의 기능 설명은 적용되지 않습니다.

## 0. 시작 전 기초 지식: ERP란 무엇인가, 4류 통합과 통제 규칙의 이유

### 1. 기업에 ERP가 필요한 이유: '수기 사일로'에서 '4류 통합'으로
소규모일 때는 엑셀과 메신저만으로 돌아가지만, 다법인·다창고·수백 개 품목 규모로 커졌을 때 영업·구매·창고·공장·재무가 제각각 장부를 쓰면 "장부상 재고는 있는데 창고에 물건이 없음", "연체 거래처에 계속 출하", "월말 밤샘 대사에도 총계정과 보조원장이 안 맞음" 같은 문제가 터집니다. ERP의 핵심은 **실물 흐름(물건 이동), 전표 흐름(서면 증빙), 자금 흐름(돈의 유출입), 정보 흐름(공유 진실)**의 4류를 하나로 묶는 데 있습니다.

### 2. 4대 핵심 업무·재무 주축 쉬운 풀이표

| 약어 | 정식 명칭 | 한 줄로 이해하기 | 업무·재무 결과 |
|---|---|---|---|
| O2C | Order to Cash(수주에서 수금까지) | 견적 → 여신 확인·주문 확정 → 창고 출하 → 청구·입금 반제 | 고객 수요를 검증 가능한 매출채권과 실수금 현금으로 전환 |
| P2P | Procure to Pay(구매에서 지급까지) | 발주 → 입고·검수 합격 → 세금계산서 3자 대사 → 승인 지급 | 미검수 선지급이나 공급사 과다 청구를 차단해 자금 유출 통제 |
| M2I | Make to Inventory(제조에서 입고까지) | 주문·재고 기반 MRP 순부족 산출 → 자재출고·공정실적 → 독립 품질검사 → 완제품 입고 | 자재 부족량과 재공품(WIP)·완제품 원가를 정확히 산정 |
| R2R | Record to Report(기장에서 보고서까지) | 업무 전표로 차대변 분개 자동 생성 → 예외 재실행 → 보조원장 대사 → 월마감 잠금·재무제표 발행 | 월말 수기 전표를 없애고 위변조 불가 재무제표를 확정 |

### 3. 왜 ERP 곳곳에 '엄격한 제약'이 들어 있을까
통합 거래처 마스터, 주문 확정 시 동기 여신 동결, 마이너스 재고 금지, 재고 실사 2단계 승인, 7종 통제 보조원장 전표의 총계정 직접 역분개 금지, 기초 이월 HTTP 423 잠금, 프로젝트 공수의 법정 총계정 분리, 3단계 3지문 급여 인계 같은 규칙은 모두 **부서 간 이해 충돌로 인한 부실채권, 이동평균 원가 붕괴, 장부 불일치, 프라이버시 침해를 막기 위한 내부통제**입니다. 아키텍처 역시 수기 장부, 부서별 고립 소프트웨어, 무거운 모놀리식 ERP를 거쳐 오늘날 **독립 DB 마이크로서비스 + 마스터 데이터 허브(Hub-and-Spoke) + 동기 OpenFeign 가드레일 + 비동기 Transactional Outbox 전기**로 진화해, 크로스 DB XA 락 병목 없이 업무와 회계의 최종 정합성을 지켜냅니다.

> '100대 주문 전 과정 스토리', 마이너스 재고가 원가를 망가뜨리는 산수 예시, 5세대 ERP 진화 맥락과 구현 경계를 처음부터 체계적으로 보려면 본 그룹 맨 앞의 3편 기초 입문 가이드를 함께 읽어 보세요: [1. 처음 배우는 ERP와 4류 통합](erp-fundamentals-basics.kr.md) · [2. ERP 핵심 메커니즘의 설계 이유](erp-fundamentals-mechanics.kr.md) · [3. ERP 아키텍처 진화와 미래 방향](erp-fundamentals-evolution.kr.md).

## 1. 7개 ERP 서비스의 독립 데이터와 경계

| 서비스 | HTTP 포트 / 독립 DB | 테이블 접두사 및 권한 경계 | MQ 및 동기 협업 패턴 | 같은 장 이어서 읽기 |
|---|---|---|---|---|
| omni-master | 8108 / omni_master | `md_*`; MasterDataPermissionHandler 활성화(법인 바인딩 및 변경 요청 3계층 격리) | 4개 독립 컨슈머 그룹으로 상위 이벤트 수렴, Outbox로 master-domain-event 브로드캐스트 | [마스터 데이터 거버넌스(WIKI-15)](mdm-why-hub-and-spoke.kr.md) |
| omni-sales | 8111 / omni_sales | `sal_*`; 행 수준 인터셉터 없음, 법인 권한 + 4중 비즈니스 가드레일 적용 | Outbox 발행 제로; 3종 읽기 전용 프로젝션만 구독, 모든 크로스 서비스 쓰기/검증은 동기 Feign | [2. 영업 이행, 4중 방어선 및 여신 연동](erp-sales-o2c-credit.kr.md) |
| omni-inventory | 8109 / omni_inventory | `inv_*`; 행 수준 인터셉터 없음, 불변 수불 원장 + 행 락으로 마이너스 재고 금지 | Outbox로 inventory-stock-movement-event / inventory-supplier-return-event 발행; 영업·제조 입출고는 동기 Feign | [3. 재고 수불 원장과 이동평균 평가](erp-inventory-valuation.kr.md) |
| omni-manufacturing | 8112 / omni_manufacturing | `manufacturing_*`; @OperLog 제로 | MQ 제로 / Outbox 제로; 자재 출고/완제품 입고/미입고 공급/공정·폐기 전기 모두 동기 Feign | [4. 제조 MRP, 작업지시 및 WIP 원가](erp-manufacturing-mrp-wip.kr.md) |
| omni-finance | 8110 / omni_finance | `fin_*`; FinanceDataPermissionHandler 활성화(여신/결제조건/거래처 환율 6개 테이블 격리) | 재고/구매 이벤트 구독 자동 전기, 영업 이행 전표 동기 조회로 매출채권 발행, 세무 설정 배포 | [5. 총계정원장 자동 전기 및 월말 마감](erp-auto-posting-closing.kr.md) · [6. 채권채무, 여신 및 은행·세무](erp-finance-apar-treasury.kr.md) |
| omni-project | 8113 / omni_project | `prj_*`; ProjectDataPermissionHandler 활성화(프로젝트 멤버 필터링); @OperLog 제로 | MQ 제로 / Outbox 제로; 공수는 관리 원가로 기록, 수익성 조회는 HMAC ProjectProfitDelegation으로 재무 호출 | [7. 프로젝트 WBS, 공수 및 수익성 권한 트리밍](erp-project-profitability.kr.md) |
| omni-hr | 8114 / omni_hr | `hr_*`; @HrAnyDataScope + DEPT_LEADER 직속 부하 축소 활성화; @OperLog 제로 | workflow-domain-event(휴가 콜백)만 구독, 급여 재무 인계는 동기 3단계 프로토콜 | [8. 인사 프라이버시 격리 및 3단계 급여](erp-hr-privacy-payroll.kr.md) |

위 7개 ERP 서비스를 포함한 풀스택 전체 19개 데이터베이스(17개 업무 데이터베이스와 Nacos·XXL-JOB 2개 인프라 데이터베이스, 이 중 14개 업무 서비스가 각자 독립 Outbox를 운영)는 모두 MigrationTargetCatalog에 등록되어 Liquibase로 일괄 증분 마이그레이션 관리됩니다.

![풀스택 19개 DB 통합 마이그레이션 카탈로그 및 Outbox 업무 DB 경계 실증](../images/ko-KR/evidence-erp-outbox-topology.png)

클라우드 콘솔 워크스페이스의 '앱 디렉터리'에서는 모든 ERP 앱이 업무 도메인별로 묶여 제공되므로 실무자가 하위 서비스 경계를 의식할 필요가 없습니다.

![워크스페이스 앱 디렉터리 전경: 7대 ERP 마이크로서비스를 재무·세무, 공급망·영업구매, 제조·프로젝트, 인사·조직, 플랫폼·거버넌스 영역별로 구성](../images/ko-KR/platform-workspace-apps.png)

## 2. 3대 핵심 크로스 서비스 협업 경로

```mermaid
flowchart LR
    CRM["CRM / SRM / 구매"] -- "Outbox 수렴" --> MDM["omni-master (8108)<br/>법인 / SKU / 통합 거래처"]
    MDM -- "master-domain-event" --> DOWN["하위 읽기 전용 프로젝션"]
    SAL["omni-sales (8111)<br/>견적 및 판매주문"] -- "동기 Feign 4중 방어선" --> MDM
    SAL -- "동기 Feign 동결/해제" --> FIN["omni-finance (8110)<br/>총계정원장 / 채권채무 / 여신 / 마감"]
    SAL -- "동기 Feign 예약/출고/반품" --> INV["omni-inventory (8109)<br/>3 물리 버킷 + 이동평균"]
    MFG["omni-manufacturing (8112)<br/>MRP / 작업지시 / WIP"] -- "동기 Feign 출고/완성입고" --> INV
    MFG -- "동기 Feign 실적/폐기" --> FIN
    INV -- "Outbox: stock-movement" --> FIN
    FIN -- "동기 조회로 매출채권 청구" --> SAL
    PRJ["omni-project (8113)"] -. "HMAC ProjectProfitDelegation" .-> FIN
    HR["omni-hr (8114)"] -- "3단계 3지문 인계" --> FIN
```

1. 마스터 데이터 수렴 및 브로드캐스트 경로: 상위 CRM, SRM, 구매가 로컬 Outbox에 기록하면 omni-master가 md_sync_inbox (tenant_id, event_id) 유니크 키로 중복을 제거한 뒤 importSources를 호출해 병합하거나 PENDING 수동 심사 큐로 보냅니다. 이어 MasterDomainEventPublisher가 v2 봉투 이벤트를 하위로 브로드캐스트합니다.
2. 동기식 강일관성 비즈니스 가드레일 경로: 영업 견적 생성의 409 매핑 검증, 주문 확정의 4중 방어선 및 여신 동결, 재고 예약/출고/판매반품, 제조 작업지시 자재출고/완제품 입고, HR 급여 충당 인계는 모두 동기 OpenFeign으로 즉시 승인/거부를 판정하여 비동기 구간에서 발생하는 초과 판매, 여신 초과, 마이너스 재고를 차단합니다.
3. 비동기 신뢰 전기 및 예외 재실행 경로: 재고 이동과 공급업체 반품은 sys_mq_message Transactional Outbox를 통해 omni-finance로 전달되어 불변 총계정원장 전표를 자동 생성합니다. 계정과목 누락, 환율 미등록, 기간 잠금 시에는 fin_posting_exception 큐에 격리되며 설정 보완 후 원래 멱등 키로 재실행합니다.

![재무 관리 개요 화면: 상위 업무 도메인 전표가 총계정원장 전표, 전기 예외, 채권채무 정산 진입점으로 수렴되는 모습](../images/ko-KR/finance-overview.png)

## 3. 아키텍트가 가장 자주 빠지는 4가지 오해

| 흔한 오해 | 실제 엔지니어링 기준 |
|---|---|
| 모든 크로스 도메인 쓰기는 MQ Outbox를 사용한다 | 사실이 아닙니다. omni-sales, omni-manufacturing, omni-project는 업무용 Outbox를 전혀 발행하지 않습니다. 즉시 재고 차감, 여신 동결, 초과 판매 방지가 필요한 동작은 모두 동기 OpenFeign + 명시적 보상 메커니즘을 사용합니다 |
| 영업 출고가 Outbox를 통해 재무에 자동으로 매출채권을 밀어 넣는다 | 영업 출고 시 omni-inventory가 Outbox를 발행해 재무가 재고 원가 전표를 생성하도록 구동합니다. 영업 매출채권 청구서와 적자 매출채권은 omni-finance가 영업 이행 전표를 능동적으로 동기 조회해 생성합니다 |
| 모든 JSON 숫자 필드는 예외 없이 문자열이다 | 재무·자산·재고 등의 금액, 단가, 고정밀 수량 필드만 계약상 10진수 문자열을 사용하며 일반 건수나 정수 필드에 일괄 적용되지 않습니다 |
| sourceActionId는 모든 서비스를 관통하는 만능 멱등 키다 | 각 도메인이 자체 로컬 유니크 인덱스와 Inbox 제약을 유지하므로 재실행 동작과 동시성 격리 경계는 개별 서비스 소스 기준으로 확인해야 합니다 |

## 4. L4–L7 4계층 아키텍처 총괄: 11개 서비스 역량 지도, DB 간 데이터 계보 및 기술 레드라인

### 4.1 L4 비즈니스 아키텍처: 4대 영업·공급망 전초에서 7대 핵심 업무·재무까지(11개 서비스 전체도)

Omni-Stack의 엔터프라이즈 ERP 전체 판도는 **4개 고객·공급망·자산 전방 서비스**(`omni-crm`, `omni-srm`, `omni-procurement`, `omni-asset`)와 **7개 핵심 업무·재무 서비스**(`omni-master`, `omni-sales`, `omni-inventory`, `omni-manufacturing`, `omni-finance`, `omni-project`, `omni-hr`)로 이루어져 총 11개의 독립 데이터베이스 마이크로서비스로 구성됩니다.

| 업무·재무 체인 | 연결 마이크로서비스 | 비즈니스 결과 및 권위 경계 |
|---|---|---|
| **L2C / O2C(리드→영업→수금)** | `crm → master → sales → inventory → finance` | 리드 전환·수주 성공 → 마스터 거래처 병합 → 영업 4중 방어선 및 여신 동결 → 재고 출고 → 재무 동기 조회 청구 및 수금 |
| **S2P / P2P(소싱→구매→자산/재고→지급)** | `srm → procurement → inventory / asset → finance` | 공급업체 포털 온보딩 → 구매 요청 결재·비교 발주 → 독립 품질검사 입고 → 자산 자동 카드 생성 또는 재고 입고 → 재무 무오차 3자 대사 및 결재 지급 |
| **M2I(계획→제조→입고→원가)** | `sales / inventory → manufacturing → inventory → finance` | 주문·안전재고 기반 MRP 순부족 산출 → 자재 출고/공정 실적/독립 품질검사 → 완제품 입고 및 WIP 대체 → 공정·폐기 원가 전기 |
| **R2R 및 조직 경영(총계정/프로젝트/인사)** | `master + project + hr → finance` | 4차원 기초 전환 및 월마감 잠금; 프로젝트 WBS 관리 기준 공수 + HMAC 4계층 수익성 트리밍; HR 프라이버시 축소 + 3단계 3지문 급여 인계 |

### 4.2 L6 데이터 아키텍처: DB 간 전표 → 3 물리 버킷 → 불변 총계정원장 계보(ER)

```mermaid
erDiagram
    MD_PARTNER_AND_SKU ||--o{ SALES_AND_PROC_DOCS : "referenced_by_id"
    SALES_AND_PROC_DOCS ||--o{ INV_LEDGER_AND_BUCKETS : "mutates_physical_stock"
    INV_LEDGER_AND_BUCKETS ||--o{ FIN_POSTING_INBOX : "outbox_stock_movement"
    FIN_POSTING_INBOX ||--|| FIN_GL_VOUCHER : "posts_immutable_gl"
    FIN_POSTING_INBOX ||--o| FIN_POSTING_EXCEPTION : "queues_on_missing_rule"
    FIN_GL_VOUCHER ||--o{ FIN_SUBLEDGER_AR_AP : "reconciles_subledger"

    MD_PARTNER_AND_SKU {
        bigint tenant_id
        bigint legal_entity_id
        varchar unified_code UK
    }
    INV_LEDGER_AND_BUCKETS {
        bigint tenant_id
        decimal on_hand_qty "on-hand bucket"
        decimal reserved_qty "reserved bucket"
        decimal in_transit_qty "in-transit bucket"
        decimal moving_avg_cost "moving weighted avg unit cost"
    }
    FIN_GL_VOUCHER {
        bigint id PK
        bigint tenant_id
        varchar period_key "yyyy-MM monthly close lock"
        varchar source_action_id UK "idempotent source key"
        tinyint immutable "no physical edit after posting, red-ink reversal only"
    }
```

### 4.3 L7 기술 아키텍처: 업무·재무 일체화의 5대 필수 가드레일

1. **크로스 DB XA 분산 트랜잭션 금지**: 고동시성 초과 판매·여신 초과·마이너스 재고 방지는 동기 OpenFeign + 행 락 + 낙관적 락으로 처리하고, 회계 전기·자산 카드 생성·마스터 데이터 동기화는 Transactional Outbox + 하위 Inbox 고유 키 멱등 수렴을 사용합니다.
2. **전기 완료 전표 불변 + 적자 역분개**: 7종 통제 보조원장 전표는 총계정원장 모듈에서 수동 직접 역분개하거나 삭제할 수 없으며, 반드시 원천 업무 모듈이 역방향 적자 전표를 발행해 역분개를 구동함으로써 총계정원장과 보조원장의 영구 일치를 보장합니다.
3. **4차원 기초 전환 잠금(Cutover Lock)**: 재고 기초, 채권채무 기초, 고정자산 기초, 미결 주문 임포트가 모두 시산표 균형 검증을 통과한 뒤 `/cutover/{key}/activate`로 기준선을 잠그며, 잠금 이후 기초 데이터 소급 수정을 차단합니다.
4. **통화 필드 십진수 문자열 계약**: 재무, 자산, 구매 입고 원천 단가·금액의 서비스 간 JSON 전송은 반드시 십진수 문자열(Decimal String)을 사용하며 JSON 부동소수점을 금지합니다.
5. **예외 큐 재실행 가능성**: 재무 자동 전기 중 계정과목 누락, 환율 미등록, 회계 기간 미개방이 발생해도 전표를 절대 유실하지 않고 `fin_posting_exception`에 격리한 뒤 원래 멱등 키로 원클릭 재실행합니다.

## 5. 같은 주제의 11편 업무·재무 심층 아키텍처 가이드

### 고객 관계, 공급망 및 고정자산
1. [CRM 영업 파이프라인, 6계층 보안 방어선 및 4계층 아키텍처](erp-crm-pipeline-and-security.kr.md)(연계 실습: [CRM 영업 파이프라인 튜토리얼](usage-crm.kr.md))
2. [SRM 공급업체 전체 생명주기, 포털 Saga 및 4계층 아키텍처](erp-srm-lifecycle-and-portal-saga.kr.md)(연계 실습: [SRM 및 공급업체 포털 튜토리얼](usage-srm.kr.md))
3. [구매 전체 흐름(P2P) 아키텍처, 애그리거트 권한 및 서비스 간 경계](erp-procurement-p2p-boundaries.kr.md)(연계 실습: [구매 전체 흐름 튜토리얼](usage-procurement.kr.md))
4. [고정자산 전체 생명주기, 원자 점유 및 4계층 아키텍처](erp-asset-lifecycle-and-occupancy.kr.md)(연계 실습: [고정자산 관리 튜토리얼](usage-asset.kr.md))

### 7대 핵심 업무·재무 메커니즘
5. [2. 영업 이행(O2C), 주문 4중 방어선과 거래처 여신 연동](erp-sales-o2c-credit.kr.md)(연계 실습: [영업 관리 튜토리얼](usage-sales.kr.md))
6. [3. 재고 수불 원장, 3 물리 버킷과 이동가중평균 평가](erp-inventory-valuation.kr.md)(연계 실습: [창고 및 재고 관리 튜토리얼](usage-inventory.kr.md))
7. [4. 제조 실행: MRP 순부족량, 작업지시 흐름과 WIP 원가](erp-manufacturing-mrp-wip.kr.md)(연계 실습: [제조 실행 튜토리얼](usage-manufacturing.kr.md))
8. [5. 재무 총계정원장: 자동 전기, 불변 전표, 기초 전환과 월말 마감 잠금](erp-auto-posting-closing.kr.md)(연계 실습: [재무 및 월마감 튜토리얼](usage-finance.kr.md))
9. [6. 채권채무 정산, 무오차 3자 대사, 여신 자금풀과 은행·세무 대사](erp-finance-apar-treasury.kr.md)(연계 실습: [재무 및 월마감 튜토리얼](usage-finance.kr.md))
10. [7. 프로젝트 원가회계: WBS, 관리 기준 공수와 HMAC 4계층 수익성 트리밍](erp-project-profitability.kr.md)(연계 실습: [프로젝트 관리 튜토리얼](usage-project.kr.md))
11. [8. 인적자원: 계정 분리, 프라이버시 축소와 3단계 3지문 급여](erp-hr-privacy-payroll.kr.md)(연계 실습: [인적자원 관리 튜토리얼](usage-hr.kr.md))
