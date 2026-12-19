# 第5章 Spring BootでOAuth2クライアント

## 概念
`spring-boot-starter-security-oauth2-client` を入れ、`oauth2Login()` を有効化すると、
認可コードフロー（PKCE含む）、IDトークン検証、セッションへの保存まで自動で行われる。

設定の要点（client-app の application.yml）:
- `registration.tutorial`: client-id / secret / scope / redirect-uri
- `provider.tutorial.issuer-uri`: Discovery の起点

外部IdP（Google等）へ切り替える場合は、IdP側でクライアントを登録し、
`issuer-uri` と資格情報を差し替えるだけ。redirect-uri は
`http://localhost:8081/login/oauth2/code/tutorial` をIdP側にも登録する。

## コード
- `client-app/.../SecurityConfig.java`: `oauth2Login`
- `HomeController#callApi`: `@RegisteredOAuth2AuthorizedClient` でアクセストークンを取得し Bearer でAPI呼び出し。
  RestTemplate は Framework 7.1 で非推奨のため `RestClient` を使用。

## 動かし方
3アプリ起動後 http://localhost:8081/call-api → ログイン → 同意 → メモ一覧JSONが返る。

## テスト
`HomeControllerTest`（未ログイン時のリダイレクト、OIDCログイン時のクレーム表示）

## 確認問題
1. クライアントシークレットをブラウザ側（SPA）に置いてはいけない理由は。
2. アクセストークン期限切れ時、リフレッシュトークンはどう使われるか。
