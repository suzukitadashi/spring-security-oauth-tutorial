# 第3章 OAuth 2.0の基礎（認可コードフロー、PKCE、スコープ）

## 概念
登場人物は4役: リソースオーナー（ユーザー）、クライアント（アプリ）、認可サーバー、リソースサーバー。

認可コードフローの流れ:
1. クライアントがブラウザを認可サーバーの `/oauth2/authorize` へリダイレクト（`response_type=code`, `scope`, `state`, PKCE の `code_challenge`）
2. ユーザーがログインし、同意する
3. 認可サーバーが `redirect_uri` へ認可コードを付けて戻す
4. クライアントがコードを `/oauth2/token` でアクセストークンと交換（この通信はサーバー間、クライアント認証あり）
5. アクセストークンでリソースサーバーのAPIを呼ぶ

重要ポイント:
- **PKCE**: コード横取り対策。`code_verifier` のハッシュ（S256）を先に送り、交換時に原本を提示する。現在は機密クライアントでも必須が推奨。本プロジェクトでは `requireProofKey(true)`。
- **state**: CSRF・レスポンスすり替え対策のランダム値。
- **スコープ**: 委譲する権限の範囲（例: `notes.read`）。ユーザーのロールとは別概念。
- **redirect_uri** は事前登録した値と完全一致のみ許可する（オープンリダイレクト防止）。
- implicit / password グラントは現在のベストプラクティス（RFC 9700）で非推奨。使わない。

## コード
auth-server の `registeredClients`（web-app: 認可コード+PKCE必須、machine: client_credentials）。

## 動かし方
client_credentials は curl で試せる:
```bash
curl -u machine:machine-secret -d 'grant_type=client_credentials&scope=notes.read' http://localhost:9000/oauth2/token
curl -H "Authorization: Bearer <access_token>" http://localhost:8082/api/notes
```

## テスト
`AuthServerTest#clientCredentialsIssuesAccessToken`

## 確認問題
1. アクセストークンをブラウザ経由で直接渡さず、認可コードを挟む理由は。
2. PKCE が防ぐ攻撃と、state が防ぐ攻撃の違いは。
