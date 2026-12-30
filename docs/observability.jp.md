# Omni-Stack 可観測性の運用とメンテナンス

本書はメトリクス、追跡、構造化ログ、アラートと SLO の現在の工程境界を定義します。観測機能は既定で無効で、アプリ起動の前提条件ではありません。

概念、七つのダッシュボード、収集対象、ログ、実トレース、アラート画面の図解は [Wiki の可観測性章](wiki/observability-principles.jp.md)にまとめています。

## 1. データフローと境界

| シグナル | アプリケーション出口 | ローカルバックエンド | クエリ入口 |
|---|---|---|---|
| メトリクス | /actuator/prometheus；マイグレーター終了時プッシュ | Prometheus / Pushgateway | Grafana / Prometheus |
| Trace | OTLP HTTP、W3C traceparent | OTel Collector → Tempo | Grafana Explore |
| ログ | ECS JSON stdout | Alloy → Loki | Grafana Explore |
| アラート | Prometheus rules | Alertmanager | Alertmanager / 外部 receiver |

X-Trace-Id は旧クライアントとログ検索のための互換レスポンスヘッダーにすぎません。トレーシング有効時は現在の Micrometer/OTel traceId に等しく；サービス間伝播は W3C traceparent を正とします。Gateway はクライアントが偽装した身分ヘッダーを引き続き上書きしますが、標準の Trace コンテキストは破壊しません。

管理エンドポイントは Gateway を経由しません。Compose では業務アプリケーションポートはコンテナ内で 8080 に統一されますが、Actuator は独立した管理ポート MANAGEMENT_SERVER_PORT（18 サービスに 19900〜19917 を割り当て、auth/base/gateway/workflow/crm/srm/procurement/asset/master/inventory/finance/sales/manufacturing/project/hr/flight/pricing/booking に対応）を使用し、両者は共有しません。管理ポートは内部 Compose ネットワーク経由で Prometheus のみがスクレイプし（observability/prometheus/prometheus.yml は合計 18 個のアプリターゲット）、ホストにはマップされません。Gateway のビジネスポートを除き、サービスのホストポートはすべて 127.0.0.1 にバインドされます。本番ではネットワーク分離を引き続き適用し、Actuator 認証を有効化してください。

## 2. 起動と停止

observability profile と明示的な出力設定が観測機能を制御し、既定は無効です。有効化しても業務ポートを変更しません。管理入口を公開してはなりません。メトリクスは独立した management ポートを使い、業務ポートの 404 はメトリクス欠如の証拠ではありません。起動・ポート・正常性確認と安全な停止は [Docker デプロイガイド](docker-deployment.jp.md) と [可観測性の導入と障害調査](wiki/observability-practice.jp.md) を参照してください。

## 3. ダッシュボードとメトリクス契約

Grafana は 7 つの読み取り専用ダッシュボードを自動ロードします：Platform Overview、Service RED（20 パネル、汎用 RED パネル 3 個 + ERP 業務観測パネル 17 個）、JVM and Pools、Feign Clients、MQ and Outbox（5 パネル）、Workflow、Database Migrations。JSON は observability/grafana/dashboards/ に、データソースとダッシュボード provider は observability/grafana/provisioning/ にあります。

下図は、Grafana が自動ロードする Platform Overview プラットフォーム総覧ダッシュボードの実画面です。

![Grafana プラットフォーム総覧オブザーバビリティダッシュボード](images/ja-JP/monitor-platform.png)

Alloy は Docker ラベル com.docker.compose.project でログ対象を絞り込み、現在の Compose プロジェクトのログだけを収集します。フィルタ値は COMPOSE_PROJECT_NAME に由来する OMNI_COMPOSE_PROJECT から取得し、`docker compose -p <name>` または明示的な COMPOSE_PROJECT_NAME に従います。Docker discovery はコンテナのメタデータを検出しますが、ログ収集は絞り込み後に行い、他の Compose プロジェクトのログを収集しません。

