# 第2章 フォームログインとセッション認証

この章では auth-server に「ユーザーがログインできる」状態を作ります。
作るのはフィルタチェーン1本（`defaultChain`）と Bean 2つ（`users`、`passwordEncoder`）だけです。
ログイン画面の HTML は書きません。Spring Security がデフォルトの画面を自動生成します。

## 概念
従来型のWebアプリは、ログイン後にサーバー側セッションを作り、Cookie（JSESSIONID）で紐付ける。
- パスワードは平文保存せず、bcrypt 等でハッシュ化する（`PasswordEncoder`）。
- Cookie 認証では CSRF 対策が必須。Spring Security はデフォルトでCSRFトークンを有効化する。
- セッション固定攻撃対策として、ログイン時にセッションIDが再生成される。

## 作るもの

### この章で作成／変更するクラス一覧

| 完全修飾名 | モジュール | ファイルパス | 役割 |
|---|---|---|---|
| `com.example.tutorial.auth.SecurityConfig` | auth-server | `auth-server/src/main/java/com/example/tutorial/auth/SecurityConfig.java` | `defaultChain`、`users`、`passwordEncoder` の3メソッドを追加する（クラス自体は第1章で作成済み） |
| `com.example.tutorial.auth.AuthServerTest` | auth-server | `auth-server/src/test/java/com/example/tutorial/auth/AuthServerTest.java` | 資格情報の合否を検証するテスト（後述の注意参照） |

新規クラスは作りません。`pom.xml` / `application.yml` の変更もありません
（`spring-boot-starter-security-oauth2-authorization-server` が Spring Security 本体を含むため、
フォームログインに追加の依存は不要です。ポートは9000のまま）。

### 手順

1. **`passwordEncoder` Bean を作る**（パスワードのハッシュ化方式を決める）
2. **`users` Bean を作る**（ログインできるユーザーを定義する）
3. **`defaultChain` を実装する**（フォームログインを有効化する）
4. **起動して、ブラウザと curl で確認する**（ログイン、Cookie、CSRF）
5. **テストを書く**

#### 手順1: `passwordEncoder` Bean

`PasswordEncoderFactories.createDelegatingPasswordEncoder()` は、ハッシュ文字列の先頭に
`{bcrypt}` のような方式IDを付けて保存し、照合時に方式を判別する標準の実装です。
方式の移行（古いハッシュを新しい方式へ）がしやすいため、まずこれを使います。

```java
@Bean
PasswordEncoder passwordEncoder() {
    return PasswordEncoderFactories.createDelegatingPasswordEncoder();
}
```

この Bean は第3章でクライアントシークレットのハッシュ化にも再利用します。
「パスワード／シークレットは平文で持たず、必ずこの Bean を通す」が全体の約束事です。

#### 手順2: `users` Bean

`UserDetailsService` 型の Bean を定義すると、Spring Security の認証処理がそれを使って
ユーザーを引くようになります。学習用にインメモリ実装 `InMemoryUserDetailsManager` を使い、
ユーザーを2人登録します。引数の `PasswordEncoder` は手順1の Bean が注入されます。

```java
@Bean
UserDetailsService users(PasswordEncoder encoder) {
    return new InMemoryUserDetailsManager(
        User.withUsername("alice").password(encoder.encode("password")).roles("USER").build(),
        User.withUsername("admin").password(encoder.encode("admin")).roles("USER", "ADMIN").build());
}
```

メソッドチェーンの読み方:

| 呼び出し | 意味 |
|---|---|
| `User.withUsername("alice")` | ユーザー名。ログイン画面の username に対応 |
| `.password(encoder.encode("password"))` | 平文をその場でハッシュ化して保持する。平文のまま渡すと照合に失敗する |
| `.roles("USER")` | ロール。内部では権限 `ROLE_USER` になる（`ROLE_` プレフィックスが自動付与） |
| `.build()` | `UserDetails` を確定する |

- `alice / password`（`ROLE_USER`）と `admin / admin`（`ROLE_USER`, `ROLE_ADMIN`）の2人。
  `admin` の `ROLE_ADMIN` は第6章で `/api/admin/**` の認可に使われます。
- 起動のたびに `encode` し直すので、ハッシュ値は毎回変わります（ソルトがランダムなため）。
  再起動でユーザーが消えることも含め、学習専用の構成です。
- 本番では DB + `UserDetailsService` 実装、または外部IdPへの委譲を検討します。
  その場合も差し替えるのはこの Bean だけで、`defaultChain` は変わりません。

