# マッピング欠損時の2つの哲学：販売の 409 厳格遮断 vs 製造 MRP のソフト警告、および CLI ドリフト防止

本稿では、マスタデータの非同期同期に一時的な遅延や過去データの欠損が生じた際の段階的フォールバック戦略（厳格遮断 vs ソフト警告）とスキャフォールド依存ドリフト防止ガードレールを解説し、「一律エラーで工場全体の計画を止める」事態と「無言通過で持ち主不明の売掛金を生む」事態の両方を防ぎつつ、CLI 静的単体テストでモジュール依存の完全性を守る手法を示します。

## 1. 一律対応が破綻する理由：業務リスク別の段階的対処

非同期イベント同期はエレガントですが、エンジニアリングの現場には常に「万が一」があります。たとえば営業担当者が CRM で顧客を作成した1秒後に販売画面へ切り替えて受注し、MQ Relay の配信が間に合わなかった場合や、過去の購買発注に SKU マッピング未登録の旧品目が混ざっていた場合です。「マスタマッピング欠損」に対して、異なる業務シナリオで画一的な対処をすべきではありません。

Omni-Stack は業務リスクの高低に応じて、意図的に正反対の2つのエンジニアリング哲学を使い分けています。在庫引当と売掛金計上に直結する販売受注はゼロトレランスの 409 厳格遮断とし、数百件の需給明細を集計する製造 MRP 計算は演算を止めないソフト警告で通過させ、いずれの経路でもユーザーをソースマッピング画面へワンクリック誘導して補完できるようにしています。

```mermaid
flowchart TD
    MISS["マスタマッピング欠損<br/>非同期遅延・過去未登録"] --> RISK{"業務リスクを評価"}
    RISK -- "在庫引当・売掛計上" --> HARD["販売受注：409 厳格遮断<br/>補完画面へワンクリック"]
    RISK -- "一括需給 MRP 計算" --> SOFT["製造 MRP：ソフト警告<br/>ログ記録と画面上部通知"]
    HARD --> FIX["ソースマッピング画面へ<br/>補完後に再実行で成功"]
    SOFT --> FIX
```

## 2. 販売見積作成：ゼロトレランスの構造化 409 厳格遮断 + ワンクリック補完遷移

販売伝票は後続の在庫引当と売掛金計上に直結するため、権威取引先マッピングが欠損したまま通すと「持ち主不明の売掛金」が発生します。そのため SalesOrderServiceImpl.createQuote() は見積作成段階でマッピング欠損を検知した時点で機械解析可能なプレフィックス付き HTTP 409 を即座に送出します。

<!-- omni:source path="omni-backend/omni-sales/src/main/java/com/omni/sales/service/impl/SalesOrderServiceImpl.java" -->
```java
        if (response == null || response.getCode() != 200 || response.getData() == null
                || response.getData().getTargetId() == null) {
            throw new BusinessException(409,
                    "MASTER_MAPPING_MISSING:CRM:CUSTOMER:" + customerId + " CRM 客户未映射到主数据伙伴");
        }
```

フロントエンドの見積画面が `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<id>` を捕捉すると、冷たい「操作に失敗しました」だけで終わらせず、パラメータ自動入力済みの /admin/master/source-mapping へワンクリック遷移してマッピングを補完するよう誘導します。補完後に元画面でリトライすれば即座に成功します。

![販売見積作成時の顧客マッピング欠損による 409 厳格遮断の実画面：起票をブロックし追跡可能な障害切り分けコードを出力](../images/ja-JP/sales-quote-409-mapping-guide.png)

![ソースマッピング手動一括インポートダイアログの実画面：ソースドメインとソース ID からモジュール横断マスタ紐付けを迅速に補完](../images/ja-JP/master-source-mapping-import.png)

## 3. 製造 MRP：工場全体の生産計画を止めない、明示ログ + 画面イエロー警告

