# 第3章 OAuth 2.0の基礎（認可コードフロー、PKCE、スコープ）

この章では auth-server に「クライアントを登録する」部分、つまり `registeredClients` Bean を作ります。
ユーザーが第2章の `users` Bean だったのに対し、こちらは **アプリ側の登録簿** です。
登録した2クライアント（`web-app` と `machine`）で、認可コードフローと
client_credentials の両方を実際に動かして確認します。

## 概念
登場人物は4役: リソースオーナー（ユーザー）、クライアント（アプリ）、認可サーバー、リソースサーバー。

認可コードフローの流れ:
1. クライアントがブラウザを認可サーバーの `/oauth2/authorize` へリダイレクト（`response_type=code`, `scope`, `state`, PKCE の `code_challenge`）
2. ユーザーがログインし、同意する
3. 認可サーバーが `redirect_uri` へ認可コードを付けて戻す
4. クライアントがコードを `/oauth2/token` でアクセストークンと交換（この通信はサーバー間、クライアント認証あり）
5. アクセストークンでリソースサーバーのAPIを呼ぶ

重要ポイント:
- **PKCE**: コード横取り対策。`code_verifier` のハッシュ（S256）を先に送り、交換時に原本を提示する。現在は機密クライアントでも必須が推奨。本プロジェクトでは `requireProofKey(true)`。
- **state**: CSRF・レスポンスすり替え対策のランダム値。
- **スコープ**: 委譲する権限の範囲（例: `notes.read`）。ユーザーのロールとは別概念。
- **redirect_uri** は事前登録した値と完全一致のみ許可する（オープンリダイレクト防止）。
- implicit / password グラントは現在のベストプラクティス（RFC 9700）で非推奨。使わない。

## 作るもの

### この章で作成／変更するクラス一覧

| 完全修飾名 | モジュール | ファイルパス | 役割 |
|---|---|---|---|
| `com.example.tutorial.auth.SecurityConfig` | auth-server | `auth-server/src/main/java/com/example/tutorial/auth/SecurityConfig.java` | `registeredClients` Bean を追加する（この章の主役） |
| `com.example.tutorial.auth.AuthServerTest` | auth-server | `auth-server/src/test/java/com/example/tutorial/auth/AuthServerTest.java` | トークン発行・拒否のテスト |

`pom.xml` の変更はありません（第1章のスターターで足ります）。
`application.yml` は、登録内容と対になる client-app 側の設定を確認します（後述）。

前提として、同じ `SecurityConfig` に次の Bean が存在している必要があります。
`registeredClients` だけではトークンは発行されません。

| Bean | 章 | 役割 |
|---|---|---|
| `authorizationServerChain`（`@Order(1)`） | 第1章 | `/oauth2/authorize`、`/oauth2/token` 等のエンドポイントを提供する |
| `users` / `passwordEncoder` | 第2章 | ログインするユーザーと、シークレットのハッシュ化 |
| `jwkSource` | 第7章 | トークン署名用の RSA 2048bit 鍵（起動時生成） |
| `authorizationServerSettings` | 第7章 | issuer を `http://localhost:9000` に固定する |
| `tokenCustomizer` | 第7章 | アクセストークンに `roles` クレームを追加する |

### 手順

1. **`registeredClients` Bean を作る**（`web-app` と `machine` の2クライアントを登録）
2. **client-app の `application.yml` が登録内容と一致しているか確認する**
3. **起動して curl で確認する**（client_credentials → API呼び出し → 異常系）
4. **認可コードフローをブラウザ／手動で確認する**（PKCE含む）
5. **テストを書く**

#### 手順1: `registeredClients` Bean

`RegisteredClientRepository` 型の Bean を定義すると、認可サーバーがクライアントの照合に使います。
学習用にインメモリ実装へ2クライアントを登録します。引数の `PasswordEncoder` は
第2章の Bean が注入され、クライアントシークレットもパスワード同様ハッシュ化して保持します。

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

`web-app` のメソッドチェーンを1行ずつ読むと:

