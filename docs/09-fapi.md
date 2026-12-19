# 第9章 発展編: FAPI（Financial-grade API）

## 概念
FAPI は OpenID Foundation が策定する、金融など高リスクAPI向けに OAuth 2.0 / OIDC を厳格化したセキュリティプロファイル。
通常の OAuth が「選択肢の集合」なのに対し、FAPI は「安全な選択肢だけに固定した組み合わせ」である。

### FAPI 1.0 Advanced
- 署名付きリクエストオブジェクト（JAR, RFC 9101）が必須。認可パラメータ改ざんを防ぐ
- レスポンスも署名（JARM、または `code id_token` のハイブリッド）
- 送信者拘束トークン: mTLS バインド（RFC 8705）
- クライアント認証: `private_key_jwt` / mTLS（共有シークレット不可）

### FAPI 2.0 Security Profile（2025年2月 Final）
1.0 の運用経験を踏まえて簡素化・厳格化された現行プロファイル:
- **PAR（RFC 9126）必須**: 認可パラメータはブラウザ経由でなく、クライアント認証付きで直接POSTし、`request_uri` だけをブラウザに運ばせる。非PARリクエストは拒否
- **PKCE S256 必須**、`response_type=code` のみ、認可コード寿命60秒以内
- **送信者拘束トークン必須**: DPoP（RFC 9449）または mTLS。盗まれた Bearer トークンの再利用を防ぐ
- **クライアント認証**: `private_key_jwt` または mTLS のみ
- 認可レスポンスに `iss`（RFC 9207）を含め、クライアントが検証（mix-up対策）
- 署名アルゴリズムは PS256 / ES256 / EdDSA（RS256・HS256・none 不可）

別途 **FAPI 2.0 Message Signing** は、否認防止のためのリクエスト/レスポンス署名を扱う。

### 通常のOAuth/OIDCとの違い（まとめ）
| 観点 | 通常 | FAPI 2.0 |
|---|---|---|
| 認可リクエスト | ブラウザ経由のクエリ | PAR必須 |
| PKCE | 推奨 | S256必須 |
| トークン | Bearer（持参人式） | DPoP/mTLSで送信者拘束 |
| クライアント認証 | シークレット可 | private_key_jwt / mTLS のみ |
| アルゴリズム | 幅広い | PS256/ES256/EdDSA のみ |

## Spring での対応状況（Spring Security 7.2 / Boot 4.2 時点）
| 要件 | 対応 | 備考 |
|---|---|---|
| PAR | 対応 | 認可サーバーに `/oauth2/par` エンドポイント。本プロジェクトでテスト済み |
| DPoPバインドトークン | 対応 | 認可サーバーの機能一覧に明記。リソースサーバー側のDPoP検証は構成追加が必要 |
| private_key_jwt | 対応 | クライアント認証方式として登録可能（JWKSで公開鍵を登録） |
| mTLS（tls_client_auth / 自己署名） | 対応 | クライアント認証方式として登録可能。証明書バインドの厳密な運用はTLS終端構成に依存 |
| JAR / JARM | 部分的 | 標準機能としての全面対応は未確認。FAPI 1.0 Advanced 準拠を名乗るには追加実装と適合性テストが必要 |
| FAPI適合性認証 | 未対応 | Spring 自体が FAPI 認証を取得しているわけではない。OpenID Foundation の適合性スイートで自システムを検証する必要がある |

つまり「部品は揃ってきたが、FAPI準拠は構成と運用で作り込むもの」であり、スターターを入れただけで準拠にはならない。

## 作るもの

この章で実コードに実装済みなのは **PAR の有効化1行とそのテスト** だけです。
private_key_jwt / DPoP / mTLS は未実装で、移行する場合にどのクラスをどう書き換えるかを
手順3・4で示します（コード例は例であり、実コードには入っていません）。

| 完全修飾名 | モジュール | ファイルパス | この章での役割 | 状態 |
|---|---|---|---|---|
| `com.example.tutorial.auth.SecurityConfig` | auth-server | `auth-server/src/main/java/com/example/tutorial/auth/SecurityConfig.java` | `authorizationServerChain` で PAR 有効化。移行時は `registeredClients` の認証方式と `jwkSource` の署名アルゴリズムも変更対象 | PAR 実装済み／他は未実装 |
| `com.example.tutorial.auth.AuthServerTest` | auth-server（test） | `auth-server/src/test/java/com/example/tutorial/auth/AuthServerTest.java` | PAR と Discovery の検証 | 実装済み |
| `com.example.tutorial.client.SecurityConfig` / `com.example.tutorial.client.HomeController` | client-app | `client-app/src/main/java/com/example/tutorial/client/` | 移行時は PAR 利用・private_key_jwt 署名・DPoP proof 生成の追加が必要。現行は通常の `oauth2Login` のまま | 未実装 |
| `com.example.tutorial.resource.SecurityConfig` | resource-server | `resource-server/src/main/java/com/example/tutorial/resource/SecurityConfig.java` | 移行時は DPoP／mTLS の送信者拘束検証の追加が必要。現行は Bearer JWT 検証のみ | 未実装 |

