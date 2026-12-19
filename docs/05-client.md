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

## 作るもの

`client-app` モジュール一式です。認可コードフローの細部（リダイレクト、コード交換、
IDトークン検証、トークン保存）は Spring Security が担うため、自前で書くのは
「設定ファイル」「フィルタチェーン1本」「コントローラ1クラス」だけです。

| ファイル | 役割 |
|---|---|
| `client-app/pom.xml` | `spring-boot-starter-webmvc` と `spring-boot-starter-security-oauth2-client` を依存に追加 |
| `client-app/src/main/java/com/example/tutorial/client/ClientApplication.java` | `@SpringBootApplication` のエントリポイント |
| `client-app/src/main/resources/application.yml` | ポート8081、registration `tutorial`、provider の `issuer-uri` |
| `client-app/src/main/java/com/example/tutorial/client/SecurityConfig.java` | `SecurityFilterChain` Bean。`/` は公開、それ以外は認証必須、`oauth2Login()` 有効化 |
| `client-app/src/main/java/com/example/tutorial/client/HomeController.java` | `/`（公開）、`/me`（第4章）、`/call-api`（アクセストークンでAPI呼び出し） |
| `client-app/src/test/resources/application.yml` | テスト用。Discovery の代わりに各エンドポイントを直接指定 |
| `client-app/src/test/java/com/example/tutorial/client/HomeControllerTest.java` | 公開ページ、未ログイン時のリダイレクト、OIDCクレーム表示の3テスト |

## 手順

### 1. `client-app/pom.xml` にスターターを追加する

Boot 4 ではスターター名が新名称になっています（旧 `web` → `webmvc`）。
OAuth2クライアント用スターターを入れると、Spring Security 本体と
OAuth2クライアント機能（`oauth2Login()`、トークン保存、認可リクエスト生成）が入ります。

```xml
<dependencies>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-webmvc</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-security-oauth2-client</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-test</artifactId><scope>test</scope></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-webmvc-test</artifactId><scope>test</scope></dependency>
  <dependency><groupId>org.springframework.security</groupId><artifactId>spring-security-test</artifactId><scope>test</scope></dependency>
</dependencies>
```

テスト用の3つは、手順6の MockMvc テスト（`@AutoConfigureMockMvc`、`oidcLogin()`）に必要です。

### 2. `ClientApplication` を作る

通常の Spring Boot アプリと同じです。特別なアノテーションは要りません。

```java
package com.example.tutorial.client;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
@SpringBootApplication
public class ClientApplication {
    public static void main(String[] args) { SpringApplication.run(ClientApplication.class, args); }
}
```

### 3. `application.yml` に registration と provider を書く

```yaml
server.port: 8081
spring:
  application.name: client-app
  security:
    oauth2:
      client:
        registration:
          tutorial:
            client-id: web-app
            client-secret: web-app-secret
            authorization-grant-type: authorization_code
            redirect-uri: "{baseUrl}/login/oauth2/code/{registrationId}"
            scope: openid,profile,notes.read,notes.write
        provider:
          tutorial:
            # Discovery (/.well-known/openid-configuration) から各エンドポイントを取得
            issuer-uri: http://localhost:9000
```

項目の意味:
- `registration.tutorial` の `tutorial` が **registrationId**。URL（`/oauth2/authorization/tutorial`、
  `/login/oauth2/code/tutorial`）や、後述の `@RegisteredOAuth2AuthorizedClient("tutorial")` で参照する名前です。
- `client-id` / `client-secret` は認可サーバー側の `registeredClients`（第7章）に登録した
  `web-app` / `web-app-secret` と一致させます。学習用シークレットをそのまま書いていますが、
  本番では環境変数やシークレットマネージャから注入してください（第8章）。
- `authorization-grant-type: authorization_code` で認可コードフローを使います。
  認可サーバー側は PKCE 必須（`requireProofKey(true)`）で、`code_challenge` の生成・送信は
  Spring Security が自動で行います。
- `redirect-uri` の `{baseUrl}` と `{registrationId}` は実行時に置換され、
  `http://localhost:8081/login/oauth2/code/tutorial` になります。
  認可サーバー側に登録した redirect URI と完全一致しないと認可リクエストは拒否されます。
- `scope` はカンマ区切り。`openid,profile` がOIDC用（第4章）、`notes.read,notes.write` がAPI用（第6章）です。
  認可サーバー側で許可されていないスコープを要求するとエラーになります。
- `provider.tutorial.issuer-uri` が Discovery の起点です。認可・トークン・UserInfo・JWKS の
  各エンドポイントURLはここから取得されるため、個別に書く必要はありません。

