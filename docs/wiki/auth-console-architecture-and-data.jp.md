# 3. 統一認証とコンソール 4 層アーキテクチャ・データモデル

認証入門と OAuth2 設計思想を読み終えた段階で、本稿では全体アーキテクチャの視点から **認証センター（`omni-auth`）+ ゲートウェイ認可層（`omni-gateway`）+ コンソール基盤（`omni-base`）+ クラウドコンソールフロントエンド（`omni-frontend`）** の業務・アプリケーション・データ・技術の 4 層アーキテクチャを一望し、後続のソースコード解析とトラブルシューティングのための全体マップを提示します。

## 1. 業務アーキテクチャ（L4）：アイデンティティ・権限・コンソールの 3 大ケイパビリティドメイン

```mermaid
flowchart TB
    subgraph ID["アイデンティティ認証ドメイン (omni-auth :8100)"]
        I1["パスワード + ワンタイム認証コードログイン"]
        I2["企業 SSO (OAuth2 認可コード + PKCE)"]
        I3["デバイスコード認可 / GitHub & Gitee ソーシャルログイン"]
        I4["公開セルフ登録 / サプライヤー・貨物代理店ポータル認証"]
    end
    subgraph RBAC["権限・ガバナンスドメイン (omni-base :8101)"]
        R1["ユーザー / 組織部門 / 役職帰属"]
        R2["ロール / メニューツリー / きめ細かな機能権限"]
        R3["辞書コード / システム設定 / XSS 防御ポリシー"]
    end
    subgraph CON["クラウドコンソール体験ドメイン (omni-frontend :3000)"]
        C1["4 視点ワークスペース（概要 / カタログ / 承認 / タスク）"]
        C2["動的ルートガード + v-permission ボタン表示制御"]
        C3["独立した外部サプライヤー・代理店ポータル分離"]
    end
    ID --> RBAC --> CON
```

## 2. アプリケーションアーキテクチャ（L5）：ゼロトラスト境界とゲートウェイアサーション伝播

1. **統一入口でのゼロトラスト検証**：すべての外部ブラウザおよびサードパーティからのリクエストは `omni-gateway`（8102、WebFlux リアクティブアーキテクチャ、`omni-common-redis-reactive` に依存、ブロッキング型 Redis クライアントの混用は厳禁）を通過する必要があります。
2. **ゲートウェイでの署名検証と署名付きアサーション注入**：ゲートウェイは `omni-auth` が公開する JWKS 公開鍵を用いて RS256 JWT 署名をローカル検証すると同時に、Redis のトークンブラックリスト `token:blacklist:{jti}` を非同期確認します。検証通過後、クライアントが偽装したあらゆる `X-User-*` / `X-Tenant-*` リクエストヘッダーを除去し、共有秘密鍵で署名された信頼済みアイデンティティアサーションヘッダーを再付与して下流マイクロサービスへ転送します。
3. **内部パスのハードブロック**：ゲートウェイは `no://op + 404` により、外部からの `/api/internal/**` への直接プローブをすべて遮断します。サービス間の内部呼び出しには `X-Internal-Token` が必須であり、コンテナ内部ネットワークからのみ到達可能です。
4. **認証監査と操作ログの分離**：`omni-auth` には `omni-common-operlog` および `@OperLog` を導入してはなりません。ログイン・ログアウト・アカウントロック・認可のすべての挙動はセキュリティ監査テーブル `sys_audit_log` に一元記録され、管理画面の「ログインログ」ページはその読み取り専用プロジェクションビューにすぎません。

## 3. データアーキテクチャ（L6）：コア認証・権限 ER と Redis 状態構造

```mermaid
erDiagram
    sys_tenant ||--o{ sys_user : "テナント分離"
    sys_tenant ||--o{ sys_role : "ロール定義"
    sys_tenant ||--o{ sys_org_unit : "組織編成"
    sys_user ||--o{ sys_user_role : "ロール割当"
    sys_role ||--o{ sys_user_role : "ロール付与"
    sys_role ||--o{ sys_role_permission : "権限紐付け"
    sys_permission ||--o{ sys_role_permission : "メニュー・API 定義"
    sys_user ||--o{ sys_user_role_scope : "範囲付き承認者"
    sys_role ||--o{ sys_user_role_scope : "対象ロール"
    sys_org_unit ||--o{ sys_user_role_scope : "組織スコープ"
    oauth2_registered_client ||--o{ oauth2_authorization : "認可コード・トークン発行"
    sys_user ||--o{ sys_audit_log : "セキュリティ監査イベント"
```

### コアデータテーブルと Redis キー契約

