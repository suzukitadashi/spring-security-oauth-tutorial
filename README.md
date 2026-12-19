# Spring Security OAuth / OIDC チュートリアル

> **このブランチ（main）は「章ごとの雛形（未実装）」版です。**
>
> - 各章で実装するクラスは、クラス名・メソッドシグネチャ・TODOコメントだけの雛形になっています（コンパイルと起動は通りますが、認証・認可としては機能しません）。
> - 完成形（解答例）は **`solution` ブランチ** にあります。
> - 進め方: 第1章から順に docs を読み、各クラスのTODOコメント（「TODO 第○章（docs/○○.md）」）の指示に従って実装を付け足していくと、最終的に solution ブランチの完成形に一致します。
> - テストは完成形のものをそのまま残してあります。雛形の状態では大半が失敗しますが、章を進めるごとにテストが緑になっていく形です（失敗＝その章の実装がまだ、という目印になります）。
> - 答え合わせの方法:
>   - ローカル: `git diff solution -- <ファイルパス>` で自分の実装と完成形の差分を見る、`git show solution:<ファイルパス>` で完成形のファイルを見る
>   - GitHub: ブランチ切替で `solution` を選んでファイルを見る
> - pom.xml（依存関係）と application.yml（設定）は最初から完成形と同じものを用意してあります。章ごとに依存や設定を足す作業は不要で、Javaコードの実装に集中できます。ただし application.yml の中身（registration / provider / issuer-uri 等）は第4〜6章で「読んで理解する」対象です。

---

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

各章で「どのクラスを作る／読むか」を併記します。クラス全体の一覧は次節の表を参照してください。

1. [認証と認可の基礎、Spring Securityのフィルタチェーン](docs/01-basics.md) — 作るもの: なし（3モジュールの `SecurityConfig` を読む）
2. [フォームログインとセッション認証](docs/02-form-login.md) — 作るもの: `auth.SecurityConfig` の `defaultChain` と `users` Bean
3. [OAuth 2.0の基礎（認可コードフロー、PKCE、スコープ）](docs/03-oauth2-basics.md) — 作るもの: `auth.SecurityConfig` の `registeredClients` Bean（web-app / machine）
4. [OpenID Connect（IDトークン、UserInfo、Discovery）](docs/04-oidc.md) — 作るもの: `client.HomeController#me` と `issuer-uri` 設定
5. [Spring BootでOAuth2クライアント](docs/05-client.md) — 作るもの: `client.SecurityConfig`（`oauth2Login`）と `client.HomeController#callApi`
6. [リソースサーバーとJWT検証、スコープ／クレームによる認可](docs/06-resource-server.md) — 作るもの: `resource.SecurityConfig`（JWT検証・権限変換）と `resource.NotesController`
7. [認可サーバー（Spring Authorization Server）を自前で立てる](docs/07-authorization-server.md) — 作るもの: `auth.AuthServerApplication` と `auth.SecurityConfig` 全体（2チェーン＋各Bean）、`AuthServerTest`
8. [よくある落とし穴とセキュリティチェックリスト](docs/08-pitfalls.md) — 作るもの: なし（既存の各 `SecurityConfig`／コントローラを点検する）
9. [発展編: FAPI（Financial-grade API）](docs/09-fapi.md) — 作るもの: `auth.SecurityConfig` の PAR 有効化1行と PAR テスト（private_key_jwt / DPoP / mTLS は未実装）

各章は「概念 → 作るもの（クラス一覧と手順） → 動かし方 → テスト → 確認問題」の順に進みます。章ごとにどのテストが緑になるかは [進捗チェックリスト](docs/00-progress-checklist.md) を参照してください（第3章など、緑が増えない章もあります）。

## 各章で作るクラス一覧

全モジュールのクラスと、主に扱う章の一覧です（起動クラス3つは各モジュール共通の雛形）。

| 完全修飾名 | モジュール | ファイルパス | 役割 | 章 |
|---|---|---|---|---|
| `com.example.tutorial.auth.AuthServerApplication` | auth-server | `auth-server/src/main/java/com/example/tutorial/auth/AuthServerApplication.java` | 認可サーバーの起動クラス | 7 |
| `com.example.tutorial.auth.SecurityConfig` | auth-server | `auth-server/src/main/java/com/example/tutorial/auth/SecurityConfig.java` | 認可サーバー用（`@Order(1)`）／フォームログイン用（`@Order(2)`）の2チェーン、ユーザー・登録クライアント・署名鍵・issuer・トークンカスタマイザの Bean | 1, 2, 3, 7, 8, 9 |
| `com.example.tutorial.auth.AuthServerTest` | auth-server（test） | `auth-server/src/test/java/com/example/tutorial/auth/AuthServerTest.java` | フォームログイン、Discovery、client_credentials、誤シークレット拒否、PAR の検証 | 2, 3, 4, 7, 9 |
| `com.example.tutorial.client.ClientApplication` | client-app | `client-app/src/main/java/com/example/tutorial/client/ClientApplication.java` | クライアントの起動クラス | 5 |
| `com.example.tutorial.client.SecurityConfig` | client-app | `client-app/src/main/java/com/example/tutorial/client/SecurityConfig.java` | `oauth2Login` による OIDC ログイン用チェーン（`/` のみ公開） | 1, 5, 8 |
| `com.example.tutorial.client.HomeController` | client-app | `client-app/src/main/java/com/example/tutorial/client/HomeController.java` | `/`（公開）、`/me`（IDトークンのクレーム表示）、`/call-api`（アクセストークンで API 呼び出し） | 4, 5, 8 |
| `com.example.tutorial.client.HomeControllerTest` | client-app（test） | `client-app/src/test/java/com/example/tutorial/client/HomeControllerTest.java` | 公開ページ、未ログイン時のリダイレクト、OIDC ユーザーのクレーム表示 | 1, 4, 5, 8 |
| `com.example.tutorial.resource.ResourceServerApplication` | resource-server | `resource-server/src/main/java/com/example/tutorial/resource/ResourceServerApplication.java` | リソースサーバーの起動クラス | 6 |
| `com.example.tutorial.resource.SecurityConfig` | resource-server | `resource-server/src/main/java/com/example/tutorial/resource/SecurityConfig.java` | ステートレスな JWT 検証チェーンと、scope／roles クレーム→権限の変換 | 1, 6, 8 |
| `com.example.tutorial.resource.NotesController` | resource-server | `resource-server/src/main/java/com/example/tutorial/resource/NotesController.java` | `/api/public`、`/api/notes`（読み取り／書き込み）、`/api/admin/stats`。`@PreAuthorize` でスコープ認可 | 6, 8 |
| `com.example.tutorial.resource.NotesControllerTest` | resource-server（test） | `resource-server/src/test/java/com/example/tutorial/resource/NotesControllerTest.java` | トークンなし拒否、スコープ／ロールによる可否の検証 | 1, 6, 8 |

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
