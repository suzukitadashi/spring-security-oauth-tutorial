# 進捗チェックリスト（章ごとに緑になるテスト）

main（雛形）から章順に実装したとき、どのテストがいつ緑になるかの目安です。
テストは全16件。章の途中で `mvn test` が赤いのは正常で、下表の「この章で緑になるはず」の分だけ確認すれば大丈夫です。

| 章 | 実装するもの | この章で緑になるテスト | 累計 |
|---|---|---|---|
| 開始時点 | （雛形のまま） | `homeIsPublic`、`publicEndpointIsOpen`、`loginPostWithoutCsrfTokenIsForbidden`、`readScopeCannotCreateNote`（後2件はCSRFデフォルト有効による偶然の合格） | 4/16 |
| 第1章 基礎 | 読むだけ | なし | 4/16 |
| 第2章 フォームログイン | `auth.SecurityConfig` の `defaultChain`・`users` | `aliceCanLogin`、`wrongPasswordIsRejected` | 6/16 |
| 第3章 OAuth 2.0基礎 | `registeredClients` | なし（トークンエンドポイント自体は第7章で有効化するため、ここではまだ赤いままで正常） | 6/16 |
| 第4章 OIDC | `client.HomeController#me` | `meShowsOidcUserClaims` | 7/16 |
| 第5章 OAuth2クライアント | `client.SecurityConfig`、`HomeController#home`・`#callApi` | `meRedirectsToLoginWhenAnonymous` | 8/16 |
| 第6章 リソースサーバー | `resource.SecurityConfig`、`NotesController`、（auth側 `tokenCustomizer`） | `notesRequireToken`、`readScopeCanListNotes`、`writeScopeCanCreateNote`、`adminEndpointRequiresAdminRole` | 12/16 |
| 第7章 認可サーバー | `authorizationServerChain`、`jwkSource`、`authorizationServerSettings` | `clientCredentialsIssuesAccessToken`、`wrongClientSecretIsRejected` | 14/16 |
| 第8章 落とし穴 | 点検のみ | なし | 14/16 |
| 第9章 FAPI | PAR有効化 | `pushedAuthorizationRequestReturnsRequestUri`、`discoveryExposesEndpointsIncludingPar`（DiscoveryテストはPARエンドポイント公開も assert するため最後に緑になる） | 16/16 |

## 章ごとの確認コマンド例

```bash
# 第2章
mvn -pl auth-server -Dtest=AuthServerTest#aliceCanLogin+wrongPasswordIsRejected+loginPostWithoutCsrfTokenIsForbidden test

# 第4〜5章
mvn -pl client-app test

# 第6章
mvn -pl resource-server test

# 第7章（第9章の2件はまだ赤くて正常）
mvn -pl auth-server -Dtest=AuthServerTest#aliceCanLogin+wrongPasswordIsRejected+loginPostWithoutCsrfTokenIsForbidden+clientCredentialsIssuesAccessToken+wrongClientSecretIsRejected test

# 第9章まで終わったら全部
mvn test
```

## つまずきやすい点

- 第3章を終えても緑は増えません。`registeredClients` は「登録簿」で、実際にトークンを出すエンドポイントは第7章の認可サーバーチェーンで初めて有効になります。
- 第6章の `adminEndpointRequiresAdminRole` はモックJWTで検証するため、auth-server側の `tokenCustomizer`（rolesクレーム付与）が未実装でも緑になります。実トークンでの通し確認は3アプリ同時起動で行ってください。
- 答え合わせは `git diff solution -- <ファイルパス>` でいつでもできます。
