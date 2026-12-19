# Spring Security OAuth / OIDC チュートリアル

認証認可（OAuth 2.0 / OpenID Connect）を、実際に動く3つのアプリを触りながら学ぶチュートリアルです。
金融グレードのプロファイルである FAPI も発展編として扱います。

## 採用バージョン（2026-12-19 時点で確認）

| 項目 | バージョン |
|---|---|
| Spring Boot | 4.2.1 |
| Spring Security | 7.2.1（Boot 4.2.1 管理） |
| Spring Framework | 7.1.1 |
| Java | 21（Boot 4.2 は 17〜27 対応） |
| JUnit | 6.1.3（Boot のテストスターターが管理） |
| Maven | 3.9.11 |

Boot 4 ではスターター名が変わっています。本プロジェクトでは新名称を使います。

- `spring-boot-starter-webmvc`（旧 web）
- `spring-boot-starter-security-oauth2-client`
- `spring-boot-starter-security-oauth2-resource-server`
- `spring-boot-starter-security-oauth2-authorization-server`

Spring Authorization Server は Spring Security 7 から本体に統合され、バージョンは Spring Security に追随します。

## 構成

| モジュール | 役割 | ポート |
|---|---|---|
| `auth-server` | 認可サーバー（Spring Authorization Server）。ユーザー認証、同意、トークン発行、PAR | 9000 |
| `client-app` | OAuth2クライアント。OIDCログインしてAPIを呼ぶ | 8081 |
| `resource-server` | リソースサーバー。JWTを検証してAPIを提供 | 8082 |

学習用ユーザー: `alice / password`（USER）、`admin / admin`（USER, ADMIN）
学習用クライアント: `web-app / web-app-secret`（認可コード+PKCE）、`machine / machine-secret`（client_credentials）

> これらの資格情報・鍵・インメモリストアは学習専用です。本番では絶対にそのまま使わないでください（第8章参照）。

## 章一覧

1. [認証と認可の基礎、Spring Securityのフィルタチェーン](docs/01-basics.md)
2. [フォームログインとセッション認証](docs/02-form-login.md)
3. [OAuth 2.0の基礎（認可コードフロー、PKCE、スコープ）](docs/03-oauth2-basics.md)
4. [OpenID Connect（IDトークン、UserInfo、Discovery）](docs/04-oidc.md)
5. [Spring BootでOAuth2クライアント](docs/05-client.md)
6. [リソースサーバーとJWT検証、スコープ／クレームによる認可](docs/06-resource-server.md)
7. [認可サーバー（Spring Authorization Server）を自前で立てる](docs/07-authorization-server.md)
8. [よくある落とし穴とセキュリティチェックリスト](docs/08-pitfalls.md)
9. [発展編: FAPI（Financial-grade API）](docs/09-fapi.md)

各章は「概念 → コード → 動かし方 → テスト → 確認問題」の順に進みます。

## 前提環境

- JDK 21 以上
- Maven 3.9 以上（または IDE 内蔵の Maven）

## 起動手順

ターミナルを3つ開いて、順に起動します。

```bash
mvn -pl auth-server spring-boot:run
mvn -pl resource-server spring-boot:run
mvn -pl client-app spring-boot:run
```

1. ブラウザで http://localhost:8081/ を開く
2. http://localhost:8081/me へ移動すると認可サーバー（9000）へリダイレクトされる
3. `alice / password` でログインし、同意画面で許可する
4. `/me` に IDトークンのクレーム、`/call-api` にリソースサーバーの応答が表示される

Discovery ドキュメントは http://localhost:9000/.well-known/openid-configuration で確認できます。

## テスト

```bash
mvn test
```

テスト方針:

- JUnit 6（Jupiter）をベースに、AssertJ で読みやすいアサーションを書く
- MockMvc + Spring Security Test（`jwt()`、`oidcLogin()`、`httpBasic()`）で、実サーバーを立てずに認可の合否を検証する
- Testcontainers / WireMock は今回は不採用。理由: 学習の主眼はプロトコルと認可判定であり、外部IdPやDBを実物で立てる必要がないため。実IdP連携やJDBCストアへ進む段階で導入を検討する（第8・9章）

## GitHubへpushする際の注意

- リポジトリを作成し、Muse の GitHub App で対象リポジトリを選択してから push する
- 学習用シークレット（`web-app-secret` 等）を含むため、公開リポジトリにする場合は「学習用であり本番利用禁止」である旨を明記する
- 本番用シークレットは絶対にコミットしない。環境変数やシークレットマネージャを使う
