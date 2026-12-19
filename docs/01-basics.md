# 第1章 認証と認可の基礎、Spring Securityのフィルタチェーン

この章では、チュートリアル全体の土台になる **3モジュール構成** と、各モジュールの
`SecurityConfig`（フィルタチェーンの定義）を作ります。個々の Bean の中身
（ユーザー定義、クライアント登録、鍵など）は第2・3・7章で順に掘り下げますが、
「どのファイルに何を書くか」の全体像はこの章で掴んでください。

## 概念
- **認証 (Authentication)**: 「あなたは誰か」を確認すること。パスワード、パスキー、IDトークンなど。
- **認可 (Authorization)**: 「あなたに何を許可するか」を決めること。ロール、スコープ、クレームなど。
- 混同しやすいが別物。OAuth 2.0 は本来「認可」の委譲の仕組みで、認証は OpenID Connect が担う（第4章）。

Spring Security は Servlet フィルタチェーンとして動作する。リクエストは複数のフィルタを順に通過し、
認証フィルタが `SecurityContext` に認証情報を入れ、認可フィルタがURL/メソッド単位で許可判定をする。
`SecurityFilterChain` Bean を複数定義し、`@Order` で優先順位を付けるのが基本形（auth-server の `SecurityConfig` 参照）。

## 作るもの

### 全体構成（3モジュール）

| モジュール | 役割 | ポート | パッケージ |
|---|---|---|---|
| `auth-server` | 認可サーバー（Spring Authorization Server）。ユーザー認証、同意、トークン発行 | 9000 | `com.example.tutorial.auth` |
| `client-app` | OAuth2クライアント。OIDCログインしてAPIを呼ぶ | 8081 | `com.example.tutorial.client` |
| `resource-server` | リソースサーバー。JWTを検証してAPIを提供 | 8082 | `com.example.tutorial.resource` |

### この章で作成するクラス一覧

| 完全修飾名 | モジュール | ファイルパス | 役割 |
|---|---|---|---|
| `com.example.tutorial.auth.AuthServerApplication` | auth-server | `auth-server/src/main/java/com/example/tutorial/auth/AuthServerApplication.java` | 起動クラス（`@SpringBootApplication`） |
| `com.example.tutorial.auth.SecurityConfig` | auth-server | `auth-server/src/main/java/com/example/tutorial/auth/SecurityConfig.java` | 認可サーバー用チェーン（`@Order(1)`）とフォームログイン用チェーン（`@Order(2)`）、各種 Bean |
| `com.example.tutorial.client.ClientApplication` | client-app | `client-app/src/main/java/com/example/tutorial/client/ClientApplication.java` | 起動クラス |
| `com.example.tutorial.client.SecurityConfig` | client-app | `client-app/src/main/java/com/example/tutorial/client/SecurityConfig.java` | OIDCログイン用チェーン（`oauth2Login`） |
| `com.example.tutorial.client.HomeController` | client-app | `client-app/src/main/java/com/example/tutorial/client/HomeController.java` | `/`、`/me`、`/call-api`（詳細は第4・5章） |
| `com.example.tutorial.resource.ResourceServerApplication` | resource-server | `resource-server/src/main/java/com/example/tutorial/resource/ResourceServerApplication.java` | 起動クラス |
| `com.example.tutorial.resource.SecurityConfig` | resource-server | `resource-server/src/main/java/com/example/tutorial/resource/SecurityConfig.java` | ステートレスなJWT検証チェーン |
| `com.example.tutorial.resource.NotesController` | resource-server | `resource-server/src/main/java/com/example/tutorial/resource/NotesController.java` | `/api/**` のメモAPI（詳細は第6章） |

テストクラスは各モジュールに1つずつ置きます（書き方は各章の「テスト」参照）。

| 完全修飾名 | ファイルパス | 役割 |
|---|---|---|
| `com.example.tutorial.auth.AuthServerTest` | `auth-server/src/test/java/com/example/tutorial/auth/AuthServerTest.java` | Discovery、トークン発行、PAR |
| `com.example.tutorial.client.HomeControllerTest` | `client-app/src/test/java/com/example/tutorial/client/HomeControllerTest.java` | 公開ページ、未ログイン時のリダイレクト、OIDCクレーム |
| `com.example.tutorial.resource.NotesControllerTest` | `resource-server/src/test/java/com/example/tutorial/resource/NotesControllerTest.java` | スコープ／ロールによる認可の合否 |