| ストレージ | テーブル名 / Redis キー | 所属サービス | 中核責務と制約 |
|---|---|---|---|
| MySQL `omni_auth` | `sys_user` / `sys_role` / `sys_permission` | `omni-auth` | ユーザー主体（テナント内でユーザー名一意）、ロールおよびメニュー／API 権限コード（`resource:action`） |
| MySQL `omni_auth` | `sys_user_role` / `sys_role_permission` | `omni-auth` | 多対多の認可マッピング。ログイン時の JWT 発行で `roles` と `scope` クレームに集約書き込み |
| MySQL `omni_auth` | `sys_user_role_scope` | `omni-auth` | `(tenant_id, user_id, role_id, unit_id, scope_mode)` を紐付け、ワークフローエンジンによる組織範囲承認候補者の解決に供給 |
| MySQL `omni_auth` | `oauth2_registered_client` / `oauth2_authorization` / `oauth2_authorization_consent` | `omni-auth` | Spring Authorization Server の JDBC 永続化ストレージ。PKCE 認可コードおよび同意記録を保持 |
| MySQL `omni_auth` | `sys_audit_log` | `omni-auth` | 改ざん不可のセキュリティ監査イベント（ログイン成功・失敗、ロック、ログアウト、認可）。ログイン記録の読み取り専用プロジェクションを支える |
| Redis | `captcha:{uuid}` | `omni-auth` | ワンタイム画像認証コード（デフォルト TTL 300s）。検証時にアトミックな `GETDEL` でリプレイ攻撃を根絶 |
| Redis | `token:blacklist:{jti}` | `omni-auth` / `omni-gateway` | 明示的ログアウトまたは失効後のトークンブラックリスト。TTL はトークン残存有効期間に一致 |
| Redis | `xss:enabled:{tenantId}` / `xss:rules:{tenantId}` | `omni-base` | テナント単位の XSS スイッチとルールキャッシュ。書き込み時に能動的無効化して複数ノード間のドリフトを防止 |

## 4. 技術アーキテクチャ（L7）：セキュリティチェーン、偽装防止とトラブルシューティング自己診断

1. **2 系統の認証チェーン分離**：通常の REST API はステートレスな Bearer JWT リソースサーバーチェーンを通過します。一方、OAuth2 認可エンドポイント（`/oauth2/authorize`）と `/api/auth/session-login` は独立したステートフル `HttpSession` チェーンを通過し（認証成功時にセッション固定攻撃対策として Session ID を強制ローテーション）、両者は互いに代替しません。
2. **下流サービスでの直接接続偽装防止**：すべての業務サービスは `omni-common-service` 経由で `GatewayPreAuthenticationFilter` を自動登録し、ゲートウェイ署名付きアサーションヘッダーの検証を強制します。ヘッダー欠落または署名検証失敗時は即座に信頼を拒否（`WARN` ログ + 401/403）するため、コンテナ内部ネットワークで業務ポートが誤って露出しても `X-User-Id` を偽装できません。
3. **Consent クロスサイト検証**：`SasConsentOriginFilter` は `Origin` ヘッダーを含む `/oauth2/authorize` 同意確認 POST リクエストに対し、プロトコル・ホスト・ポートの一致を検証し、不一致の場合は即座に `403` を返却します。
4. **頻出障害の 3 ステップ切り分け**：
   - **401 未認証**：まず JWT の有効期限切れまたは `token:blacklist:{jti}` 登録有無を確認し、次にゲートウェイと業務サービス間でアサーション署名鍵が一致しているか照合します。
   - **403 権限不足**：JWT の `scope` と `roles` をデコードして対象 Controller の `@PreAuthorize` 権限コードと突き合わせます（ロール変更後は再ログインして新しい JWT を再発行する必要があります）。
   - **OAuth2 コールバック失敗**：`oauth2_registered_client` の `redirect_uri` および PKCE の `verifier` / `state` が事前に消費されていないか確認します。

## 関連記事

- 認証ソースコード解説を見る：[4. フレームワーク実装とプロトコル検証](authentication-framework.jp.md) · [5. パスワードと認証コードログイン](authentication-password.jp.md) · [6. 企業 SSO と PKCE](authentication-oauth2.jp.md)
- クラウドコンソールガバナンスを見る：[クラウドコンソール RBAC とプラットフォーム基礎ガバナンス](console-rbac-and-governance.jp.md) · [ワークスペース 4 視点 IA の進化](workspace-ia-evolution.jp.md)
- 認証のエンジニアリング事実を見る：[コア認証・認可フロー](../core-flows.jp.md)
