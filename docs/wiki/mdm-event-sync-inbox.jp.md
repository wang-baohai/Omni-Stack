# Hub-and-Spoke イベント収束：Outbox + RocketMQ + md_sync_inbox

本稿では、Omni-Stack のマスタデータ非同期収束パイプラインにおける送信側 Transactional Outbox、受信側 md_sync_inbox 一意キー冪等制御、および競合レビューキュー機構を詳解し、業務ドメインの DB 自律化後に生じる「手動二重入力の排除」「重複マスタ生成の防止」「同名競合時の無断上書き防止」の3課題をどう解決するかを示します。

## 1. 業務ドメインからマスタハブへイベントを安全に収束させる仕組み

CRM・SRM・購買がそれぞれ独自の業務テーブルを保持するなら、ユーザーが顧客や品目を新規登録したときに二度手間の再入力なしでマスタデータハブに標準レコードと ACTIVE ソースマッピングを自動生成するにはどうすればよいでしょうか？さらに、メッセージが10回再送されても重複顧客が10件作られず、同名・同税番号の競合時に既存データを無断上書きしない保証はどう作るのでしょうか？

Omni-Stack の答えは 「送信側 Transactional Outbox + 受信側 4 つの独立コンシューマーグループ + md_sync_inbox 一意キー冪等制御 + 信用コード優先マージ + master-domain-event アウトバウンド配信」 です。上流（CRM／SRM／購買およびワークフローコールバック）はローカル同一トランザクションで業務テーブルと sys_mq_message に書き込み、XXL-JOB のリレーが RocketMQ へ配信します。マスタ側の 4 つの独立コンシューマーグループはまず明示的にテナントコンテキストを確立して受信トレイで重複排除し、初回イベントを統一社会信用コード優先でマージ登録または md_match_review(PENDING) レビューへ振り分け、取引先登録・変更承認コールバックを PartnerWorkflowConsumer 経由で冪等に反映したうえで、MasterDomainEventPublisher から master-domain-event へ v2 エンベロープのアウトバウンドイベントを配信して下流へ通知します。

```mermaid
sequenceDiagram
    participant SRC as CRM/SRM/購買/Workflow
    participant OUT as sys_mq_message
    participant MQ as RocketMQ
    participant CON as 4 独立コンシューマーグループ
    participant INB as md_sync_inbox
    participant MDM as マージ・承認反映 & v2 配信

    SRC->>OUT: 同一TXで業務表と Outbox PENDING 書込
    OUT->>MQ: XXL-JOB mqRelayHandler が非同期配信
    MQ->>CON: ソースドメイン別の独立グループが取得
    CON->>INB: テナント設定後に受信トレイ一意キー挿入
    alt 重複 eventId (DuplicateKeyException)
        INB-->>CON: 冪等スキップして即返却
    else 初回イベント
        CON->>MDM: 信用コード優先マージ／承認反映、競合は PENDING レビューへ
        MDM->>MQ: MasterDomainEventPublisher が master-domain-event (v2) を配信
    end
```

## 2. ソースコード直撃：受信トレイ重複排除と明示的テナントコンテキスト

バックグラウンドの MQ 消費スレッドには HTTP ヘッダも JWT フィルタも存在しません。そのため MasterSourceSyncServiceImpl は、まずメッセージ内の明示的な tenantId を ServiceIdentityContext にセットし（スレッド再利用によるテナント混入を防ぐため finally で必ず clear()）、そのうえで md_sync_inbox の (tenant_id, event_id) 一意インデックスで冪等性を担保します。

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

::: tip なぜ競合時に「上書き更新」ではなく「レビューキュー退避」を選ぶのか？
CRM 顧客と SRM 仕入先の名称が酷似していてもコードが競合している場合、機械が勝手に統合すると無関係な2社の売掛金と買掛金が混ざり大惨事になります。importSources の競合判定ロジックを再利用して md_match_review(PENDING) へ振り分け、マスタ管理者がワンクリックで裁定する設計こそエンタープライズ級ガバナンスの王道です。
:::

![ソースマッピングと競合レビューキューの実画面：競合のないレコードを自動収束し、曖昧な衝突は決して無断上書きせず手動レビューキューへ退避](../images/ja-JP/master-source-mapping.png)

![取引先審査デスクの実画面：二段階オンボーディングと機密項目変更の承認コールバックを集中的に処理](../images/ja-JP/master-partner-review.png)

## 3. 実機検証ガイド

ソースマッピングのレビューキューと手動インポートダイアログの実操作を確認するには、[マスタデータ・参照データガバナンスチュートリアル](usage-master.jp.md) をご覧ください。