| 呼び出し | 意味・注意点 |
|---|---|
| `RegisteredClient.withId(UUID.randomUUID().toString())` | 内部ID。`clientId` とは別物で、再起動ごとに変わってよい |
| `.clientId("web-app")` | クライアントID。認可リクエストやトークンリクエストで名乗る名前 |
| `.clientSecret(encoder.encode("web-app-secret"))` | シークレットはハッシュ化して保持。平文のままでは照合に失敗する |
| `.clientAuthenticationMethod(CLIENT_SECRET_BASIC)` | トークン交換時のクライアント認証は HTTP Basic（`client_id:client_secret`） |
| `.authorizationGrantType(AUTHORIZATION_CODE)` | 認可コードフローを許可する |
| `.authorizationGrantType(REFRESH_TOKEN)` | リフレッシュトークンの発行も許可する（アクセストークン期限切れ時の再発行用） |
| `.redirectUri("http://localhost:8081/login/oauth2/code/tutorial")` | 認可コードの戻し先。リクエスト側の値と **完全一致** した場合のみ許可される |
| `.postLogoutRedirectUri("http://localhost:8081/")` | ログアウト後の戻し先（OIDC RP-Initiated Logout 用） |
| `.scope(OidcScopes.OPENID).scope(OidcScopes.PROFILE)` | OIDC 用スコープ。`openid` があると IDトークンが発行される（第4章） |
| `.scope("notes.read").scope("notes.write")` | API用スコープ。ここに登録した範囲までしか要求できない |
| `.clientSettings(... requireProofKey(true))` | PKCE 必須。`code_challenge` なしの認可リクエストは拒否される |
| `.clientSettings(... requireAuthorizationConsent(true))` | 同意画面を毎回出す（学習用にフローを目視するため） |
| `.tokenSettings(... accessTokenTimeToLive(15分))` | アクセストークンの有効期限。短めにして漏洩時の被害を抑える |
| `.tokenSettings(... refreshTokenTimeToLive(8時間))` | リフレッシュトークンの有効期限 |

`machine` は対照的に最小構成です。ユーザーが介在しないサービス間通信用なので、
`redirectUri` も同意も PKCE もありません。スコープは `notes.read` のみで、
`clientSettings` / `tokenSettings` を書いていないためデフォルト値が使われます
（`web-app` の15分／8時間とは別設定になる点に注意）。

2クライアントの対比:

| | `web-app` | `machine` |
|---|---|---|
| 用途 | ブラウザを使うユーザー向けアプリ（client-app） | サービス間通信（バッチ等） |
| グラントタイプ | `authorization_code` + `refresh_token` | `client_credentials` |
| ユーザーのログイン・同意 | 必要（同意画面あり） | なし |
| PKCE | 必須 | 対象外（認可コードを使わない） |
| スコープ | `openid`, `profile`, `notes.read`, `notes.write` | `notes.read` |
| トークンTTL | アクセス15分／リフレッシュ8時間 | デフォルト |

#### 手順2: client-app の `application.yml` との対応を確認する

認可サーバー側の登録と、クライアント側の設定は対になっています。
どちらか一方だけ変えるとフローが失敗するので、対応関係を押さえてください。

| auth-server の登録（`registeredClients`） | client-app の `application.yml`（`registration.tutorial`） |
|---|---|
| `.clientId("web-app")` | `client-id: web-app` |
| `.clientSecret(encode("web-app-secret"))` | `client-secret: web-app-secret`（こちらは平文。送る側なので当然） |
| `.authorizationGrantType(AUTHORIZATION_CODE)` | `authorization-grant-type: authorization_code` |
| `.redirectUri("http://localhost:8081/login/oauth2/code/tutorial")` | `redirect-uri: "{baseUrl}/login/oauth2/code/{registrationId}"`（展開すると左と一致。`tutorial` は registration 名） |
| `.scope(...)` ×4 | `scope: openid,profile,notes.read,notes.write` |
| issuer `http://localhost:9000`（`authorizationServerSettings`） | `provider.tutorial.issuer-uri: http://localhost:9000` |

## 動かし方

3アプリを起動します（起動順は第1章参照）。

```bash
mvn -pl auth-server spring-boot:run
mvn -pl resource-server spring-boot:run
mvn -pl client-app spring-boot:run
```

### client_credentials を curl で確認（ユーザーなしの最短経路）

```bash
# 1. トークン取得（-u が CLIENT_SECRET_BASIC に対応する）
curl -s -u machine:machine-secret \
  -d 'grant_type=client_credentials&scope=notes.read' \
  http://localhost:9000/oauth2/token
# → {"access_token":"eyJ...","scope":"notes.read","token_type":"Bearer","expires_in":...}

# 2. 取得したトークンでAPIを呼ぶ
curl -s -H "Authorization: Bearer <access_token>" http://localhost:8082/api/notes
# → {"subject":"machine","notes":["最初のメモ"]}（subject がクライアントIDになる点に注目）

# 3. 異常系: シークレット違い → 401
curl -i -u machine:wrong -d 'grant_type=client_credentials' http://localhost:9000/oauth2/token

# 4. 異常系: 登録していないスコープ → 400 invalid_scope
curl -i -u machine:machine-secret \
  -d 'grant_type=client_credentials&scope=notes.write' http://localhost:9000/oauth2/token

# 5. 異常系: notes.read しかないトークンで POST → 403（認可は第6章）
curl -i -X POST -H "Authorization: Bearer <access_token>" \
  -H 'Content-Type: application/json' -d '{"text":"x"}' http://localhost:8082/api/notes
```

