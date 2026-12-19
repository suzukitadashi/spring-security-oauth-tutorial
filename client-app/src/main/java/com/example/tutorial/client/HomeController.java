package com.example.tutorial.client;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.annotation.RegisteredOAuth2AuthorizedClient;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 【雛形】クライアントアプリの画面（API）。
 * 完成形（解答例）は solution ブランチの同ファイルを見てください。
 */
@RestController
public class HomeController {

    /**
     * TODO 第5章（docs/05-client.md）: 未ログインでも見られるトップを返す。
     * "message" キーで案内文を返す Map を実装する。
     */
    @GetMapping("/")
    Map<String, String> home() {
        // プレースホルダ
        return Map.of("message", "TODO: 第5章で実装する");
    }

    /**
     * TODO 第4章（docs/04-oidc.md）: IDトークン由来のユーザー情報を返す。
     * @AuthenticationPrincipal OidcUser から subject / name / claims を取り出して Map で返す。
     */
    @GetMapping("/me")
    Map<String, Object> me(@AuthenticationPrincipal OidcUser user) {
        // プレースホルダ: 未ログイン時は user が null になる点に注意
        return Map.of("message", "TODO: 第4章で実装する");
    }

    /**
     * TODO 第5・6章（docs/05-client.md, docs/06-resource-server.md）:
     * アクセストークンを Bearer ヘッダに付けてリソースサーバー
     * （http://localhost:8082/api/notes）を呼び、応答をそのまま返す。
     * @RegisteredOAuth2AuthorizedClient("tutorial") で認可済みクライアントを受け取り、
     * RestClient で呼び出す。
     */
    @GetMapping("/call-api")
    String callApi(@RegisteredOAuth2AuthorizedClient("tutorial") OAuth2AuthorizedClient client) {
        // プレースホルダ
        return "TODO: 第5・6章で実装する";
    }
}
