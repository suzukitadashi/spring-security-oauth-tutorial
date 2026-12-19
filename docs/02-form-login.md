# 第2章 フォームログインとセッション認証

## 概念
従来型のWebアプリは、ログイン後にサーバー側セッションを作り、Cookie（JSESSIONID）で紐付ける。
- パスワードは平文保存せず、bcrypt 等でハッシュ化する（`PasswordEncoder`）。
- Cookie 認証では CSRF 対策が必須。Spring Security はデフォルトでCSRFトークンを有効化する。
- セッション固定攻撃対策として、ログイン時にセッションIDが再生成される。

## コード
auth-server の `defaultChain`（`formLogin`）と `users` Bean（インメモリユーザー、学習用）。
本番では DB + `UserDetailsService` 実装、または外部IdPへの委譲を検討する。

## 動かし方
http://localhost:9000/ を開くとログイン画面へ。`alice / password` で入れる。
ブラウザの開発者ツールで Cookie と、フォーム内の `_csrf` hidden フィールドを確認する。

## テスト
`AuthServerTest#wrongClientSecretIsRejected`（資格情報が違えば拒否されることの確認）

## 確認問題
1. パスワードをハッシュ化する理由と、単なる暗号化との違いは。
2. CSRF はなぜ Cookie 認証で問題になり、Bearer トークンでは問題になりにくいのか。
