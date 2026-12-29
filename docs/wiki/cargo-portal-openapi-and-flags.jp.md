# 5. 代理店ポータル・OpenAPI・6 つのテナント級機能フラグ

航空貨物では、外部フォワーダーへの便利なセルフブッキング・運賃試算機能、外部 ERP / フォワーダーシステム向けの標準 OpenAPI 連携チャネル、さらに移行期における航空会社ごとのルール差異対応を同時に満たす必要があります。本章では omni-booking の外部アイデンティティ分離アーキテクチャ、OpenAPI 検証コア共通化、6 つのテナント級機能フラグのセキュリティ設計を解説します。

## 一、外部代理店ポータルの二重分離設計

SRM サプライヤーポータルと同様、貨物代理店が航空会社内部の承認コンソールへ直接アクセスできてはなりません。本プラットフォームはルート・権限・サーバー側データ紐付けの 3 層で厳格な分離を実装しています。

```mermaid
flowchart LR
    U["CARGO_AGENT アカウント<br/>booking:portal:access のみ保持"] --> ROUTER["フロントエンド独立ルート<br/>/agent-portal"]
    ROUTER --> CTRL["BookingPortalController<br/>/api/booking/portal/**"]
    CTRL --> GUARD["AgentPortalAccessGuard<br/>bkg_agent_portal_user.status=ACTIVE を検証"]
    GUARD --> BIND["権威アイデンティティを固定<br/>agentCode=AGT001 / accAgentCode=SH0001"]
    BIND --> ENGINE["BookingValidationEngine<br/>12 段階検証コアを再利用"]
```

1. 権限の完全非交差：シードスクリプト scripts/sql/seed/cargo-permissions.sql は SUPER_ADMIN/CARGO_CONTROLLER 管理メニューから booking:portal:access を明示除外する一方、CARGO_AGENT には booking:portal:access のみを付与します。代理店が `/api/booking/approve/**` や `/api/booking/cba/**` を手動呼び出ししても @PreAuthorize が即座に HTTP 403 で遮断します。
2. バックエンドによる権威アイデンティティ上書き（クライアント入力を一切信頼しない）：すべてのポータルリクエストは最初に AgentPortalAccessGuard を通過し、bkg_agent_portal_user からログイン user_id の存在と status = ACTIVE を確認したうえで、DB の agent_code / acc_agent_code で検索条件および起票帰属フィールドを強制上書きします。これにより、リクエスト改ざんによる他代理店成りすましや水平権限昇格を完全に遮断します。
3. イベント駆動のポータル内通知：起票、SS/UU 承認、無番号 ALLOCATE_SS/ALLOCATE_NN、単票・連動振替（TRANSFER/CASCADE_TRANSFER）はいずれも BookingPostProcessConsumer が自動的に bkg_portal_notification へ書き込み、ポータル「ポータル通知」タブで即座に確認・既読化できます。

![代理店ポータル通知の実画面：権威代理店アイデンティティに基づき承認・配分・振替通知をリアルタイム配信](../images/ja-JP/cargo-agent-portal-notify.png)

## 二、OpenAPI チャネル：単一検証コア共有によるルール乖離ゼロ

外部フォワーダーシステムや連携ハブ向けの `/api/booking/open/**`（booking:open:read / booking:open:write 権限で保護）は簡易版ロジックを別実装するのではなく、管理コンソール・代理店ポータルと完全に同一の BookingValidationEngine 12 段階検証・即時算定コアを共有します。Web 管理画面、代理店ポータル、OpenAPI のいずれから起票されても以下が 100% 一致します。
- IATA Mod-7 と 112 伝票番号帯の帰属防御線；
- 禁輸ルール（REX）、カットオフ/継越 MCT、CRM 代理店与信、チャーター保護；
- RFS トラック自動補完と添付検証、契約クォータ、自動確定判定。

## 三、6 つのテナント級機能フラグとオンデマンド・ワークフロー分離

航空会社のシステム切替初期には一時的な互換要件（旧伝票検証の一時バイパス、外部承認フロー連携前のローカル即時反映など）が生じます。omni-booking は bkg_config_flag にテナント分離された 6 つの機能フラグを定義し、「既定全オフ（enabled = 0）＋ Flowable への強依存ゼロ」を貫いています。

| フラグキー（flag_key） | 既定値 | 有効化時の実行仕様 | 本番セキュリティ推奨 |
|---|---|---|---|
| SPC_BOOKING_FLIGHT_DEP_SS | 0（オフ） | 出発済み便の時間ウィンドウ検証をスキップ（承認・振替・変更・補填・無番号 24h・備考修正 48h を未出発扱い） | 過去データ補完や結合演習時のみ一時有効化 |
| SPC_BOOKING_SALES_POLICY_EXTERNAL_VALIDATION | 0（オフ） | ローカルの便ポリシー開閉のみ参照し、omni-pricing との外部積集合を取らない | 運賃とスペースポリシーの整合性維持のため本番はオフ維持 |
| SPC_AGENT_TICKET_SKIP_VALIDATION | 0（オフ） | 新規・修正・無番号割当で 112 伝票帰属チェックをスキップ | 番号帯の不正利用防止のため本番長期有効化は厳禁 |
| SPC_AGENT_TICKET_USE_INTERNAL | 0（オフ） | 112 伝票検証で内部精算番号帯チャネルを優先使用 | 航空会社の精算アーキテクチャに応じて設定 |
| SPC_BOOKING_CHANGE_TRIGGER_WORKFLOW | 0（オフ） | 変更承認ワークフロー起動をスキップし、APPLYING 状態で航控手動処理へ留める | omni-workflow 未導入時に必要に応じ有効化 |
| SPC_BOOKING_ENABLE_WORKFLOW_APPROVAL | 0（オフ） | ワークフローを省き申請トランザクション内で即時適用し AGREED に更新 | 二段階承認不要な小規模演習環境のみに限定 |

- Flowable 非侵入：omni-booking には Flowable ランタイムや omni-common-workflow への強結合を持ち込まず、承認フローのオーケストレーションは独立マイクロサービス omni-workflow（8103）へ完全に分離し、フラグと信頼メッセージで疎結合連携します。

![ルールとフラグ設定の実画面：既定オフの 6 テナント互換フラグと禁輸・自動確定ルールを一元管理](../images/ja-JP/booking-approve-rules.png)

![航空貨物 6 つのテナント機能フラグのシード定義実測](../images/ja-JP/evidence-cargo-booking-flags-sql.png)

## 関連ドキュメント

- 前章：[4. CBA プレロードスナップショット・FBL/4 電文・オフロード収益繰越](cargo-cba-fbl-and-pull-goods.jp.md)
- 画面実践：[航空貨物チュートリアル（四）：代理店ポータルと承認・機能ルール](usage-cargo-portal-rules.jp.md)
- 完全契約：[航空貨物ブッキング領域エンジニアリング事実](../cargo-booking.jp.md)
