# 第7章 認可サーバー（Spring Authorization Server）を自前で立てる

## 概念
Spring Authorization Server は Spring Security 7 から本体統合された認可サーバー実装。
OAuth 2.1 / OIDC 1.0 に加え、PAR（RFC 9126）、DPoPバインドトークン（RFC 9449）、
Device Code、Token Exchange などに対応する。

自前で立てるか、Keycloak等の製品を使うかは要件次第:
- 自前: 既存のユーザー基盤・画面と統合しやすい。運用（鍵管理、可用性、監査）は自己責任。
- 製品/IdP: 機能と運用実績。カスタマイズ自由度と引き換え。

本番化で必要になるもの（どの Bean をどう差し替えるかは末尾の表を参照）:
- クライアント/認可/同意の JDBC 永続化（インメモリは再起動で消える）
- 署名鍵の永続化とローテーション（KMS/HSM）
- HTTPS、監査ログ、レート制限、同意画面の作り込み

## 作るもの

この章でゼロから作るのは `auth-server` モジュール全体です。Java クラスは本体2つ＋テスト1つだけ。
認可エンドポイントやトークンエンドポイント自体はフレームワークが提供するので、自分で書くのは
「フィルタチェーン2本」と「ユーザー／クライアント／鍵／issuer／トークン加工」の Bean 定義です。

| 完全修飾名 | モジュール | ファイルパス | 役割 |
|---|---|---|---|
| `com.example.tutorial.auth.AuthServerApplication` | auth-server | `auth-server/src/main/java/com/example/tutorial/auth/AuthServerApplication.java` | 起動クラス（`@SpringBootApplication` のみ） |
| `com.example.tutorial.auth.SecurityConfig` | auth-server | `auth-server/src/main/java/com/example/tutorial/auth/SecurityConfig.java` | この章の本体。認可サーバー用／フォームログイン用の2チェーンと、ユーザー・登録クライアント・署名鍵・issuer・トークンカスタマイザの Bean |
| `com.example.tutorial.auth.AuthServerTest` | auth-server（test） | `auth-server/src/test/java/com/example/tutorial/auth/AuthServerTest.java` | Discovery、client_credentials、誤シークレット拒否、PAR の検証 |

クラス以外に作る／変更するファイル:

| ファイル | 変更点 |
|---|---|
| `pom.xml`（親） | Boot 4.2.1 を親にし、`<modules>` に `auth-server` を追加、`java.version=21` |
| `auth-server/pom.xml` | 下記スターターを追加（手順1） |
| `auth-server/src/main/resources/application.yml` | ポート 9000 とアプリ名（手順2。形式の注意あり） |

## 手順

### 1. `auth-server/pom.xml` に依存を入れる

認可サーバー用スターターが肝心で、これ1つで認可／トークン／JWKS／Discovery／UserInfo／PAR の
各エンドポイントと `OAuth2AuthorizationServerConfigurer` が使えるようになります。

```xml
<dependencies>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-webmvc</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-security-oauth2-authorization-server</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-test</artifactId><scope>test</scope></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-webmvc-test</artifactId><scope>test</scope></dependency>
  <dependency><groupId>org.springframework.security</groupId><artifactId>spring-security-test</artifactId><scope>test</scope></dependency>
</dependencies>
```

- `spring-boot-starter-webmvc`: 組み込みサーバーと MVC（Boot 4 の新名称。旧 `web`）
- `spring-boot-starter-security-oauth2-authorization-server`: 認可サーバー本体
- テスト系3つ: JUnit 6 / AssertJ / MockMvc / Spring Security Test（`httpBasic()` 等）

### 2. `application.yml` でポートを決める

現行ファイルの中身は次の2行です（意図は「ポート9000、アプリ名 auth-server」）。

```properties
server.port=9000
spring.application.name=auth-server
```

> ⚠️ 不整合メモ: このファイルは拡張子が `.yml` なのに中身が `.properties` 形式
> （`key=value`）になっています。YAML として書くなら
> `server: { port: 9000 }` の形が正しく、現行のままでは YAML パーサに
> マップとして読まれず、ポート設定が効かない／起動エラーになる可能性があります。
> 本教材ではコードを変更していないため、まずこの2行を YAML 形式に直してから
> 起動確認するのが安全です（他モジュールは YAML 形式で書かれています）。

認可サーバー固有の設定（issuer、クライアント等）は yml ではなく `SecurityConfig` の Bean で定義します。

