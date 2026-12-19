# 第6章 リソースサーバーとJWT検証、スコープ／クレームによる認可

## 概念
`spring-boot-starter-security-oauth2-resource-server` は Bearer JWT を検証する:
署名（JWKS）、`iss`、`exp`、必要に応じて `aud`。検証を通れば `Jwt` が認証情報になる。

認可は2層:
- スコープ: `notes.read` → `SCOPE_notes.read` として `@PreAuthorize` で判定
- ロールクレーム: 認可サーバーが付与した `roles` を `ROLE_ADMIN` 等として取り込む（カスタムコンバータ）

セッションを持たないステートレス構成のため CSRF は無効化している（Cookie認証ではないため）。

## 作るもの

`resource-server` モジュール一式です。JWTの検証（署名・`iss`・`exp`）は Spring Security が担うため、
自前で書くのは「設定ファイル」「フィルタチェーンと権限コンバータ」「コントローラ」だけです。

| ファイル | 役割 |
|---|---|
| `resource-server/pom.xml` | `spring-boot-starter-webmvc` と `spring-boot-starter-security-oauth2-resource-server` を依存に追加 |
| `resource-server/src/main/java/com/example/tutorial/resource/ResourceServerApplication.java` | `@SpringBootApplication` のエントリポイント |
| `resource-server/src/main/resources/application.yml` | ポート8082、JWT検証用の `issuer-uri` |
| `resource-server/src/main/java/com/example/tutorial/resource/SecurityConfig.java` | ステートレスな `SecurityFilterChain` と、scope / `roles` クレームを権限に変換する `jwtConverter()` |
| `resource-server/src/main/java/com/example/tutorial/resource/NotesController.java` | `/api/public`、`/api/notes`（GET/POST）、`/api/admin/stats`。`@PreAuthorize` でスコープ判定 |
| `resource-server/src/test/java/com/example/tutorial/resource/NotesControllerTest.java` | `jwt()` モックでスコープ／ロールの合否を検証する6テスト |

認可サーバー側の前提として、`auth-server` の `tokenCustomizer` がアクセストークンに
`roles` クレーム（例: `["ROLE_USER", "ROLE_ADMIN"]`）を付与しています（第4・7章）。
この章のコンバータは、それを権限として取り込む受け側です。

## 手順

### 1. `resource-server/pom.xml` にスターターを追加する

クライアント用（第5章）とは別のスターターです。こちらは「Bearer トークンを受け取って検証する」側の機能が入ります。

```xml
<dependencies>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-webmvc</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-security-oauth2-resource-server</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-test</artifactId><scope>test</scope></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-webmvc-test</artifactId><scope>test</scope></dependency>
  <dependency><groupId>org.springframework.security</groupId><artifactId>spring-security-test</artifactId><scope>test</scope></dependency>
</dependencies>
```

### 2. `ResourceServerApplication` を作る

通常の Spring Boot アプリと同じです。

```java
package com.example.tutorial.resource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
@SpringBootApplication
public class ResourceServerApplication {
    public static void main(String[] args) { SpringApplication.run(ResourceServerApplication.class, args); }
}
```

### 3. `application.yml` に `issuer-uri` を書く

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

- `issuer-uri` から Discovery を辿り、JWKS（公開鍵）の場所を取得します。
  受け取ったJWTはこの公開鍵で署名検証され、あわせて `iss` がこの issuer と一致すること、
  `exp` が期限内であることが検証されます。鍵のローテーションにも JWKS 経由で追随します。
- クライアント側（第5章）の `registration` / `provider` と違い、こちらに必要なのは
  「どの認可サーバーが発行したトークンを信じるか」だけです。client-id やシークレットは不要です。
- テスト用 `application.yml` はありません。後述の `jwt()` モックは認証情報を直接注入するため、
  実トークンの検証（＝認可サーバーへの接続）が走らず、この設定のままでテストが通ります。

### 4. `SecurityConfig` でフィルタチェーンを定義する

`com.example.tutorial.resource.SecurityConfig` には `@Configuration` に加えて
`@EnableMethodSecurity` を付けます。これがないと手順6の `@PreAuthorize` が効きません。

```java
/** 第6章: リソースサーバー。JWTの署名・iss・expを検証し、scope/rolesで認可する。 */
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
    // jwtConverter() は手順5
}
```

- `SessionCreationPolicy.STATELESS`: セッションを作りません。リクエストごとに Bearer トークンで認証します。
- `csrf(c -> c.disable())`: CSRF対策は「ブラウザが自動送信するCookie」で認証する場合のものです。
  Bearer トークンは明示的にヘッダへ付けるため、ここでは無効化して問題ありません（第8章）。
  逆にCookie認証のAPIでこれを真似してはいけません。