対照的に製造 MRP 計算は、1回の実行で数百件の販売需要と購買発注残を集計します。過去の購買発注残1件に SKU マッピングがないだけで API 全体を 409 で落とすと、工場全体の生産計画が停止してしまいます。かといって従来のような「無言フォールバック」も危険で、計画担当者がすべての発注残が正確に照合されたと誤認してしまいます。

そこで ManufacturingPlanServiceImpl は 「供給をスキップせず (materialCode, unit) のフォールバック照合へ降格 + 二重の明示警告」 を採用しました。バックエンドで @Slf4j log.warn を出力しつつ欠損一覧を PlanView.unmappedSupplyWarnings に格納し、フロントエンドの計画画面上部に目立つ黄色の `<el-alert type="warning">` とソースマッピング画面への直リンクを表示します（注意：この警告はそのレスポンスでのみ返され、DB に永続化されないため画面更新で消えます）。

<!-- omni:source path="omni-backend/omni-manufacturing/src/main/java/com/omni/manufacturing/service/impl/ManufacturingPlanServiceImpl.java" -->
```java
            if (skuId == null) {
                log.warn("MRP 采购在途物料未建立主数据 SKU 映射: tenantId={}, materialId={}, materialCode={}",
                        tenantId, line.materialId(), line.materialCode());
                unmappedSupplyWarnings.add(line.materialCode() + " (ID:" + line.materialId() + ")");
            }
```

![製造 MRP 計画実行と提案展開の実画面：発注残品目のマッピング欠損時も計画を止めずフォールバックし、画面上部に警告を提示](../images/ja-JP/manufacturing-mrp-unmapped-warning.png)

## 4. BP-MDM-2026 取引先ガードレール階層：Fail-Closed と Fail-Open の対照

マッピング欠損以外にも、下流サービスが omni-master をリアルタイム呼び出しして取引先ガバナンス状態を検証する際、同様にリスク水準に応じて障害時ポリシーを分けています。

| 下流呼び出しポイント | 検証対象 | omni-master 障害時ポリシー | 設計理由 |
|---|---|---|---|
| CRM 顧客削除／販売受注変換（confirmQuote）／購買見積依頼・発注作成／ワークフロー支払・与信承認 | 下流参照、ブラックリスト、登録承認状態、法人紐付けおよび法人権限 | Fail-Closed（拒否、403/409/503） | マスタ障害ウィンドウ中にブラックリスト・未承認・法人越境認可の防衛線が迂回されることを防ぐ |
| 財務の一部内部表示／補助照会（PartnerMasterGuard の特定の非遮断経路） | 取引先補助プロファイル情報と表示補強 | 統制された Fail-Open／主帳簿保護のための縮退 | マスタの一時的な揺らぎで発生済み業務の総勘定元帳照会や必要な照合が止まるのを防ぎ、同時に警告ログを記録して事後確認に回す |

## 5. モジュール依存のドリフト防止を CLI 単体テストに組み込む

かつて sales・manufacturing・procurement のコードはすべて omni-master を呼び出していたのに、scaffold/catalog/modules.yaml で master 依存の宣言が漏れ、さらに7つの ERP モジュールのフロントエンド globs も欠落していたため、生成プロジェクトにマスタサービスが入らない問題がありました。現在 tools/omni-cli/test/catalog.test.ts には2つの静的スキャン単体テストが組み込まれています。
- すべてのバックエンドの @FeignClient / masterClient 呼び出しを自動走査し、modules.yaml の依存閉包を検証する。
- `omni-frontend/src/views/<module>` に実ビューを持つ業務モジュールの viewGlobs と apiGlobs が空配列でないことを自動検証する。

## 6. 実機検証入口

販売の 409 リカバリ誘導と製造 MRP 計画画面の操作イメージは、[販売管理チュートリアル](usage-sales.jp.md) および [製造実行チュートリアル](usage-manufacturing.jp.md) をご覧ください。
