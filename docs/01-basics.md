# 第1章 認証と認可の基礎、Spring Securityのフィルタチェーン

## 概念
- **認証 (Authentication)**: 「あなたは誰か」を確認すること。パスワード、パスキー、IDトークンなど。
- **認可 (Authorization)**: 「あなたに何を許可するか」を決めること。ロール、スコープ、クレームなど。
- 混同しやすいが別物。OAuth 2.0 は本来「認可」の委譲の仕組みで、認証は OpenID Connect が担う（第4章）。

Spring Security は Servlet フィルタチェーンとして動作する。リクエストは複数のフィルタを順に通過し、
認証フィルタが `SecurityContext` に認証情報を入れ、認可フィルタがURL/メソッド単位で許可判定をする。
`SecurityFilterChain` Bean を複数定義し、`@Order` で優先順位を付けるのが基本形（auth-server の `SecurityConfig` 参照）。

## コード
- `auth-server/.../SecurityConfig.java`: 認可サーバー用チェーン（Order 1）とフォームログイン用チェーン（Order 2）
- `resource-server/.../SecurityConfig.java`: ステートレスなJWT検証チェーン
- `client-app/.../SecurityConfig.java`: OIDCログイン用チェーン

## 動かし方
3アプリを起動し（README参照）、未ログインで http://localhost:8082/api/notes を開くと 401 になることを確認する。

## テスト
`NotesControllerTest#notesRequireToken`、`HomeControllerTest#meRedirectsToLoginWhenAnonymous`

## 確認問題
1. 認証と認可の違いを一言で説明できるか。
2. フィルタチェーンを複数に分ける理由は何か（ヒント: 認可サーバーのエンドポイントと通常画面で認証方式が違う）。
