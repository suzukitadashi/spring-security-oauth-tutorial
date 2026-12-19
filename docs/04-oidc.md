# 第4章 OpenID Connect（IDトークン、UserInfo、Discovery）

## 概念
OIDC は OAuth 2.0 の上に「認証」を載せる層。
- スコープに `openid` を含めると、アクセストークンに加えて **IDトークン**（JWT）が発行される。
- IDトークンのクレーム: `iss`（発行者）、`sub`（ユーザー識別子）、`aud`（対象クライアント）、`exp`、`nonce`（リプレイ対策）。
- **UserInfo** エンドポイントで追加のプロフィール情報を取得できる。
- **Discovery**: `/.well-known/openid-configuration` に各エンドポイントと対応機能が公開され、クライアント/リソースサーバーは `issuer-uri` だけ設定すればよい。JWKS（公開鍵）もここから辿る。

注意: アクセストークンは「APIアクセス用」で中身をクライアントが解釈してはいけない。ユーザー情報は IDトークン/UserInfo から取る。

## コード
client-app の `HomeController#me`（`OidcUser` からクレーム表示）。設定は `issuer-uri` のみ。

## 動かし方
```bash
curl http://localhost:9000/.well-known/openid-configuration
```
ログイン後に http://localhost:8081/me でクレームを確認する。

## テスト
`AuthServerTest#discoveryExposesEndpointsIncludingPar`、`HomeControllerTest#meShowsOidcUserClaims`

## 確認問題
1. IDトークンとアクセストークンの用途の違いは。
2. `sub` がメールアドレスより識別子として適している理由は。
