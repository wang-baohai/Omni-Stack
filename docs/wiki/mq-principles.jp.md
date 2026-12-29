# 1. 統合MQ管理：「あとで処理する」を理解する

操作記録を共通の検索先へ届けるなど、利用者を待たせず後で処理したい仕事があります。メッセージキュー（MQ）は、送り手が仕事を残し、別の側が後から受け取る仕組みです。双方が同時に稼働する必要を減らしますが、待機、失敗、重複、調査への対策が必要です。

## 荷物の発送に例える

| 用語 | 例え | 本工程の例 |
|---|---|---|
| 生成側 | 仕事を作る送り主 | 業務サービスや操作ログ生成側 |
| Broker | 荷物を受け取り転送する中継所 | RocketMQ |
| 消費側 | 荷物を受け取り仕事をする側 | Baseの操作ログ消費側 |
| Outbox | 送り主自身の発送待ち一覧 | 各サービスのローカルsys_mq_message |
| 中継処理 | 一覧から受け取り発送する係 | XXL-JOBが起動するメッセージ中継 |

OutboxはBroker内のキューではなく、管理画面も配送経路そのものではありません。送信記録、再試行、デッドレターを確認できますが、業務完了は消費側の結果を調べる必要があります。

![統合メッセージ記録管理画面：テナントと状態別に Outbox 送信記録、失敗再試行、デッドレター入口を確認する](../images/ja-JP/platform-mq-messages.png)

## 最初に意図を保存する理由

業務保存後に直接MQへ送ると、業務はコミットしたのに送信だけ失敗する場合があります。先に送れば、送信済みでも業務がロールバックする場合があります。Outboxでは、同じ有効なローカルトランザクションで業務と送信予定を一緒に保存し、後で発送します。

同じデータソース、有効な一つのトランザクション、適切なプロキシ呼び出しが前提です。sendという名前のメソッドだけでは原子性を証明できません。操作ログ生成側は送信例外を捕捉するため、全業務経路への保証にも使えません。

```mermaid
flowchart LR
    subgraph TX["同一ローカル DB 取引"]
        BIZ["1. 業務テーブル書込<br/>MDM / 入荷伝票など"] --> OUTBOX["2. sys_mq_message<br/>状態 = PENDING"]
    end
    OUTBOX --> RELAY["3. mqRelayHandler<br/>XXL-JOB 定期再試行"]
    RELAY --> BROKER["4. RocketMQ Broker"]
    BROKER --> CONSUMER["5. 下流コンシューマー<br/>Inbox 冪等重複排除"]
    RELAY -. "max_retry 超過" .-> DLQ["DEAD_LETTER<br/>画面で手動再送/スキップ"]
```

![トランザクショナル Outbox コンポーネント構造：業務データ書き込みと sys_mq_message 保存を同一トランザクションでコミットする](../images/ja-JP/evidence-common-mqlog-outbox.png)

::: tip フルスタック ERP 実戦ケース
操作ログに加えて、Omni-Stack の [マスターデータサービス間非同期同期](mdm-event-sync-inbox.jp.md) や [購買入荷→固定資産カード自動作成](erp-architecture-panorama.jp.md) もすべてこの omni-common-mqlog Outbox 基盤の上に構築されています。
:::

## 読む順序

[ツールと責任](mq-design.jp.md)、[Outbox保存](mq-outbox.jp.md)、[中継と冪等な消費](mq-relay.jp.md)、[画面と復旧](mq-practice.jp.md)、[拡張と検証](mq-extension.jp.md)へ進みます。必要なソースは本文に掲載します。

一覧への保存、送信、消費の完了は別の段階です。信頼性のある配送でも重複が完全になくなるわけではありません。
