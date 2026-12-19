# 第7章 認可サーバー（Spring Authorization Server）を自前で立てる

## 概念
Spring Authorization Server は Spring Security 7 から本体統合された認可サーバー実装。
OAuth 2.1 / OIDC 1.0 に加え、PAR（RFC 9126）、DPoPバインドトークン（RFC 9449）、
Device Code、Token Exchange などに対応する。

自前で立てるか、Keycloak等の製品を使うかは要件次第:
- 自前: 既存のユーザー基盤・画面と統合しやすい。運用（鍵管理、可用性、監査）は自己責任。
- 製品/IdP: 機能と運用実績。カスタマイズ自由度と引き換え。

本番化で必要になるもの:
- クライアント/認可/同意の JDBC 永続化（インメモリは再起動で消える）
- 署名鍵の永続化とローテーション（KMS/HSM）
- HTTPS、監査ログ、レート制限、同意画面の作り込み

## コード
auth-server 全体。特に `SecurityConfig` の2チェーン構成、登録クライアント、JWK、トークンカスタマイザ（rolesクレーム）。

## 動かし方
Discovery、JWKS（`/oauth2/jwks`）、UserInfo、PAR（第9章）を curl で確認する。

## テスト
`AuthServerTest`（Discovery、client_credentials、PAR）

## 確認問題
1. 署名鍵を再起動のたびに生成し直すと何が困るか。
2. 同意画面を省略してよいのはどんな場合か。