### 3. `AuthServerApplication` を作る

```java
package com.example.tutorial.auth;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
@SpringBootApplication
public class AuthServerApplication {
    public static void main(String[] args) { SpringApplication.run(AuthServerApplication.class, args); }
}
```

パッケージは `com.example.tutorial.auth`。この配下に `SecurityConfig` を置けば
コンポーネントスキャンで拾われます。

### 4. `SecurityConfig` を作り、認可サーバー用チェーン（`@Order(1)`）を実装する

クラスには `@Configuration` を付けます。チェーンは2本あり、`@Order` の小さい方が先に評価されます。
1本目は認可サーバーのエンドポイント専用です。

```java
/** 認可サーバー用フィルタチェーン（/oauth2/**, /.well-known/** など） */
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

要点:
- `configurer.getEndpointsMatcher()`: `/oauth2/authorize`、`/oauth2/token`、`/oauth2/jwks`、
  `/.well-known/openid-configuration`、`/userinfo`、`/oauth2/par` 等、認可サーバーの
  エンドポイントだけにこのチェーンを適用する。ここを省くと全リクエストを奪ってしまう。
- `.oidc(Customizer.withDefaults())`: OIDC（Discovery、UserInfo、IDトークン）を有効化。
  これがないとただの OAuth 2.0 認可サーバーになる。
- `.pushedAuthorizationRequestEndpoint(...)`: PAR 有効化（第9章で詳述）。
- `LoginUrlAuthenticationEntryPoint("/login")`: 未ログインで認可エンドポイントに来たら
  フォームログイン画面へ飛ばす。デフォルトの Basic 認証チャレンジにしないための指定。

### 5. フォームログイン用チェーン（`@Order(2)`）を実装する

認可サーバーのエンドポイント以外（ログイン画面など）を受ける2本目です（第2章）。

```java
/** 第2章: フォームログイン用フィルタチェーン */
@Bean
@Order(2)
SecurityFilterChain defaultChain(HttpSecurity http) throws Exception {
    http.authorizeHttpRequests(a -> a.anyRequest().authenticated())
        .formLogin(Customizer.withDefaults());
    return http.build();
}
```

`formLogin` のデフォルトで `/login` 画面が自動生成されます。CSRF はデフォルト有効のままです（第8章）。

### 6. ユーザーとパスワードエンコーダの Bean を実装する

```java
@Bean
UserDetailsService users(PasswordEncoder encoder) {
    return new InMemoryUserDetailsManager(
        User.withUsername("alice").password(encoder.encode("password")).roles("USER").build(),
        User.withUsername("admin").password(encoder.encode("admin")).roles("USER", "ADMIN").build());
}

