package com.example.tutorial.client;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * 【雛形】OAuth2クライアントのセキュリティ設定。
 * 完成形（解答例）は solution ブランチの同ファイルを見てください。
 */
@Configuration
public class SecurityConfig {

    /**
     * TODO 第5章（docs/05-client.md）: OIDCログイン用フィルタチェーンを実装する。
     * - "/" のみ公開、それ以外は認証必須
     * - oauth2Login を有効化する（認可コード + PKCE は Spring Security が自動で行う）
     * - ログアウト成功時の遷移先を "/" にする
     * 前提: application.yml の registration / provider 設定（第4・5章）。
     */
    @Bean
    SecurityFilterChain chain(HttpSecurity http) throws Exception {
        http.authorizeHttpRequests(a -> a
                        .requestMatchers("/").permitAll()
                        .anyRequest().authenticated())
                    .oauth2Login(Customizer.withDefaults())
                    .logout(l -> l.logoutSuccessUrl("/"));
        return http.build();
    }
}
