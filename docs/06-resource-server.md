# 第6章 リソースサーバーとJWT検証、スコープ／クレームによる認可

## 概念
`spring-boot-starter-security-oauth2-resource-server` は Bearer JWT を検証する:
署名（JWKS）、`iss`、`exp`、必要に応じて `aud`。検証を通れば `Jwt` が認証情報になる。

認可は2層:
- スコープ: `notes.read` → `SCOPE_notes.read` として `@PreAuthorize` で判定
- ロールクレーム: 認可サーバーが付与した `roles` を `ROLE_ADMIN` 等として取り込む（カスタムコンバータ）

セッションを持たないステートレス構成のため CSRF は無効化している（Cookie認証ではないため）。

## コード
- `resource-server/.../SecurityConfig.java`: JWT検証 + クレーム→権限変換
- `NotesController`: 読み取り/書き込み/管理者エンドポイント

## 動かし方
第3章の curl で取得したトークンで `/api/notes`（GET可、POSTは notes.write がないため403）を確認する。

## テスト
`NotesControllerTest`（`jwt()` モックでスコープ/ロールの合否を網羅）

## 確認問題
1. JWT の署名検証を省略すると何が起きるか。
2. スコープとロールの使い分けは（委譲範囲 vs ユーザー属性）。
