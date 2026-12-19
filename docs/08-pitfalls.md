# 第8章 よくある落とし穴とセキュリティチェックリスト

## 落とし穴
- **redirect_uri の緩い検証**: 部分一致やワイルドカードはコード漏洩に直結。完全一致のみ。
- **トークンの保管場所**: ブラウザの localStorage は XSS で盗まれる。BFF（Backend For Frontend）でサーバー側に保持する構成を検討。
- **アクセストークンの解釈**: クライアントが中身を見て認可判断しない。認可はリソースサーバー側で。
- **スコープの過剰付与**: 最小権限。読み取り専用クライアントに write を付けない。
- **CSRF**: Cookie認証の画面では有効化したまま。Bearer API のみ無効化可。
- **CORS**: 許可オリジンを絞る。`Access-Control-Allow-Origin: *` と資格情報の併用は不可。
- **秘密情報のコミット**: client-secret、鍵をリポジトリに入れない。
- **期限の長いトークン**: アクセストークンは短命（分単位）、リフレッシュはローテーション。
- **iss / aud の未検証**: 別IdP・別アプリ向けトークンの受け入れ（mix-up等）を防ぐ。
- **ログへのトークン出力**: Authorization ヘッダをログに残さない。

## 作るもの（この章で新規に作るクラスはない）

この章は新しいクラスを作る章ではなく、既存コードを点検して「どの設定がどの落とし穴への
対策になっているか」を対応付ける章です。点検・変更の対象になるクラスは次のとおりです。

| 完全修飾名 | モジュール | ファイルパス | この章での役割 |
|---|---|---|---|
| `com.example.tutorial.auth.SecurityConfig` | auth-server | `auth-server/src/main/java/com/example/tutorial/auth/SecurityConfig.java` | PKCE必須・redirect_uri・スコープ・トークン寿命・同意画面・シークレットのハッシュ保持 |
| `com.example.tutorial.client.SecurityConfig` | client-app | `client-app/src/main/java/com/example/tutorial/client/SecurityConfig.java` | `oauth2Login`（state/nonce はフレームワークが自動検証）、CSRF デフォルト有効 |
| `com.example.tutorial.client.HomeController` | client-app | `client-app/src/main/java/com/example/tutorial/client/HomeController.java` | トークンをサーバー側に保持し、ブラウザへ渡さない構成の実例 |
| `com.example.tutorial.resource.SecurityConfig` | resource-server | `resource-server/src/main/java/com/example/tutorial/resource/SecurityConfig.java` | JWT検証、CSRF無効化の判断、ステートレス化、スコープ／ロール→権限変換 |
| `com.example.tutorial.resource.NotesController` | resource-server | `resource-server/src/main/java/com/example/tutorial/resource/NotesController.java` | `@PreAuthorize` によるリソースサーバー側の認可判断 |
| `com.example.tutorial.auth.AuthServerTest` / `com.example.tutorial.client.HomeControllerTest` / `com.example.tutorial.resource.NotesControllerTest` | 各モジュール（test） | 各 `src/test/java/...` | 「拒否されること」の回帰テスト |

クラス以外の設定ファイルも点検対象です: 各モジュールの `pom.xml`（依存の棚卸し）と
`application.yml`（`issuer-uri`、クライアント登録、ポート）。

## 落とし穴と本プロジェクトの対策の対応表

状態は「実装済み／部分的／未実装（学習用例外）」で示します。未実装のものは
「対策が無いことを自覚して本番で足す」ための宿題です。

