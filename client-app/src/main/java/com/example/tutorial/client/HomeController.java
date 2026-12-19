package com.example.tutorial.client;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.annotation.RegisteredOAuth2AuthorizedClient;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

import java.util.Map;

@RestController
public class HomeController {
    private final RestClient restClient = RestClient.create();

    @GetMapping("/")
    Map<String, String> home() {
        return Map.of("message", "未ログインでも見られるトップ。/me でログイン、/call-api でAPI呼び出し");
    }

    /** IDトークン由来のユーザー情報（第4章） */
    @GetMapping("/me")
    Map<String, Object> me(@AuthenticationPrincipal OidcUser user) {
        return Map.of(
            "subject", user.getSubject(),
            "name", String.valueOf(user.getFullName()),
            "claims", user.getClaims());
    }

    /** アクセストークンをBearerでリソースサーバーへ（第5・6章） */
    @GetMapping("/call-api")
    String callApi(@RegisteredOAuth2AuthorizedClient("tutorial") OAuth2AuthorizedClient client) {
        return restClient.get()
            .uri("http://localhost:8082/api/notes")
            .headers(h -> h.setBearerAuth(client.getAccessToken().getTokenValue()))
            .retrieve()
            .body(String.class);
    }
}