### 4. `SecurityConfig` でフィルタチェーンを定義する

`com.example.tutorial.client.SecurityConfig` に `@Configuration` を付け、
`SecurityFilterChain` を返す Bean を1つ定義します。

```java
/** 第5章: OAuth2クライアント（OIDCログイン）。認可コード+PKCEはSpring Securityが自動で行う。 */
@Configuration
public class SecurityConfig {
    @Bean
    SecurityFilterChain chain(HttpSecurity http) throws Exception {
        http.authorizeHttpRequests(a -> a
                .requestMatchers("/").permitAll()
                .anyRequest().authenticated())
            .oauth2Login(Customizer.withDefaults())
            .logout(l -> l.logoutSuccessUrl("/"));
        return http.build();
    }
}
```

- `requestMatchers("/").permitAll()` でトップだけ未ログインでも見られるようにし、
  それ以外（`/me`、`/call-api`）は `anyRequest().authenticated()` で認証必須にします。
  順序が重要で、`permitAll` のルールを先に書きます。
- `.oauth2Login(Customizer.withDefaults())` がこの章の主役です。これだけで
  `/oauth2/authorization/tutorial`（認可サーバーへのリダイレクト開始）と
  `/login/oauth2/code/tutorial`（認可コードの受け取り・トークン交換・IDトークン検証）の
  処理が有効になり、未ログインで保護ページに来たユーザーはログイン開始へリダイレクトされます。
  ログイン成功後は、認可済みクライアント（アクセストークン等）がセッションに保存されます。
- `.logout(l -> l.logoutSuccessUrl("/"))` で、ログアウト後にトップへ戻します。
  注意: これはクライアント側のセッションを破棄するだけです。認可サーバー側のセッションは残るため、
  再度 `/me` を開くとパスワード入力なしでログインが完了することがあります
  （認可サーバー側も含めたログアウトは OIDC の RP-Initiated Logout が別途必要です）。

### 5. `HomeController` を実装する

`com.example.tutorial.client.HomeController` は `@RestController` で3つのエンドポイントを持ちます。
`/` は公開ページ、`/me` は第4章で扱ったクレーム表示、そしてこの章の中心が `/call-api` です。

```java
@RestController
public class HomeController {
    private final RestClient restClient = RestClient.create();

    @GetMapping("/")
    Map<String, String> home() {
        return Map.of("message", "未ログインでも見られるトップ。/me でログイン、/call-api でAPI呼び出し");
    }

    /** アクセストークンをBearerでリソースサーバーへ（第5・6章） */
    @GetMapping("/call-api")
    String callApi(@RegisteredOAuth2AuthorizedClient("tutorial") OAuth2AuthorizedClient client) {
        return restClient.get()
            .uri("http://localhost:8082/api/notes")
            .headers(h -> h.setBearerAuth(client.getAccessToken().getTokenValue()))
            .retrieve()
            .body(String.class);
    }
}
```

- `@RegisteredOAuth2AuthorizedClient("tutorial")` を付けると、ログイン時に保存された
  認可済みクライアントが引数に注入されます。`"tutorial"` は手順3の registrationId です。
  アクセストークンの期限が切れている場合は、リフレッシュトークンによる更新もこの注入の過程で行われます
  （認可サーバー側で `REFRESH_TOKEN` グラントを許可しているため）。
- `client.getAccessToken().getTokenValue()` でアクセストークン文字列を取り出し、
  `setBearerAuth(...)` で `Authorization: Bearer <token>` ヘッダを付けます。
  トークンの中身をクライアントが解釈しない（第4章）のが原則で、ここでも素通しで送るだけです。
- HTTPクライアントは `RestClient` を使います。`RestTemplate` は Framework 7.1 で非推奨のため使いません。
  このサンプルでは `RestClient.create()` をフィールドに保持する最小構成です。
- 呼び出し先はリソースサーバー（8082）の `GET /api/notes` で、`notes.read` スコープが必要です（第6章）。

### 6. テスト用 `application.yml` を用意する

本番用（`src/main/resources`）は `issuer-uri` だけですが、これは起動時に Discovery へ
HTTPアクセスして各エンドポイントを取得します。テストでは認可サーバーを立てないため、
そのままだとコンテキスト起動に失敗します。そこで `src/test/resources/application.yml` では
エンドポイントを直接指定して Discovery を回避します。