アクセストークンは JWT なので、`https://jwt.io` 等に貼るか
`echo <access_token> | cut -d. -f2 | base64 -d` でペイロード（`iss`、`sub`、`scope`、`exp`、
そして `tokenCustomizer` が足した `roles`）を確認できます。

### 認可コードフローを確認

通常は client-app 経由で一気に流れます。http://localhost:8081/me を開くと
認可サーバーへリダイレクトされ、`alice / password` でログイン → 同意画面で許可 →
client-app に戻ってクレームが表示されます（詳細は第4・5章）。

PKCE の中身を目視したい場合は、手動でも辿れます。

```bash
# 1. code_verifier（ランダム文字列）と code_challenge（その SHA-256 を base64url 化）を生成
VERIFIER=$(openssl rand -base64 48 | tr '+/' '-_' | tr -d '=')
CHALLENGE=$(printf %s "$VERIFIER" | openssl dgst -sha256 -binary | base64 | tr '+/' '-_' | tr -d '=')
echo "verifier=$VERIFIER"
echo "challenge=$CHALLENGE"
```

2. ブラウザで次のURLを開く（`code_challenge` に上の値を入れる）。
   ログインと同意を済ませると、`redirect_uri` へ `?code=...&state=xyz` 付きで戻る
   （client-app が起動していないと接続エラー画面になるが、アドレスバーの `code` は読める）。

```
http://localhost:9000/oauth2/authorize?response_type=code&client_id=web-app&redirect_uri=http://localhost:8081/login/oauth2/code/tutorial&scope=openid%20notes.read&state=xyz&code_challenge=<CHALLENGE>&code_challenge_method=S256
```

3. コードをトークンと交換する。`code_verifier` の原本提示が PKCE の検証になる。
   わざと間違った verifier を送ると拒否されることも確認するとよい。

```bash
curl -s -u web-app:web-app-secret http://localhost:9000/oauth2/token \
  -d 'grant_type=authorization_code' \
  -d 'code=<認可コード>' \
  -d 'redirect_uri=http://localhost:8081/login/oauth2/code/tutorial' \
  -d "code_verifier=$VERIFIER"
# → access_token / refresh_token / id_token（openid スコープのため）が返る
```

認可コードは短命で1回限りです。同じコードで2回交換すると失敗します。

## テスト

`AuthServerTest` の2メソッドで「発行できること」と「資格情報が違えば拒否されること」を検証します。
MockMvc にフォーム形式の POST を流し、`httpBasic()` ポストプロセッサで
クライアント認証（`CLIENT_SECRET_BASIC`）を再現するのが要点です。

```java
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

@Test
void wrongClientSecretIsRejected() throws Exception {
    mvc.perform(post("/oauth2/token")
            .with(httpBasic("machine", "wrong"))
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .param("grant_type", "client_credentials"))
        .andExpect(status().isUnauthorized());
}
```

書き方の要点:

- トークンエンドポイントは JSON ではなく `application/x-www-form-urlencoded` で受ける。
  `.contentType(MediaType.APPLICATION_FORM_URLENCODED)` と `.param(...)` の組み合わせが必須。
- クラスには `@SpringBootTest` と `@AutoConfigureMockMvc` を付け、`MockMvc` を注入する（第1章）。
  実サーバーや実ポートは不要で、issuer の文字列 `http://localhost:9000` はそのまま使われる。
- 正常系はステータスだけでなく `jsonPath("$.access_token").exists()` まで見る。
  異常系（401）も対で書くことで「何でも通る」状態を防ぐ。
- 実行は `mvn -pl auth-server test`。Discovery の確認（`discoveryExposesEndpointsIncludingPar`）は第4章、
  PAR（`pushedAuthorizationRequestReturnsRequestUri`）は第9章で扱う。

## 確認問題
1. アクセストークンをブラウザ経由で直接渡さず、認可コードを挟む理由は。
2. PKCE が防ぐ攻撃と、state が防ぐ攻撃の違いは。