### 手順

ゼロから再現する場合は、次の順序で作ると依存関係で詰まりません。

1. **ルート `pom.xml` を作る**（親POM＋3モジュール宣言）
2. **各モジュールの `pom.xml` を作る**（スターターの違いがモジュールの役割そのもの）
3. **各モジュールの `application.yml` を作る**（ポートと接続先）
4. **3つの `*Application` クラスを作る**
5. **3つの `SecurityConfig` を作る**（この章の主役。Bean の中身は第2・3・7章）
6. **コントローラーを置く**（`HomeController` / `NotesController`。中身は第4〜6章）
7. **起動して確認する**（「動かし方」参照）

#### 手順1: ルート `pom.xml`

Spring Boot 4.2.1 を親にし、3モジュールを束ねます。バージョン管理は Boot の親POMに任せ、
各モジュールでは依存のバージョンを書かないのがポイントです。

```xml
<parent>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-parent</artifactId>
  <version>4.2.1</version>
  <relativePath/>
</parent>
<groupId>com.example</groupId>
<artifactId>spring-security-oauth-tutorial</artifactId>
<version>0.1.0-SNAPSHOT</version>
<packaging>pom</packaging>
<modules>
  <module>auth-server</module>
  <module>resource-server</module>
  <module>client-app</module>
</modules>
<properties>
  <java.version>21</java.version>
</properties>
```

#### 手順2: 各モジュールの `pom.xml`

3モジュールとも骨格は同じで、違うのは **OAuth2系スターター1つ** です。
Boot 4 ではスターター名が変わっているので注意してください（旧 `spring-boot-starter-web` →
`spring-boot-starter-webmvc`）。

| モジュール | 実行時スターター | テスト用（`test` スコープ、3モジュール共通） |
|---|---|---|
| auth-server | `spring-boot-starter-webmvc`、`spring-boot-starter-security-oauth2-authorization-server` | `spring-boot-starter-test`、`spring-boot-starter-webmvc-test`、`org.springframework.security:spring-security-test` |
| client-app | `spring-boot-starter-webmvc`、`spring-boot-starter-security-oauth2-client` | 同上 |
| resource-server | `spring-boot-starter-webmvc`、`spring-boot-starter-security-oauth2-resource-server` | 同上 |

auth-server の例（他2モジュールは2行目のスターター名だけが違います）:

```xml
<parent><groupId>com.example</groupId><artifactId>spring-security-oauth-tutorial</artifactId><version>0.1.0-SNAPSHOT</version></parent>
<artifactId>auth-server</artifactId>
<dependencies>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-webmvc</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-security-oauth2-authorization-server</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-test</artifactId><scope>test</scope></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-webmvc-test</artifactId><scope>test</scope></dependency>
  <dependency><groupId>org.springframework.security</groupId><artifactId>spring-security-test</artifactId><scope>test</scope></dependency>
</dependencies>
<build><plugins><plugin><groupId>org.springframework.boot</groupId><artifactId>spring-boot-maven-plugin</artifactId></plugin></plugins></build>
```

#### 手順3: 各モジュールの `application.yml`

ポートを固定し、client-app と resource-server は認可サーバーの `issuer-uri` を指します。
`issuer-uri` だけ書けば、各エンドポイントや JWKS の場所は Discovery
（`/.well-known/openid-configuration`）から自動取得されます（第4章）。

client-app（`client-app/src/main/resources/application.yml`。登録内容の意味は第3章）:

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

resource-server（`resource-server/src/main/resources/application.yml`）:

```yaml
server.port: 8082
spring:
  application.name: resource-server
  security:
    oauth2:
      resourceserver:
        jwt:
          # DiscoveryでJWKSを取得し署名検証する
          issuer-uri: http://localhost:9000
```

auth-server（`auth-server/src/main/resources/application.yml`）はポート9000の指定だけです。