@Bean
PasswordEncoder passwordEncoder() {
    return PasswordEncoderFactories.createDelegatingPasswordEncoder();
}
```

- `roles("USER")` は権限 `ROLE_USER` になる。これが手順10でトークンの `roles` クレームに入る。
- パスワードは平文で持たず `encoder.encode(...)` 済みの値（デフォルトは bcrypt）を保持する。
- 学習用にインメモリ。本番では DB を引く `UserDetailsService` 実装に差し替える（末尾の表）。

### 7. 登録クライアントの Bean（`registeredClients`）を実装する

「どのクライアントに、どのグラント・スコープ・リダイレクト先を許すか」の登録簿です。
ブラウザアプリ用 `web-app` とサービス間用 `machine` の2件を登録します。

```java
@Bean
RegisteredClientRepository registeredClients(PasswordEncoder encoder) {
    // ブラウザアプリ用: 認可コード + PKCE 必須
    RegisteredClient webApp = RegisteredClient.withId(UUID.randomUUID().toString())
        .clientId("web-app")
        .clientSecret(encoder.encode("web-app-secret"))
        .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
        .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
        .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
        .redirectUri("http://localhost:8081/login/oauth2/code/tutorial")
        .postLogoutRedirectUri("http://localhost:8081/")
        .scope(OidcScopes.OPENID).scope(OidcScopes.PROFILE)
        .scope("notes.read").scope("notes.write")
        .clientSettings(ClientSettings.builder()
            .requireProofKey(true)              // PKCE 必須
            .requireAuthorizationConsent(true)  // 同意画面を出す（学習用）
            .build())
        .tokenSettings(TokenSettings.builder()
            .accessTokenTimeToLive(Duration.ofMinutes(15))
            .refreshTokenTimeToLive(Duration.ofHours(8))
            .build())
        .build();
    // サービス間通信用: client_credentials（ユーザーなし）
    RegisteredClient machine = RegisteredClient.withId(UUID.randomUUID().toString())
        .clientId("machine")
        .clientSecret(encoder.encode("machine-secret"))
        .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
        .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
        .scope("notes.read")
        .build();
    return new InMemoryRegisteredClientRepository(webApp, machine);
}
```

要点:
- `redirectUri` は完全一致で検証される（第8章）。client-app 側の
  `redirect-uri: "{baseUrl}/login/oauth2/code/{registrationId}"`（登録名 `tutorial`）と
  文字列が一致していないと認可リクエストが拒否される。
- `ClientSettings.requireProofKey(true)` で PKCE 必須、`requireAuthorizationConsent(true)` で同意画面。
- `TokenSettings` でアクセストークン15分／リフレッシュ8時間。`machine` には
  `TokenSettings` を付けていないのでフレームワークのデフォルト寿命になる。
- `machine` は読み取りスコープ `notes.read` のみ（最小権限。第8章）。
- クライアントシークレットも `encoder.encode(...)` して保持する。

### 8. 署名鍵の Bean（`jwkSource`）を実装する

IDトークンとアクセストークン（JWT）の署名に使う RSA 鍵です。公開鍵は `/oauth2/jwks` で配布され、
リソースサーバーが署名検証に使います。

```java
/** 署名鍵（学習用に起動時生成。本番はKMS/HSMや永続化+ローテーション） */
@Bean
JWKSource<SecurityContext> jwkSource() {
    KeyPair kp = generateRsaKey();
    RSAKey rsaKey = new RSAKey.Builder((RSAPublicKey) kp.getPublic())
        .privateKey((RSAPrivateKey) kp.getPrivate())
        .keyID(UUID.randomUUID().toString())
        .build();
    return new ImmutableJWKSet<>(new JWKSet(rsaKey));
}

private static KeyPair generateRsaKey() {
    try {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        return gen.generateKeyPair();
    } catch (Exception ex) {
        throw new IllegalStateException(ex);
    }
}
```

学習用に起動のたびに RSA 2048bit 鍵を生成しています。再起動すると鍵が変わるため、
発行済みトークンは検証できなくなります（確認問題1）。本番では永続化＋ローテーション（末尾の表）。

### 9. issuer の Bean（`authorizationServerSettings`）を実装する

```java
@Bean
AuthorizationServerSettings authorizationServerSettings() {
    return AuthorizationServerSettings.builder().issuer("http://localhost:9000").build();
}
```

`issuer` は Discovery の `issuer` 値であり、トークンの `iss` クレームになる識別子です。
client-app / resource-server の `issuer-uri: http://localhost:9000` と一致させる必要があります。
本番では公開 URL（HTTPS）に変えます。

### 10. トークンカスタマイザの Bean（`tokenCustomizer`）を実装する

アクセストークンにユーザーの権限を `roles` クレームとして載せ、第6章のリソースサーバーが
`ROLE_ADMIN` 等の認可に使います。

```java
/** アクセストークンに roles クレームを追加（第6章で認可に使う） */
@Bean
OAuth2TokenCustomizer<JwtEncodingContext> tokenCustomizer() {
    return context -> {
        Authentication principal = context.getPrincipal();
        if (principal != null && "access_token".equals(context.getTokenType().getValue())) {
            Set<String> roles = principal.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
            JwtClaimsSet.Builder claims = context.getClaims();
            claims.claim("roles", roles);
        }
    };
}
```

- 対象を `access_token` に限定し、IDトークンには載せていない。
- クレーム値は `ROLE_USER` のようにプレフィックス付きの権限文字列そのもの。
  リソースサーバー側はそれをそのまま権限として取り込む（第6章）。

### 11. 起動して curl で確認する

```bash
mvn -pl auth-server spring-boot:run
```

別ターミナルで順に確認します。

```bash
# 1. Discovery: issuer と各エンドポイント（PAR含む）が公開されているか
curl -s http://localhost:9000/.well-known/openid-configuration

# 2. JWKS: 署名検証用の公開鍵（kid, n, e）が返るか
curl -s http://localhost:9000/oauth2/jwks

# 3. client_credentials: machine クライアントでアクセストークンが発行されるか
curl -s -u machine:machine-secret -X POST http://localhost:9000/oauth2/token \
  -d 'grant_type=client_credentials&scope=notes.read'

# 4. UserInfo: 3で得たアクセストークンを付けて呼ぶ
#    （machine はユーザーなしのトークンなので、通常は web-app の認可コードフローで得たトークンで確認する）
curl -s http://localhost:9000/userinfo -H "Authorization: Bearer <access_token>"
```