許可されるメトリクスラベルは次のみです：service.name、environment、instance、HTTP method/route template/status、exception class、MQ destination/result、およびコード内の閉じた列挙 operation/status。データベースマイグレーション情報はリポジトリ管理下の schema version を追加で使用できます。tenantId、userId、username、businessKey、生の URL、リクエストボディ、メッセージボディ、動的 SQL、テーブル名、接続アドレスをラベルに入れてはいけません。新しいラベルはまず値集合が固定であることを証明し、カーディナリティ上限を評価しなければなりません。

現在のカスタム Outbox メトリクス：

- omni_mq_outbox_messages{status}：pending/sent/failed/dead_letter の数量。
- omni_mq_outbox_oldest_age_seconds：最も古い pending/failed メッセージの経過時間。
- omni_mq_outbox_operations_total{destination,result}：enqueued/sent/retry/dead_letter の結果。

その他のカスタムメトリクス：

- omni_job_registrations_total{result}、omni_job_executions_total{result}：XXL-JOB 登録とユーザータスク実行の結果。
- omni_workflow_start_operations_total{result}、omni_workflow_approval_operations_total{result}：プロセス起動と承認の結果。
- omni_workflow_approval_backlog、omni_workflow_approval_duration_seconds、omni_workflow_process_duration_seconds：未処理バックログ、単一承認処理、プロセスのエンドツーエンド所要時間。
- omni_procurement_workflow_start_retries_total{result}：購買申請の Workflow 起動リトライ結果。
- omni_procurement_receipt_quality_lines_total{status}：提出後の品質検査状態の変化。独立品質検査の入庫確認は pending、品質検査結論は released または rejected を記録します。Service RED の購買入庫品質検査パネルは累計行数を表示します。
- omni_procurement_receipt_quality_denials_total{result}：独立品質検査の職責検証による拒否回数で、理由は actor_unverified または same_actor です。リクエスト TraceId で対応する構造化ログを照会します。
- omni_inventory_issue_rounding_total{result}：残高ゼロ出庫で提出済みの端差吸収 absorbed と評価拒否 rejected の回数。Service RED の在庫残高ゼロ出庫端差パネルは 2 種類の結果を表示します。
- omni_procurement_purchase_returns_total{result}：購買返品伝票のステータス遷移と交換補充発注の結果件数。
- omni_finance_supplier_payment_transitions_total{result}、omni_finance_project_payment_transitions_total{result}：仕入先支払とプロジェクト支払の承認遷移および支払結果の件数。
- omni_hr_leave_workflow_total{result}：HR 休暇専用ワークフローの起動、コールバック、リトライ結果の件数。
- 在庫期首は Service RED の HTTP 指標を再利用します。Grafana で omni-prometheus を使い、Finance /api/finance/opening/inventory と Inventory /api/internal/inventory/openings で POST トラフィックを絞り込みます。期首受領は元行と証憑を保持し、Loki は「在庫期首インポート済み」と Trace で在庫受領を照会します。業務ルールは [在庫事実ドキュメント](inventory.jp.md) と [財務事実ドキュメント](finance.jp.md) を参照してください。
- 往来期首は Service RED の Finance /api/finance/opening/subledger で実際のトラフィックと遅延を確認します。Tempo で同一リクエストの Master 顧客と SRM サプライヤー検証を照会します。売掛買掛差額と明細欠落の阻塞は財務照合入口が表示し、具体的な元伝票はバッチ受領から照会します。ルールは [財務事実ドキュメント](finance.jp.md) を参照してください。
- 固定資産期首は Service RED で Asset /api/asset/asset/opening、Finance /api/finance/fixed-assets/opening の実際のトラフィックと遅延を確認します。Tempo で実物カードと法人照合を特定し、差異と元証憑は Finance の期首受領から遡及します。ルールは [固定資産事実ドキュメント](asset.jp.md) と [財務事実ドキュメント](finance.jp.md) を参照してください。
- 全体切替は Service RED で /api/finance/opening/cutover/{cutoverKey}/verify と /activate を確認します。Tempo は同一の切替リクエストで Finance、Inventory、Procurement と Sales を関連付けます。帳簿の阻塞理由、照合者、ソースキーと証憑ウォーターマークは Finance の切替結果から読み取ります。詳細は [財務事実ドキュメント](finance.jp.md) と [自動仕訳起票と期末締め](wiki/erp-auto-posting-closing.jp.md) を参照してください。
- 未結購買と販売はそれぞれ Service RED の /api/procurement/purchase-order/opening、/api/sales/order/opening でインポートのトラフィックと遅延を確認します。バッチ受領で元注文、実際の新規注文と残数量を特定し、同一リクエストの Tempo Trace でサプライヤー、マスターデータと権限照合を照会します。ルールは [購買事実ドキュメント](procurement.jp.md) と [販売事実ドキュメント](sales.jp.md) を参照してください。
- omni_finance_stocktake_pending_items{direction} と omni_finance_stocktake_pending_amount{direction,currency} はそれぞれ現在の処理待ち件数と通貨別残高を集計します。Service RED の棚卸処理待ちパネルは GAIN、LOSS 別に表示し、通貨は Finance の omni.finance.stocktake-observation-currencies 設定で既定は CNY です。財務ワークベンチの棚卸処理待ちページで個別レコードを照会し、計上異常ページのソースアクションで遅延または科目未有効のイベントを特定します。
- omni_finance_stocktake_resolutions_total{result} は二次証憑の提出または復旧待ち例外の登録後に記録し、Service RED の棚卸処理パネルは posted と posting_failed を表示します。ワークベンチの処理詳細は元リクエストと障害を保持し、Loki では omni-finance サービスとリクエスト ID で「棚卸二次証憑処理待ち」を照会します。ルールは [ワークフロー事実ドキュメント](workflow.jp.md#63-erp-棚卸差異処理モデル) と [財務事実ドキュメント](finance.jp.md) を参照してください。
- omni_manufacturing_quality_decisions_total{result}：独立品質検査試行で提出済みの結論 recorded、同一作業指図の操作者衝突 same_actor、信頼できない操作者の欠落 actor_unverified。Service RED の製造指図独立品質検査パネルは結果件数を表示します。
- omni_manufacturing_operation_cost_total{result} は製造工程コストの実際の状態提出後に pending_cost、posted と posting_failed を記録します。Service RED の製造工程コストパネルは結果を表示します。指図コストページはレートスナップショットと証憑を保持します。Loki は omni-manufacturing サービス、ソースアクションと「工程計上処理待ち」で失敗を特定します。
- omni_finance_payroll_payment_total{result} は給与支払承認の受領または実際の出金提出後に approved、rejected、cancelled、confirmed を記録し、別途計上拒否 execution_failed を記録します。Service RED の給与支払結果パネルで照会できます。財務ワークベンチは元バッチと証憑を保持し、Loki は omni-finance サービスと「給与支払」で対応するバッチまたは Trace を特定します。
- omni_finance_bank_reconciliation_total{operation,result} は銀行ファイルのインポート、再利用、衝突と拒否、および照合、取消と衝突処理の提出結果を集計します。omni_finance_bank_reconciliation_pending{status} は現在の未達と処理待ち差異を示します。Service RED の銀行照合と未達パネルで照会できます。Loki は omni-finance と「銀行照合アクション」でバッチ番号または流水記録 ID を照会します。
- omni_hr_payroll_input_batches_total{result} は給与入力の封緘 frozen、元バッチ再利用 reused、元プレビュー無効化 stale と同一キー衝突 conflict を記録します。Service RED の給与入力バッチパネルは結果を表示します。HR ワークベンチは法人、期間、承認根拠とソースダイジェストを保存し、Loki は omni-hr と「給与入力バッチ封緘済み」で元バッチ ID を照会します。
- Service RED の「外部税務設定と受領書照合」パネルは omni_finance_tax_configuration_total{result}、omni_finance_tax_receipt_total{result} と omni_erp_tax_snapshot_total{direction,result} を使用します。財務公開、ソーススナップショットと受領状態はいずれも低カーディナリティフィールドで表示します。Loki は omni-finance と「外部受領書照合記録済み」で元受領書 ID、衝突 ID と Trace にドリルダウンします。伝票バッチ、外部票号と原本参照は指標ラベルにしません。
- 同一パネルのバッチ照合は omni_finance_tax_reconciliation_total{result} を使用し、aligned と review_required を表示します。Loki はレポートの inputSha256 で ERP 照合時点、結果と Trace を特定できます。
- Service RED の「外部受領書計上」は omni_finance_tax_posting_total{result} を読み取ります。recovery_pending は支払済みで回収待ちの貸項登録を記録し、recovery_refund と recovery_offset は実際に入金された返金と控除を記録し、settlement_reused と settlement_rejected はそれぞれ同一決済アクションの再利用と業務検証拒否を記録します。未収残高、元支払と実際の決済は財務照合と受領書明細から照会します。Loki では omni-finance サービスの計上確認または拒否ログで受領書 ID、証憑 ID と Trace を照会します。
- Service RED の「プロジェクト収益集計」は omni_finance_project_profit_accounting_total{result} の read、review、unavailable を読み取ります。Loki は omni-finance の帰属確認待ちまたはソース一時利用不可ログでプロジェクト、期間と Trace を特定します。
- omni_inbox_operations_total{destination,result}：6 つの業務サービス（SRM、調達、資産、マスターデータ、在庫、財務など）および omni-common-service 共有コンポーネント InboxMetrics の Inbox 成功または Broker リトライのトリガー結果。
- MQ and Outbox の「Inventory receipt processing」は omni_inbox_operations_total{destination="inventory-warehouse-receipt",result} を使用し、入庫待ち waiting_receipt、自動継続 recovered、失敗 failed と再試行 retry を表示します。Inventory のローカル受信記録と warehouseReceiptRetryHandler のスケジュール受領で元イベントを照合し、Loki は omni-inventory と「倉庫品質検査継続」で処理結果を特定できます。
- omni_db_migration_operations_total{result}、omni_db_migration_duration_seconds、omni_db_schema_version_info{version}：一回限りのマイグレーターが終了時にプッシュする結果、所要時間、管理下のマニフェストバージョン。

Outbox 作成時に実際の traceId を producer_trace_id として保存し、送信時に omniProducerTraceId と omniMessageId メッセージヘッダーでコンシューマーに渡します；履歴に送信側 traceId が欠けていても正常に配信できます。リレーは配信ごとに新しい relay span を作成し、ログには msgId、producerTraceId、relayTraceId と固定の destination/result のみを出力します；Asset Consumer はメッセージヘッダーから関連フィールドを取り出し、msgId、producerTraceId と自身の consumerTraceId を記録します。どちら側も payload、テナント、ビジネスキーを出力しません。msgId により送信側ログからリレーと受信側ログへジャンプし、それぞれ対応する Trace を照会できます。

### Alertmanager UI の境界

alertmanager-ui は公式 v0.30.1 の Elm ソースから4言語の UI を構築し、同じ alertmanager:9093 バックエンドへプロキシします。ホスト入口は 127.0.0.1:9093 のままで、バックエンドから同じポートを重複公開しません。UI パスは /zh-CN/、/en-US/、/ja-JP/、/ko-KR/ で、言語を切り替えても hash ルートとフィルターを維持します。API フィールド、ラベル、状態の列挙値、レシーバー名は原値を保持し、曜日設定も上流の英語プロトコル値で保存します。ビルドは上流アーカイブの SHA-256 を固定し、Apache-2.0 の LICENSE/NOTICE を保持します。文案の欠落や構造パッチの不一致があれば失敗します。アラート操作と画像は [アラートと目標](wiki/observability-alerts.jp.md) と [導入と障害調査](wiki/observability-practice.jp.md) を参照してください。業務サービスや公開管理入口の追加ではありません。

## 4. アラートと閾値キャリブレーション

observability/prometheus/alerts.yml にはサービス利用不可、5xx、P95/P99、コネクションプール、Outbox バックログ/デッドレター、Workflow/XXL-JOB/Inbox の失敗、ディスク、コンテナ再起動、メモリ、JVM デッドロックのルールが含まれます。ファイル内の 5%、1 秒、2 秒、85%、5 分などはすべてローカル例であり、本番の約束ではありません。

本番リリース前に必ず：

1. 少なくとも 7 日間の代表的トラフィックでベースラインと日次/週次サイクルを計算する。
2. サービスごとに異なるレイテンシとエラーバジェットを設定し、1 つのグローバル閾値が差異を隠すのを避ける。
3. 実際の Alertmanager receiver、オンコール、エスカレーションポリシーを設定する；認証情報は Secret 管理からのみ取得し、リポジトリにコミットしてはいけない。
4. service down、5xx、Outbox デッドレター、receiver 失敗を訓練する。
5. 閾値の責任者、キャリブレーション日、次回レビュー日を記録する。

下図は、リポジトリ内の observability/prometheus/alerts.yml アラートルールと alloy/config.alloy ログ収集フィルタ設定を検証したものです。

![Prometheus アラートルールと Alloy ログ収集設定のソース証拠](images/ja-JP/evidence-observability-slo-alerts.png)

## 5. SLO テンプレート

各本番サービスは以下のテンプレートをコピーし、ビジネスとプラットフォームが共同で確認します：

| フィールド | 例 | 必須説明 |
|---|---|---|
| サービス/ユーザージャーニー | omni-procurement / 購買申請の提出 | ユーザー成果で命名 |
| SLI | 成功した非 5xx リクエスト / 有効リクエスト | ヘルスチェックとクライアントキャンセルを明示的に除外 |
| 目標 | 30 日 99.9% | 例をそのまま写してはいけない |
| レイテンシ目標 | P95 < 800ms、P99 < 2s | route template で統計 |
| エラーバジェット | 30 日間の有効リクエスト数 × 0.1% | この表は要求数で計算する。時間で可用性を測る場合にだけ30日99.9%が43m12sに相当し、直接置き換えられない |
| 高速バーンアラート | 1h 窓、14.4x | 短窓/長窓を同時に要求 |
| 低速バーンアラート | 6h 窓、6x | オンコール応答レベルに紐づけ |
| 責任者 | チームとオンコール表 | 連絡可能でなければならない |
| キャリブレーション日 | YYYY-MM-DD | 四半期ごとまたは大型バージョン後にレビュー |

## 6. セキュリティと本番化

- ローカル Grafana のデフォルト認証情報は初期状態の確認専用；共有や本番環境では .env/Secret で上書きし、SSO/TLS を有効化しなければならない。
- Alloy はコンテナ stdout 収集のために Docker socket を読み取り専用マウントする。Docker socket は高権限制御面と同等；本番では制限付きログエージェント、最小権限、独立した収集ノードに切り替えるべき。
- ローカル保持期間はデフォルトで Prometheus 7 日、Tempo 24 時間、Loki 7 日。本番の容量、バックアップ、暗号化、保持ポリシーは再設計しなければならない。
- 管理ポート、OTLP、Grafana、Prometheus、Pushgateway、Exporter、Loki、Tempo、Alertmanager をインターネットに直接公開してはいけない。本番 Pushgateway は TLS/認証を有効化しプッシュ元を制限しなければならない。
- ECS ログにトークン、パスワード、Cookie、Authorization、リクエストボディ、メッセージボディ、生の例外中の Secret を記録してはいけない。

## 7. 検証とトラブルシューティング

設定、実行正常性、Trace・ログ関連、通知の到達と性能を個別に検証します。構文成功だけでは targets UP や通知到達は証明できません。未起動サービスは対象 preset と照合し、すべての DOWN を無視しません。現在のソース、イメージ、preset、時刻、実際の失敗と範囲を記録します。過去の検証は当時の基準だけを証明します。手順と今回の復元範囲は [可観測性の導入と障害調査](wiki/observability-practice.jp.md) と [Docker デプロイガイド](docker-deployment.jp.md) を参照してください。