> **注意（実ファイルとの差異）**: 現在の実ファイルは `application.yml` という名前でありながら、
> 中身が `server.port=9000` という properties 形式で書かれています。YAML として解釈すると
> 設定値にならないため、ゼロから書く場合は次の YAML 形式にしてください
> （実ファイル側の修正は別途必要です）。

```yaml
server:
  port: 9000
spring:
  application:
    name: auth-server
```

#### 手順4: `*Application` クラス

3モジュールとも同じ形です。`@SpringBootApplication` のコンポーネントスキャンは
このクラスのパッケージ配下が対象になるので、`SecurityConfig` やコントローラーは
必ず同じパッケージ（または配下）に置きます。

```java
package com.example.tutorial.auth;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
@SpringBootApplication
public class AuthServerApplication {
    public static void main(String[] args) { SpringApplication.run(AuthServerApplication.class, args); }
}
```

#### 手順5: 3つの `SecurityConfig`（フィルタチェーン）

`SecurityFilterChain` Bean を定義するメソッドが、Spring Security の設定の入口です。
引数の `HttpSecurity` にメソッドチェーンで設定を積み、最後に `http.build()` します。
共通の読み方は次のとおりです。

- `@Configuration` クラスの中に `@Bean SecurityFilterChain xxx(HttpSecurity http)` を書く。
- `authorizeHttpRequests(a -> a ...)` で URL 単位の認可ルールを書く。
  ルールは **書いた順に評価され、最初にマッチしたものが適用** される。
  個別ルールを先に、`.anyRequest()`（残り全部）を最後に書く。
- `permitAll()` = 誰でも可、`authenticated()` = 認証済みなら可、
  `hasAuthority("ROLE_ADMIN")` = その権限を持つ場合のみ可。
- 認証方式は `.formLogin(...)` / `.oauth2Login(...)` / `.oauth2ResourceServer(...)` のように
  チェーンごとに1つ（組み合わせも可）指定する。`Customizer.withDefaults()` は「デフォルト設定で有効化」。

**auth-server** はチェーンを2本持ちます。認可サーバーのエンドポイント
（`/oauth2/**`、`/.well-known/**` など）は Bearer／クライアント認証の世界、
ログイン画面はフォーム＋セッションの世界、と認証方式が違うためです。
`@Order` の小さい方が先に評価され、`securityMatcher(...)` で担当URLを絞ります。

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

/** 第2章: フォームログイン用フィルタチェーン */
@Bean
@Order(2)
SecurityFilterChain defaultChain(HttpSecurity http) throws Exception {
    http.authorizeHttpRequests(a -> a.anyRequest().authenticated())
        .formLogin(Customizer.withDefaults());
    return http.build();
}
```

読み方の要点:

- `authorizationServerChain`（`@Order(1)`）: `configurer.getEndpointsMatcher()` に
  マッチするURLだけを担当する。未認証で認可エンドポイントに来たら
  `LoginUrlAuthenticationEntryPoint("/login")` でログイン画面へ飛ばす。
  `.oidc(...)` は第4章、PAR は第9章で扱う。
- `defaultChain`（`@Order(2)`）: 上のチェーンにマッチしなかった残り全部（`securityMatcher` なし）
  を担当し、フォームログインで守る（第2章）。
- このクラスの残りの Bean（`users`、`passwordEncoder` は第2章、`registeredClients` は第3章、
  `jwkSource`、`authorizationServerSettings`、`tokenCustomizer` は第7章）は後続章で1つずつ追加する。

**client-app** はチェーン1本です。トップだけ公開し、他は OIDC ログイン必須にします。

```java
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

**resource-server** もチェーン1本ですが、セッションを持たない API 用の形です。
クラスに `@EnableMethodSecurity` が付き、メソッド単位の `@PreAuthorize`（第6章）が有効になります。

```java
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain chain(HttpSecurity http) throws Exception {
        http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .csrf(c -> c.disable()) // BearerトークンAPIはセッションCookieを使わないため無効化（第8章）
            .authorizeHttpRequests(a -> a
                .requestMatchers("/api/public").permitAll()
                .requestMatchers("/api/admin/**").hasAuthority("ROLE_ADMIN")
                .anyRequest().authenticated())
            .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(jwtConverter())));
        return http.build();
    }
    // jwtConverter() の中身は第6章
}
```