#### 手順3: `defaultChain`（フォームログイン用フィルタチェーン）

第1章の2チェーン構成のうち、`@Order(2)` 側です。認可サーバーのエンドポイントに
マッチしなかったリクエスト（ログイン画面など）を担当します。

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

- `.anyRequest().authenticated()`: 全URL認証必須。未認証アクセスはログイン画面へリダイレクトされる。
- `.formLogin(Customizer.withDefaults())`: デフォルト設定のフォームログインを有効化する。
  これだけで次が自動で用意される。
  - `GET /login`: 自動生成のログイン画面（`username` / `password` / `_csrf` hidden フィールド）
  - `POST /login`: 認証処理。成功すると元のURL（なければ `/`）へ、失敗すると `/login?error` へ
  - `POST /logout`: ログアウト処理（CSRFトークン必須。GET ではログアウトできない）
- CSRF 対策はデフォルト有効のまま触りません。状態変更リクエスト（POST 等）には
  `_csrf` トークンが必須になり、トークンなし／不一致は 403 になります。
- ログイン成功時にセッションIDが再生成される（セッション固定攻撃対策）こともデフォルト動作です。

## 動かし方

```bash
mvn -pl auth-server spring-boot:run
```

### ブラウザで確認

1. http://localhost:9000/ を開く → `/login` へリダイレクトされる。
2. `alice / password` でログインする → `/` に戻る（このアプリにはトップ画面がないため
   404 になるが、ログイン自体は成功している。`/login` に戻されなければOK）。
3. ブラウザの開発者ツールで確認する。
   - Cookie: `JSESSIONID` が発行されていること。ログイン前後で値が変わること（セッション再生成）。
   - ログイン画面の HTML: `<input type="hidden" name="_csrf" value="...">` があること。
4. わざと間違ったパスワードでログインし、`/login?error` に戻されることも確認する。

### curl で CSRF を確認

CSRF トークンなしの POST が 403 になり、トークン付きなら通ることを確認します。

```bash
# 1. ログイン画面を取得し、Cookieと_csrfトークンを取り出す
curl -s -c cookies.txt http://localhost:9000/login -o login.html
grep -o 'name="_csrf" value="[^"]*"' login.html

# 2. トークンなしでPOST → 403
curl -i -b cookies.txt -d 'username=alice&password=password' http://localhost:9000/login

# 3. トークン付きでPOST → 302（ログイン成功、JSESSIONIDが再発行される）
CSRF=$(grep -o 'name="_csrf" value="[^"]*"' login.html | sed 's/.*value="//;s/"//')
curl -i -b cookies.txt -c cookies.txt \
  -d "username=alice&password=password&_csrf=$CSRF" http://localhost:9000/login
```

## テスト

現行の `AuthServerTest` には、フォームログイン自体のテストはまだありません。
あるのは `wrongClientSecretIsRejected`（第3章のクライアント認証で、資格情報が違えば
401で拒否されることの確認）です。書き方は第3章で扱います。

フォームログインをテストするなら、`spring-security-test` の `formLogin()` リクエスト
ポストプロセッサを使うのが定石です。以下は実コード未収録の追加例です。

```java
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.formLogin;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

@Test
void aliceCanLogin() throws Exception {
    mvc.perform(formLogin().user("alice").password("password"))
        .andExpect(status().is3xxRedirection())
        .andExpect(authenticated().withUsername("alice"));
}

@Test
void wrongPasswordIsRejected() throws Exception {
    mvc.perform(formLogin().user("alice").password("wrong"))
        .andExpect(redirectedUrl("/login?error"))
        .andExpect(unauthenticated());
}

@Test
void loginPostWithoutCsrfTokenIsForbidden() throws Exception {
    mvc.perform(post("/login").param("username", "alice").param("password", "password"))
        .andExpect(status().isForbidden());
    // 正規のフォーム送信を再現する場合は .with(csrf()) を付ける
}
```

要点:

- `formLogin()` は `_csrf` トークンの付与まで含めて「正規のログイン送信」を再現する。
  だからこそ、CSRF なしのケースは素の `post("/login")` で別に書く。
- 結果検証はステータスだけでなく `authenticated()` / `unauthenticated()` で
  「認証状態がどうなったか」まで見る。
- 実行は `mvn -pl auth-server test`。

## 確認問題
1. パスワードをハッシュ化する理由と、単なる暗号化との違いは。
2. CSRF はなぜ Cookie 認証で問題になり、Bearer トークンでは問題になりにくいのか。