`pom.xml` / `application.yml` の変更は PAR 有効化だけなら不要です（認可サーバー用スターターに含まれます）。

## 手順

### 1. PAR を有効化する（実装済み）

`auth.SecurityConfig#authorizationServerChain` の configurer に1行足すだけです。

```java
http.securityMatcher(configurer.getEndpointsMatcher())
    .with(configurer, c -> c
        .oidc(Customizer.withDefaults())
        // FAPI章: PAR (RFC 9126) を有効化
        .pushedAuthorizationRequestEndpoint(Customizer.withDefaults()))
    .authorizeHttpRequests(a -> a.anyRequest().authenticated())
    .exceptionHandling(e -> e.authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint("/login")));
```

これで `/oauth2/par` エンドポイントが公開され、Discovery に
`pushed_authorization_request_endpoint` が載ります。

> 注意: これは「PAR を使えるようにする」有効化であり、FAPI 2.0 が要求する
> 「PAR 必須（非PARリクエストの拒否）」ではありません。現行コードでは通常の
> ブラウザ経由の認可リクエストも通ります。必須化するにはクライアント設定側で
> PAR 必須を指定する追加構成が必要で、本プロジェクトでは未実装です。

### 2. 起動して PAR を curl で確認する

```bash
mvn -pl auth-server spring-boot:run
```

```bash
# 1. Discovery に PAR エンドポイントが載っているか
curl -s http://localhost:9000/.well-known/openid-configuration

# 2. PAR: 認可パラメータをクライアント認証付きで直接POSTする
curl -u web-app:web-app-secret -X POST http://localhost:9000/oauth2/par \
  -d 'response_type=code&client_id=web-app' \
  -d 'redirect_uri=http://localhost:8081/login/oauth2/code/tutorial' \
  -d 'scope=openid notes.read&state=xyz' \
  -d 'code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM&code_challenge_method=S256'
# -> {"request_uri":"urn:ietf:params:oauth:request_uri:...","expires_in":...}
```

3. ブラウザには `client_id` と `request_uri` だけを渡して認可エンドポイントへ進みます
   （パラメータ本体はブラウザを経由しないので改ざん・漏洩の面が減る）。

   ```
   http://localhost:9000/oauth2/authorize?client_id=web-app&request_uri=urn:ietf:params:oauth:request_uri:...
   ```

   `request_uri` は短命・一回限りなので、2の応答を受けたらすぐ使います。
   ログイン（`alice / password`）と同意の後は通常の認可コードフローと同じで、
   トークン交換時には PKCE の `code_verifier` が必要です。

### 3. private_key_jwt へ移行する場合の書き換え（未実装・コード例）

現行の `web-app` / `machine` はどちらも `CLIENT_SECRET_BASIC`（共有シークレット）です。
FAPI では共有シークレット不可のため、`auth.SecurityConfig#registeredClients` を
次のように書き換えます。**以下は移行例であり、実コードには未実装です。**

```java
// 例: web-app を private_key_jwt に移行した場合（未実装）
RegisteredClient webApp = RegisteredClient.withId(UUID.randomUUID().toString())
    .clientId("web-app")
    // .clientSecret(...) は削除する（共有シークレットを持たない）
    .clientAuthenticationMethod(ClientAuthenticationMethod.PRIVATE_KEY_JWT)
    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
    .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
    .redirectUri("http://localhost:8081/login/oauth2/code/tutorial")
    .postLogoutRedirectUri("http://localhost:8081/")
    .scope(OidcScopes.OPENID).scope(OidcScopes.PROFILE)
    .scope("notes.read").scope("notes.write")
    .clientSettings(ClientSettings.builder()
        .requireProofKey(true)
        .requireAuthorizationConsent(true)
        // クライアントの公開鍵を JWKS の URL で登録し、署名アルゴリズムを固定する
        .jwkSetUrl("https://client.example.com/.well-known/jwks.json")
        .tokenEndpointAuthenticationSigningAlgorithm("PS256")
        .build())
    .tokenSettings(TokenSettings.builder()
        .accessTokenTimeToLive(Duration.ofMinutes(15))
        .refreshTokenTimeToLive(Duration.ofHours(8))
        .build())
    .build();
```

あわせてクライアント側（client-app）にも変更が必要です:

- `client-app/src/main/resources/application.yml` の登録から `client-secret` を外し、
  `client-authentication-method: private_key_jwt` に変える。
- 秘密鍵で `client_assertion`（JWT）を署名してトークン／PAR エンドポイントへ送る構成を追加する。
  秘密鍵はコードや yml に直書きせず、KMS／シークレットマネージャで管理する。
- 公開鍵 JWKS を配信するエンドポイントをクライアント側に用意する（上記 `jwkSetUrl` の宛先）。

共有シークレットを持たなくなるため、漏洩時の影響範囲が変わる点を押さえます
（サーバー側に秘密が無いので、認可サーバーの DB が漏れてもクライアントになりすませない）。

### 4. DPoP / mTLS など未実装範囲の確認

現行コードで FAPI 2.0 に対して不足しているものを明示します。

| 要件 | 現行コードの状態 | 必要な追加実装 |
|---|---|---|
| PAR 必須化 | 有効化のみ。非PARの認可リクエストも通る | クライアント設定で PAR 必須を指定し、非PARを拒否 |
| 送信者拘束トークン（DPoP） | 未実装。トークンは通常の Bearer | 認可サーバーで DPoP バインドを有効化し、client-app が DPoP proof を生成、resource-server の `SecurityConfig` で proof と `cnf` クレームを検証 |
| 送信者拘束トークン（mTLS） | 未実装。TLS 自体も未構成（http） | 証明書発行・TLS 終端構成、`tls_client_auth` 登録、証明書バインド検証。TLS 終端がロードバランサにある場合は証明書情報の受け渡し設計が必要 |
| クライアント認証 | `CLIENT_SECRET_BASIC`（共有シークレット） | 手順3の private_key_jwt または mTLS へ移行 |
| 署名アルゴリズム | `jwkSource` が RSA 鍵を生成し RS256 系。FAPI 2.0 では不可 | PS256 / ES256 / EdDSA の鍵へ差し替え |
| 認可コード寿命60秒以内、`iss` パラメータ検証等 | 明示設定・検証なし | `TokenSettings` の認可コード寿命設定、client-app 側の `iss` 検証確認 |
| JAR / JARM（FAPI 1.0 Advanced） | 未確認・未実装 | 標準機能の範囲確認と追加実装、適合性テスト |

## テスト

`AuthServerTest#pushedAuthorizationRequestReturnsRequestUri`、
`AuthServerTest#discoveryExposesEndpointsIncludingPar`

PAR のテストは、クライアント認証（`httpBasic`）付きで `/oauth2/par` に
認可パラメータを POST し、201 と `request_uri` / `expires_in` が返ることを確認します。
`code_challenge` には RFC 7636 の例の値を S256 で使っています。

```java
@Test
void pushedAuthorizationRequestReturnsRequestUri() throws Exception {
    // FAPI章: PAR (RFC 9126)。認可パラメータをブラウザ経由でなく直接POSTする
    mvc.perform(post("/oauth2/par")
            .with(httpBasic("web-app", "web-app-secret"))
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .param("response_type", "code")
            .param("client_id", "web-app")
            .param("redirect_uri", "http://localhost:8081/login/oauth2/code/tutorial")
            .param("scope", "openid notes.read")
            .param("state", "test-state")
            .param("code_challenge", "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM")
            .param("code_challenge_method", "S256"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.request_uri").exists())
        .andExpect(jsonPath("$.expires_in").exists());
}
```

Discovery 側のテストでは、本文に `pushed_authorization_request_endpoint` が含まれることも
確認しています。private_key_jwt / DPoP / mTLS のテストは未実装です（移行時に
「シークレット認証が拒否される」「proof なしのトークン利用が拒否される」等の
拒否系テストを足すのが要点です）。

実行は `mvn -pl auth-server test`。

## PCI-DSS・金融系APIとの接続
PCI-DSS はカード会員データ保護の要件群で、FAPI はAPI認可のプロファイル。対象は違うが、
「強い認証」「最小権限」「監査証跡」「暗号化」という方向性は共通する。
決済・口座系APIを公開する場面では、PCI-DSS の要件（アクセス制御、ログ、脆弱性管理）と
FAPI の要件（PAR、送信者拘束、強いクライアント認証）を両輪で満たす設計になる。
セキュリティ学習の PCI-DSS フェーズと合わせて読むと理解が深まる。

## 確認問題
1. PAR が防ぐ攻撃は、PKCE が防ぐ攻撃とどう違うか。
2. DPoP と mTLS、どちらを選ぶか。TLS終端がロードバランサにある場合の注意点は。
3. 「Spring を使っているから FAPI 準拠」と言えない理由を説明できるか。