```yaml
# テスト時は認可サーバーを立てないため、Discoveryの代わりにエンドポイントを直接指定
spring:
  security:
    oauth2:
      client:
        registration:
          tutorial:
            client-id: web-app
            client-secret: web-app-secret
            authorization-grant-type: authorization_code
            redirect-uri: "{baseUrl}/login/oauth2/code/{registrationId}"
            scope: openid,profile,notes.read,notes.write
        provider:
          tutorial:
            authorization-uri: http://localhost:9000/oauth2/authorize
            token-uri: http://localhost:9000/oauth2/token
            user-info-uri: http://localhost:9000/userinfo
            jwk-set-uri: http://localhost:9000/oauth2/jwks
            user-name-attribute: sub
```

- registration 側は本番用と同一です。違うのは provider 側だけです。
- `user-name-attribute: sub` は、UserInfo のどのクレームをユーザー名として扱うかの指定です。
  Discovery 経由の場合は自動で決まりますが、直接指定の場合は明示します。
- ポート指定（`server.port`）もテスト用にはありません。MockMvc は実ポートを開かないためです。

### 7. 3アプリを起動して確認する

```bash
mvn -pl auth-server spring-boot:run       # ターミナル1（9000）
mvn -pl resource-server spring-boot:run   # ターミナル2（8082）
mvn -pl client-app spring-boot:run        # ターミナル3（8081）
```

1. ブラウザで http://localhost:8081/ を開く → 未ログインでもメッセージが見える
2. http://localhost:8081/call-api へ移動 → 認可サーバー（9000）へリダイレクトされる
3. `alice / password` でログインし、同意画面で許可する
4. `/call-api` にリソースサーバーからのメモ一覧JSON（`subject` と `notes`）が表示される

## 外部IdPへ切り替える場合の変更点

コード（`SecurityConfig`、`HomeController`）はそのままで、設定の差し替えだけです。

| 変更箇所 | 内容 |
|---|---|
| IdP側 | クライアントを新規登録し、redirect URI に `http://localhost:8081/login/oauth2/code/tutorial` を登録する |
| `registration.tutorial.client-id` / `client-secret` | IdPが発行した値に差し替える（本番は環境変数等から注入） |
| `registration.tutorial.scope` | IdPが許可するスコープに合わせる。`openid` は必須、`notes.*` のような自前スコープは外部IdPには存在しないため外す |
| `provider.tutorial.issuer-uri` | IdPの issuer（例: Google なら `https://accounts.google.com`）に差し替える |
| `@RegisteredOAuth2AuthorizedClient("tutorial")` | registrationId を変えた場合のみ追随させる |

注意: 外部IdPのアクセストークンは、そのIdP向けAPI用です。自前のリソースサーバー（第6章）に
そのまま Bearer で送っても、issuer が違うため検証で弾かれます。
「ログインは外部IdP、API認可は自前」という構成では、トークンの発行元をどう分けるかの設計が別途必要です。

## テスト

`HomeControllerTest`（`client-app/src/test/java/com/example/tutorial/client/`）に3つのテストがあります。
`@SpringBootTest` + `@AutoConfigureMockMvc` でアプリ全体を起動し、MockMvc でリクエストを送ります。

| テスト | 検証内容 |
|---|---|
| `homeIsPublic` | 未ログインでも `/` が200を返すこと |
| `meRedirectsToLoginWhenAnonymous` | 未ログインで `/me` に来たらログイン開始へリダイレクト（3xx）すること |
| `meShowsOidcUserClaims` | OIDCログイン済みなら `/me` が200で、`subject` が一致すること（第4章） |

ログイン済み状態は、認可サーバーを立てずに Spring Security Test の `oidcLogin()` で作ります。
`.idToken(t -> t.subject("alice"))` でIDトークンのクレームを差し替えるのが要点です。

```java
@SpringBootTest
@AutoConfigureMockMvc
class HomeControllerTest {
    @Autowired MockMvc mvc;

    @Test
    void homeIsPublic() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk());
    }

    @Test
    void meRedirectsToLoginWhenAnonymous() throws Exception {
        mvc.perform(get("/me")).andExpect(status().is3xxRedirection());
    }

    @Test
    void meShowsOidcUserClaims() throws Exception {
        mvc.perform(get("/me").with(oidcLogin().idToken(t -> t.subject("alice"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.subject").value("alice"));
    }
}
```

実行:

```bash
mvn -pl client-app test
```

`/call-api` のテストはこのサンプルにはありません。リソースサーバーへの実HTTP呼び出しを含むためで、
検証するなら `RestClient` をモック化するか、WireMock 等で呼び出し先を差し替える形になります。

## 確認問題
1. クライアントシークレットをブラウザ側（SPA）に置いてはいけない理由は。
2. アクセストークン期限切れ時、リフレッシュトークンはどう使われるか。