| 落とし穴 | 対策になっているクラス／設定 | 状態 |
|---|---|---|
| redirect_uri の緩い検証 | `auth.SecurityConfig#registeredClients`: `.redirectUri("http://localhost:8081/login/oauth2/code/tutorial")` を1件だけ登録。フレームワークが完全一致で検証し、未登録 URI は拒否する。`postLogoutRedirectUri` も同様に1件のみ | 実装済み |
| PKCE なしの認可コード横取り | `auth.SecurityConfig#registeredClients`: `ClientSettings.builder().requireProofKey(true)` で `web-app` に PKCE 必須。client-app 側は `oauth2Login` が自動で `code_challenge`（S256）を付ける | 実装済み |
| state / nonce の未検証 | `client.SecurityConfig#chain`: `.oauth2Login(Customizer.withDefaults())`。state（CSRF対策）と nonce（リプレイ対策）の生成・検証はフレームワークが自動で行う。自前実装していないことが対策 | 実装済み（自動） |
| トークンの保管場所（localStorage） | `client.HomeController#callApi`: `@RegisteredOAuth2AuthorizedClient("tutorial")` でサーバー側セッションに保持されたアクセストークンを取り出し、サーバーからリソースサーバーを呼ぶ。ブラウザにトークンを渡さない BFF 的構成 | 実装済み |
| アクセストークンの解釈をクライアントでやる | `resource.NotesController`: `@PreAuthorize("hasAuthority('SCOPE_notes.read')")` 等、認可判断はリソースサーバー側。client-app は表示と中継のみ | 実装済み |
| スコープの過剰付与 | `auth.SecurityConfig#registeredClients`: `machine` は `notes.read` のみ。`web-app` は `openid profile notes.read notes.write`（書き込み画面の学習用に write を含む点は自覚しておく） | 実装済み（一部学習用） |
| CSRF | `auth.SecurityConfig#defaultChain` と `client.SecurityConfig#chain` は CSRF を無効化しておらずデフォルト有効（Cookie＋セッションの画面のため）。`resource.SecurityConfig#chain` だけ `.csrf(c -> c.disable())` だが、理由は同行のコメントどおり「Bearer トークン API はセッション Cookie を使わないため」で、`.sessionManagement(... STATELESS)` とセット | 実装済み |
| CORS | どのモジュールにも CORS 設定（`.cors(...)` や `@CrossOrigin`）は無い。同一オリジン前提で、クロスオリジン呼び出しは許可されていない。SPA から直接呼ぶ構成に変える場合は許可オリジンを絞って明示的に追加する | 未実装（現構成では不要） |
| 秘密情報のコミット | 学習用シークレット（`web-app-secret` 等）とユーザー資格情報がコード／yml に直書きされている。保持時は `encoder.encode(...)` でハッシュ化しているが、値そのものはリポジトリ内にある。本番では環境変数／シークレットマネージャへ移す | 学習用例外 |
| 期限の長いトークン | `auth.SecurityConfig#registeredClients`: `web-app` は `TokenSettings` でアクセストークン15分／リフレッシュ8時間。ただし `machine` には `TokenSettings` 未指定でデフォルト寿命。リフレッシュトークンのローテーション（使い回し禁止）も未設定 | 部分的 |
| iss / aud の未検証 | `resource-server/application.yml`: `issuer-uri: http://localhost:9000` により Discovery 経由で JWKS を取得し、署名・`iss`・`exp` を検証する。ただし `aud`（宛先）の検証は未設定で、別アプリ向けトークンの受け入れまでは防げていない | 部分的 |
| ログへのトークン出力 | ロギング設定（`application.yml` の `logging.*`）は無く、コードにも Authorization ヘッダやトークン値のログ出力は無い。デバッグで `logging.level.org.springframework.security=TRACE` 等を入れる場合はトークンが混ざらないか確認する | 実装済み（出力していない） |
| 同意なしのスコープ付与 | `auth.SecurityConfig#registeredClients`: `.requireAuthorizationConsent(true)` で同意画面を出す | 実装済み |
| 署名鍵の管理 | `auth.SecurityConfig#jwkSource`: 起動ごとに RSA 鍵を生成（学習用）。再起動で発行済みトークンが無効になる。本番は永続化＋ローテーション（第7章） | 学習用例外 |
| HTTPS | 全モジュールが `http://localhost` 前提。ローカル学習専用で、本番では issuer・redirect_uri・`issuer-uri` をすべて HTTPS に変える | 学習用例外 |
| 監査ログ | 「誰が・いつ・何を許可したか」を残す仕組みは未実装。本番では認可・同意・トークン発行のイベントを記録する | 未実装 |

CSRF の判断箇所は実コードではこの2行です（リソースサーバー側のみ無効化）。

```java
http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
    .csrf(c -> c.disable()) // BearerトークンAPIはセッションCookieを使わないため無効化（第8章）
```

## 点検手順

自分のアプリに当てはめるときは、次の順でコードを読みます。

1. `auth.SecurityConfig#registeredClients` を開き、クライアントごとに
   `redirectUri` が完全一致の1件（または必要最小限）か、`requireProofKey(true)` があるか、
   スコープが最小か、`TokenSettings` の寿命が短いかを確認する。
2. 各 `SecurityConfig#chain` で `.csrf(c -> c.disable())` を検索し、無効化しているチェーンが
   「Cookie を使わない Bearer API」だけかを確認する。
   ```bash
   grep -rn "csrf" --include=*.java auth-server client-app resource-server
   ```
3. `application.yml` 群で `issuer-uri` が想定 IdP を指しているか、シークレット直書きが
   残っていないかを確認する。
   ```bash
   grep -rn "secret\|password" --include=*.yml --include=*.java auth-server client-app resource-server
   ```
   （本プロジェクトでは学習用シークレットがヒットするのが正解。本番ではヒットゼロを目指す）
4. ログ出力にトークンが混ざっていないか確認する。
   ```bash
   grep -rn "Authorization\|getTokenValue" --include=*.java auth-server client-app resource-server
   ```
   `HomeController#callApi` の `setBearerAuth(...)` のように「送る」用途だけなら問題ない。
5. 下記テストを実行し、「拒否されるべきものが拒否される」ことを確認する。
   ```bash
   mvn test
   ```

## テスト

この章の要点は「通ること」より「拒否されること」のテストです。

| テスト | 守っている落とし穴 |
|---|---|
| `AuthServerTest#wrongClientSecretIsRejected` | 誤ったクライアントシークレットでトークンを発行しない（401） |
| `NotesControllerTest#notesRequireToken` | トークンなしの API アクセスを拒否する（401） |
| `NotesControllerTest#readScopeCannotCreateNote` | 読み取りスコープで書き込みを許可しない（403）。スコープ最小権限の回帰テスト |
| `NotesControllerTest#adminEndpointRequiresAdminRole` | スコープだけでは管理者 API に入れず、`ROLE_ADMIN` が必要 |
| `HomeControllerTest#meRedirectsToLoginWhenAnonymous` | 未ログインで保護ページを見せない（ログインへリダイレクト） |

```java
@Test
void readScopeCannotCreateNote() throws Exception {
    mvc.perform(post("/api/notes").with(jwt().authorities(() -> "SCOPE_notes.read"))
            .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"x\"}"))
        .andExpect(status().isForbidden());
}
```

## チェックリスト
- [ ] PKCE（S256）を必須化したか
- [ ] state / nonce を検証しているか（フレームワーク利用時は自動）
- [ ] redirect_uri は完全一致か
- [ ] トークン期限と失効（revocation）の方針があるか
- [ ] HTTPS 前提か（ローカル開発以外）
- [ ] 監査ログに「誰が・いつ・何を許可したか」が残るか

本プロジェクトの現状: 上から3つは実装済み。トークン期限は `web-app` のみ明示（失効方針は未定）、
HTTPS と監査ログは学習用のため未対応です（対応表を参照）。

## 確認問題
1. 自分のアプリで一番危ないのはどの項目か、理由と対策を挙げよ。
