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

## コード・動かし方
PAR は本プロジェクトの auth-server でそのまま試せる:
```bash
curl -u web-app:web-app-secret -X POST http://localhost:9000/oauth2/par \
  -d 'response_type=code&client_id=web-app' \
  -d 'redirect_uri=http://localhost:8081/login/oauth2/code/tutorial' \
  -d 'scope=openid notes.read&state=xyz' \
  -d 'code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM&code_challenge_method=S256'
# -> {"request_uri":"urn:ietf:params:oauth:request_uri:...","expires_in":...}
```
ブラウザには `client_id` と `request_uri` だけを渡して `/oauth2/authorize` へ進む。

private_key_jwt へ移行する場合は、登録クライアントの認証方式を
`ClientAuthenticationMethod.PRIVATE_KEY_JWT` に変え、クライアント公開鍵（JWKS）を登録する。
共有シークレットを持たなくなるため、漏洩時の影響範囲が変わる点を押さえる。

## テスト
`AuthServerTest#pushedAuthorizationRequestReturnsRequestUri`、
`AuthServerTest#discoveryExposesEndpointsIncludingPar`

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
