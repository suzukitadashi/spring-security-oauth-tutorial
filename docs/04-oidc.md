# 第4章 OpenID Connect（IDトークン、UserInfo、Discovery）

## 概念
OIDC は OAuth 2.0 の上に「認証」を載せる層。
- スコープに `openid` を含めると、アクセストークンに加えて **IDトークン**（JWT）が発行される。
- IDトークンのクレーム: `iss`（発行者）、`sub`（ユーザー識別子）、`aud`（対象クライアント）、`exp`、`nonce`（リプレイ対策）。
- **UserInfo** エンドポイントで追加のプロフィール情報を取得できる。
- **Discovery**: `/.well-known/openid-configuration` に各エンドポイントと対応機能が公開され、クライアント/リソースサーバーは `issuer-uri` だけ設定すればよい。JWKS（公開鍵）もここから辿る。

注意: アクセストークンは「APIアクセス用」で中身をクライアントが解釈してはいけない。ユーザー情報は IDトークン/UserInfo から取る。

## 作るもの

この章は新規モジュールを作らず、既存の認可サーバー（第7章）とクライアント（第5章）に
「OIDCを有効化する設定」と「IDトークンを受け取るコード」を足す章です。
作成・変更するファイルは次のとおりです。

| ファイル | モジュール | 役割 |
|---|---|---|
| `auth-server/src/main/java/com/example/tutorial/auth/SecurityConfig.java` | auth-server | `authorizationServerChain` で `.oidc(...)` を有効化。`registeredClients` で `openid` / `profile` スコープを許可 |
| `client-app/src/main/resources/application.yml` | client-app | registration の `scope` に `openid,profile` を含める。provider は `issuer-uri` のみ（Discovery） |
| `client-app/src/main/java/com/example/tutorial/client/HomeController.java` | client-app | `me()` メソッドで `@AuthenticationPrincipal OidcUser` からクレームを取り出して表示 |
| `auth-server/src/test/java/com/example/tutorial/auth/AuthServerTest.java` | auth-server | `discoveryExposesEndpointsIncludingPar` で Discovery の内容を検証 |
| `client-app/src/test/java/com/example/tutorial/client/HomeControllerTest.java` | client-app | `meShowsOidcUserClaims` で `oidcLogin()` モックを使い `/me` を検証 |

クライアント側のログイン処理そのもの（`SecurityConfig` の `oauth2Login()`）は第5章で扱います。
この章では「IDトークンが発行される条件」と「受け取ったクレームの読み方」に絞ります。

## 手順

### 1. 認可サーバー側で OIDC を有効化する

`com.example.tutorial.auth.SecurityConfig#authorizationServerChain` で、
認可サーバー用コンフィギュラに `.oidc(Customizer.withDefaults())` を付けます。
これだけで次のエンドポイントが有効になります。自分でコントローラを書く必要はありません。

- `/.well-known/openid-configuration`（Discovery）
- `/userinfo`（UserInfo）
- IDトークンの発行（`openid` スコープが要求されたとき）

```java
@Bean
@Order(1)
SecurityFilterChain authorizationServerChain(HttpSecurity http) throws Exception {
    OAuth2AuthorizationServerConfigurer configurer = new OAuth2AuthorizationServerConfigurer();
    http.securityMatcher(configurer.getEndpointsMatcher())
        .with(configurer, c -> c
            .oidc(Customizer.withDefaults())
            // FAPI章: PAR (RFC 9126) を有効化
            .pushedAuthorizationRequestEndpoint(Customizer.withDefaults()))
        .authorizeHttpRequests(a -> a.anyRequest().authenticated())
        .exceptionHandling(e -> e.authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint("/login")));
    return http.build();
}
```

ポイント:
- `@Order(1)` で、フォームログイン用の `defaultChain`（`@Order(2)`、第2章）より先に評価させる。
- `configurer.getEndpointsMatcher()` が `/oauth2/**` や `/.well-known/**` など
  認可サーバーのエンドポイントだけにこのチェーンを適用する。
- 未認証で認可エンドポイントに来たら `/login` へ飛ばす入口（`LoginUrlAuthenticationEntryPoint`）もここで指定する。

### 2. クライアント登録に `openid` / `profile` スコープを許可する

IDトークンは「クライアント登録で許可されていて、かつリクエストで要求された」ときだけ発行されます。
`SecurityConfig#registeredClients` の `web-app` クライアントに、API用スコープと並べて
OIDC用スコープを登録します（`OidcScopes.OPENID` = `"openid"`、`OidcScopes.PROFILE` = `"profile"`）。

```java
.scope(OidcScopes.OPENID).scope(OidcScopes.PROFILE)
.scope("notes.read").scope("notes.write")
```

