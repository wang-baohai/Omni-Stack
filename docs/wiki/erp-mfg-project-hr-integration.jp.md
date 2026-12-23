# 製造 MRP・製造指図原価とプロジェクト／人事のクロスドメイン集計

本稿では、Omni-Stack における**製造（`manufacturing`）・プロジェクト（`project`）・人事（`hr`）**の3大業務ドメインが財務総勘定元帳へ疎結合に原価集計する実際のメカニズムと口径境界を解説し、製造指図伝票の書き戻し範囲、プロジェクト工数の管理原価口径、および給与計算の3段階・3フィンガープリント改ざん防止チェーンを明確にします。

## 1. 疎結合なクロスドメイン集計の全体像

製造・プロジェクト・人事の3ドメインはいずれも**クロス DB 外部キーを作らず、財務ロジックを埋め込まず**、明確な同期 Feign プロトコルまたはワークフローコールバックによって各ドメインの自律性を保ちながら財務へ集計します。

```mermaid
flowchart LR
    MFG["製造指図（同期 Feign、MQ なし）<br/>払出／実績報告(分)／完成／廃棄"] --> WIP["WIP 二重口径計算<br/>OPERATION/SCRAP のみ voucherId を記録"]
    PRJ["プロジェクト台帳と工数（MQ なし）<br/>prj_rate_snapshot 管理原価"] --> PROFIT["プロジェクト損益ビュー<br/>HMAC ProjectProfitDelegation 4階層トリム"]
    HR["人事給与3段階（Outbox なし）<br/>入力凍結 → 外部取込 → 計上引継"] --> PAY["財務計上伝票と給与支払<br/>finance:payroll-payment"]
    WIP --> GL["財務総勘定元帳<br/>omni-finance"]
    PROFIT --> GL
    PAY --> GL
```

## 2. 3ドメインの実際の集計境界と設計上の工夫

### 1. 製造指図：同期呼び出し、分単位実績報告、WIP 二重口径、`voucherId` の正確な適用範囲
- `omni-manufacturing` の全テーブルは `manufacturing_` プレフィックスを使用し、**MQ なし／Outbox なし／`@OperLog` なし**で、在庫払出・完成入庫、購買発注残供給、財務起票はいずれも同期 OpenFeign を採用しています。
- **MRP 未マッピング時のフォールバック**：購買発注残品目にマスタ SKU マッピングが欠けている場合でもその供給をスキップせず、`(materialCode, unit)` によるフォールバック照合へ降格させ、そのレスポンスに非永続化の警告リスト `unmappedSupplyWarnings` を返します。
- **実績報告と独立検品**：工程実績報告の工数単位は**分**であり、その時点で有効な単価（`ratePerHour` + `rateApprovalRef`）で労務費・製造間接費を計上するため、過去の単価改定が完了済み指図を遡及再計算することはありません。`OMNI_INDEPENDENT_MANUFACTURING_QUALITY_TENANT_ID` を有効化したテナントでは完成検品の職務分離を強制検証します。
- **`voucherId` の実際の適用範囲**：4種類の原価イベントのうち、**財務から同期的に `voucherId` が書き戻されるのは `OPERATION`（工程実績報告）と `SCRAP`（廃棄）のみ**です。`MATERIAL`（材料払出）と `COMPLETION`（完成入庫）の `voucherId` は常に `null`（棚卸資産伝票は在庫サービス側で起票）であり、フロントエンドの「製造原価・履歴」画面上の `voucherId` はプレーンテキスト表示です。

### 2. プロジェクト損益：工数は管理原価、クロスサービス HMAC 委任による4階層トリム
- **工数は自動総勘定元帳記帳ではない**：プロジェクトメンバーが工数を確定（`confirmTimesheet`）すると、`prj_rate_snapshot` に単価スナップショットを固定して**管理口径の労務原価**を算出するだけで、財務へ自動起票しません（工数側の `voucherId` は常に `null`）。
- **軽量な `projectId` ＋ HMAC 損益委任**：購買発注明細、販売受注明細、および財務のプロジェクト仮払・経費精算支払に `projectId` を紐付けます。プロジェクト損益照会時は、`omni-common-service` が提供する HMAC 署名委任 `ProjectProfitDelegation` 経由で財務の損益集計をクロスサービス取得し、バックエンドが呼び出し元の `read`／明細／`voucher:list` の4階層権限に応じて返却フィールドと伝票一覧をトリムすることで、「管理原価と総勘定元帳伝票の口径を明確に分け、捏造も混算もしない」設計を実現します。

### 3. 人事給与：3段階・3つの SHA-256 フィンガープリント＋`DEPT_LEADER` の直属絞り込み
- `hr_employee` と `sys_user` は明示的な `hr_account_mapping` で疎結合化されています。サービス層 `HrServiceImpl` は非 HR 管理者（`DEPT_LEADER` を含む）の従業員・勤怠閲覧範囲を**本人＋直属の部下（`manager_user_id`）**へ厳格に絞り込み、機密項目は `HR_ADMIN`／`hr:employee:sensitive` のみに公開し、給与3テーブルのデータ権限は `ALL`／`TENANT` に限定しています。
- **休暇専用承認**：`erp-hr-leave-approval` モデルが公開済み（`DRAFT` 不可）であることを前提とし、`ERP_LEAVE_MANAGER` → `ERP_LEAVE_HR` の規則で割り当てます。
- **給与の3段階と3フィンガープリント**：
  1. 給与計算入力バッチ `hr_payroll_input_batch` を凍結（`sourceSha256` を生成）。
  2. 外部給与計算結果を取り込み `hr_payroll_batch` を承認（`contentSha256` を生成）。
  3. 財務へ引き継いで計上伝票 `hr_payroll_handoff` を生成（`requestSha256` を付与）し、最後に財務の「給与支払」（`finance:payroll-payment`）で支払承認と出金伝票を完了します。

## 3. 実機検証入口

製造・プロジェクト・人事の3大モジュールの実操作スクリーンショットは、[製造実行チュートリアル](usage-manufacturing.jp.md)、[プロジェクト管理チュートリアル](usage-project.jp.md)、[人事管理チュートリアル](usage-hr.jp.md) をご覧ください。
