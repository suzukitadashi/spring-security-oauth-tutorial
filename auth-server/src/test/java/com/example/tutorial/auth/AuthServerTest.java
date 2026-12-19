package com.example.tutorial.auth;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AuthServerTest {
    @Autowired MockMvc mvc;

    // 第2章: フォームログイン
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
    }

    @Test
    void discoveryExposesEndpointsIncludingPar() throws Exception {
        String body = mvc.perform(get("/.well-known/openid-configuration"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.issuer").value("http://localhost:9000"))
            .andExpect(jsonPath("$.authorization_endpoint").exists())
            .andExpect(jsonPath("$.token_endpoint").exists())
            .andExpect(jsonPath("$.jwks_uri").exists())
            .andReturn().getResponse().getContentAsString();
        // FAPI章: PARエンドポイントが公開されていること
        assertThat(body).contains("pushed_authorization_request_endpoint");
    }

    @Test
    void clientCredentialsIssuesAccessToken() throws Exception {
        mvc.perform(post("/oauth2/token")
                .with(httpBasic("machine", "machine-secret"))
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("grant_type", "client_credentials")
                .param("scope", "notes.read"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.access_token").exists())
            .andExpect(jsonPath("$.token_type").value("Bearer"));
    }

    @Test
    void wrongClientSecretIsRejected() throws Exception {
        mvc.perform(post("/oauth2/token")
                .with(httpBasic("machine", "wrong"))
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("grant_type", "client_credentials"))
            .andExpect(status().isUnauthorized());
    }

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
}