- URL単位の認可は3段です。`/api/public` は誰でも可、`/api/admin/**` は `ROLE_ADMIN` 権限が必須、
  それ以外は認証済み（有効なトークン）であること。スコープ単位の細かい判定はコントローラ側で行います。
- `.oauth2ResourceServer(o -> o.jwt(...))` が Bearer JWT 検証の有効化です。
  トークンがない・検証に失敗したリクエストは 401 になります（ログイン画面へのリダイレクトはしません。
  APIなので当然です）。検証を通ったJWTは、手順5のコンバータで権限付きの認証情報に変換されます。

### 5. `jwtConverter()` で scope と `roles` クレームを権限に変換する

デフォルトの変換では `scope` クレームだけが `SCOPE_xxx` という権限になります。
このサンプルでは、それに加えて認可サーバーが付与した `roles` クレームも権限として取り込みます。

```java
/** scope -> SCOPE_xxx、roles クレーム -> ROLE_xxx として取り込む */
Converter<Jwt, AbstractAuthenticationToken> jwtConverter() {
    JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();
    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(jwt -> {
        Collection<GrantedAuthority> authorities = new ArrayList<>(scopes.convert(jwt));
        List<String> roles = jwt.getClaimAsStringList("roles");
        if (roles != null) {
            roles.forEach(r -> authorities.add(new SimpleGrantedAuthority(r)));
        }
        return authorities;
    });
    return converter;
}
```

- `JwtGrantedAuthoritiesConverter` が標準の変換で、`scope: "notes.read"` を
  権限 `SCOPE_notes.read` にします。まずこれで権限リストを作ります。
- `jwt.getClaimAsStringList("roles")` で `roles` クレームを文字列リストとして読み、
  そのまま `SimpleGrantedAuthority` にして追加します。認可サーバー側の `tokenCustomizer` が
  `ROLE_USER` / `ROLE_ADMIN` という権限名の形で入れているため、ここでは接頭辞を付け直しません。
  （クレームの形式は発行側と受信側の取り決めです。発行側が `ADMIN` のような素の名前を入れる設計なら、
  ここで `"ROLE_" + r` と変換する必要があります。）
- `roles` クレームが存在しない・空のトークン（例: ユーザーのいない client_credentials で
  発行されたもの）でも壊れないよう、`null` チェックを入れています。
  その場合はスコープ由来の権限だけになります。
- このメソッド自体は Bean ではなく、手順4のチェーン定義から直接呼ばれます。

### 6. `NotesController` を実装する

`com.example.tutorial.resource.NotesController` は `@RestController` + `@RequestMapping("/api")` で、
メモをインメモリのリストに保持する最小構成です（DBは使いません）。

```java
@RestController
@RequestMapping("/api")
public class NotesController {
    private final List<String> notes = new CopyOnWriteArrayList<>(List.of("最初のメモ"));

    @GetMapping("/public")
    Map<String, String> publicInfo() { return Map.of("message", "誰でも見られる"); }

    @GetMapping("/notes")
    @PreAuthorize("hasAuthority('SCOPE_notes.read')")
    Map<String, Object> list(@AuthenticationPrincipal Jwt jwt) {
        return Map.of("subject", jwt.getSubject(), "notes", notes);
    }

    @PostMapping("/notes")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SCOPE_notes.write')")
    Map<String, Object> create(@RequestBody Map<String, String> body) {
        notes.add(body.getOrDefault("text", ""));
        return Map.of("notes", notes);
    }

    @GetMapping("/admin/stats")
    Map<String, Object> stats() { return Map.of("count", notes.size()); }
}
```

エンドポイントごとの認可:

| エンドポイント | 認可 | 判定場所 |
|---|---|---|
| `GET /api/public` | 誰でも可 | `SecurityConfig` の `permitAll` |
| `GET /api/notes` | `SCOPE_notes.read` 必須 | `@PreAuthorize`（メソッド） |
| `POST /api/notes` | `SCOPE_notes.write` 必須、成功時201 | `@PreAuthorize`（メソッド） |
| `GET /api/admin/stats` | `ROLE_ADMIN` 必須 | `SecurityConfig` の URLルール |

- `@PreAuthorize("hasAuthority('SCOPE_notes.read')")` の文字列は、手順5で変換された権限名と一致させます。
  スコープ名 `notes.read` そのものではなく、`SCOPE_` 接頭辞付きである点に注意してください。
  権限が足りない場合は 403 になります（トークン自体がない・無効な場合は 401）。