3チェーンの比較:

| | auth-server `@Order(1)` | auth-server `@Order(2)` | client-app | resource-server |
|---|---|---|---|---|
| 担当URL | 認可サーバーのエンドポイントのみ | 残り全部 | 全部 | 全部 |
| 認証方式 | クライアント認証／セッション（同意画面） | フォームログイン＋セッション | OIDCログイン（認可コードフロー）＋セッション | Bearer JWT |
| 未認証時の応答 | `/login` へリダイレクト | `/login` へリダイレクト | 認可サーバーへリダイレクト | 401 |
| CSRF | 有効（デフォルト） | 有効（デフォルト） | 有効（デフォルト） | 無効化（Cookieを使わないため） |
| セッション | あり | あり | あり | なし（STATELESS） |

#### 手順6: コントローラーを置く

チェーンだけでは確認できないので、最小のコントローラーも置きます。
`HomeController` は `/`（公開）、`/me`（IDトークンのクレーム表示、第4章）、
`/call-api`（アクセストークンでAPI呼び出し、第5章）の3メソッド、
`NotesController` は `/api/public`、`/api/notes`（GET/POST）、`/api/admin/stats` です。
中身の解説は各章に譲り、ここでは「公開URLと要認証URLが混在する」ことだけ押さえます。

## 動かし方
ターミナルを3つ開き、認可サーバーから順に起動します（client-app と resource-server は
起動時に `issuer-uri` の Discovery を読むため、auth-server が先です）。

```bash
mvn -pl auth-server spring-boot:run
mvn -pl resource-server spring-boot:run
mvn -pl client-app spring-boot:run
```

起動したら、チェーンごとの「未認証時の応答」の違いを確認します。

```bash
curl -i http://localhost:8082/api/notes    # 401（Bearerトークンなし）
curl -i http://localhost:8082/api/public   # 200（permitAll）
curl -i http://localhost:8081/             # 200（permitAll）
curl -i http://localhost:8081/me           # 302（/oauth2/authorization/tutorial へリダイレクト）
curl -i http://localhost:9000/             # 302（/login へリダイレクト）
```

## テスト
この章の確認は「公開URLは素通り、保護URLは未認証で弾かれる」ことです。
実サーバーを立てず、MockMvc でリクエストを流してステータスを検証します。

`resource-server` の `NotesControllerTest#notesRequireToken`（401になること）と
`#publicEndpointIsOpen`（200になること）:

```java
@Test
void publicEndpointIsOpen() throws Exception {
    mvc.perform(get("/api/public")).andExpect(status().isOk());
}

@Test
void notesRequireToken() throws Exception {
    mvc.perform(get("/api/notes")).andExpect(status().isUnauthorized());
}
```

`client-app` の `HomeControllerTest#meRedirectsToLoginWhenAnonymous`
（401ではなくログインへのリダイレクトになる点が resource-server との違い）と
`#homeIsPublic`:

```java
@Test
void homeIsPublic() throws Exception {
    mvc.perform(get("/")).andExpect(status().isOk());
}

@Test
void meRedirectsToLoginWhenAnonymous() throws Exception {
    mvc.perform(get("/me")).andExpect(status().is3xxRedirection());
}
```

テストクラスの共通の書き方:

- クラスに `@SpringBootTest` と `@AutoConfigureMockMvc` を付け、`@Autowired MockMvc mvc;` を注入する。
- `mvc.perform(get("..."))` でリクエストを送り、`.andExpect(status()...)` で結果を検証する。
- 認証済み状態を作る方法（`jwt()`、`oidcLogin()`、`httpBasic()`）は第2・3・6章で使う。
- 実行はルートで `mvn test`（モジュール単位なら `mvn -pl resource-server test`）。

## 確認問題
1. 認証と認可の違いを一言で説明できるか。
2. フィルタチェーンを複数に分ける理由は何か（ヒント: 認可サーバーのエンドポイントと通常画面で認証方式が違う）。