ブラウザで `http://localhost:9000/login` を開き `alice / password` でログインできれば、
フォームログイン側も動いています。認可コードフロー全体の確認は client-app と合わせて
README の起動手順で行います。PAR の curl は第9章を参照してください。

### 12. テストクラス `AuthServerTest` を書く

`@SpringBootTest` + `@AutoConfigureMockMvc` で実サーバーを立てずにエンドポイントを叩きます。

| テストメソッド | 確認内容 | 要点 |
|---|---|---|
| `discoveryExposesEndpointsIncludingPar` | Discovery が 200 で、`issuer` が `http://localhost:9000`、認可／トークン／JWKS の各エンドポイントと PAR エンドポイントを含む | `jsonPath` で値を検証し、PAR は本文の文字列包含で確認 |
| `clientCredentialsIssuesAccessToken` | `machine` の client_credentials で `access_token` と `token_type=Bearer` が返る | `httpBasic("machine", ...)` でクライアント認証を再現 |
| `wrongClientSecretIsRejected` | 誤ったシークレットは 401 | 「正しく拒否されること」もテストする |
| `pushedAuthorizationRequestReturnsRequestUri` | PAR が 201 で `request_uri` と `expires_in` を返す | 第9章。PKCE の `code_challenge`（S256）付きで POST |

```java
@SpringBootTest
@AutoConfigureMockMvc
class AuthServerTest {
    @Autowired MockMvc mvc;

    @Test
    void clientCredentialsIssuesAccessToken() throws Exception {
        mvc.perform(post("/oauth2/token")
                .with(httpBasic("machine", "machine-secret"))
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("grant_type", "client_credentials")
                .param("scope", "notes.read"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.access_token").exists())
            .andExpect(jsonPath("$.token_type").value("Bearer"));
    }
    // 他の3メソッドも同じ形（実ファイル参照）
}
```

実行は `mvn -pl auth-server test`（全体は `mvn test`）。

## 本番化で差し替える Bean

現行コードが定義している Bean と、フレームワークのデフォルト（インメモリ）に任せているものを
区別して、本番化の差し替え先を示します。

| 対象 | 現行（学習用） | 本番での差し替え |
|---|---|---|
| `registeredClients` Bean | `InMemoryRegisteredClientRepository` に2件ハードコード | `JdbcRegisteredClientRepository`（`JdbcTemplate` を渡す）へ差し替え、公式スキーマ SQL を適用。シークレットは環境変数／シークレットマネージャから注入 |
| 認可情報の保存（Bean 未定義＝デフォルトのインメモリ） | 再起動で認可コード／トークンの状態が消える | `OAuth2AuthorizationService` に `JdbcOAuth2AuthorizationService` の Bean を定義して差し替え |
| 同意情報の保存（Bean 未定義＝デフォルトのインメモリ） | 同意が再起動で消える | `OAuth2AuthorizationConsentService` に `JdbcOAuth2AuthorizationConsentService` の Bean を定義して差し替え |
| `users` Bean | `InMemoryUserDetailsManager`（alice/admin） | DB を引く `UserDetailsService` 実装、または外部 IdP へ委譲 |
| `jwkSource` Bean | 起動ごとに RSA 鍵を生成 | 永続化した鍵（鍵ストア／KMS／HSM）を読み込む `JWKSource` に差し替え、旧鍵を JWKS に残しながらのローテーション運用 |
| `authorizationServerSettings` Bean | `issuer("http://localhost:9000")` | 公開 HTTPS URL に変更。client / resource 側の `issuer-uri` も追随 |
| `authorizationServerChain` / `defaultChain` | 学習用の最小構成 | HTTPS 前提、監査ログ、レート制限、同意画面・ログイン画面の作り込みを追加 |

JDBC 化には別途、データソース設定（`spring.datasource.*`）と JDBC スターターの追加が必要です
（現行 `pom.xml` には含まれていません）。

## 確認問題
1. 署名鍵を再起動のたびに生成し直すと何が困るか。
2. 同意画面を省略してよいのはどんな場合か。
3. `registeredClients` を JDBC 化するとき、他にどの Bean の差し替えがセットで必要になるか。