- `list` の `@AuthenticationPrincipal Jwt jwt` で、検証済みJWTをそのまま受け取れます。
  `jwt.getSubject()` はトークンの `sub`（ユーザー経由ならユーザー名、
  client_credentials ならクライアントID）です。
- `/api/admin/stats` には `@PreAuthorize` がありません。URLルール側で `ROLE_ADMIN` を要求しているためです。
  「URL単位」と「メソッド単位」の2方式を意図的に使い分けています。

### 7. 起動して curl で確認する

```bash
mvn -pl auth-server spring-boot:run       # ターミナル1（9000）
mvn -pl resource-server spring-boot:run   # ターミナル2（8082）
```

まず第3章と同じく、client_credentials で `notes.read` だけのトークンを取得します。

```bash
TOKEN=$(curl -s -u machine:machine-secret \
  -d 'grant_type=client_credentials&scope=notes.read' \
  http://localhost:9000/oauth2/token | sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p')
```

そのうえで、各エンドポイントの合否を確認します。

```bash
curl http://localhost:8082/api/public                                    # 200（トークン不要）
curl http://localhost:8082/api/notes                                     # 401（トークンなし）
curl -H "Authorization: Bearer $TOKEN" http://localhost:8082/api/notes   # 200（notes.read あり）
curl -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"text":"x"}' http://localhost:8082/api/notes                      # 403（notes.write がない）
curl -H "Authorization: Bearer $TOKEN" http://localhost:8082/api/admin/stats  # 403（ROLE_ADMIN がない）
```

`GET /api/admin/stats` が200になるのは、`admin` ユーザーでログインした認可コードフロー経由の
トークン（`roles` に `ROLE_ADMIN` が入る）を使った場合です。
ブラウザ経由では第5章の `/call-api` が `notes.read` の確認に相当します。

## テスト

`NotesControllerTest`（`resource-server/src/test/java/com/example/tutorial/resource/`）に6つのテストがあります。
認可サーバーを立てず、Spring Security Test の `jwt()` で「検証済みJWTを持つ認証状態」を直接注入します。
`.authorities(() -> "SCOPE_notes.read")` のように、変換後の権限名をそのまま指定するのが要点です
（scopeクレームからの変換自体はフレームワーク側の仕事なので、ここでは変換結果を前提に判定だけを検証します）。

| テスト | 検証内容 |
|---|---|
| `publicEndpointIsOpen` | トークンなしで `/api/public` が200 |
| `notesRequireToken` | トークンなしで `/api/notes` が401 |
| `readScopeCanListNotes` | `SCOPE_notes.read` で `GET /api/notes` が200、`notes` が配列 |
| `readScopeCannotCreateNote` | `SCOPE_notes.read` のみで `POST /api/notes` が403 |
| `writeScopeCanCreateNote` | `SCOPE_notes.write` で `POST /api/notes` が201 |
| `adminEndpointRequiresAdminRole` | `SCOPE_notes.read` では `/api/admin/stats` が403、`ROLE_ADMIN` では200 |

代表的な書き方は次のとおりです（残りも同じ形です）。

```java
@SpringBootTest
@AutoConfigureMockMvc
class NotesControllerTest {
    @Autowired MockMvc mvc;

    @Test
    void notesRequireToken() throws Exception {
        mvc.perform(get("/api/notes")).andExpect(status().isUnauthorized());
    }

    @Test
    void readScopeCanListNotes() throws Exception {
        mvc.perform(get("/api/notes").with(jwt().authorities(() -> "SCOPE_notes.read")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.notes").isArray());
    }

    @Test
    void readScopeCannotCreateNote() throws Exception {
        mvc.perform(post("/api/notes").with(jwt().authorities(() -> "SCOPE_notes.read"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"x\"}"))
            .andExpect(status().isForbidden());
    }

    @Test
    void adminEndpointRequiresAdminRole() throws Exception {
        mvc.perform(get("/api/admin/stats").with(jwt().authorities(() -> "SCOPE_notes.read")))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/stats").with(jwt().authorities(() -> "ROLE_ADMIN")))
            .andExpect(status().isOk());
    }
}
```

実行:

```bash
mvn -pl resource-server test
```

注意: `jwt()` モックは署名検証や `iss` / `exp` の検証を迂回します。
「権限判定が正しいか」はこのテストで担保できますが、「実トークンを正しく検証できるか」は
手順7の curl 確認（実サーバー同士）で担保する、という分担です。

## 確認問題
1. JWT の署名検証を省略すると何が起きるか。
2. スコープとロールの使い分けは（委譲範囲 vs ユーザー属性）。