なお、同じ `SecurityConfig` にある `tokenCustomizer` は `roles` クレームを
**アクセストークンにだけ**付けます（`access_token` のときだけ実行）。
IDトークンには `roles` は入りません。ユーザー属性とAPI用権限を混ぜないための分離です（第6章）。

### 3. クライアント側で `openid` を要求し、Discovery を使う

`client-app/src/main/resources/application.yml` の registration で `scope` の先頭に
`openid,profile` を入れ、provider は `issuer-uri` だけを指定します。
認可・トークン・UserInfo・JWKS の各URLは起動時に Discovery ドキュメントから取得されます。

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

- `openid` を外すと通常の OAuth 2.0 になり、IDトークンは発行されず
  `@AuthenticationPrincipal OidcUser` も使えなくなります。
- `profile` は `name` などのプロフィール系クレームを要求するためのスコープです。
- registration の各項目の意味と、テスト用 `application.yml` との違いは第5章で詳しく扱います。

### 4. `HomeController#me` で `OidcUser` からクレームを読む

ログインが完了すると、Spring Security がIDトークンを検証（署名・`iss`・`aud`・`exp`・`nonce`）し、
その結果を `OidcUser` として認証情報に格納します。
コントローラでは `@AuthenticationPrincipal` で受け取るだけです。JWTを自分でパースしてはいけません。

```java
/** IDトークン由来のユーザー情報（第4章） */
@GetMapping("/me")
Map<String, Object> me(@AuthenticationPrincipal OidcUser user) {
    return Map.of(
        "subject", user.getSubject(),
        "name", String.valueOf(user.getFullName()),
        "claims", user.getClaims());
}
```

- `user.getSubject()` は `sub` クレーム。ユーザーの一意識別子として使うのはこれです。
- `user.getFullName()` は `name` クレーム。認可サーバーが返さない場合は `null` になるため
  `String.valueOf(...)` で文字列化しています（`Map.of` は `null` 値を許容しないためでもあります）。
- `user.getClaims()` でIDトークンの全クレームをそのまま確認できます。学習用に全表示していますが、
  本番で全クレームを画面やログに出すのは避けてください。

### 5. 起動して Discovery とクレームを確認する

```bash
mvn -pl auth-server spring-boot:run   # ターミナル1
mvn -pl client-app spring-boot:run    # ターミナル2（この章では resource-server は不要）
```

まず Discovery ドキュメントを確認します。

```bash
curl http://localhost:9000/.well-known/openid-configuration
```

見るべき項目:
- `issuer` が `http://localhost:9000`（クライアントの `issuer-uri` と一致すること）
- `authorization_endpoint` / `token_endpoint` / `userinfo_endpoint` / `jwks_uri` が公開されていること
- `scopes_supported` に `openid` が含まれていること

次にブラウザで http://localhost:8081/me を開き、`alice / password` でログインして同意すると、
`subject`（`alice`）、`name`、`claims`（`iss` / `sub` / `aud` / `exp` など）を含むJSONが返ります。

## テスト

実サーバーを立てずに、Discovery の公開内容と `/me` のクレーム表示を検証します。

| テスト | ファイル | 検証内容 |
|---|---|---|
| `discoveryExposesEndpointsIncludingPar` | `AuthServerTest` | `/.well-known/openid-configuration` が200で、`issuer`・各エンドポイント・`jwks_uri` を含むこと |
| `meShowsOidcUserClaims` | `HomeControllerTest` | OIDCログイン済み状態で `/me` が200を返し、`subject` が一致すること |

Discovery 側は MockMvc でそのままGETしてJSONパスを検証します
（PARエンドポイントの確認は第9章の分です）。

```java
@Test
void discoveryExposesEndpointsIncludingPar() throws Exception {
    String body = mvc.perform(get("/.well-known/openid-configuration"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.issuer").value("http://localhost:9000"))
        .andExpect(jsonPath("$.authorization_endpoint").exists())
        .andExpect(jsonPath("$.token_endpoint").exists())
        .andExpect(jsonPath("$.jwks_uri").exists())
        .andReturn().getResponse().getContentAsString();
    // FAPI章: PARエンドポイントが公開されていること
    assertThat(body).contains("pushed_authorization_request_endpoint");
}
```

クライアント側は、認可サーバーを立てずにログイン済み状態を作るため、
Spring Security Test の `oidcLogin()` を使います。
`.idToken(t -> t.subject("alice"))` でIDトークンのクレームを差し替えると、
その内容が `OidcUser` としてコントローラに渡ります。

```java
@Test
void meShowsOidcUserClaims() throws Exception {
    mvc.perform(get("/me").with(oidcLogin().idToken(t -> t.subject("alice"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.subject").value("alice"));
}
```

実行:

```bash
mvn -pl auth-server,client-app test
```

## 確認問題
1. IDトークンとアクセストークンの用途の違いは。
2. `sub` がメールアドレスより識別子として適している理由は。
