package com.example.tutorial.auth;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.oauth2.server.authorization.OAuth2AuthorizationServerConfigurer;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;

import java.util.List;

/**
 * 【雛形】認可サーバーのセキュリティ設定。
 *
 * <p>各Beanは章ごとに実装していきます。現状はコンパイルと起動だけを通すための
 * 最小限のプレースホルダで、認証・認可としては機能しません。
 * 完成形（解答例）は solution ブランチの同ファイルを見てください。</p>
 */
@Configuration
public class SecurityConfig {

    /**
     * TODO 第7章（docs/07-authorization-server.md）: 認可サーバー用フィルタチェーンを実装する。
     * OAuth2AuthorizationServerConfigurer を使い、OIDC有効化、認可サーバーの
     * エンドポイントへの securityMatcher、未認証時の /login へのリダイレクトを設定する。
     * TODO 第9章（docs/09-fapi.md）: PARエンドポイント
     * （pushedAuthorizationRequestEndpoint）を有効化する。
     */
    @Bean
    @Order(1)
    SecurityFilterChain authorizationServerChain(HttpSecurity http) throws Exception {
        OAuth2AuthorizationServerConfigurer configurer = new OAuth2AuthorizationServerConfigurer();
        http.securityMatcher(configurer.getEndpointsMatcher())
            .with(configurer, c -> c
                .oidc(Customizer.withDefaults())
                // FAPI章: PAR (RFC 9126) を有効化
                .pushedAuthorizationRequestEndpoint(Customizer.withDefaults()))
            .authorizeHttpRequests(a -> a.anyRequest().authenticated())
            .exceptionHandling(e -> e.authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint("/login")));
        return http.build();
    }

    /**
     * TODO 第2章（docs/02-form-login.md）: フォームログイン用フィルタチェーンを実装する。
     * 全リクエスト認証必須 + formLogin を設定する（CSRFはデフォルト有効のまま）。
     */
    @Bean
    @Order(2)
    SecurityFilterChain defaultChain(HttpSecurity http) throws Exception {
        http.authorizeHttpRequests(a -> a.anyRequest().authenticated())
            .formLogin(Customizer.withDefaults());
        return http.build();
    }

    /**
     * TODO 第2章（docs/02-form-login.md）: 学習用ユーザーを登録する。
     * alice / password（USER）と admin / admin（USER, ADMIN）を
     * InMemoryUserDetailsManager に登録する。パスワードは encoder でエンコードすること。
     */
    @Bean
    UserDetailsService users(PasswordEncoder encoder) {
        // プレースホルダ: ユーザー未登録
        return new InMemoryUserDetailsManager(List.of());
    }

    /**
     * TODO 第2章（docs/02-form-login.md）: PasswordEncoder Beanを定義する。
     * PasswordEncoderFactories.createDelegatingPasswordEncoder() を使う。
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        // プレースホルダ（この1行は完成形と同じでよい）
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /**
     * TODO 第3章（docs/03-oauth2-basics.md）: 登録クライアントを2件定義する。
     * - web-app: 認可コード + リフレッシュトークン、PKCE必須、同意画面必須、
     *   スコープ openid/profile/notes.read/notes.write、リダイレクトURIは
     *   http://localhost:8081/login/oauth2/code/tutorial
     * - machine: client_credentials、スコープ notes.read
     * シークレットは encoder でエンコードして InMemoryRegisteredClientRepository に入れる。
     */
    @Bean
    RegisteredClientRepository registeredClients(PasswordEncoder encoder) {
        // プレースホルダ: クライアント未登録（空の InMemoryRegisteredClientRepository は
        // 起動時に例外になるため、常に null を返すだけの実装にしている）
        return new RegisteredClientRepository() {
            @Override public void save(RegisteredClient registeredClient) {
                throw new UnsupportedOperationException("TODO: 第3章で実装する");
            }
            @Override public RegisteredClient findById(String id) { return null; }
            @Override public RegisteredClient findByClientId(String clientId) { return null; }
        };
    }

    /**
     * TODO 第7章（docs/07-authorization-server.md）: JWT署名鍵（JWKSource）を実装する。
     * 起動時にRSA鍵ペア（2048bit）を生成し、RSAKey として ImmutableJWKSet で返す。
     */
    @Bean
    JWKSource<SecurityContext> jwkSource() {
        // プレースホルダ: 空のJWKセット（トークン署名はできない）
        return new ImmutableJWKSet<>(new JWKSet());
    }

    /**
     * TODO 第7章（docs/07-authorization-server.md）: AuthorizationServerSettings を定義し、
     * issuer に http://localhost:9000 を設定する。
     */
    @Bean
    AuthorizationServerSettings authorizationServerSettings() {
        // プレースホルダ: issuer未設定（デフォルト値になる）
        return AuthorizationServerSettings.builder().build();
    }

    /**
     * TODO 第6・7章（docs/06-resource-server.md, docs/07-authorization-server.md）:
     * アクセストークンに roles クレーム（ユーザーの権限一覧）を追加する
     * OAuth2TokenCustomizer を実装する。リソースサーバー側の認可で使う。
     */
    @Bean
    OAuth2TokenCustomizer<JwtEncodingContext> tokenCustomizer() {
        // プレースホルダ: 何もしない
        return context -> { };
    }
}
